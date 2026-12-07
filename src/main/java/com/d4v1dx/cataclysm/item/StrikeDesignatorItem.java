package com.d4v1dx.cataclysm.item;

import com.d4v1dx.cataclysm.config.CataclysmConfig;
import com.d4v1dx.cataclysm.strike.StrikeManager;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Strike Designator: right-click a block (or aim at anything up to strikeRange blocks away and right-click the air)
 * to call in a strike. A countdown appears in the corner of your screen, a whistle builds as the round comes in,
 * then it hits. Sneak + right-click cycles the yield.
 */
public class StrikeDesignatorItem extends Item {
    public static final float[] POWERS = {4f, 8f, 16f, 32f, 64f};
    public static final String[] NAMES = {"TNT (4)", "Heavy (8)", "Bomb (16)", "Massive (32)", "Cataclysmic (64)"};
    private static final int DEFAULT_MODE = 2;

    public StrikeDesignatorItem(Properties props) {
        super(props);
    }

    public static int mode(ItemStack stack) {
        CompoundTag tag = stack.getTag();
        if (tag == null || !tag.contains("Mode")) return DEFAULT_MODE;
        return Math.max(0, Math.min(POWERS.length - 1, tag.getInt("Mode")));
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Player player = ctx.getPlayer();
        if (player == null || player.isShiftKeyDown()) return InteractionResult.PASS;
        Level level = ctx.getLevel();
        if (!level.isClientSide && player instanceof ServerPlayer sp) {
            designate(sp, (ServerLevel) level, ctx.getClickedPos(), ctx.getItemInHand());
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        ItemStack stack = player.getItemInHand(hand);
        if (player.isShiftKeyDown()) {
            if (!level.isClientSide) {
                int next = (mode(stack) + 1) % POWERS.length;
                stack.getOrCreateTag().putInt("Mode", next);
                player.displayClientMessage(Component.literal("Strike yield: ").withStyle(ChatFormatting.GRAY)
                        .append(Component.literal(NAMES[next]).withStyle(ChatFormatting.GOLD)), true);
                level.playSound(null, player.blockPosition(), SoundEvents.UI_BUTTON_CLICK.value(), SoundSource.PLAYERS, 0.6f, 1.4f);
            }
            return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
        }
        // long-range designation: laser the block you are looking at
        if (!level.isClientSide && player instanceof ServerPlayer sp) {
            int range = CataclysmConfig.getI(CataclysmConfig.COMMON.strikeRange);
            Vec3 eye = sp.getEyePosition();
            Vec3 end = eye.add(sp.getLookAngle().scale(range));
            BlockHitResult hit = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.ANY, sp));
            if (hit.getType() == HitResult.Type.BLOCK) {
                designate(sp, (ServerLevel) level, hit.getBlockPos(), stack);
            } else {
                sp.displayClientMessage(Component.literal("No target in range").withStyle(ChatFormatting.RED), true);
            }
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide);
    }

    private void designate(ServerPlayer sp, ServerLevel level, BlockPos pos, ItemStack stack) {
        if (sp.getCooldowns().isOnCooldown(this)) return;
        if (StrikeManager.schedule(sp, level, pos, POWERS[mode(stack)])) {
            sp.getCooldowns().addCooldown(this, 20);
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        tooltip.add(Component.literal("Yield: ").withStyle(ChatFormatting.GRAY).append(Component.literal(NAMES[mode(stack)]).withStyle(ChatFormatting.GOLD)));
        tooltip.add(Component.literal("Right-click a block or aim and right-click to call a strike").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.literal("Sneak + right-click to change yield").withStyle(ChatFormatting.DARK_GRAY));
    }

    @Override
    public boolean isFoil(ItemStack stack) {
        return false;
    }
}
