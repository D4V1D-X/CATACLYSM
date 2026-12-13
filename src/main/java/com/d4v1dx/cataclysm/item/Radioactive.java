package com.d4v1dx.cataclysm.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import java.util.List;

/** Items that give off radiation while carried. */
public interface Radioactive {
    /** RAD per second given off by one of these */
    float rads(ItemStack stack);

    static void tooltip(float rads, List<Component> tip) {
        tip.add(Component.translatable("tooltip.cataclysmx.radioactive", String.format("%.1f", rads)).withStyle(ChatFormatting.GREEN));
    }
}
