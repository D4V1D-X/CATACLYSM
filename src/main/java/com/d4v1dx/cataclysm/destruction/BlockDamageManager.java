package com.d4v1dx.cataclysm.destruction;

import com.d4v1dx.cataclysm.config.CataclysmConfig;
import it.unimi.dsi.fastutil.HashCommon;
import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongIterator;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;

/**
 * Persistent per-dimension crack damage. Damaged blocks show the vanilla block-breaking crack overlay (synced to every
 * nearby client through the standard block-destruction packet), are weaker against later blasts, and heavily cracked
 * unsupported blocks collapse. Damage is cleared when the block is broken or replaced, and can optionally heal over time.
 */
public final class BlockDamageManager extends SavedData {
    private static final String NAME = "cataclysmx_block_damage";
    private static final int RESEND_INTERVAL = 160;

    private final Long2FloatOpenHashMap damage = new Long2FloatOpenHashMap();
    private final Long2IntOpenHashMap stateIds = new Long2IntOpenHashMap();
    private final Long2LongOpenHashMap changed = new Long2LongOpenHashMap();
    private final Long2IntOpenHashMap transientStage = new Long2IntOpenHashMap();
    private final Long2LongOpenHashMap transientExpiry = new Long2LongOpenHashMap();

    public BlockDamageManager() {
    }

    public static BlockDamageManager get(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(BlockDamageManager::load, BlockDamageManager::new, NAME);
    }

    public static BlockDamageManager load(CompoundTag tag) {
        BlockDamageManager m = new BlockDamageManager();
        if (!CataclysmConfig.getB(CataclysmConfig.COMMON.persistentDamage)) return m;
        long[] pos = tag.getLongArray("pos");
        int[] dmg = tag.getIntArray("dmg");
        int[] st = tag.getIntArray("state");
        int n = Math.min(pos.length, Math.min(dmg.length, st.length));
        for (int i = 0; i < n; i++) {
            m.damage.put(pos[i], dmg[i] / 1000f);
            m.stateIds.put(pos[i], st[i]);
        }
        return m;
    }

    @Override
    public CompoundTag save(CompoundTag tag) {
        if (!CataclysmConfig.getB(CataclysmConfig.COMMON.persistentDamage)) return tag;
        int n = damage.size();
        long[] pos = new long[n];
        int[] dmg = new int[n];
        int[] st = new int[n];
        int i = 0;
        for (var e : damage.long2FloatEntrySet()) {
            pos[i] = e.getLongKey();
            dmg[i] = Math.round(e.getFloatValue() * 1000f);
            st[i] = stateIds.get(e.getLongKey());
            i++;
        }
        tag.putLongArray("pos", pos);
        tag.putIntArray("dmg", dmg);
        tag.putIntArray("state", st);
        return tag;
    }

    public float peek(long key) {
        return damage.get(key);
    }

    public float getDamage(BlockPos pos) {
        return damage.get(pos.asLong());
    }

    public int size() {
        return damage.size();
    }

    /** Adds crack damage; returns the new total (capped at 1). */
    public float addDamage(ServerLevel level, BlockPos pos, BlockState state, float amount) {
        if (amount <= 0f || state.isAir() || state.getDestroySpeed(level, pos) < 0f) return 0f;
        long key = pos.asLong();
        int max = CataclysmConfig.getI(CataclysmConfig.COMMON.maxTrackedDamagedBlocks);
        if (!damage.containsKey(key) && damage.size() >= max) return 0f;
        float total = Math.min(1f, damage.get(key) + amount);
        damage.put(key, total);
        stateIds.put(key, Block.getId(state));
        changed.put(key, level.getGameTime());
        level.destroyBlockProgress(breakerId(key), pos, stage(total));
        setDirty();
        return total;
    }

