package com.d4v1dx.cataclysm.destruction;

import com.d4v1dx.cataclysm.api.MaterialProfile;
import com.d4v1dx.cataclysm.config.CataclysmConfig;
import com.d4v1dx.cataclysm.material.MaterialRegistry;
import com.d4v1dx.cataclysm.util.Noise;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.ExplosionDamageCalculator;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.Vec3;

import java.util.Optional;

/**
 * Computes the shape of a crater by marching thousands of perturbed rays through the world.
 *
 * <p>Each ray carries blast energy that is consumed by every block it passes, in proportion to the block's blast
 * resistance scaled by its {@link MaterialProfile#durability}, the global resistance multiplier and any existing crack
 * damage. Low-frequency noise on the sphere of directions gives every crater its own lobed, ragged outline, and
 * downward rays are damped so craters form bowls. Blocks reached with plenty of energy are destroyed; blocks in the
 * fading "fringe" of a ray are cracked instead. When a ray runs out of energy it continues as a weak overpressure wave
 * that shatters brittle blocks and flattens vegetation until it hits something solid - so windows behind a wall survive.</p>
 */
public final class CraterSolver {
    public static final byte ENV_SHATTER = 1;
    public static final byte ENV_FLATTEN = 2;
    public static final byte ENV_STRIP = 3;

    private static final float GOLDEN_ANGLE = 2.3999632f;

    private CraterSolver() {
    }

    public static final class Result {
        /** destroyed position -> remaining energy fraction (0..1) when the block was hit */
        public final Long2FloatOpenHashMap destroy = new Long2FloatOpenHashMap();
        /** cracked position -> crack amount (0..1) */
        public final Long2FloatOpenHashMap crack = new Long2FloatOpenHashMap();
        /** environment position -> ENV_* category */
        public final Long2ByteOpenHashMap environment = new Long2ByteOpenHashMap();
        public int rays;
        public float maxDestroyDistance;
    }

