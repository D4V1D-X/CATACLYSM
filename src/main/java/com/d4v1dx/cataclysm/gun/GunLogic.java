package com.d4v1dx.cataclysm.gun;

import com.d4v1dx.cataclysm.config.CataclysmConfig;
import com.d4v1dx.cataclysm.destruction.BlockDamageManager;
import com.d4v1dx.cataclysm.item.PistolItem;
import com.d4v1dx.cataclysm.material.MaterialRegistry;
import com.d4v1dx.cataclysm.network.CataclysmNetwork;
import com.d4v1dx.cataclysm.network.ShotFxPacket;
import com.d4v1dx.cataclysm.registry.ModItems;
import com.d4v1dx.cataclysm.registry.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Server-side ballistics: hitscan with spread, damage falloff, headshots, glass breaking and impact cracks. */
public final class GunLogic {
    public static final double RANGE = 128;
    public static final float DAMAGE = 7f;

    private static final java.util.Map<java.util.UUID, float[]> BUCKET = new java.util.HashMap<>(); // tokens, last tick
    private static final java.util.Set<java.util.UUID> AIMING = new java.util.HashSet<>();
    private static final java.util.Map<java.util.UUID, Long> LAST_MELEE = new java.util.HashMap<>();

    private GunLogic() {
    }

    public static boolean isAiming(ServerPlayer p) {
        return AIMING.contains(p.getUUID());
    }

    /** Input from the client; every action is checked here (held item, reload state, rate of fire, ammo). */
    public static void handle(ServerPlayer p, byte action) {
        ItemStack stack = p.getMainHandItem();
        if (!(stack.getItem() instanceof PistolItem) || p.isSpectator()) {
            AIMING.remove(p.getUUID());
            return;
        }
        ServerLevel level = p.serverLevel();
        switch (action) {
            case com.d4v1dx.cataclysm.network.GunActionPacket.FIRE -> {
                if (PistolItem.isReloading(stack, level) || !takeToken(p, level.getGameTime())) return;
                if (PistolItem.ammo(stack) <= 0) {
                    level.playSound(p, p.getX(), p.getEyeY(), p.getZ(), ModSounds.GUN_DRY.get(), SoundSource.PLAYERS, 0.8f, 1f);
                    return;
                }
                p.setSprinting(false);
                fire(p, stack);
            }
            case com.d4v1dx.cataclysm.network.GunActionPacket.DRY ->
                    level.playSound(p, p.getX(), p.getEyeY(), p.getZ(), ModSounds.GUN_DRY.get(), SoundSource.PLAYERS, 0.8f, 1f);
            case com.d4v1dx.cataclysm.network.GunActionPacket.AIM_ON -> AIMING.add(p.getUUID());
            case com.d4v1dx.cataclysm.network.GunActionPacket.AIM_OFF -> AIMING.remove(p.getUUID());
            case com.d4v1dx.cataclysm.network.GunActionPacket.FIRE_MODE -> {
                PistolItem.setFireMode(stack, (PistolItem.fireMode(stack) + 1) % PistolItem.MODE_NAMES.length);
                level.playSound(p, p.getX(), p.getEyeY(), p.getZ(), ModSounds.GUN_SELECT.get(), SoundSource.PLAYERS, 0.6f, 1f);
            }
            case com.d4v1dx.cataclysm.network.GunActionPacket.MELEE -> melee(p);
            default -> {
            }
        }
    }

    /** Rate limit: about 15 shots a second sustained (bursts), a few in hand for network jitter. */
    private static boolean takeToken(ServerPlayer p, long tick) {
        float[] b = BUCKET.computeIfAbsent(p.getUUID(), k -> new float[]{3f, tick});
        b[0] = Math.min(3f, b[0] + (tick - (long) b[1]) * 0.8f);
        b[1] = tick;
        if (b[0] < 1f) return false;
        b[0] -= 1f;
        return true;
    }

    /** Pistol whip: short reach, knockback, a little damage. */
    public static void melee(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        long now = level.getGameTime();
        Long last = LAST_MELEE.get(p.getUUID());
        if (last != null && now - last < 10) return;
        LAST_MELEE.put(p.getUUID(), now);
        level.playSound(p, p.getX(), p.getEyeY(), p.getZ(), ModSounds.GUN_MELEE.get(), SoundSource.PLAYERS, 0.7f, 1f);
        Vec3 eye = p.getEyePosition();
        Vec3 look = p.getLookAngle();
        double reach = 2.8;
        Vec3 end = eye.add(look.scale(reach));
        BlockHitResult bh = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        Vec3 lim = bh.getType() != HitResult.Type.MISS ? bh.getLocation() : end;
        EntityHitResult eh = ProjectileUtil.getEntityHitResult(level, p, eye, lim, p.getBoundingBox().expandTowards(look.scale(reach)).inflate(1.0),
                e -> !e.isSpectator() && e.isPickable() && e != p);
        if (eh != null) {
            Entity target = eh.getEntity();
            target.hurt(p.damageSources().playerAttack(p), 4.5f);
            if (target instanceof LivingEntity le) le.knockback(0.55, -look.x, -look.z);
            level.playSound(null, target.getX(), target.getEyeY(), target.getZ(), net.minecraft.sounds.SoundEvents.PLAYER_ATTACK_STRONG, SoundSource.PLAYERS, 0.8f, 0.9f);
        }
    }

