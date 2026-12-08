package com.d4v1dx.cataclysm.entity;

import com.d4v1dx.cataclysm.block.ElevatorCallPanelBlock;
import com.d4v1dx.cataclysm.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;
import java.util.TreeSet;

/**
 * Cargo shaft elevator: a 3x3 steel platform that runs up and down a shaft, carrying whatever stands on it (players,
 * mobs, dropped items). Stops are marked by Elevator Call Panels on the shaft walls: the top of the platform lines up
 * with the floor the panel is mounted on. Ride it and use it while looking up or down to go to the next stop, or press
 * a call panel (or power it with redstone) to bring it to that floor.
 *
 * Both sides simulate the motion from the synced target height, so riders move smoothly with it; the client moves
 * only its own player, the server moves everything else.
 */
public class CargoElevatorEntity extends Entity {
    public static final float HEIGHT = 0.5f;
    private static final EntityDataAccessor<Float> TARGET = SynchedEntityData.defineId(CargoElevatorEntity.class, EntityDataSerializers.FLOAT);
    private static final double MAX_SPEED = 0.22;
    private double speed, rideStart = Double.NaN;
    private int soundTick;

    public CargoElevatorEntity(EntityType<? extends CargoElevatorEntity> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    public CargoElevatorEntity(Level level, double x, double y, double z) {
        this(ModBlocks.CARGO_ELEVATOR.get(), level);
        setPos(x, y, z);
        xo = x;
        yo = y;
        zo = z;
        entityData.set(TARGET, (float) y);
    }

    @Override
    protected void defineSynchedData() {
        entityData.define(TARGET, 0f);
    }

    public float target() {
        return entityData.get(TARGET);
    }

    /** Sends the car so that its floor is level with the given floor height. */
    public void sendToFloor(int floorY) {
        float t = floorY - HEIGHT + 0.02f;
        if (Math.abs(t - getY()) < 0.05) return;
        entityData.set(TARGET, t);
        level().playSound(null, blockPosition(), SoundEvents.IRON_DOOR_CLOSE, SoundSource.BLOCKS, 1.2f, 0.6f);
    }

    public boolean moving() {
        return Math.abs(target() - getY()) > 1e-3;
    }

    @Override
    public void tick() {
        xo = getX();
        yo = getY();
        zo = getZ();
        double dy = target() - getY();
        if (Math.abs(dy) > 1e-3) {
            if (Double.isNaN(rideStart)) rideStart = getY();
            // accelerate away, brake into the stop
            double want = Math.min(MAX_SPEED, Math.sqrt(2 * 0.006 * Math.abs(dy)) + 0.004);
            speed = Math.min(want, speed + 0.008);
            double step = Math.signum(dy) * Math.min(Math.abs(dy), speed);
            carry(step);
            setPos(getX(), getY() + step, getZ());
            if (!level().isClientSide && ++soundTick % 12 == 0)
                level().playSound(null, blockPosition(), SoundEvents.CHAIN_STEP, SoundSource.BLOCKS, 0.8f, 0.6f);
            if (!level().isClientSide && Math.abs(target() - getY()) <= 1e-3) {
                level().playSound(null, blockPosition(), SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 0.4f, 1.4f);
                level().playSound(null, blockPosition(), SoundEvents.IRON_DOOR_OPEN, SoundSource.BLOCKS, 1f, 0.7f);
            }
        } else {
            if (level().isClientSide && !Double.isNaN(rideStart) && Math.abs(getY() - rideStart) > 5) com.d4v1dx.cataclysm.client.ClientSelfTest.onElevator();
            rideStart = Double.NaN;
            speed = 0;
        }
    }

    /** Moves the things standing on the platform along with it. */
    private void carry(double step) {
        AABB box = getBoundingBox();
        double top = box.maxY;
        AABB area = new AABB(box.minX + 0.02, top - 0.3, box.minZ + 0.02, box.maxX - 0.02, top + 0.8 + Math.max(0, step), box.maxZ - 0.02);
        List<Entity> list = level().getEntities(this, area, e -> !e.isPassenger() && !(e instanceof CargoElevatorEntity) && !e.noPhysics);
        for (Entity e : list) {
            boolean local = e instanceof Player p && p.isLocalPlayer();
            if (level().isClientSide ? !local : e instanceof ServerPlayer) continue;
            double feet = e.getBoundingBox().minY;
            if (feet < top - 0.3) continue;
            if (step > 0) {
                if (feet < top + step + 0.05) {
                    e.setPos(e.getX(), top + step, e.getZ());
                    Vec3 v = e.getDeltaMovement();
                    if (v.y < 0) e.setDeltaMovement(v.x, 0, v.z);
                    e.setOnGround(true);
                }
            } else if (feet < top + 0.12) {
                e.setPos(e.getX(), top + step, e.getZ());
                e.setOnGround(true);
            }
            e.fallDistance = 0;
        }
    }

    @Override
    public void lerpTo(double x, double y, double z, float yRot, float xRot, int steps, boolean teleport) {
        // the client runs the same motion; only resync if it drifted
        if (Math.abs(y - getY()) > 1.5 || Math.abs(x - getX()) > 0.1 || Math.abs(z - getZ()) > 0.1) setPos(x, y, z);
    }

    @Override
    public InteractionResult interact(Player player, InteractionHand hand) {
        if (level().isClientSide) return InteractionResult.SUCCESS;
        List<Integer> floors = floors();
        double here = getY() + HEIGHT;
        boolean up = player.getXRot() < 20f;
        Integer next = null;
        for (int f : floors) {
            if (up && f > here + 0.5 && (next == null || f < next)) next = f;
            if (!up && f < here - 0.5 && (next == null || f > next)) next = f;
        }
        if (next == null && player.getXRot() > -20f && player.getXRot() < 20f) {
            for (int f : floors) if (f < here - 0.5 && (next == null || f > next)) next = f; // nothing above: go down
        }
        if (next == null) {
            player.displayClientMessage(Component.translatable("message.cataclysmx.elevator_no_floor"), true);
            return InteractionResult.CONSUME;
        }
        sendToFloor(next);
        return InteractionResult.CONSUME;
    }

    /** Floor heights of the call panels along the shaft. */
    public List<Integer> floors() {
        TreeSet<Integer> out = new TreeSet<>();
        BlockPos c = blockPosition();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int y0 = Math.max(level().getMinBuildHeight(), c.getY() - 192), y1 = Math.min(level().getMaxBuildHeight() - 1, c.getY() + 192);
        for (int y = y0; y <= y1; y++) for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) {
            if (Math.abs(dx) < 2 && Math.abs(dz) < 2) continue; // inside the car's footprint
            m.set(c.getX() + dx, y, c.getZ() + dz);
            if (level().getBlockState(m).getBlock() instanceof ElevatorCallPanelBlock) out.add(y);
        }
        return new java.util.ArrayList<>(out);
    }

    @Override
    public boolean hurt(DamageSource src, float amount) {
        if (level().isClientSide || isRemoved()) return true;
        if (src.getEntity() instanceof Player p && (p.isShiftKeyDown() || p.isCreative())) {
            if (!p.isCreative()) spawnAtLocation(new ItemStack(com.d4v1dx.cataclysm.registry.ModItems.CARGO_ELEVATOR.get()), HEIGHT);
            discard();
            return true;
        }
        return false;
    }

    @Override
    public boolean canBeCollidedWith() {
        return true;
    }

    @Override
    public boolean isPickable() {
        return !isRemoved();
    }

    @Override
    public boolean isPushable() {
        return false;
    }

    @Override
    public boolean shouldRenderAtSqrDistance(double d) {
        return d < 256 * 256;
    }

    @Override
    protected void readAdditionalSaveData(CompoundTag tag) {
        entityData.set(TARGET, tag.contains("Target") ? tag.getFloat("Target") : (float) getY());
    }

    @Override
    protected void addAdditionalSaveData(CompoundTag tag) {
        tag.putFloat("Target", target());
    }
}
