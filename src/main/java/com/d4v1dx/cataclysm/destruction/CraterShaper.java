package com.d4v1dx.cataclysm.destruction;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.api.MaterialProfile;
import com.d4v1dx.cataclysm.config.CataclysmConfig;
import com.d4v1dx.cataclysm.material.MaterialRegistry;
import com.d4v1dx.cataclysm.util.Noise;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Gives craters a realistic profile after the blast: material excavated from the bowl is redistributed as
 * <ul>
 *     <li>a raised, uneven rim (thickest just outside the crater edge, thinning outward - the ejecta blanket),</li>
 *     <li>a patchy layer of loose fallback rubble on the crater floor,</li>
 *     <li>scattered clods and boulders well beyond the rim,</li>
 *     <li>a handful of blocks thrown ballistically as falling blocks that arc out and land.</li>
 * </ul>
 * Ejecta is made of what was actually excavated (stone becomes cobblestone and gravel, soil becomes dirt and coarse
 * dirt, sand stays sand). Only air and replaceable plants are ever overwritten.
 */
public final class CraterShaper {
    public static int totalPlaced;

    private CraterShaper() {
    }

    private static BlockState ejectaOf(BlockState s, RandomSource r) {
        MaterialProfile m = MaterialRegistry.get(s);
        if (s.is(Blocks.DEEPSLATE) || s.is(Blocks.COBBLED_DEEPSLATE) || s.is(Blocks.TUFF)) {
            return r.nextFloat() < 0.6f ? Blocks.COBBLED_DEEPSLATE.defaultBlockState() : Blocks.GRAVEL.defaultBlockState();
        }
        if (s.is(Blocks.NETHERRACK)) return Blocks.NETHERRACK.defaultBlockState();
        if (s.is(Blocks.END_STONE)) return Blocks.END_STONE.defaultBlockState();
        if (m == MaterialRegistry.STONE || m == MaterialRegistry.GENERIC && s.getSoundType() == net.minecraft.world.level.block.SoundType.STONE) {
            float f = r.nextFloat();
            return f < 0.55f ? Blocks.COBBLESTONE.defaultBlockState() : f < 0.85f ? Blocks.GRAVEL.defaultBlockState() : Blocks.STONE.defaultBlockState();
        }
        if (m == MaterialRegistry.DIRT) return r.nextFloat() < 0.6f ? Blocks.DIRT.defaultBlockState() : Blocks.COARSE_DIRT.defaultBlockState();
        if (m == MaterialRegistry.SAND) return s.is(Blocks.RED_SAND) ? Blocks.RED_SAND.defaultBlockState() : Blocks.SAND.defaultBlockState();
        if (m == MaterialRegistry.GRAVEL) return Blocks.GRAVEL.defaultBlockState();
        if (m == MaterialRegistry.SNOW) return Blocks.SNOW_BLOCK.defaultBlockState();
        return null; // wood, glass, metal... becomes debris and dust, not ejecta
    }

    /** Called once the progressive destruction has finished. {@code samples} are destroyed block states with positions. */
    public static void shape(ServerLevel level, Vec3 c, float power, LongArrayList destroyed, List<BlockState> destroyedStates) {
        if (destroyed.isEmpty()) return;
        try {
            doShape(level, c, power, destroyed, destroyedStates);
        } catch (Throwable t) {
            CataclysmMod.LOGGER.error("CATACLYSM crater shaping failed", t);
        }
    }

