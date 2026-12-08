package com.d4v1dx.cataclysm.block;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockSetType;

/**
 * Silo Hatch: a heavy armoured blast door laid flat over a launch silo. Opens by hand or with redstone like a trapdoor,
 * and swings open on its own when a missile launches underneath it (closing again after the launch).
 */
public class SiloHatchBlock extends TrapDoorBlock {
    public static final BlockSetType SILO = new BlockSetType("cataclysmx_silo", true, SoundType.NETHERITE_BLOCK,
            SoundEvents.IRON_DOOR_CLOSE, SoundEvents.IRON_DOOR_OPEN, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundEvents.IRON_TRAPDOOR_OPEN,
            SoundEvents.METAL_PRESSURE_PLATE_CLICK_OFF, SoundEvents.METAL_PRESSURE_PLATE_CLICK_ON,
            SoundEvents.STONE_BUTTON_CLICK_OFF, SoundEvents.STONE_BUTTON_CLICK_ON);

    public SiloHatchBlock(Properties props) {
        super(props, SILO);
    }

    /** Opens (or closes) every silo hatch in the shaft above a launch pad. */
    public static int setShaft(ServerLevel level, BlockPos pad, boolean open) {
        int n = 0;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dy = 1; dy <= 48; dy++) for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            m.set(pad.getX() + dx, pad.getY() + dy, pad.getZ() + dz);
            BlockState s = level.getBlockState(m);
            if (s.getBlock() instanceof SiloHatchBlock && s.getValue(OPEN) != open) {
                level.setBlock(m, s.setValue(OPEN, open), 3);
                level.playSound(null, m, open ? SoundEvents.IRON_TRAPDOOR_OPEN : SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 2f, 0.6f);
                n++;
            }
        }
        return n;
    }
}
