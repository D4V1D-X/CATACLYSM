package com.d4v1dx.cataclysm.nuclear;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.item.HazmatArmorItem;
import com.d4v1dx.cataclysm.item.Radioactive;
import it.unimi.dsi.fastutil.longs.Long2FloatMap;
import it.unimi.dsi.fastutil.longs.Long2FloatOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Radiation. The land holds a dose rate per chunk (RAD per second), raised by nuclear blasts and meltdowns and
 * decaying over the following minutes; carried uranium, plutonium, fuel and waste add their own. A player builds up
 * a dose: sickness sets in from 200 RAD, and 1000 RAD is fatal. Hazmat gear keeps radiation out, Rad-X halves it for a
 * while and RadAway flushes it out.
 */
@Mod.EventBusSubscriber(modid = CataclysmMod.MODID)
public final class RadiationManager {
    public static final ResourceKey<DamageType> RADIATION = ResourceKey.create(Registries.DAMAGE_TYPE, CataclysmMod.id("radiation"));
    private static final String DOSE = "cataclysmx_rads", RATE = "cataclysmx_rad_rate", RADX = "cataclysmx_radx";
    public static final float LETHAL = 1000f;

    private RadiationManager() {
    }

    // ------------------------------------------------------------------ the land

    public static final class Data extends SavedData {
        final Long2FloatOpenHashMap map = new Long2FloatOpenHashMap();

        static Data load(CompoundTag tag) {
            Data d = new Data();
            ListTag l = tag.getList("c", Tag.TAG_COMPOUND);
            for (int i = 0; i < l.size(); i++) {
                CompoundTag c = l.getCompound(i);
                d.map.put(c.getLong("p"), c.getFloat("r"));
            }
            return d;
        }

        @Override
        public CompoundTag save(CompoundTag tag) {
            ListTag l = new ListTag();
            for (Long2FloatMap.Entry e : map.long2FloatEntrySet()) {
                CompoundTag c = new CompoundTag();
                c.putLong("p", e.getLongKey());
                c.putFloat("r", e.getFloatValue());
                l.add(c);
            }
            tag.put("c", l);
            return tag;
        }
    }

    public static Data data(ServerLevel level) {
        return level.getDataStorage().computeIfAbsent(Data::load, Data::new, "cataclysmx_radiation");
    }

    /** Dose rate of the land at this spot (RAD/s), blended between chunk centres. */
    public static float landRate(ServerLevel level, BlockPos pos) {
        Data d = data(level);
        if (d.map.isEmpty()) return 0f;
        double fx = pos.getX() / 16.0 - 0.5, fz = pos.getZ() / 16.0 - 0.5;
        int cx = (int) Math.floor(fx), cz = (int) Math.floor(fz);
        float tx = (float) (fx - cx), tz = (float) (fz - cz);
        float a = d.map.get(ChunkPos.asLong(cx, cz)), b = d.map.get(ChunkPos.asLong(cx + 1, cz));
        float c = d.map.get(ChunkPos.asLong(cx, cz + 1)), e = d.map.get(ChunkPos.asLong(cx + 1, cz + 1));
        return (a + (b - a) * tx) * (1 - tz) + (c + (e - c) * tx) * tz;
    }

