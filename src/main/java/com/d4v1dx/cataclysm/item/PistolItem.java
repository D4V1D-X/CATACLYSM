package com.d4v1dx.cataclysm.item;

import com.d4v1dx.cataclysm.gun.GunLogic;
import com.d4v1dx.cataclysm.registry.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;
import net.minecraftforge.fml.DistExecutor;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Consumer;

/**
 * M9-style semi-automatic pistol. Right-click fires (hold for repeated fire), R reloads. Hitscan, server-authoritative.
 * First-person arms, pistol and animations: "FPS pistol animations" by Cransh (CC BY 4.0).
 */
public class PistolItem extends Item {
    public static final int MAG = 12;
    public static final int FIRE_COOLDOWN = 4;

    public PistolItem(Properties props) {
        super(props);
    }

    public static int ammo(ItemStack s) {
        CompoundTag t = s.getTag();
        return t == null || !t.contains("Ammo") ? MAG : t.getInt("Ammo");
    }

    public static void setAmmo(ItemStack s, int a) {
        s.getOrCreateTag().putInt("Ammo", Mth.clamp(a, 0, MAG));
    }

    public static long reloadEnd(ItemStack s) {
        CompoundTag t = s.getTag();
        return t == null ? 0L : t.getLong("ReloadEnd");
    }

    public static boolean isReloading(ItemStack s, Level level) {
        return reloadEnd(s) > level.getGameTime();
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (hand != InteractionHand.MAIN_HAND || player.getCooldowns().isOnCooldown(this) || isReloading(stack, level)) {
            return InteractionResultHolder.fail(stack);
        }
        if (ammo(stack) <= 0) {
            player.getCooldowns().addCooldown(this, 6);
            if (!level.isClientSide) {
                level.playSound(null, player.getX(), player.getEyeY(), player.getZ(), ModSounds.GUN_DRY.get(), SoundSource.PLAYERS, 0.8f, 1f);
            }
            return InteractionResultHolder.fail(stack);
        }
        player.getCooldowns().addCooldown(this, FIRE_COOLDOWN);
        if (!level.isClientSide && player instanceof ServerPlayer sp) {
            GunLogic.fire(sp, stack);
        } else if (level.isClientSide) {
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.d4v1dx.cataclysm.client.GunClient.onLocalFire(player));
        }
        return InteractionResultHolder.consume(stack);
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (!level.isClientSide && entity instanceof ServerPlayer sp) {
            long end = reloadEnd(stack);
            if (end > 0 && level.getGameTime() >= end) GunLogic.finishReload(sp, stack);
        }
    }

    @Override
    public boolean shouldCauseReequipAnimation(ItemStack oldStack, ItemStack newStack, boolean slotChanged) {
        return slotChanged || oldStack.getItem() != newStack.getItem();
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return UseAnim.NONE;
    }

    @Override
    public boolean isBarVisible(ItemStack stack) {
        return true;
    }

    @Override
    public int getBarWidth(ItemStack stack) {
        return Math.round(13f * ammo(stack) / MAG);
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return ammo(stack) == 0 ? 0xFF4040 : 0xF0C040;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.literal("Ammo: " + ammo(stack) + " / " + MAG).withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal("Right-click to fire, R to reload (uses 9mm Rounds)").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.literal("Model & animations: \"FPS pistol animations\" by Cransh, CC BY 4.0").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(com.d4v1dx.cataclysm.client.fps.GunClientExtensions.INSTANCE);
    }
}