    /** The block at pos was replaced by a damaged variant: keep tracking its cracks. */
    public void rebind(BlockPos pos, BlockState state) {
        long key = pos.asLong();
        if (damage.containsKey(key)) {
            stateIds.put(key, Block.getId(state));
            setDirty();
        }
    }

    /** Shows a crack overlay for a short time without storing damage (used for blocks about to break). */
    public void flashCrack(ServerLevel level, BlockPos pos, int stage, int ticks) {
        long key = pos.asLong();
        transientStage.put(key, stage);
        transientExpiry.put(key, level.getGameTime() + ticks);
        level.destroyBlockProgress(breakerId(key), pos, stage);
    }

    public void remove(ServerLevel level, BlockPos pos) {
        long key = pos.asLong();
        boolean had = damage.containsKey(key);
        if (had) {
            damage.remove(key);
            stateIds.remove(key);
            changed.remove(key);
            setDirty();
        }
        if (had || transientStage.containsKey(key)) {
            transientStage.remove(key);
            transientExpiry.remove(key);
            level.destroyBlockProgress(breakerId(key), pos, -1);
        }
    }

    public void clearArea(ServerLevel level, BlockPos center, int radius) {
        LongArrayList toRemove = new LongArrayList();
        long r2 = (long) radius * radius;
        for (long key : damage.keySet()) {
            if (BlockPos.of(key).distSqr(center) <= r2) toRemove.add(key);
        }
        for (int i = 0; i < toRemove.size(); i++) remove(level, BlockPos.of(toRemove.getLong(i)));
    }

    static int stage(float damage) {
        return Math.max(0, Math.min(9, (int) (damage * 9.99f)));
    }

    /** Unique negative pseudo-entity id per position so cracks never clash with real players mining. */
    static int breakerId(long key) {
        return -2 - (int) (HashCommon.mix(key) & 0x3fffffffL);
    }

    public void tick(ServerLevel level) {
        long now = level.getGameTime();
        if (!transientExpiry.isEmpty() && now % 5 == 0) {
            LongArrayList expired = new LongArrayList();
            for (var e : transientExpiry.long2LongEntrySet()) if (e.getLongValue() <= now) expired.add(e.getLongKey());
            for (int i = 0; i < expired.size(); i++) {
                long k = expired.getLong(i);
                transientStage.remove(k);
                transientExpiry.remove(k);
                if (!damage.containsKey(k)) level.destroyBlockProgress(breakerId(k), BlockPos.of(k), -1);
            }
        }
        if (damage.isEmpty() || now % RESEND_INTERVAL != (Math.abs(level.dimension().location().hashCode()) % RESEND_INTERVAL)) return;

        int repairMinutes = CataclysmConfig.getI(CataclysmConfig.COMMON.damageRepairMinutes);
        float heal = repairMinutes > 0 ? (float) RESEND_INTERVAL / (repairMinutes * 1200f) : 0f;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        LongArrayList toRemove = new LongArrayList();
        LongIterator it = damage.keySet().iterator();
        while (it.hasNext()) {
            long key = it.nextLong();
            m.set(key);
            if (!level.isLoaded(m)) continue;
            BlockState state = level.getBlockState(m);
            if (Block.getId(state) != stateIds.get(key)) {
                toRemove.add(key);
                continue;
            }
            float d = damage.get(key);
            if (heal > 0f) {
                d -= heal;
                if (d <= 0.01f) {
                    toRemove.add(key);
                    continue;
                }
                damage.put(key, d);
                setDirty();
            }
            if (isNearPlayer(level, m)) {
                level.destroyBlockProgress(breakerId(key), m.immutable(), stage(d));
            }
        }
        for (int i = 0; i < toRemove.size(); i++) remove(level, BlockPos.of(toRemove.getLong(i)));
    }

    private static boolean isNearPlayer(ServerLevel level, BlockPos pos) {
        for (ServerPlayer p : level.players()) {
            if (p.blockPosition().distSqr(pos) < 48 * 48) return true;
        }
        return false;
    }
}