    public static void fire(ServerPlayer p, ItemStack stack) {
        ServerLevel level = p.serverLevel();
        PistolItem.setAmmo(stack, PistolItem.ammo(stack) - 1);
        Vec3 eye = p.getEyePosition();
        Vec3 look = p.getLookAngle();
        boolean moving = p.getDeltaMovement().horizontalDistanceSqr() > 0.003;
        boolean aim = isAiming(p);
        double spread = (aim ? 0.0025 : 0.012) * (p.isCrouching() ? 0.6 : 1.0) + (moving ? (aim ? 0.006 : 0.014) : 0) + (p.onGround() ? 0 : 0.03);
        look = look.add(p.getRandom().nextGaussian() * spread, p.getRandom().nextGaussian() * spread, p.getRandom().nextGaussian() * spread).normalize();
        Vec3 end = eye.add(look.scale(RANGE));
        BlockHitResult bh = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        Vec3 blockEnd = bh.getType() != HitResult.Type.MISS ? bh.getLocation() : end;
        AABB box = p.getBoundingBox().expandTowards(look.scale(RANGE)).inflate(1.0);
        EntityHitResult eh = ProjectileUtil.getEntityHitResult(level, p, eye, blockEnd, box,
                e -> !e.isSpectator() && e.isPickable() && e != p && !p.isPassengerOfSameVehicle(e));

        byte kind = ShotFxPacket.MISS;
        Vec3 hit = end;
        int stateId = 0, face = 0;
        if (eh != null) {
            Entity target = eh.getEntity();
            hit = eh.getLocation();
            double dist = hit.distanceTo(eye);
            float dmg = DAMAGE * (float) (dist < 32 ? 1.0 : Math.max(0.45, 1.0 - (dist - 32) / 160));
            boolean head = target instanceof LivingEntity le && hit.y >= le.getEyeY() - 0.22;
            if (head) dmg *= 1.6f;
            target.invulnerableTime = 0;
            target.hurt(p.damageSources().playerAttack(p), dmg);
            if (target instanceof LivingEntity le) le.knockback(0.12, -look.x, -look.z);
            kind = head ? ShotFxPacket.HEADSHOT : ShotFxPacket.ENTITY;
        } else if (bh.getType() == HitResult.Type.BLOCK) {
            hit = bh.getLocation();
            BlockPos pos = bh.getBlockPos();
            BlockState st = level.getBlockState(pos);
            stateId = Block.getId(st);
            face = bh.getDirection().ordinal();
            kind = ShotFxPacket.BLOCK;
            boolean allowed = p.mayBuild() && level.mayInteract(p, pos);
            if (allowed && MaterialRegistry.get(st).brittle && st.getDestroySpeed(level, pos) >= 0) {
                level.destroyBlock(pos, false, p);
            } else if (allowed && CataclysmConfig.getB(CataclysmConfig.COMMON.crackDamage)) {
                BlockDamageManager.get(level).addDamage(level, pos, st, 0.05f);
            }
        }
        float pitch = 0.95f + p.getRandom().nextFloat() * 0.1f;
        level.playSound(null, p.getX(), p.getEyeY(), p.getZ(), ModSounds.GUN_FIRE.get(), SoundSource.PLAYERS, 4f, pitch);
        com.d4v1dx.cataclysm.fire.LightFlashManager.muzzle(level, eye.add(look.scale(1.2)));
        if (kind == ShotFxPacket.BLOCK) {
            level.playSound(null, hit.x, hit.y, hit.z, ModSounds.BULLET_IMPACT.get(), SoundSource.BLOCKS, 0.9f, 0.9f + p.getRandom().nextFloat() * 0.25f);
        }
        ShotFxPacket pkt = new ShotFxPacket(p.getId(), eye, hit, look, kind, stateId, face);
        CataclysmNetwork.sendNear(level.dimension(), eye.x, eye.y, eye.z, RANGE + 48, pkt);
    }

