package com.d4v1dx.cataclysm;

import com.d4v1dx.cataclysm.command.CataclysmCommand;
import com.d4v1dx.cataclysm.config.CataclysmConfig;
import com.d4v1dx.cataclysm.destruction.BlockDamageManager;
import com.d4v1dx.cataclysm.destruction.DestructionScheduler;
import com.d4v1dx.cataclysm.destruction.StructuralAnalyzer;
import com.d4v1dx.cataclysm.fire.FireManager;
import com.d4v1dx.cataclysm.fire.LightFlashManager;
import com.d4v1dx.cataclysm.material.MaterialRegistry;
import com.d4v1dx.cataclysm.selftest.SelfTest;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TagsUpdatedEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.living.LivingHurtEvent;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.level.BlockEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.config.ModConfigEvent;

/** Server-side lifecycle and per-tick driving of every simulation system. */
@Mod.EventBusSubscriber(modid = CataclysmMod.MODID)
public final class ServerEvents {
    private ServerEvents() {
    }

    @SubscribeEvent
    public static void onLevelTick(TickEvent.LevelTickEvent event) {
        if (event.phase != TickEvent.Phase.END || !(event.level instanceof ServerLevel level)) return;
        long t = System.nanoTime();
        DestructionScheduler.tick(level);
        t = lap(0, t);
        StructuralAnalyzer.tick(level);
        t = lap(1, t);
        LightFlashManager.tick(level);
        FireManager.tick(level);
        BlockDamageManager.get(level).tick(level);
        t = lap(2, t);
        com.d4v1dx.cataclysm.strike.StrikeManager.tick(level);
        com.d4v1dx.cataclysm.missile.NukeManager.tick(level);
        t = lap(3, t);
        com.d4v1dx.cataclysm.missile.MissileManager.tick(level);
        t = lap(4, t);
        com.d4v1dx.cataclysm.destruction.ServerTasks.tick(level);
        t = lap(5, t);
        SelfTest.tick(level);
        lap(6, t);
    }

    // ---- slow-tick report: which of our systems a long server tick went to
    private static final String[] PARTS = {"destruction", "structure", "fire/light/damage", "strike/nuke wave", "missiles", "tasks", "selftest"};
    private static final long[] SPENT = new long[PARTS.length];
    private static long tickStart;

    private static long lap(int i, long since) {
        long now = System.nanoTime();
        SPENT[i] += now - since;
        return now;
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            tickStart = System.nanoTime();
            java.util.Arrays.fill(SPENT, 0);
            com.d4v1dx.cataclysm.missile.NukeManager.explodeNanos = 0;
            return;
        }
        long total = System.nanoTime() - tickStart;
        if (total > 250_000_000L) {
            StringBuilder b = new StringBuilder();
            long ours = 0;
            for (int i = 0; i < PARTS.length; i++) {
                ours += SPENT[i];
                if (SPENT[i] > 5_000_000L) b.append(' ').append(PARTS[i]).append('=').append(SPENT[i] / 1_000_000).append("ms");
            }
            long ex = com.d4v1dx.cataclysm.missile.NukeManager.explodeNanos;
            int entities = 0;
            var server = net.minecraftforge.server.ServerLifecycleHooks.getCurrentServer();
            if (server != null) for (ServerLevel l : server.getAllLevels()) for (var e : l.getAllEntities()) entities++;
            CataclysmMod.LOGGER.warn("[cataclysmx] slow server tick {} ms: ours {} ms [{} ] nuke explode {} ms, entities {}", total / 1_000_000, ours / 1_000_000,
                    b, ex / 1_000_000, entities);
        }
    }

    @SubscribeEvent
    public static void onBlockBroken(BlockEvent.BreakEvent event) {
        if (event.getLevel() instanceof ServerLevel level) {
            BlockDamageManager.get(level).remove(level, event.getPos());
        }
    }

    @SubscribeEvent
    public static void onBlockPlaced(BlockEvent.EntityPlaceEvent event) {
        if (event.getLevel() instanceof ServerLevel level) {
            BlockDamageManager.get(level).remove(level, event.getPos());
        }
    }

    @SubscribeEvent
    public static void onHurt(LivingHurtEvent event) {
        if (event.getSource().is(DamageTypeTags.IS_FIRE)) {
            double mul = CataclysmConfig.getD(CataclysmConfig.COMMON.fireDamageMultiplier);
            if (mul != 1.0) event.setAmount((float) (event.getAmount() * mul));
        }
    }

    @SubscribeEvent
    public static void onPlayerLogin(PlayerEvent.PlayerLoggedInEvent event) {
        giveManual(event.getEntity());
        SelfTest.onPlayerJoin(event.getEntity());
        com.d4v1dx.cataclysm.trailer.TrailerScenes.onPlayerJoin(event.getEntity());
    }

    /** Every player gets the Field Manual once, on their first join to a world. */
    public static void giveManual(net.minecraft.world.entity.player.Player p) {
        if (p.level().isClientSide) return;
        net.minecraft.nbt.CompoundTag keep = p.getPersistentData().getCompound(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG);
        if (keep.getBoolean("cataclysmx_manual")) return;
        keep.putBoolean("cataclysmx_manual", true);
        p.getPersistentData().put(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG, keep);
        net.minecraft.world.item.ItemStack book = new net.minecraft.world.item.ItemStack(com.d4v1dx.cataclysm.registry.NuclearRegistry.FIELD_MANUAL.get());
        if (!p.getInventory().add(book)) p.drop(book, false);
        CataclysmMod.LOGGER.info("[cataclysmx] gave {} the Field Manual", p.getName().getString());
    }

    @SubscribeEvent
    public static void onCommands(RegisterCommandsEvent event) {
        CataclysmCommand.register(event.getDispatcher());
    }

    @SubscribeEvent
    public static void onTags(TagsUpdatedEvent event) {
        MaterialRegistry.invalidate();
    }

    @SubscribeEvent
    public static void onServerStarted(ServerStartedEvent event) {
        MaterialRegistry.reloadConfig();
        SelfTest.onServerStarted(event.getServer());
        com.d4v1dx.cataclysm.trailer.TrailerScenes.onServerStarted(event.getServer());
    }

    @SubscribeEvent
    public static void onServerStopping(ServerStoppingEvent event) {
        LightFlashManager.shutdown(event.getServer());
    }

    @SubscribeEvent
    public static void onServerStopped(ServerStoppedEvent event) {
        DestructionScheduler.clear();
        StructuralAnalyzer.clear();
        FireManager.clear();
        com.d4v1dx.cataclysm.strike.StrikeManager.clear();
        com.d4v1dx.cataclysm.missile.NukeManager.clear();
        com.d4v1dx.cataclysm.missile.MissileManager.clear();
        com.d4v1dx.cataclysm.destruction.ServerTasks.clear();
    }

    /** Config reload listener lives on the mod bus. */
    @Mod.EventBusSubscriber(modid = CataclysmMod.MODID, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static final class ModBus {
        private ModBus() {
        }

        @SubscribeEvent
        public static void onConfig(ModConfigEvent event) {
            if (event.getConfig().getSpec() == CataclysmConfig.COMMON_SPEC) MaterialRegistry.reloadConfig();
        }
    }
}