    /** Contaminates the land round a point: peak RAD/s at the centre falling to nothing at the radius. */
    public static void contaminate(ServerLevel level, BlockPos center, float peak, int radius) {
        Data d = data(level);
        int r = radius >> 4;
        int ccx = center.getX() >> 4, ccz = center.getZ() >> 4;
        for (int dx = -r - 1; dx <= r + 1; dx++)
            for (int dz = -r - 1; dz <= r + 1; dz++) {
                double dist = Math.sqrt((dx * 16.0) * (dx * 16.0) + (dz * 16.0) * (dz * 16.0));
                if (dist > radius) continue;
                float v = peak * (float) Math.pow(1 - dist / radius, 1.6);
                long k = ChunkPos.asLong(ccx + dx, ccz + dz);
                d.map.put(k, Math.max(d.map.get(k), v) + v * 0.15f);
            }
        d.setDirty();
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.level instanceof ServerLevel level) || level.getGameTime() % 100 != 0) return;
        Data d = data(level);
        if (d.map.isEmpty()) return;
        // fallout decays: roughly halving every seven minutes, the last traces fading out
        var it = d.map.long2FloatEntrySet().iterator();
        while (it.hasNext()) {
            Long2FloatMap.Entry en = it.next();
            float v = en.getFloatValue() * 0.992f - 0.002f;
            if (v <= 0.01f) it.remove();
            else en.setValue(v);
        }
        d.setDirty();
    }

    // ------------------------------------------------------------------ people

    public static float dose(Player p) {
        return p.getPersistentData().getFloat(DOSE);
    }

    public static float lastRate(Player p) {
        return p.getPersistentData().getFloat(RATE);
    }

    public static void addDose(ServerPlayer p, float d) {
        p.getPersistentData().putFloat(DOSE, Math.max(0f, dose(p) + d));
    }

    public static void giveRadX(ServerPlayer p, int ticks) {
        p.getPersistentData().putLong(RADX, p.level().getGameTime() + ticks);
    }

    /** RAD/s given off by everything the player carries. */
    public static float carried(Player p) {
        float r = 0f;
        for (ItemStack s : p.getInventory().items) if (s.getItem() instanceof Radioactive ri) r += ri.rads(s) * s.getCount();
        for (ItemStack s : p.getInventory().offhand) if (s.getItem() instanceof Radioactive ri) r += ri.rads(s) * s.getCount();
        return r;
    }

    @SubscribeEvent
    public static void onPlayerTick(TickEvent.PlayerTickEvent e) {
        if (e.phase != TickEvent.Phase.END || !(e.player instanceof ServerPlayer p) || p.tickCount % 20 != 0) return;
        if (p.isCreative() || p.isSpectator()) {
            p.getPersistentData().putFloat(RATE, landRate(p.serverLevel(), p.blockPosition()));
            return;
        }
        float land = landRate(p.serverLevel(), p.blockPosition());
        float items = carried(p);
        float rate = land * (1f - HazmatArmorItem.protection(p)) + items * (1f - HazmatArmorItem.protection(p) * 0.5f);
        if (p.getPersistentData().getLong(RADX) > p.level().getGameTime()) rate *= 0.5f;
        p.getPersistentData().putFloat(RATE, rate);
        float dose = dose(p) + rate - (rate < 0.05f ? 0.1f : 0f);
        dose = Math.max(0f, dose);
        p.getPersistentData().putFloat(DOSE, dose);
        // radiation sickness
        if (dose >= LETHAL) {
            p.hurt(new net.minecraft.world.damagesource.DamageSource(
                    p.level().registryAccess().registryOrThrow(Registries.DAMAGE_TYPE).getHolderOrThrow(RADIATION)), Float.MAX_VALUE);
            return;
        }
        if (dose > 200) p.addEffect(new MobEffectInstance(MobEffects.HUNGER, 60, 0, false, false, true));
        if (dose > 400) {
            p.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, 60, 0, false, false, true));
            if (p.getRandom().nextFloat() < 0.08f) p.addEffect(new MobEffectInstance(MobEffects.CONFUSION, 160, 0, false, false, true));
        }
        if (dose > 600) p.addEffect(new MobEffectInstance(MobEffects.WITHER, 60, 0, false, false, true));
        if (dose > 800) {
            p.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 60, 1, false, false, true));
            p.addEffect(new MobEffectInstance(MobEffects.WITHER, 60, 1, false, false, true));
        }
    }

    /** A fresh body after death; the dose stays when coming back from the End. */
    @SubscribeEvent
    public static void onClone(PlayerEvent.Clone e) {
        if (!e.isWasDeath()) e.getEntity().getPersistentData().putFloat(DOSE, dose(e.getOriginal()));
    }
}
