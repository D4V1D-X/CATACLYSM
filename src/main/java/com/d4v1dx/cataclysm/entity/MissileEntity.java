package com.d4v1dx.cataclysm.entity;

import com.d4v1dx.cataclysm.config.CataclysmConfig;
import com.d4v1dx.cataclysm.item.MissileItem;
import com.d4v1dx.cataclysm.missile.NukeManager;
import com.d4v1dx.cataclysm.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import java.util.Comparator;

/**
 * A missile in flight. The whole flight is a deterministic function of synced data (pad, target, launch time), so
 * every client draws exactly the same smooth path the server flies: ignition on the pad, vertical lift-off, pitch-over
 * into a ballistic arc, and a steep terminal dive onto the target. The server keeps the chunks under the missile (and
 * the target) loaded, detonates on arrival or when it hits terrain on the way.
 */
public class MissileEntity extends Entity {
    public static final TicketType<ChunkPos> TICKET = TicketType.create("cataclysmx_missile", Comparator.comparingLong(ChunkPos::toLong), 60);
    public static final int IGNITION = 44;

    private static final EntityDataAccessor<Vector3f> START = SynchedEntityData.defineId(MissileEntity.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Vector3f> TARGET = SynchedEntityData.defineId(MissileEntity.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Integer> KIND = SynchedEntityData.defineId(MissileEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> LAUNCH = SynchedEntityData.defineId(MissileEntity.class, EntityDataSerializers.INT);

    private boolean exploded;
    private boolean targetResolved;

    public MissileEntity(EntityType<? extends MissileEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    public MissileEntity(ServerLevel level, Vec3 start, Vec3 target, int kind) {
        this(ModBlocks.MISSILE.get(), level);
        entityData.set(START, new Vector3f((float) start.x, (float) start.y, (float) start.z));
        entityData.set(TARGET, new Vector3f((float) target.x, (float) target.y, (float) target.z));
        entityData.set(KIND, kind);
        entityData.set(LAUNCH, (int) level.getGameTime());
        setPos(start);
        xo = start.x;
        yo = start.y;
        zo = start.z;
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(START, new Vector3f());
        entityData.define(TARGET, new Vector3f());
        entityData.define(KIND, 0);
        entityData.define(LAUNCH, 0);
    }

    public void setTarget(Vec3 t) {
        entityData.set(TARGET, new Vector3f((float) t.x, (float) t.y, (float) t.z));
    }

    public int kind() {
        return entityData.get(KIND);
    }

    public Vec3 start() {
        Vector3f v = entityData.get(START);
        return new Vec3(v.x, v.y, v.z);
    }

    public Vec3 target() {
        Vector3f v = entityData.get(TARGET);
        return new Vec3(v.x, v.y, v.z);
    }

    public float length() {
        return MissileItem.spec(kind()).length();
    }

    /** Age in ticks (with a fraction) from the shared world clock. */
    public float age(float partial) {
        return (float) (level().getGameTime() - entityData.get(LAUNCH)) + partial;
    }

    // ------------------------------------------------------------------ flight plan
    // Straight up off the pad, a long gravity turn over the top of the climb, a gentle ballistic arc above the clouds,
    // then a pitch-down into a steep terminal dive onto the target. The path is built from the flight-path angle as a
    // smooth function of distance flown (eased in and out at every change), so the turn rate always builds up and dies
    // away instead of snapping on and off; the speed is integrated from an engine that spools up, eases into cruise and
    // picks up speed in the dive. Every client still flies exactly the same path from the synced plan.

    /** Vanilla's cloud layer sits at y 192; missiles cruise above it. */
    public static final double CLOUDS = 192.0;
    private static final double ACCEL = 0.08, DIVE_ANGLE = Math.toRadians(72), STEP = 0.5;
    private Vector3f planS, planT;
    private float[] planU, planY, planLen;
    private double planVmax, planTotal;
    private Vec3 planDir = new Vec3(1, 0, 0);
    /** distance flown at each quarter tick of powered flight */
    private float[] planFlown;

    /** Cruise altitude: above the clouds, and well above both ends. */
    public double cruiseAltitude() {
        Vec3 s = start(), t = target();
        double d = Math.sqrt((t.x - s.x) * (t.x - s.x) + (t.z - s.z) * (t.z - s.z));
        return Math.max(Math.max(CLOUDS + 32 + Math.min(70, d * 0.04), s.y + 48), t.y + 48);
    }

    private static double smoother(double x) {
        x = Math.max(0, Math.min(1, x));
        return x * x * x * (x * (x * 6 - 15) + 10);
    }

    /** One stretch of the flight: its length and its flight-path angle along it (x runs 0..1). */
    private record Seg(double len, java.util.function.DoubleUnaryOperator gamma) {
    }

    /** Horizontal and vertical distance covered by a stretch. */
    private static double[] span(Seg g) {
        double u = 0, y = 0;
        int n = Math.max(1, (int) Math.ceil(g.len / STEP));
        double ds = g.len / n;
        for (int i = 0; i < n; i++) {
            double a = g.gamma.applyAsDouble((i + 0.5) / n);
            u += Math.cos(a) * ds;
            y += Math.sin(a) * ds;
        }
        return new double[]{u, y};
    }

    private void plan() {
        Vector3f vs = entityData.get(START), vt = entityData.get(TARGET);
        if (planU != null && vs.equals(planS) && vt.equals(planT)) return;
        planS = new Vector3f(vs);
        planT = new Vector3f(vt);
        Vec3 s = start(), t = target();
        double dx = t.x - s.x, dz = t.z - s.z, D = Math.sqrt(dx * dx + dz * dz);
        planDir = D > 1e-3 ? new Vec3(dx / D, 0, dz / D) : new Vec3(1, 0, 0);
        double C = cruiseAltitude();
        double up = Math.PI / 2;
        // the gravity turn: long and gradual, ending level at cruise altitude
        double Lp = Math.min(120, Math.max(20, (C - s.y - 6) / 0.62));
        double Lt = 85;                                   // the pitch-down into the dive
        double gc = Math.toRadians(Math.min(7.0, D / 4000.0 * 7.0)); // ballistic arc above the clouds
        double scale = 1, Lc = 0, Lob = 0;
        boolean lob = false;
        if (layout(s.y, t.y, C, Lp, 0, Lt, gc)[0] <= D) {
            // long enough for a cruise: find its length so the dive comes down at about DIVE_ANGLE onto the target
            double lo = 0, hi = D + 10;
            for (int it = 0; it < 40; it++) {
                double m = (lo + hi) / 2;
                if (layout(s.y, t.y, C, Lp, m, Lt, gc)[0] > D) hi = m;
                else lo = m;
            }
            Lc = lo;
        } else {
            // close in: a lofted shot. Straight up, then one long smooth arc over the top into a near-vertical drop
            lob = true;
            gc = 0;
            double lo = 8, hi = 700;
            for (int it = 0; it < 30; it++) {
                double m = (lo + hi) / 2;
                double[] a = span(new Seg(m, x -> lobGamma(x)));
                double run = Math.max(0, C + a[1] - t.y) / Math.tan(LOB_DIVE);
                if (a[0] + run > D) hi = m;
                else lo = m;
            }
            Lob = lo;
        }
        double fLp = Lp * scale, fLt = Lt * scale, fLc = Lc, fgc = gc;
        java.util.List<Seg> segs = new java.util.ArrayList<>();
        if (lob) {
            segs.add(new Seg(Math.max(0, C - s.y), x -> up));
            segs.add(new Seg(Lob, x -> lobGamma(x)));
        } else {
            double V1 = span(new Seg(fLp, x -> up * (1 - smoother(x))))[1];
            double h0 = Math.max(0, C - s.y - V1);
            segs.add(new Seg(h0, x -> up));
            segs.add(new Seg(fLp, x -> up * (1 - smoother(x))));
            if (fLc > 0.5) segs.add(new Seg(fLc, x -> fgc * Math.pow(Math.sin(Math.PI * x), 2)));
            segs.add(new Seg(fLt, x -> -DIVE_ANGLE * smoother(x)));
        }
        // sample the stretches, then a straight run onto the target from wherever the pitch-down ends
        java.util.List<double[]> pts = new java.util.ArrayList<>();
        double u = 0, y = s.y;
        pts.add(new double[]{u, y});
        for (Seg g : segs) {
            int n = Math.max(1, (int) Math.ceil(g.len / STEP));
            double ds = g.len / n;
            for (int i = 0; i < n; i++) {
                double a = g.gamma.applyAsDouble((i + 0.5) / n);
                u += Math.cos(a) * ds;
                y += Math.sin(a) * ds;
                pts.add(new double[]{u, y});
            }
        }
        double len = Math.sqrt((D - u) * (D - u) + (y - t.y) * (y - t.y));
        int n = Math.max(1, (int) Math.ceil(len / STEP));
        for (int i = 1; i <= n; i++) pts.add(new double[]{u + (D - u) * i / n, y + (t.y - y) * i / n});
        int np = pts.size();
        planU = new float[np];
        planY = new float[np];
        planLen = new float[np];
        double acc = 0;
        for (int i = 0; i < np; i++) {
            double[] q = pts.get(i);
            if (i > 0) {
                double[] o = pts.get(i - 1);
                acc += Math.sqrt((q[0] - o[0]) * (q[0] - o[0]) + (q[1] - o[1]) * (q[1] - o[1]));
            }
            planU[i] = (float) q[0];
            planY[i] = (float) q[1];
            planLen[i] = (float) acc;
        }
        planTotal = acc;
        planVmax = Mth.clamp(3.2 + D / 350.0, 3.2, 7.5);
        // speed: the motor spools up over the first half second, the missile eases into cruise speed, and it gathers
        // speed as it noses over into the dive
        java.util.List<Float> fl = new java.util.ArrayList<>();
        double v = 0, d = 0, dt = 0.25, tau = 0;
        fl.add(0f);
        while (d < planTotal && tau < 20000) {
            double a = ACCEL * smoother(tau / 14.0);
            double sl = slopeAt(d), dive = Math.max(0, -sl);
            double vTop = planVmax * (1 + 0.35 * dive);
            // a lofted shot coasts slowly over the top of its arc, like a real one at apogee
            if (lob) {
                // ...and starts easing off ahead of the turn, by about its stopping distance
                double m = Math.abs(sl), w = v * v / (2 * 0.12) + 5;
                for (double k = 2; k <= w; k += 2) m = Math.min(m, Math.abs(slopeAt(d + k)));
                vTop *= 0.22 + 0.78 * m;
            }
            v += Math.max(-0.12, a * (1 - (v / vTop) * (v / vTop)) * 1.25) * dt;
            v = Math.max(v, 0);
            d += v * dt;
            tau += dt;
            fl.add((float) Math.min(d, planTotal + 1));
        }
        planFlown = new float[fl.size()];
        for (int i = 0; i < planFlown.length; i++) planFlown[i] = fl.get(i);
    }

    /** Lays out the flight for given stretch lengths: {horizontal distance covered, final dive angle}. */
    private double[] layout(double sy, double ty, double C, double Lp, double Lc, double Lt, double gc) {
        double up = Math.PI / 2;
        double[] p = span(new Seg(Lp, x -> up * (1 - smoother(x))));
        double[] c = Lc > 0.5 ? span(new Seg(Lc, x -> gc * Math.pow(Math.sin(Math.PI * x), 2))) : new double[]{0, 0};
        double[] dv = span(new Seg(Lt, x -> -DIVE_ANGLE * smoother(x)));
        double y = Math.max(C, sy + p[1]) + c[1] + dv[1];
        double drop = Math.max(0, y - ty);
        double run = drop / Math.tan(DIVE_ANGLE);
        return new double[]{p[0] + c[0] + dv[0] + run, 0};
    }

    private static final double LOB_DIVE = Math.toRadians(86);

    /** The lofted shot's single arc: from straight up, over the top, to nearly straight down. */
    private static double lobGamma(double x) {
        return Math.PI / 2 - (Math.PI / 2 + LOB_DIVE) * smoother(x);
    }

    /** Sine of the climb angle at a distance along the plan (negative in the dive). */
    private double slopeAt(double d) {
        int i = index(d);
        int j = Math.min(planLen.length - 1, i + 1);
        double l = planLen[j] - planLen[i];
        return l > 1e-6 ? (planY[j] - planY[i]) / l : 0;
    }

    private int index(double d) {
        int lo = 0, hi = planLen.length - 1;
        while (hi - lo > 1) {
            int mid = (lo + hi) >>> 1;
            if (planLen[mid] <= d) lo = mid;
            else hi = mid;
        }
        return lo;
    }

    /** Distance flown along the plan after tau ticks of powered flight. */
    private double flown(double tau) {
        double k = tau / 0.25;
        int i = (int) Math.floor(k);
        if (i >= planFlown.length - 1) return planTotal;
        if (i < 0) return 0;
        return planFlown[i] + (planFlown[i + 1] - planFlown[i]) * (k - i);
    }

    public int flightTicks() {
        plan();
        return (int) Math.ceil((planFlown.length - 1) * 0.25);
    }

    /** Position along the flight at a given age. */
    public Vec3 posAt(float age) {
        Vec3 s = start();
        if (age < IGNITION) return s;
        plan();
        double tau = age - IGNITION;
        double d = Math.min(planTotal, flown(tau));
        int lo = index(d), hi = Math.min(planLen.length - 1, lo + 1);
        double seg = planLen[hi] - planLen[lo];
        double f = seg > 1e-6 ? (d - planLen[lo]) / seg : 0;
        double u = planU[lo] + (planU[hi] - planU[lo]) * f, y = planY[lo] + (planY[hi] - planY[lo]) * f;
        // the guidance hunting for its heading off the pad: a small wobble that settles out during the boost
        int seed = entityData.get(LAUNCH) * 31 + (int) (s.x * 7 + s.z * 13);
        double ph = (seed & 1023) / 1023.0 * Math.PI * 2;
        double wob = Math.exp(-tau / 38.0) * smoother(tau / 8.0);
        double side = 0.42 * wob * Math.sin(tau * 0.29 + ph), fore = 0.3 * wob * Math.sin(tau * 0.23 + ph * 1.7);
        double px = -planDir.z, pz = planDir.x;
        return new Vec3(s.x + planDir.x * (u + fore) + px * side, y, s.z + planDir.z * (u + fore) + pz * side);
    }

    /** Roll about the missile's own axis (radians): a slow roll program after lift-off, then held. */
    public float rollAt(float age) {
        float tau = age - IGNITION;
        if (tau <= 0) return 0f;
        return (float) (Math.toRadians(100) * smoother((tau - 6) / 70.0));
    }

    /** Unit direction of travel (straight up on the pad). */
    public Vec3 dirAt(float age) {
        if (age < IGNITION + 1) return new Vec3(0, 1, 0);
        Vec3 d = posAt(age + 0.5f).subtract(posAt(age - 0.5f));
        if (d.lengthSqr() < 1e-8) d = posAt(age).subtract(posAt(age - 1.5f)); // the last instant: keep the dive heading
        double l = d.length();
        return l < 1e-5 ? new Vec3(0, 1, 0) : d.scale(1 / l);
    }

    @Override
    public void tick() {
        xo = getX();
        yo = getY();
        zo = getZ();
        float age = age(0f);
        Vec3 p = posAt(age);
        setPos(p.x, p.y, p.z);
        Vec3 d = dirAt(age);
        setYRot((float) (Mth.atan2(d.x, d.z) * Mth.RAD_TO_DEG));
        setXRot((float) (Math.asin(Mth.clamp(d.y, -1, 1)) * Mth.RAD_TO_DEG));
        if (level().isClientSide) {
            com.d4v1dx.cataclysm.client.missile.MissileClient.tick(this);
            return;
        }
        // the server side flight (chunk loading, impact) is run by MissileManager; an orphan (e.g. reloaded from
        // disk after a restart) is removed instead of flying a second time
        if (!com.d4v1dx.cataclysm.missile.MissileManager.isTracked(getUUID())) discard();
    }

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps, boolean teleport) {
        // the path is computed locally from the synced flight plan
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) {
        return d < 1024 * 1024;
    }

    @Override
    public AABB getBoundingBoxForCulling() {
        return getBoundingBox().inflate(length() + 2);
    }

    @Override
    public boolean isPickable() {
        return false;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        entityData.set(START, new Vector3f(tag.getFloat("SX"), tag.getFloat("SY"), tag.getFloat("SZ")));
        entityData.set(TARGET, new Vector3f(tag.getFloat("TX"), tag.getFloat("TY"), tag.getFloat("TZ")));
        entityData.set(KIND, tag.getInt("Kind"));
        // resume the flight where it was
        entityData.set(LAUNCH, (int) (level().getGameTime() - tag.getInt("Age")));
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        Vec3 s = start(), t = target();
        tag.putFloat("SX", (float) s.x);
        tag.putFloat("SY", (float) s.y);
        tag.putFloat("SZ", (float) s.z);
        tag.putFloat("TX", (float) t.x);
        tag.putFloat("TY", (float) t.y);
        tag.putFloat("TZ", (float) t.z);
        tag.putInt("Kind", kind());
        tag.putInt("Age", (int) age(0f));
    }
}