    public static Result solve(ServerLevel level, Explosion explosion, Vec3 c, float power, long seed) {
        CataclysmConfig.Common cfg = CataclysmConfig.COMMON;
        final float intensity = (float) CataclysmConfig.getD(cfg.destructionIntensity);
        final float resistanceMul = (float) CataclysmConfig.getD(cfg.blockResistanceMultiplier);
        final float irregular = (float) CataclysmConfig.getD(cfg.craterIrregularity);
        final boolean env = CataclysmConfig.getB(cfg.environmentalDamage);
        final boolean vegetation = env && CataclysmConfig.getB(cfg.vegetationDamage);
        final float pressureRange = env ? (float) CataclysmConfig.getD(cfg.overpressureRange) * Math.min(power, 24f) : 0f;
        final int maxBlocks = CataclysmConfig.getI(cfg.maxBlocksPerExplosion);
        final ExplosionDamageCalculator calc = ExplosionAccess.calculator(explosion);
        final BlockDamageManager damage = BlockDamageManager.get(level);

        final Result result = new Result();
        final Long2FloatOpenHashMap stepCost = new Long2FloatOpenHashMap(4096);
        stepCost.defaultReturnValue(-1f);
        final Long2ObjectOpenHashMap<BlockState> states = new Long2ObjectOpenHashMap<>(4096);
        final BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();

        final int iseed = (int) (seed ^ (seed >>> 32));
        final float energyScale = power * intensity;
        final float fringe = Math.max(0.9f, energyScale * 0.35f); // width of the crack band beyond the crater
        final float step = power > 40 ? 0.6f : (power > 14 ? 0.45f : 0.3f);
        final float airCost = 0.75f * step;
        final int rays = Math.max(400, Math.min(9000, (int) (power * power * 55)));
        result.rays = rays;
        final float rot = Noise.hash01(1, 2, 3, iseed) * 6.2831855f;
        final float lobeFreq = 1.4f + Noise.hash01(4, 5, 6, iseed) * 0.9f;

        for (int i = 0; i < rays; i++) {
            // fibonacci sphere direction, then jittered
            float dy = 1f - 2f * (i + 0.5f) / rays;
            float rr = (float) Math.sqrt(Math.max(0f, 1f - dy * dy));
            float phi = i * GOLDEN_ANGLE + rot;
            float dx = (float) Math.cos(phi) * rr;
            float dz = (float) Math.sin(phi) * rr;
            float jitter = 0.07f * irregular;
            dx += (Noise.hash01(i, 11, 0, iseed) - 0.5f) * jitter;
            dy += (Noise.hash01(i, 12, 0, iseed) - 0.5f) * jitter;
            dz += (Noise.hash01(i, 13, 0, iseed) - 0.5f) * jitter;
            float len = (float) Math.sqrt(dx * dx + dy * dy + dz * dz);
            dx /= len;
            dy /= len;
            dz /= len;

            // directional lobes: smooth noise over the sphere of directions
            float lobe = Noise.fbm3(dx * lobeFreq + 17.3f, dy * lobeFreq + 5.1f, dz * lobeFreq - 9.7f, 3, iseed);
            float energy = energyScale * (1f + irregular * 0.95f * (lobe - 0.5f));
            energy *= 0.7f + 0.6f * Noise.hash01(i, 21, 7, iseed); // same spread as vanilla
            if (dy < 0) energy *= 1f - 0.42f * (float) Math.pow(-dy, 1.3); // ground absorbs: wide, shallow bowl craters like real ones

            double x = c.x, y = c.y, z = c.z;
            long lastKey = Long.MIN_VALUE;
            float traveled = 0f;
            int phase = 0; // 0 = destroy (vanilla rules), 1 = crack band, 2 = overpressure
            float crackEnergy = 0f;
            float pressureAtten = 1f;
            float pressureStart = 0f;

            while (true) {
                int bx = Noise.floor((float) x), by = Noise.floor((float) y), bz = Noise.floor((float) z);
                if (by < level.getMinBuildHeight() || by >= level.getMaxBuildHeight()) break;
                long key = BlockPos.asLong(bx, by, bz);
                boolean newCell = key != lastKey;
                lastKey = key;

                BlockState state = states.get(key);
                if (state == null) {
                    m.set(bx, by, bz);
                    if (!level.isLoaded(m)) break;
                    state = level.getBlockState(m);
                    states.put(key, state);
                }

                if (phase < 2) {
                    float cost = stepCost.get(key);
                    if (cost < 0f) {
                        cost = computeCost(level, explosion, calc, m.set(bx, by, bz), state, resistanceMul, damage, key);
                        stepCost.put(key, cost);
                    }
                    if (phase == 0) {
                        float before = energy;
                        energy -= cost;
                        if (cost > 0f) {
                            if (energy > 0f && calc.shouldBlockExplode(explosion, level, m.set(bx, by, bz), state, energy)) {
                                float frac = Math.min(1f, energy / energyScale);
                                if (frac > result.destroy.get(key)) result.destroy.put(key, Math.max(frac, 1e-3f));
                            } else if (energy <= 0f) {
                                // this block absorbed the end of the ray: crack it by how close it came to breaking
                                float amt = 0.3f + 0.6f * Math.min(1f, before / Math.max(cost * 3f, 1e-3f));
                                if (amt > result.crack.get(key)) result.crack.put(key, amt);
                            }
                        }
                        if (energy <= 0f) {
                            phase = 1;
                            crackEnergy = fringe + energy;
                            if (crackEnergy <= 0f) phase = 2;
                        }
                    } else {
                        // crack band: the dying blast front still fractures a layer or two of material
                        if (cost > 0f && newCell && !result.destroy.containsKey(key)) {
                            float amt = 0.12f + 0.5f * Math.max(0f, crackEnergy / fringe);
                            if (amt > result.crack.get(key)) result.crack.put(key, amt);
                            crackEnergy -= cost * 3f;
                        }
                        if (crackEnergy <= 0f) phase = 2;
                    }
                    if (phase == 2) {
                        if (pressureRange <= 0f || traveled >= pressureRange) break;
                        pressureStart = traveled;
                        // the block that stopped the blast also stops the pressure wave unless it is brittle/soft
                        if (cost > 0f && !passesPressure(state)) break;
                    }
                } else if (newCell) {
                    float p = pressureAtten * (1f - (traveled - pressureStart * 0.5f) / pressureRange);
                    if (p <= 0f) break;
                    if (!state.isAir()) {
                        MaterialProfile mat = MaterialRegistry.get(state);
                        float roll = Noise.hash01(bx, by, bz, iseed ^ 0x5bd1e995);
                        if (mat.brittle && state.getDestroySpeed(level, m.set(bx, by, bz)) >= 0) {
                            if (roll < p * 1.35f) {
                                if (!result.environment.containsKey(key)) result.environment.put(key, ENV_SHATTER);
                            } else {
                                break; // pane survived and blocks the wave
                            }
                        } else if (vegetation && MaterialRegistry.isVegetation(state)) {
                            if (roll < p * 1.15f && !result.environment.containsKey(key)) result.environment.put(key, ENV_FLATTEN);
                        } else if (vegetation && mat == MaterialRegistry.LEAVES) {
                            if (roll < p * 0.75f && !result.environment.containsKey(key)) result.environment.put(key, ENV_STRIP);
                            pressureAtten *= 0.8f;
                        } else if (!state.getFluidState().isEmpty() && state.getCollisionShape(level, m.set(bx, by, bz)).isEmpty()) {
                            pressureAtten *= 0.6f; // water damps the wave strongly
                        } else if (!state.getCollisionShape(level, m.set(bx, by, bz)).isEmpty()) {
                            break;
                        }
                    }
                }

                x += dx * step;
                y += dy * step;
                z += dz * step;
                traveled += step;
                if (phase == 0) {
                    energy -= airCost;
                    if (energy <= 0f) {
                        phase = 1;
                        crackEnergy = fringe + energy;
                        if (crackEnergy <= 0f) {
                            if (pressureRange <= 0f || traveled >= pressureRange) break;
                            phase = 2;
                            pressureStart = traveled;
                        }
                    }
                } else if (phase == 1) {
                    crackEnergy -= airCost;
                    if (crackEnergy <= 0f) {
                        if (pressureRange <= 0f || traveled >= pressureRange) break;
                        phase = 2;
                        pressureStart = traveled;
                    }
                } else if (traveled > pressureRange * 1.5f) {
                    break;
                }
            }
        }

        // a cracked block that another ray destroyed is just destroyed
        result.crack.keySet().removeIf((long k) -> result.destroy.containsKey(k));
        result.environment.keySet().removeIf((long k) -> result.destroy.containsKey(k));

        // limit the destroyed set to the nearest blocks
        if (result.destroy.size() > maxBlocks) {
            LongArrayList keys = new LongArrayList(result.destroy.keySet());
            keys.sort((a, b) -> Double.compare(dist2(a, c), dist2(b, c)));
            for (int i = maxBlocks; i < keys.size(); i++) {
                long k = keys.getLong(i);
                result.destroy.remove(k);
                result.crack.put(k, 0.9f);
            }
        }
        float maxD = 0f;
        for (long k : result.destroy.keySet()) {
            maxD = Math.max(maxD, (float) Math.sqrt(dist2(k, c)));
        }
        result.maxDestroyDistance = maxD;
        return result;
    }

