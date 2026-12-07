package com.d4v1dx.cataclysm.client.fx;

import com.d4v1dx.cataclysm.api.MaterialProfile;
import com.d4v1dx.cataclysm.client.FxSettings;
import com.d4v1dx.cataclysm.client.render.FxAtlas;
import com.d4v1dx.cataclysm.client.sound.FxSounds;
import com.d4v1dx.cataclysm.material.MaterialRegistry;
import it.unimi.dsi.fastutil.longs.Long2ByteOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.chunk.ChunkStatus;

/**
 * Layered flames, smoke columns and rising embers on every fire block near the player (vanilla fire, fire from
 * explosions, modded fire blocks extending BaseFireBlock). Fire blocks are discovered incrementally by scanning chunk
 * sections whose palette may contain fire, a few sections per tick. The look depends on what is burning:
 * wood smokes grey and throws embers, leaves flare bright and smoke white, wool/cloth smoulders darkly, soul fire is blue.
 */
public final class FireEffects {
    private static final byte FUEL_GENERIC = 0, FUEL_WOOD = 1, FUEL_LEAVES = 2, FUEL_CLOTH = 3, FUEL_SOUL = 4, FUEL_NETHER = 5;
    private static final int MAX_SITES = 600;

    private final Long2ByteOpenHashMap sites = new Long2ByteOpenHashMap();
    private final FastRand rand = new FastRand(0xF12E);
    private int scanCursor;
    private int crackleCooldown;

    public void clear() {
        sites.clear();
    }

    public int count() {
        return sites.size();
    }

    public void tick(ClientLevel level, Particles p, double camX, double camY, double camZ) {
        if (!FxSettings.fire) {
            if (!sites.isEmpty()) sites.clear();
            return;
        }
        scan(level, camX, camY, camZ);
        if (sites.isEmpty()) return;

        int R = FxSettings.fireRadius;
        double r2 = (double) R * R;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        LongArrayList gone = new LongArrayList();
        int processed = 0;
        float q = FxSettings.qualityMul;
        long nearestKey = Long.MIN_VALUE;
        double nearest = Double.MAX_VALUE;
        for (var e : sites.long2ByteEntrySet()) {
            long key = e.getLongKey();
            m.set(key);
            double dx = m.getX() + 0.5 - camX, dy = m.getY() + 0.5 - camY, dz = m.getZ() + 0.5 - camZ;
            double d2 = dx * dx + dy * dy + dz * dz;
            if (d2 > r2 * 1.3) {
                gone.add(key);
                continue;
            }
            if (!(level.getBlockState(m).getBlock() instanceof BaseFireBlock)) {
                gone.add(key);
                continue;
            }
            if (d2 < nearest) {
                nearest = d2;
                nearestKey = key;
            }
            if (processed++ > 300) continue;
            emit(p, m, e.getByteValue(), q, d2 < 24 * 24);
        }
        for (int i = 0; i < gone.size(); i++) sites.remove(gone.getLong(i));

        if (--crackleCooldown <= 0 && nearestKey != Long.MIN_VALUE && nearest < 20 * 20) {
            BlockPos bp = BlockPos.of(nearestKey);
            FxSounds.fireCrackle(bp.getX() + 0.5, bp.getY() + 0.5, bp.getZ() + 0.5, Math.min(1.2f, 0.4f + sites.size() / 30f));
            crackleCooldown = 40 + rand.nextInt(40);
        }
    }

