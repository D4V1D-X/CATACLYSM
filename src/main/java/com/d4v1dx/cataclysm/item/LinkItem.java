package com.d4v1dx.cataclysm.item;

import com.d4v1dx.cataclysm.block.MissileLauncherBlockEntity;
import com.d4v1dx.cataclysm.block.StrikeControlBlock;
import com.d4v1dx.cataclysm.block.StrikeControlBlockEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Link: wires launchers to a Strike Control. Crouch + right-click a Missile Launcher or Launch Pad, then crouch +
 * right-click the Strike Control. (Or the other way round: crouch + right-click the console first, then every
 * launcher you want on it.)
 */
public class LinkItem extends Item {
    public LinkItem(Properties props) {
        super(props);
    }

    private static String fmt(BlockPos p) {
        return p.getX() + ", " + p.getY() + ", " + p.getZ();
    }

    private static void msg(Player p, String text, ChatFormatting c) {
        p.displayClientMessage(Component.literal(text).withStyle(c), true);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        Player p = ctx.getPlayer();
        Level l = ctx.getLevel();
        if (p == null || !p.isShiftKeyDown()) return InteractionResult.PASS;
        BlockPos launcher = MissileLauncherBlockEntity.find(l, ctx.getClickedPos());
        BlockPos control = StrikeControlBlock.findCenter(l, ctx.getClickedPos());
        if (launcher == null && control == null) return InteractionResult.PASS;
        if (l.isClientSide) return InteractionResult.SUCCESS;
        ItemStack st = ctx.getItemInHand();
        CompoundTag tag = st.getOrCreateTag();
        String dim = l.dimension().location().toString();
        if (launcher != null) {
            BlockPos ctl = tag.contains("Control") && dim.equals(tag.getString("Dim")) ? BlockPos.of(tag.getLong("Control")) : null;
            if (ctl != null && l.isLoaded(ctl) && l.getBlockEntity(ctl) instanceof StrikeControlBlockEntity be) {
                report(p, be.link(launcher), launcher);
                return InteractionResult.SUCCESS; // the console stays selected: keep clicking launchers
            }
            tag.remove("Control");
            tag.putLong("Launcher", launcher.asLong());
            tag.putString("Dim", dim);
            l.playSound(null, launcher, SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.PLAYERS, 0.8f, 1.6f);
            msg(p, "Launcher at " + fmt(launcher) + " selected: now crouch + right-click a Strike Control", ChatFormatting.AQUA);
            return InteractionResult.SUCCESS;
        }
        if (!(l.getBlockEntity(control) instanceof StrikeControlBlockEntity be)) return InteractionResult.PASS;
        BlockPos lp = tag.contains("Launcher") && dim.equals(tag.getString("Dim")) ? BlockPos.of(tag.getLong("Launcher")) : null;
        if (lp != null) {
            tag.remove("Launcher");
            report(p, be.link(lp), lp);
            return InteractionResult.SUCCESS;
        }
        tag.putLong("Control", control.asLong());
        tag.putString("Dim", dim);
        l.playSound(null, control, SoundEvents.NOTE_BLOCK_HAT.value(), SoundSource.PLAYERS, 0.8f, 1.6f);
        msg(p, "Strike Control selected: crouch + right-click launchers to link them to it", ChatFormatting.AQUA);
        return InteractionResult.SUCCESS;
    }

    private static void report(Player p, StrikeControlBlockEntity.LinkResult r, BlockPos lp) {
        switch (r) {
            case ADDED -> {
                p.level().playSound(null, p.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.7f, 1.4f);
                msg(p, "Linked the launcher at " + fmt(lp) + " to the Strike Control", ChatFormatting.GREEN);
            }
            case ALREADY -> msg(p, "That launcher is already linked to this Strike Control", ChatFormatting.YELLOW);
            case FULL -> msg(p, "This Strike Control has " + StrikeControlBlockEntity.MAX_LINKS + " launchers already", ChatFormatting.RED);
            case NOT_A_LAUNCHER -> msg(p, "The launcher at " + fmt(lp) + " is gone (or its chunk is not loaded)", ChatFormatting.RED);
        }
    }

    @Override
    public boolean isFoil(ItemStack st) {
        CompoundTag t = st.getTag();
        return t != null && (t.contains("Launcher") || t.contains("Control"));
    }

    @Override
    public void appendHoverText(ItemStack st, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.literal("Crouch + right-click a launcher or launch pad,").withStyle(ChatFormatting.GRAY));
        tip.add(Component.literal("then crouch + right-click a Strike Control to link them.").withStyle(ChatFormatting.GRAY));
        CompoundTag t = st.getTag();
        if (t != null && t.contains("Launcher")) tip.add(Component.literal("Holding launcher " + fmt(BlockPos.of(t.getLong("Launcher")))).withStyle(ChatFormatting.AQUA));
        if (t != null && t.contains("Control")) tip.add(Component.literal("Holding Strike Control " + fmt(BlockPos.of(t.getLong("Control")))).withStyle(ChatFormatting.AQUA));
    }
}
