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
        return kind() == MissileItem.NUCLEAR ? 4.4f : 3.2f;
    }

    /** Age in ticks (with a fraction) from the shared world clock. */
    public float age(float partial) {
        return (float) (level().getGameTime() - entityData.get(LAUNCH)) + partial;
    }

    public int flightTicks() {
        Vec3 s = start(), t = target();
        double dist = Math.sqrt((t.x - s.x) * (t.x - s.x) + (t.z - s.z) * (t.z - s.z));
        return (int) Mth.clamp(70 + dist / 2.6, 90, 1400);
    }

    private double apex() {
        Vec3 s = start(), t = target();
        double dist = Math.sqrt((t.x - s.x) * (t.x - s.x) + (t.z - s.z) * (t.z - s.z));
        return Mth.clamp(dist * 0.45, 70, 300);
    }

    /** Position along the flight at a given age. */
    public Vec3 posAt(float age) {
        Vec3 s = start(), t = target();
        if (age < IGNITION) return s;
        float f = Mth.clamp((age - IGNITION) / flightTicks(), 0f, 1f);
        // slow lift-off, then ever faster
        double u = Math.pow(f, 1.55);
        double h = apex();
        Vec3 horiz = new Vec3(s.x - t.x, 0, s.z - t.z);
        double hl = horiz.length();
        Vec3 back = hl > 1e-3 ? horiz.scale(1 / hl) : Vec3.ZERO;
        Vec3 p0 = s, p1 = s.add(0, h * 1.1, 0), p2 = t.add(back.scale(hl * 0.18)).add(0, h * 0.75, 0), p3 = t;
        double a = 1 - u;
        return p0.scale(a * a * a).add(p1.scale(3 * a * a * u)).add(p2.scale(3 * a * u * u)).add(p3.scale(u * u * u));
    }

    /** Unit direction of travel (straight up on the pad). */
    public Vec3 dirAt(float age) {
        if (age < IGNITION + 1) return new Vec3(0, 1, 0);
        Vec3 d = posAt(age + 0.5f).subtract(posAt(age - 0.5f));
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
        ServerLevel sl = (ServerLevel) level();
        int flight = flightTicks();
        // keep the chunks under the missile (and ahead) and around the target loaded
        if (age % 10 == 0) {
            ChunkPos here = new ChunkPos(BlockPos.containing(p));
            sl.getChunkSource().addRegionTicket(TICKET, here, 2, here);
            Vec3 ahead = posAt(age + 20);
            ChunkPos next = new ChunkPos(BlockPos.containing(ahead));
            sl.getChunkSource().addRegionTicket(TICKET, next, 2, next);
            if (age > IGNITION + flight - 120) {
                Vec3 t = target();
                ChunkPos tc = new ChunkPos(BlockPos.containing(t));
                sl.getChunkSource().addRegionTicket(TICKET, tc, 3, tc);
            }
        }
        // the target's ground height once its chunk is loaded (it may not have been at launch)
        if (!targetResolved && age > IGNITION + flight - 60) {
            Vec3 t = target();
            BlockPos tp = BlockPos.containing(t);
            if (sl.isLoaded(tp)) {
                targetResolved = true;
                int y = sl.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, tp.getX(), tp.getZ());
                if (Math.abs(y - t.y) > 0.5) entityData.set(TARGET, new Vector3f((float) t.x, y, (float) t.z));
            }
        }
        if (age > IGNITION + 6) {
            BlockPos bp = blockPosition();
            boolean hit = p.distanceToSqr(start()) > 64 && sl.isLoaded(bp) && !sl.getBlockState(bp).getCollisionShape(sl, bp).isEmpty();
            if (hit || age >= IGNITION + flight) detonate(sl, hit ? p : target());
        }
        if (age > IGNITION + flight + 200) discard();
    }

    private void detonate(ServerLevel sl, Vec3 at) {
        if (exploded) return;
        exploded = true;
        discard();
        if (kind() == MissileItem.NUCLEAR && CataclysmConfig.getB(CataclysmConfig.COMMON.nukesEnabled)) {
            NukeManager.detonate(sl, at);
        } else {
            float power = (float) CataclysmConfig.getD(CataclysmConfig.COMMON.missilePower);
            sl.explode(this, at.x, at.y + 0.5, at.z, power, false, Level.ExplosionInteraction.TNT);
        }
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
        return getBoundingBox().inflate(6);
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