    private void emit(Particles p, BlockPos pos, byte fuel, float q, boolean near) {
        double x = pos.getX() + 0.5, y = pos.getY(), z = pos.getZ() + 0.5;
        boolean soul = fuel == FUEL_SOUL;
        // layered flame tongues
        float flameRate = (fuel == FUEL_LEAVES ? 0.9f : 0.6f) * q;
        if (rand.chance(flameRate)) {
            int j = p.spawn(Particles.FLAME, x + rand.s() * 0.35, y + 0.05 + rand.f() * 0.2, z + rand.s() * 0.35,
                    rand.s() * 0.008f, 0.025f + rand.f() * 0.02f, rand.s() * 0.008f, 10 + rand.f() * 10,
                    0.45f + rand.f() * 0.35f, 0f, FxAtlas.FLAME + rand.nextInt(FxAtlas.FLAME_COUNT), 0.45f);
            if (j >= 0) {
                p.heat[j] = 0.7f + rand.f() * 0.3f;
                p.a[j] = 0.75f;
                if (soul) p.flags[j] |= Particles.F_SOUL;
            }
        }
        // hot glow core
        if (near && rand.chance(0.15f * q)) {
            int j = p.spawn(Particles.FIRE, x + rand.s() * 0.25, y + 0.3, z + rand.s() * 0.25, 0f, 0.02f, 0f, 12 + rand.f() * 8,
                    0.6f, 0.9f, FxAtlas.FIRE + rand.nextInt(FxAtlas.FIRE_COUNT), 0.3f);
            if (j >= 0) {
                p.heat[j] = 0.6f;
                p.a[j] = 0.35f;
                p.flags[j] &= ~Particles.F_CONVERT;
                if (soul) p.flags[j] |= Particles.F_SOUL;
            }
        }
        // smoke
        float smokeRate = switch (fuel) {
            case FUEL_WOOD -> 0.22f;
            case FUEL_LEAVES -> 0.3f;
            case FUEL_CLOTH -> 0.28f;
            case FUEL_NETHER -> 0.05f;
            case FUEL_SOUL -> 0.06f;
            default -> 0.15f;
        } * FxSettings.smokeDensity * q;
        if (rand.chance(smokeRate)) {
            int j = p.spawn(Particles.SMOKE, x + rand.s() * 0.3, y + 0.8, z + rand.s() * 0.3, rand.s() * 0.01f, 0.04f + rand.f() * 0.03f,
                    rand.s() * 0.01f, 90 + rand.f() * 110, 1.0f, 4.0f + rand.f() * 2.5f, FxAtlas.SMOKE + rand.nextInt(FxAtlas.SMOKE_COUNT), 0.25f);
            if (j >= 0) {
                float c = switch (fuel) {
                    case FUEL_LEAVES -> 0.55f;
                    case FUEL_CLOTH -> 0.12f;
                    case FUEL_WOOD -> 0.28f;
                    default -> 0.22f;
                } + rand.f() * 0.08f;
                p.color(j, c, c * 0.97f, c * 0.94f, 0.38f);
                p.buoy[j] = 0.006f;
            }
        }
        // embers
        float emberRate = (fuel == FUEL_WOOD ? 0.05f : fuel == FUEL_NETHER ? 0.03f : 0.02f) * q;
        if (rand.chance(emberRate)) {
            int j = p.spawn(Particles.EMBER, x + rand.s() * 0.3, y + 0.5, z + rand.s() * 0.3, rand.s() * 0.03f, 0.06f + rand.f() * 0.06f,
                    rand.s() * 0.03f, 40 + rand.f() * 60, 0.07f + rand.f() * 0.05f, 0f, FxAtlas.EMBER, 0.2f);
            if (j >= 0) p.heat[j] = 0.6f + rand.f() * 0.4f;
        }
    }

    /** Incremental palette scan of nearby chunk sections. */
    private void scan(ClientLevel level, double camX, double camY, double camZ) {
        int R = FxSettings.fireRadius;
        int cr = (R >> 4) + 1;
        int side = cr * 2 + 1;
        int vert = 5; // sections around the camera vertically
        int total = side * side * vert;
        int perTick = Math.max(6, total / 12);
        int ccx = ((int) Math.floor(camX)) >> 4, ccy = ((int) Math.floor(camY)) >> 4, ccz = ((int) Math.floor(camZ)) >> 4;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int s = 0; s < perTick; s++) {
            int idx = scanCursor++ % total;
            int sx = idx % side - cr, sz = (idx / side) % side - cr, sy = idx / (side * side) - vert / 2;
            int cx = ccx + sx, cz = ccz + sz, cy = ccy + sy;
            int secIndex = cy - level.getMinSection();
            if (secIndex < 0 || secIndex >= level.getSectionsCount()) continue;
            ChunkAccess chunk = level.getChunk(cx, cz, ChunkStatus.FULL, false);
            if (chunk == null) continue;
            LevelChunkSection section = chunk.getSections()[secIndex];
            if (section == null || section.hasOnlyAir()) continue;
            if (!section.maybeHas(st -> st.getBlock() instanceof BaseFireBlock)) continue;
            for (int y = 0; y < 16; y++)
                for (int z = 0; z < 16; z++)
                    for (int x = 0; x < 16; x++) {
                        BlockState st = section.getBlockState(x, y, z);
                        if (!(st.getBlock() instanceof BaseFireBlock)) continue;
                        if (sites.size() >= MAX_SITES) return;
                        m.set((cx << 4) + x, (cy << 4) + y, (cz << 4) + z);
                        sites.put(m.asLong(), fuelOf(level, m, st));
                    }
        }
    }

    private static byte fuelOf(ClientLevel level, BlockPos pos, BlockState fire) {
        if (fire.is(Blocks.SOUL_FIRE)) return FUEL_SOUL;
        BlockState below = level.getBlockState(pos.below());
        if (below.is(Blocks.NETHERRACK) || below.is(Blocks.MAGMA_BLOCK)) return FUEL_NETHER;
        MaterialProfile mat = MaterialRegistry.get(below);
        // fire on a wall: look sideways
        if (below.isAir()) {
            for (var d : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                BlockState side = level.getBlockState(pos.relative(d));
                if (!side.isAir()) {
                    mat = MaterialRegistry.get(side);
                    break;
                }
            }
        }
        if (mat == MaterialRegistry.WOOD) return FUEL_WOOD;
        if (mat == MaterialRegistry.LEAVES || mat == MaterialRegistry.PLANT) return FUEL_LEAVES;
        if (mat == MaterialRegistry.CLOTH) return FUEL_CLOTH;
        return FUEL_GENERIC;
    }
}
