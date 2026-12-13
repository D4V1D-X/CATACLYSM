package com.d4v1dx.cataclysm.item;

import com.d4v1dx.cataclysm.nuclear.RadiationManager;
import com.d4v1dx.cataclysm.registry.ModSounds;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Held in either hand: clicks with the local radiation and shows the dose rate and the dose taken. */
public class GeigerCounterItem extends Item {
    public GeigerCounterItem(Properties props) {
        super(props);
    }

    @Override
    public void inventoryTick(ItemStack stack, Level level, Entity who, int slot, boolean selected) {
        if (level.isClientSide || !(who instanceof ServerPlayer sp)) return;
        boolean held = selected || sp.getOffhandItem() == stack;
        if (!held) return;
        float rate = RadiationManager.lastRate(sp);
        // clicks: a random count per tick, proportional to the dose rate
        float perTick = Math.min(6f, 0.04f + rate * 0.08f);
        int clicks = (int) perTick + (level.random.nextFloat() < perTick - (int) perTick ? 1 : 0);
        for (int i = 0; i < Math.min(clicks, 3); i++)
            sp.playNotifySound(ModSounds.GEIGER.get(), SoundSource.PLAYERS, 0.45f, 0.9f + level.random.nextFloat() * 0.25f);
        if (level.getGameTime() % 10 == 0) {
            float dose = RadiationManager.dose(sp);
            ChatFormatting c = rate < 0.5f ? ChatFormatting.GREEN : rate < 5f ? ChatFormatting.YELLOW : rate < 25f ? ChatFormatting.GOLD : ChatFormatting.RED;
            sp.displayClientMessage(Component.translatable("message.cataclysmx.geiger",
                    String.format("%.2f", rate), String.format("%.0f", dose)).withStyle(c), true);
        }
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("tooltip.cataclysmx.geiger").withStyle(ChatFormatting.GRAY));
    }
}
