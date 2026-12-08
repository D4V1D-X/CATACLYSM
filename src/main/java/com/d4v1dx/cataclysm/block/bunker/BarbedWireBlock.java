package com.d4v1dx.cataclysm.block.bunker;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Coils of razor wire: wading through it is slow and it cuts anything that moves in it. */
public class BarbedWireBlock extends Block {
    public BarbedWireBlock(Properties props) {
        super(props);
    }

    @Override
    @SuppressWarnings("deprecation")
    public void entityInside(BlockState s, Level level, BlockPos pos, Entity e) {
        e.makeStuckInBlock(s, new Vec3(0.35, 0.5, 0.35));
        if (!level.isClientSide && e instanceof LivingEntity le) {
            double dx = e.getX() - e.xOld, dz = e.getZ() - e.zOld;
            if (dx * dx + dz * dz > 1e-4 && level.getGameTime() % 10 == 0) le.hurt(level.damageSources().cactus(), 1.5f);
        }
    }
}
