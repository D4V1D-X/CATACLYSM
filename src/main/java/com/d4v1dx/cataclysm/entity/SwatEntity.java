package com.d4v1dx.cataclysm.entity;

import com.d4v1dx.cataclysm.gun.GunLogic;
import com.d4v1dx.cataclysm.registry.ModItems;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.ai.goal.WaterAvoidingRandomStrollGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * SWAT officer: a tactical NPC with the pistol. Left alone it patrols and shoots hostile mobs; scripted (for films)
 * it does nothing on its own and is moved and fired by the script.
 */
public class SwatEntity extends PathfinderMob {
    private static final EntityDataAccessor<Boolean> AIMING = SynchedEntityData.defineId(SwatEntity.class, EntityDataSerializers.BOOLEAN);
    public boolean scripted;
    private int cooldown;

    public SwatEntity(EntityType<? extends SwatEntity> type, Level level) {
        super(type, level);
        setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(ModItems.PISTOL.get()));
        setDropChance(EquipmentSlot.MAINHAND, 0f);
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder createAttributes() {
        return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 40).add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.FOLLOW_RANGE, 32).add(Attributes.ARMOR, 10);
    }

    @Override
    protected void defineSynchedData() {
        super.defineSynchedData();
        entityData.define(AIMING, false);
    }

    public boolean aiming() {
        return entityData.get(AIMING);
    }

    public void setAiming(boolean a) {
        entityData.set(AIMING, a);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new ShootGoal());
        goalSelector.addGoal(5, new WaterAvoidingRandomStrollGoal(this, 0.6) {
            @Override
            public boolean canUse() {
                return !scripted && super.canUse();
            }
        });
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8f) {
            @Override
            public boolean canUse() {
                return !scripted && super.canUse();
            }
        });
        goalSelector.addGoal(7, new RandomLookAroundGoal(this) {
            @Override
            public boolean canUse() {
                return !scripted && super.canUse();
            }
        });
        targetSelector.addGoal(1, new HurtByTargetGoal(this, SwatEntity.class, Player.class));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, net.minecraft.world.entity.Mob.class, 10, true, false,
                e -> e instanceof Enemy && !(e instanceof SwatEntity)) {
            @Override
            public boolean canUse() {
                return !scripted && super.canUse();
            }
        });
    }

    /** Keeps a target in the sights at range and fires the pistol at it. */
    private class ShootGoal extends Goal {
        ShootGoal() {
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() {
            LivingEntity t = getTarget();
            return !scripted && t != null && t.isAlive();
        }

        @Override
        public void stop() {
            setAiming(false);
        }

        @Override
        public void tick() {
            LivingEntity t = getTarget();
            if (t == null) return;
            getLookControl().setLookAt(t, 60f, 60f);
            double d = distanceToSqr(t);
            boolean see = getSensing().hasLineOfSight(t);
            if (d > 14 * 14 || !see) getNavigation().moveTo(t, 0.9);
            else getNavigation().stop();
            setAiming(true);
            if (--cooldown <= 0 && see && d < 26 * 26) {
                cooldown = 9 + getRandom().nextInt(8);
                GunLogic.npcFire((ServerLevel) level(), SwatEntity.this, t.getEyePosition().add(0, -0.25, 0));
            }
        }
    }

    @Override
    public boolean ignoreExplosion() {
        return scripted;
    }

    @Override
    public boolean removeWhenFarAway(double d) {
        return false;
    }

    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor l, DifficultyInstance d, MobSpawnType t, SpawnGroupData g, CompoundTag tag) {
        setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(ModItems.PISTOL.get()));
        return super.finalizeSpawn(l, d, t, g, tag);
    }

    /** Places the officer for a scripted shot: position, facing and look. */
    public void stage(Vec3 pos, float yaw, float pitch) {
        setPos(pos.x, pos.y, pos.z);
        setYRot(yaw);
        yBodyRot = yaw;
        yHeadRot = yaw;
        setXRot(pitch);
    }

    @Override
    public void addAdditionalSaveData(CompoundTag tag) {
        super.addAdditionalSaveData(tag);
        tag.putBoolean("Scripted", scripted);
    }

    @Override
    public void readAdditionalSaveData(CompoundTag tag) {
        super.readAdditionalSaveData(tag);
        scripted = tag.getBoolean("Scripted");
    }
}
