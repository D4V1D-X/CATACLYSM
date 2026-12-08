package com.d4v1dx.cataclysm.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

import javax.annotation.Nullable;
import java.util.List;

/** A missile to load into a Missile Launcher: conventional high explosive, or nuclear. */
public class MissileItem extends Item {
    public static final int HE = 0, NUCLEAR = 1;
    public final int kind;

    public MissileItem(int kind, Properties props) {
        super(props);
        this.kind = kind;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tooltip, TooltipFlag flag) {
        if (kind == NUCLEAR) {
            tooltip.add(Component.literal("Nuclear warhead: fireball, mushroom cloud and a blast wave").withStyle(ChatFormatting.YELLOW));
            tooltip.add(Component.literal("that flattens everything for a hundred blocks.").withStyle(ChatFormatting.YELLOW));
        } else {
            tooltip.add(Component.literal("High-explosive warhead.").withStyle(ChatFormatting.GRAY));
        }
        tooltip.add(Component.literal("Load it into a Missile Launcher, pick the target on its map,").withStyle(ChatFormatting.DARK_GRAY));
        tooltip.add(Component.literal("then power the launcher with redstone.").withStyle(ChatFormatting.DARK_GRAY));
    }
}
