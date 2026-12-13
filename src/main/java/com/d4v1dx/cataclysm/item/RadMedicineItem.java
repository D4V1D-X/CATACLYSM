package com.d4v1dx.cataclysm.item;

import com.d4v1dx.cataclysm.nuclear.RadiationManager;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemUtils;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.UseAnim;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/** Rad-X (halves radiation taken for five minutes) and RadAway (flushes 250 RAD out). */
public class RadMedicineItem extends Item {
    private final boolean flush;

    public RadMedicineItem(Properties props, boolean flush) {
        super(props);
        this.flush = flush;
    }

    @Override
    public UseAnim getUseAnimation(ItemStack stack) {
        return flush ? UseAnim.DRINK : UseAnim.EAT;
    }

    @Override
    public int getUseDuration(ItemStack stack) {
        return flush ? 40 : 16;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        return ItemUtils.startUsingInstantly(level, player, hand);
    }

    @Override
    public ItemStack finishUsingItem(ItemStack stack, Level level, LivingEntity who) {
        if (who instanceof ServerPlayer sp) {
            if (flush) RadiationManager.addDose(sp, -250f);
            else RadiationManager.giveRadX(sp, 6000);
            level.playSound(null, sp.blockPosition(), flush ? SoundEvents.HONEY_DRINK : SoundEvents.GENERIC_EAT, SoundSource.PLAYERS, 0.7f, 1.1f);
        }
        if (!(who instanceof Player p && p.getAbilities().instabuild)) stack.shrink(1);
        return stack;
    }

    @Override
    public void appendHoverText(ItemStack stack, @Nullable Level level, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable(flush ? "tooltip.cataclysmx.radaway" : "tooltip.cataclysmx.rad_x").withStyle(ChatFormatting.AQUA));
    }
}
