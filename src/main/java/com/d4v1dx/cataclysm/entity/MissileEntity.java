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
    // Straight up off the pad to cruise altitude above the cloud layer, a pitch-over, a level cruise towards the
    // target, then a pitch-down into a steep terminal dive. Short shots go up, roll over the top and come straight
    // down. The plan is a fixed curve (sampled once, cached) flown with a speed profile: accelerating off the pad, then
    // a cruise speed that grows with the range.

    /** Vanilla's cloud layer sits at y 192; missiles cruise above it. */
    public static final double CLOUDS = 192.0;
    private static final double ACCEL = 0.08, TURN_R = 28, DIVE_R = 30, DIVE_ANGLE = Math.toRadians(72);
    private Vector3f planS, planT;
    private float[] planU, planY, planLen;
    private double planVmax, planTotal;
    private Vec3 planDir = new Vec3(1, 0, 0);

    /** Cruise altitude: above the clouds, and well above both ends. */
    public double cruiseAltitude() {
        Vec3 s = start(), t = target();
        double d = Math.sqrt((t.x - s.x) * (t.x - s.x) + (t.z - s.z) * (t.z - s.z));
        return Math.max(Math.max(CLOUDS + 32 + Math.min(70, d * 0.04), s.y + 48), t.y + 48);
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
        java.util.List<double[]> pts = new java.util.ArrayList<>();
        double step = 0.5;
        // dive geometry: an arc from level flight down to DIVE_ANGLE, then a straight line onto the target
        double sinD = Math.sin(DIVE_ANGLE), cosD = Math.cos(DIVE_ANGLE);
        double arcEndY = C - DIVE_R + DIVE_R * cosD;
        double diveRun = DIVE_R * sinD + Math.max(0, arcEndY - t.y) / Math.tan(DIVE_ANGLE);
        double xa = D - diveRun; // where the pitch-down starts
        if (xa >= TURN_R) {
            double y1 = C - TURN_R;
            for (double y = s.y; y < y1; y += step) pts.add(new double[]{0, y});
            for (double a = Math.PI; a > Math.PI / 2; a -= step / TURN_R) pts.add(new double[]{TURN_R + TURN_R * Math.cos(a), y1 + TURN_R * Math.sin(a)});
            for (double u = TURN_R; u < xa; u += step) pts.add(new double[]{u, C});
            for (double a = 0; a < DIVE_ANGLE; a += step / DIVE_R) pts.add(new double[]{xa + DIVE_R * Math.sin(a), C - DIVE_R + DIVE_R * Math.cos(a)});
            double ux = xa + DIVE_R * sinD, uy = arcEndY;
            double len = Math.sqrt((D - ux) * (D - ux) + (uy - t.y) * (uy - t.y));
            for (double l = 0; l < len; l += step) pts.add(new double[]{ux + (D - ux) * l / len, uy + (t.y - uy) * l / len});
        } else {
            // close in: straight up, over the top, straight down
            double r = Math.max(4, D / 2), y1 = C - r;
            for (double y = s.y; y < y1; y += step) pts.add(new double[]{0, y});
            for (double a = Math.PI; a > 0; a -= step / r) pts.add(new double[]{r + r * Math.cos(a), y1 + r * Math.sin(a)});
            double ux = 2 * r;
            double len = Math.sqrt((D - ux) * (D - ux) + (y1 - t.y) * (y1 - t.y));
            for (double l = 0; l < len; l += step) pts.add(new double[]{ux + (D - ux) * l / len, y1 + (t.y - y1) * l / len});
        }
        pts.add(new double[]{D, t.y});
        int n = pts.size();
        planU = new float[n];
        planY = new float[n];
        planLen = new float[n];
        double acc = 0;
        for (int i = 0; i < n; i++) {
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
    }

    /** Distance flown along the plan after tau ticks of powered flight. */
    private double flown(double tau) {
        double t1 = planVmax / ACCEL, s1 = 0.5 * ACCEL * t1 * t1;
        return tau < t1 ? 0.5 * ACCEL * tau * tau : s1 + planVmax * (tau - t1);
    }

    public int flightTicks() {
        plan();
        double t1 = planVmax / ACCEL, s1 = 0.5 * ACCEL * t1 * t1;
        double tau = planTotal < s1 ? Math.sqrt(2 * planTotal / ACCEL) : t1 + (planTotal - s1) / planVmax;
        return (int) Math.ceil(tau);
    }

    /** Position along the flight at a given age. */
    public Vec3 posAt(float age) {
        Vec3 s = start();
        if (age < IGNITION) return s;
        plan();
        double d = Math.min(planTotal, flown(age - IGNITION));
        int lo = 0, hi = planLen.length - 1;
        while (hi - lo > 1) {
            int mid = (lo + hi) >>> 1;
            if (planLen[mid] <= d) lo = mid;
            else hi = mid;
        }
        double seg = planLen[hi] - planLen[lo];
        double f = seg > 1e-6 ? (d - planLen[lo]) / seg : 0;
        double u = planU[lo] + (planU[hi] - planU[lo]) * f, y = planY[lo] + (planY[hi] - planY[lo]) * f;
        return new Vec3(s.x + planDir.x * u, y, s.z + planDir.z * u);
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
