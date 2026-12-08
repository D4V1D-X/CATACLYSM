package com.d4v1dx.cataclysm.item;

import com.d4v1dx.cataclysm.gun.GunLogic;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

import javax.annotation.Nullable;
import java.util.List;
import java.util.function.Consumer;

/**
 * M9-style pistol with TaCZ-style controls: left click fires, right click aims down sights, R reloads, G switches
 * semi / 3-round burst, H inspects, V pistol-whips. 12-round magazine plus one in the chamber after a tactical reload.
 * Hitscan, server-authoritative. First-person arms, pistol and animations: "FPS pistol animations" by Cransh (CC BY 4.0).
 */
public class PistolItem extends Item {
    public static final int MAG = 12;
    public static final int SEMI = 0, BURST = 1;
    public static final String[] MODE_NAMES = {"SEMI", "BURST"};
    /** minimum time between shots (ms): 450 rpm semi, 900 rpm inside a burst, then a pause */
    public static final long SEMI_INTERVAL_MS = 130, BURST_INTERVAL_MS = 66, BURST_PAUSE_MS = 280;

    public PistolItem(Properties props) {
        super(props);
    }

    public static int ammo(ItemStack s) {
        CompoundTag t = s.getTag();
        return t == null || !t.contains("Ammo") ? MAG : t.getInt("Ammo");
    }

    public static void setAmmo(ItemStack s, int a) {
        s.getOrCreateTag().putInt("Ammo", Mth.clamp(a, 0, MAG + 1));
    }

    public static int fireMode(ItemStack s) {
        CompoundTag t = s.getTag();
        return t == null ? SEMI : Mth.clamp(t.getInt("FireMode"), 0, MODE_NAMES.length - 1);
    }

    public static void setFireMode(ItemStack s, int m) {
        s.getOrCreateTag().putInt("FireMode", m);
    }

    public static long reloadEnd(ItemStack s) {
        CompoundTag t = s.getTag();
        return t == null ? 0L : t.getLong("ReloadEnd");
    }

    public static boolean isReloading(ItemStack s, Level level) {
        return reloadEnd(s) > level.getGameTime();
    }

    /** Right click is aiming (handled on the client); the item itself has no use action. */
    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return InteractionResultHolder.pass(player.getItemInHand(hand));
    }

    /** Left click shoots instead of breaking blocks. */
    @Override
    public boolean canAttackBlock(BlockState state, Level level, BlockPos pos, Player player) {
        return false;
    }

    @Override
    public boolean onLeftClickEntity(ItemStack stack, Player player, Entity entity) {
        return true; // no vanilla punch: left click fires
    }

    @Override
    public boolean onEntitySwing(ItemStack stack, LivingEntity entity) {
        return true; // no arm swing
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity entity, int slot, boolean selected) {
        if (!level.isClientSide && entity instanceof ServerPlayer sp) {
            long end = reloadEnd(stack);
            if (end > 0 && level.getGameTime() >= end) {
                if (selected) GunLogic.finishReload(sp, stack);
                else stack.getOrCreateTag().remove("ReloadEnd"); // switched away: reload cancelled
            }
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
        return Math.min(13, Math.round(13f * ammo(stack) / MAG));
    }

    @Override
    public int getBarColor(ItemStack stack) {
        return ammo(stack) == 0 ? 0xFF4040 : 0xF0C040;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.literal("Ammo: " + ammo(stack) + " / " + MAG + "+1   " + MODE_NAMES[fireMode(stack)]).withStyle(ChatFormatting.GOLD));
        tooltip.add(Component.literal("Left click fire · Right click aim · R reload").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("G fire mode · H inspect · V melee (uses 9mm Rounds)").withStyle(ChatFormatting.GRAY));
        tooltip.add(Component.literal("Model & animations: \"FPS pistol animations\" by Cransh, CC BY 4.0").withStyle(ChatFormatting.DARK_GRAY, ChatFormatting.ITALIC));
    }

    @Override
    public void initializeClient(Consumer<IClientItemExtensions> consumer) {
        consumer.accept(com.d4v1dx.cataclysm.client.fps.GunClientExtensions.INSTANCE);
    }
}
