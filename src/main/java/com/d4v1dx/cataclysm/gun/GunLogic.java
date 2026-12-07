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

    private GunLogic() {
    }

    public static void fire(ServerPlayer p, ItemStack stack) {
        ServerLevel level = p.serverLevel();
        PistolItem.setAmmo(stack, PistolItem.ammo(stack) - 1);
        Vec3 eye = p.getEyePosition();
        Vec3 look = p.getLookAngle();
        boolean moving = p.getDeltaMovement().horizontalDistanceSqr() > 0.003;
        double spread = (p.isCrouching() ? 0.004 : 0.01) + (moving ? 0.012 : 0) + (p.onGround() ? 0 : 0.03);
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
        if (ammo >= PistolItem.MAG || PistolItem.isReloading(stack, level)) return;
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
        int need = PistolItem.MAG - PistolItem.ammo(stack);
        if (need <= 0) return;
        if (p.getAbilities().instabuild) {
            PistolItem.setAmmo(stack, PistolItem.MAG);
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