    private static void doShape(ServerLevel level, Vec3 c, float power, LongArrayList destroyed, List<BlockState> states) {
        RandomSource r = level.random;
        // crater radius from the bulk of the horizontal excavation
        float[] dists = new float[destroyed.size()];
        int lowCount = 0;
        for (int i = 0; i < destroyed.size(); i++) {
            long k = destroyed.getLong(i);
            double dx = BlockPos.getX(k) + 0.5 - c.x, dz = BlockPos.getZ(k) + 0.5 - c.z;
            dists[i] = (float) Math.sqrt(dx * dx + dz * dz);
            if (BlockPos.getY(k) < c.y) lowCount++;
        }
        if (lowCount < 3) return; // an air burst: no ground was excavated
        java.util.Arrays.sort(dists);
        float R = Math.max(1.5f, dists[(int) (dists.length * 0.85f)]);

        // what the ground was made of
        List<BlockState> mix = new ArrayList<>();
        for (int i = 0; i < states.size(); i++) {
            BlockState e = ejectaOf(states.get(i), r);
            if (e != null) mix.add(e);
        }
        if (mix.isEmpty()) return;
        double fraction = CataclysmConfig.getD(CataclysmConfig.COMMON.ejectaAmount);
        int budget = (int) Math.min(2500, mix.size() * fraction * Math.max(1.0, destroyed.size() / (double) states.size()));
        if (budget <= 0) return;

        int seed = (int) (Double.doubleToLongBits(c.x * 7 + c.z * 13) ^ level.getGameTime());
        int cx = (int) Math.floor(c.x), cz = (int) Math.floor(c.z);
        int top = (int) Math.ceil(c.y + R);
        int bottom = (int) Math.floor(c.y - R * 1.6 - 3);
        float rimPeak = 1.05f * R, rimWidth = Math.max(1.2f, 0.33f * R);
        float H = Math.max(1f, R * 0.24f);
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int placed = 0;

        // raised rim + ejecta blanket
        int outer = (int) Math.ceil(R * 2.1f);
        for (int x = -outer; x <= outer && placed < budget; x++) {
            for (int z = -outer; z <= outer && placed < budget; z++) {
                float d = (float) Math.sqrt(x * x + z * z);
                if (d < R * 0.85f || d > R * 2.1f) continue;
                float q = (d - rimPeak) / rimWidth;
                float n = Noise.fbm2((cx + x) * 0.35f, (cz + z) * 0.35f, 3, seed);
                float h = H * ((float) Math.exp(-q * q) + 0.22f * (float) Math.exp(-Math.max(0, d - rimPeak) / (0.6f * R))) * (0.45f + 1.1f * n);
                int blocks = (int) Math.floor(h + Noise.hash01(cx + x, 0, cz + z, seed));
                if (blocks <= 0) continue;
                int sy = surface(level, m, cx + x, cz + z, top, bottom);
                if (sy == Integer.MIN_VALUE) continue;
                for (int b = 1; b <= blocks && placed < budget; b++) {
                    if (!place(level, m.set(cx + x, sy + b, cz + z), mix.get(r.nextInt(mix.size())))) break;
                    placed++;
                }
            }
        }
        // patchy fallback rubble on the crater floor
        int inner = (int) Math.ceil(R * 0.85f);
        for (int x = -inner; x <= inner && placed < budget; x++) {
            for (int z = -inner; z <= inner && placed < budget; z++) {
                float d = (float) Math.sqrt(x * x + z * z);
                if (d > R * 0.85f || r.nextFloat() > 0.32f) continue;
                int sy = surface(level, m, cx + x, cz + z, (int) Math.ceil(c.y + 1), bottom);
                if (sy == Integer.MIN_VALUE) continue;
                BlockState e = r.nextFloat() < 0.5f ? Blocks.GRAVEL.defaultBlockState() : mix.get(r.nextInt(mix.size()));
                if (place(level, m.set(cx + x, sy + 1, cz + z), e)) placed++;
            }
        }
        // scattered clods and boulders far beyond the rim
        int clods = Math.min(budget / 4 + 4, (int) (R * R * 0.9f));
        for (int i = 0; i < clods; i++) {
            float ang = r.nextFloat() * 6.2831855f;
            float d = R * (2.1f + (float) Math.pow(r.nextFloat(), 1.8) * 2.6f);
            int x = cx + (int) Math.round(Math.cos(ang) * d), z = cz + (int) Math.round(Math.sin(ang) * d);
            int sy = surface(level, m, x, z, top + 2, bottom);
            if (sy != Integer.MIN_VALUE) place(level, m.set(x, sy + 1, z), mix.get(r.nextInt(mix.size())));
        }
        totalPlaced += placed;
        // a few blocks thrown ballistically - they arc out and land for real
        int thrown = Math.min(32, (int) (R * 2.2f));
        for (int i = 0; i < thrown; i++) {
            float ang = r.nextFloat() * 6.2831855f;
            BlockPos start = BlockPos.containing(c.x + Math.cos(ang) * R * 0.4, c.y + 1.5 + r.nextFloat() * 1.5, c.z + Math.sin(ang) * R * 0.4);
            if (!level.getBlockState(start).isAir()) continue;
            BlockState e = mix.get(r.nextInt(mix.size()));
            FallingBlockEntity fb = FallingBlockEntity.fall(level, start, e);
            double sp = (0.35 + r.nextDouble() * 0.55) * Math.sqrt(Math.max(1f, power) / 4.0);
            fb.setDeltaMovement(Math.cos(ang) * sp, 0.45 + r.nextDouble() * 0.5 * Math.sqrt(power / 4.0), Math.sin(ang) * sp);
            fb.dropItem = false;
            fb.setHurtsEntities(2f, 40);
        }
    }

    /** y of the top solid block of a column within [bottom, top], or MIN_VALUE. */
    private static int surface(ServerLevel level, BlockPos.MutableBlockPos m, int x, int z, int top, int bottom) {
        for (int y = top; y >= bottom; y--) {
            m.set(x, y, z);
            if (!level.isLoaded(m)) return Integer.MIN_VALUE;
            BlockState s = level.getBlockState(m);
            if (!s.isAir() && !s.canBeReplaced() && s.isCollisionShapeFullBlock(level, m)) return y;
        }
        return Integer.MIN_VALUE;
    }

    private static boolean place(ServerLevel level, BlockPos pos, BlockState state) {
        BlockState cur = level.getBlockState(pos);
        if (!cur.isAir() && !cur.canBeReplaced()) return false;
        if (!cur.getFluidState().isEmpty()) return false;
        level.setBlock(pos, state, Block.UPDATE_ALL);
        return true;
    }
}
