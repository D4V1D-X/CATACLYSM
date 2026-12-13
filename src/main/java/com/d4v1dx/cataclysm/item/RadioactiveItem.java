package com.d4v1dx.cataclysm.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** An item that irradiates whoever carries it (RAD per second per item). */
public class RadioactiveItem extends Item implements Radioactive {
    private final float rads;

    public RadioactiveItem(Properties props, float rads) {
        super(props);
        this.rads = rads;
    }

    @Override
    public float rads(ItemStack stack) {
        return rads;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        Radioactive.tooltip(rads(stack), tip);
    }

    /** A radioactive block's item (uranium ore, uranium block). */
    public static class Block extends BlockItem implements Radioactive {
        private final float rads;

        public Block(net.minecraft.world.level.block.Block block, Properties props, float rads) {
            super(block, props);
            this.rads = rads;
        }

        @Override
        public float rads(ItemStack stack) {
            return rads;
        }

        @Override
        public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
            Radioactive.tooltip(rads, tip);
        }
    }

}
