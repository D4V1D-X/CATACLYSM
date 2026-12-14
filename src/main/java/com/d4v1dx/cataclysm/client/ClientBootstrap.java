package com.d4v1dx.cataclysm.client;

import com.d4v1dx.cataclysm.client.gui.CataclysmConfigScreen;
import com.d4v1dx.cataclysm.client.render.FxAtlas;
import com.d4v1dx.cataclysm.client.render.FxShaders;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraftforge.client.ConfigScreenHandler;
import net.minecraftforge.client.event.RegisterKeyMappingsEvent;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.ModLoadingContext;
import net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent;

/** Client-only initialisation (only ever loaded on the physical client). */
public final class ClientBootstrap {
    public static final KeyMapping OPEN_SETTINGS = new KeyMapping("key.cataclysmx.settings", InputConstants.UNKNOWN.getValue(), "key.categories.cataclysmx");

    private ClientBootstrap() {
    }

    public static void init(IEventBus modBus) {
        modBus.addListener(FxShaders::register);
        modBus.addListener(VanillaSuppression::registerProviders);
        modBus.addListener(ClientBootstrap::onKeys);
        modBus.addListener(ClientBootstrap::onSetup);
        modBus.addListener(ClientBootstrap::onRenderers);
        ModLoadingContext.get().registerExtensionPoint(ConfigScreenHandler.ConfigScreenFactory.class,
                () -> new ConfigScreenHandler.ConfigScreenFactory((mc, parent) -> new CataclysmConfigScreen(parent)));
        MinecraftForge.EVENT_BUS.register(ClientEvents.class);
    }

    private static void onKeys(RegisterKeyMappingsEvent event) {
        event.register(OPEN_SETTINGS);
    }

    private static void onSetup(FMLClientSetupEvent event) {
        FxAtlas.startGeneration();
        FxSettings.refresh();
        event.enqueueWork(() -> {
            net.minecraft.client.gui.screens.MenuScreens.register(
                    com.d4v1dx.cataclysm.registry.ModBlocks.STRIKE_CONTROL_MENU.get(), com.d4v1dx.cataclysm.client.missile.StrikeControlScreen::new);
            net.minecraft.client.gui.screens.MenuScreens.register(com.d4v1dx.cataclysm.registry.NuclearRegistry.GENERATOR_MENU.get(), com.d4v1dx.cataclysm.client.machine.MachineScreen::new);
            net.minecraft.client.gui.screens.MenuScreens.register(com.d4v1dx.cataclysm.registry.NuclearRegistry.CENTRIFUGE_MENU.get(), com.d4v1dx.cataclysm.client.machine.MachineScreen::new);
            net.minecraft.client.gui.screens.MenuScreens.register(com.d4v1dx.cataclysm.registry.NuclearRegistry.REACTOR_MENU.get(), com.d4v1dx.cataclysm.client.machine.MachineScreen::new);
            net.minecraft.client.gui.screens.MenuScreens.register(com.d4v1dx.cataclysm.registry.NuclearRegistry.LARGE_REACTOR_MENU.get(), com.d4v1dx.cataclysm.client.machine.MachineScreen::new);
        });
    }

    private static void onRenderers(net.minecraftforge.client.event.EntityRenderersEvent.RegisterRenderers event) {
        event.registerEntityRenderer(com.d4v1dx.cataclysm.registry.ModBlocks.MISSILE.get(), com.d4v1dx.cataclysm.client.missile.MissileRenderer::new);
        event.registerBlockEntityRenderer(com.d4v1dx.cataclysm.registry.ModBlocks.MISSILE_LAUNCHER_BE.get(), com.d4v1dx.cataclysm.client.missile.LauncherRenderer::new);
        event.registerBlockEntityRenderer(com.d4v1dx.cataclysm.registry.ModBlocks.LAUNCH_PAD_BE.get(), com.d4v1dx.cataclysm.client.missile.LauncherRenderer::new);
        event.registerBlockEntityRenderer(com.d4v1dx.cataclysm.registry.ModBlocks.SILO_BLAST_DOOR_BE.get(), com.d4v1dx.cataclysm.client.bunker.SiloBlastDoorRenderer::new);
        event.registerBlockEntityRenderer(com.d4v1dx.cataclysm.registry.NuclearRegistry.DOOR_BE.get(), com.d4v1dx.cataclysm.client.door.AnimatedDoorRenderer::new);
        event.registerBlockEntityRenderer(com.d4v1dx.cataclysm.registry.NuclearRegistry.LARGE_REACTOR_BE.get(), com.d4v1dx.cataclysm.client.machine.LargeReactorRenderer::new);
        event.registerEntityRenderer(com.d4v1dx.cataclysm.registry.ModBlocks.CARGO_ELEVATOR.get(), com.d4v1dx.cataclysm.client.bunker.CargoElevatorRenderer::new);
    }
}