    private static boolean passesPressure(BlockState state) {
        MaterialProfile mat = MaterialRegistry.get(state);
        return mat.brittle || mat == MaterialRegistry.LEAVES || mat == MaterialRegistry.PLANT;
    }

    private static float computeCost(ServerLevel level, Explosion explosion, ExplosionDamageCalculator calc, BlockPos pos,
                                     BlockState state, float resistanceMul, BlockDamageManager damage, long key) {
        FluidState fluid = state.getFluidState();
        if (state.isAir() && fluid.isEmpty()) return 0f;
        Optional<Float> res = calc.getBlockExplosionResistance(explosion, level, pos, state, fluid);
        if (res.isEmpty()) return 0f;
        float r = res.get();
        if (state.getDestroySpeed(level, pos) < 0f) return 1.0e9f; // unbreakable (bedrock, barriers...)
        MaterialProfile mat = MaterialRegistry.get(state);
        r *= mat.durability * resistanceMul;
        float d = damage.peek(key);
        if (d > 0f) r *= 1f - 0.6f * d;
        return (r + 0.3f) * 0.3f;
    }

    static double dist2(long key, Vec3 c) {
        double dx = BlockPos.getX(key) + 0.5 - c.x;
        double dy = BlockPos.getY(key) + 0.5 - c.y;
        double dz = BlockPos.getZ(key) + 0.5 - c.z;
        return dx * dx + dy * dy + dz * dz;
    }
}