    /** A shot from a non-player shooter (SWAT officers): same ballistics, sound, flash and effects as the player's. */
    public static void npcFire(ServerLevel level, LivingEntity shooter, Vec3 target) {
        Vec3 eye = shooter.getEyePosition();
        Vec3 look = target.subtract(eye).normalize();
        double spread = 0.006;
        look = look.add(shooter.getRandom().nextGaussian() * spread, shooter.getRandom().nextGaussian() * spread, shooter.getRandom().nextGaussian() * spread).normalize();
        Vec3 end = eye.add(look.scale(RANGE));
        BlockHitResult bh = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, shooter));
        Vec3 blockEnd = bh.getType() != HitResult.Type.MISS ? bh.getLocation() : end;
        AABB box = shooter.getBoundingBox().expandTowards(look.scale(RANGE)).inflate(1.0);
        EntityHitResult eh = ProjectileUtil.getEntityHitResult(level, shooter, eye, blockEnd, box,
                e -> !e.isSpectator() && e.isPickable() && e != shooter && !(e instanceof com.d4v1dx.cataclysm.entity.SwatEntity) && !(e instanceof net.minecraft.world.entity.player.Player));
        byte kind = ShotFxPacket.MISS;
        Vec3 hit = end;
        int stateId = 0, face = 0;
        if (eh != null) {
            Entity t = eh.getEntity();
            hit = eh.getLocation();
            boolean head = t instanceof LivingEntity le && hit.y >= le.getEyeY() - 0.22;
            t.invulnerableTime = 0;
            t.hurt(level.damageSources().mobAttack(shooter), DAMAGE * (head ? 1.6f : 1f));
            if (t instanceof LivingEntity le) le.knockback(0.12, -look.x, -look.z);
            kind = head ? ShotFxPacket.HEADSHOT : ShotFxPacket.ENTITY;
        } else if (bh.getType() == HitResult.Type.BLOCK) {
            hit = bh.getLocation();
            stateId = Block.getId(level.getBlockState(bh.getBlockPos()));
            face = bh.getDirection().ordinal();
            kind = ShotFxPacket.BLOCK;
            level.playSound(null, hit.x, hit.y, hit.z, ModSounds.BULLET_IMPACT.get(), SoundSource.BLOCKS, 0.9f, 0.9f + shooter.getRandom().nextFloat() * 0.25f);
        }
        level.playSound(null, shooter.getX(), shooter.getEyeY(), shooter.getZ(), ModSounds.GUN_FIRE.get(), SoundSource.HOSTILE, 4f,
                0.95f + shooter.getRandom().nextFloat() * 0.1f);
        com.d4v1dx.cataclysm.fire.LightFlashManager.muzzle(level, eye.add(look.scale(1.2)));
        CataclysmNetwork.sendNear(level.dimension(), eye.x, eye.y, eye.z, RANGE + 48, new ShotFxPacket(shooter.getId(), eye, hit, look, kind, stateId, face));
    }

    private static int countAmmo(ServerPlayer p) {
        int n = 0;
        for (ItemStack s : p.getInventory().items) if (s.is(ModItems.PISTOL_AMMO.get())) n += s.getCount();
        return n;
    }

    public static void startReload(ServerPlayer p) {
        ItemStack stack = p.getMainHandItem();
        if (!(stack.getItem() instanceof PistolItem)) return;
        ServerLevel level = p.serverLevel();
        int ammo = PistolItem.ammo(stack);
        if (ammo >= PistolItem.MAG + 1 || PistolItem.isReloading(stack, level)) return;
        if (!p.getAbilities().instabuild && countAmmo(p) <= 0) {
            p.displayClientMessage(Component.literal("No 9mm Rounds").withStyle(ChatFormatting.RED), true);
            return;
        }
        boolean empty = ammo == 0;
        stack.getOrCreateTag().putLong("ReloadEnd", level.getGameTime() + (empty ? 33 : 27));
        // other players hear the reload; the reloading player hears clicks synced to the animation on their client
        level.playSound(p, p.getX(), p.getEyeY(), p.getZ(), ModSounds.GUN_RELOAD.get(), SoundSource.PLAYERS, 0.9f, 1f);
    }

    public static void finishReload(ServerPlayer p, ItemStack stack) {
        stack.getOrCreateTag().remove("ReloadEnd");
        // tactical reload keeps the round in the chamber: 12 + 1
        int full = PistolItem.ammo(stack) > 0 ? PistolItem.MAG + 1 : PistolItem.MAG;
        int need = full - PistolItem.ammo(stack);
        if (need <= 0) return;
        if (p.getAbilities().instabuild) {
            PistolItem.setAmmo(stack, full);
            return;
        }
        int taken = 0;
        for (ItemStack s : p.getInventory().items) {
            if (taken >= need) break;
            if (!s.is(ModItems.PISTOL_AMMO.get())) continue;
            int t = Math.min(need - taken, s.getCount());
            s.shrink(t);
            taken += t;
        }
        PistolItem.setAmmo(stack, PistolItem.ammo(stack) + taken);
    }
}
