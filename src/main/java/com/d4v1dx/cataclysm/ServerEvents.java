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
        DestructionScheduler.tick(level);
        StructuralAnalyzer.tick(level);
        LightFlashManager.tick(level);
        FireManager.tick(level);
        BlockDamageManager.get(level).tick(level);
        com.d4v1dx.cataclysm.strike.StrikeManager.tick(level);
        com.d4v1dx.cataclysm.missile.NukeManager.tick(level);
        com.d4v1dx.cataclysm.missile.MissileManager.tick(level);
        com.d4v1dx.cataclysm.destruction.ServerTasks.tick(level);
        SelfTest.tick(level);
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
        SelfTest.onPlayerJoin(event.getEntity());
        com.d4v1dx.cataclysm.trailer.TrailerScenes.onPlayerJoin(event.getEntity());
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
