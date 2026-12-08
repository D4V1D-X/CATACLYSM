package com.d4v1dx.cataclysm.destruction;

import com.d4v1dx.cataclysm.config.CataclysmConfig;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * The blast as a physical push, not just a deletion sphere: loose blocks it reaches but does not destroy (exposed
 * faces around the crater: dirt, sand, gravel, planks, glass, leaves, light stone...) are torn free and thrown as
 * real falling-block physics objects along the blast direction, landing and settling somewhere else. Only blocks the
 * explosion was allowed to affect (protection mods already filtered the list) and never blocks with contents.
 */
public final class BlastPhysics {
    private BlastPhysics() {
    }

    public static void shove(ServerLevel level, Vec3 c, float power, List<BlockPos> affected, java.util.function.LongPredicate destroyed, long seed) {
        if (!CataclysmConfig.getB(CataclysmConfig.COMMON.blastShove)) return;
        int max = Math.min(CataclysmConfig.getI(CataclysmConfig.COMMON.blastShoveMax), (int) (4 + power * 2.5f));
        if (max <= 0) return;
        RandomSource rand = RandomSource.create(seed ^ 0x5B0E);
        List<BlockPos> candidates = new ArrayList<>();
        for (BlockPos pos : affected) {
            if (destroyed.test(pos.asLong())) continue;
            BlockState st = level.getBlockState(pos);
            if (!loose(level, pos, st)) continue;
            if (!exposed(level, pos)) continue;
            candidates.add(pos);
        }
        // nearer, more exposed blocks first; a little randomness so no two blasts throw the same things
        double reach = Math.max(2.0, power * 1.9);
        candidates.sort((a, b) -> Double.compare(a.distToCenterSqr(c), b.distToCenterSqr(c)));
        int thrown = 0;
        for (BlockPos pos : candidates) {
            if (thrown >= max) break;
            double dist = Math.sqrt(pos.distToCenterSqr(c));
            double f = 1.0 - dist / reach;
            if (f <= 0) continue;
            BlockState st = level.getBlockState(pos);
            float hardness = st.getDestroySpeed(level, pos);
            double chance = f * f * (1.6 - Math.min(1.2, hardness * 0.45));
            if (rand.nextDouble() > chance) continue;
            Vec3 dir = Vec3.atCenterOf(pos).subtract(c);
            double len = Math.max(0.3, dir.length());
            dir = dir.scale(1.0 / len);
            double speed = Math.min(1.6, power * 0.16 * f + 0.15) * (0.75 + rand.nextDouble() * 0.5);
            Vec3 v = new Vec3(dir.x * speed + (rand.nextDouble() - 0.5) * 0.12,
                    Math.abs(dir.y) * speed * 0.6 + 0.25 + rand.nextDouble() * 0.3 * f,
                    dir.z * speed + (rand.nextDouble() - 0.5) * 0.12);
            FallingBlockEntity fb = FallingBlockEntity.fall(level, pos, st);
            fb.setDeltaMovement(v);
            fb.hurtMarked = true;
            fb.dropItem = true;
            fb.setHurtsEntities(1.5f, 20);
            thrown++;
        }
    }

    /** Light, loose, self-contained blocks the blast can rip out. */
    private static boolean loose(ServerLevel level, BlockPos pos, BlockState st) {
        if (st.isAir() || st.hasBlockEntity() || !st.getFluidState().isEmpty()) return false;
        if (st.is(Blocks.BEDROCK) || st.is(Blocks.OBSIDIAN) || st.is(Blocks.CRYING_OBSIDIAN) || st.is(Blocks.REINFORCED_DEEPSLATE)) return false;
        if (st.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF) || st.hasProperty(BlockStateProperties.BED_PART)
                || st.hasProperty(BlockStateProperties.CHEST_TYPE)) return false;
        if (st.getCollisionShape(level, pos).isEmpty()) return false; // grass, flowers: the blast shreds those instead
        float hardness = st.getDestroySpeed(level, pos);
        return hardness >= 0f && hardness <= 3.0f;
    }

    /** Has at least one open face, so the pressure can actually grab it. */
    private static boolean exposed(ServerLevel level, BlockPos pos) {
        for (Direction d : Direction.values()) {
            BlockState n = level.getBlockState(pos.relative(d));
            if (n.isAir() || n.getCollisionShape(level, pos.relative(d)).isEmpty()) return true;
        }
        return false;
    }
}
