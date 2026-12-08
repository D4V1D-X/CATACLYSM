package com.d4v1dx.cataclysm.item;

import com.d4v1dx.cataclysm.entity.CargoElevatorEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

import java.util.List;

/** Places a cargo elevator car centred on the clicked block, its floor flush with that block's top. */
public class CargoElevatorItem extends Item {
    public CargoElevatorItem(Properties props) {
        super(props);
    }

    @Override
    public InteractionResult useOn(UseOnContext ctx) {
        if (ctx.getClickedFace() != Direction.UP) return InteractionResult.PASS;
        Level l = ctx.getLevel();
        BlockPos p = ctx.getClickedPos();
        if (!l.isClientSide) {
            CargoElevatorEntity car = new CargoElevatorEntity(l, p.getX() + 0.5, p.getY() + 1 - CargoElevatorEntity.HEIGHT + 0.02, p.getZ() + 0.5);
            l.addFreshEntity(car);
            l.playSound(null, p, SoundEvents.NETHERITE_BLOCK_PLACE, SoundSource.BLOCKS, 1f, 0.8f);
            if (ctx.getPlayer() == null || !ctx.getPlayer().isCreative()) ctx.getItemInHand().shrink(1);
        }
        return InteractionResult.sidedSuccess(l.isClientSide);
    }

    @Override
    public void appendHoverText(ItemStack stack, Level l, List<Component> tip, TooltipFlag flag) {
        tip.add(Component.translatable("tooltip.cataclysmx.cargo_elevator").withStyle(net.minecraft.ChatFormatting.GRAY));
    }
}
