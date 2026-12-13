package com.d4v1dx.cataclysm.item;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Natural-uranium fuel for the reactor; burns down (durability) and comes out as a depleted rod. */
public class FuelRodItem extends RadioactiveItem {
    /** seconds of burning at full power */
    public static final int BURN = 1800;

    public FuelRodItem(Properties props, float rads) {
        super(props, rads);
    }

    @Override
    public boolean isRepairable(ItemStack stack) {
        return false;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        super.appendHoverText(stack, level, tip, flag);
        int left = stack.getMaxDamage() - stack.getDamageValue();
        tip.add(Component.translatable("tooltip.cataclysmx.fuel_left", left * 100 / Math.max(1, stack.getMaxDamage())).withStyle(ChatFormatting.GRAY));
    }
}
