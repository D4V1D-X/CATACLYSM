package com.d4v1dx.cataclysm;

import com.d4v1dx.cataclysm.config.CataclysmConfig;
import com.d4v1dx.cataclysm.material.MaterialRegistry;
import com.d4v1dx.cataclysm.network.CataclysmNetwork;
import com.d4v1dx.cataclysm.registry.ModSounds;
import com.mojang.logging.LogUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.event.lifecycle.FMLCommonSetupEvent;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import org.slf4j.Logger;

/**
 * CATACLYSM - explosion, destruction and environmental simulation overhaul.
 *
 * <p>Server side: {@code destruction}, {@code fire}, {@code material} packages (authoritative world changes).
 * Client side: {@code client} package (all visuals, audio and camera effects), fed by network packets.</p>
 */
@Mod(CataclysmMod.MODID)
public final class CataclysmMod {
    public static final String MODID = "cataclysmx";
    public static final Logger LOGGER = LogUtils.getLogger();

    public CataclysmMod() {
        IEventBus modBus = FMLJavaModLoadingContext.get().getModEventBus();
        ModSounds.SOUNDS.register(modBus);
        com.d4v1dx.cataclysm.registry.BunkerBlocks.init();
        com.d4v1dx.cataclysm.registry.ModBlocks.BLOCKS.register(modBus);
        com.d4v1dx.cataclysm.registry.ModBlocks.BLOCK_ENTITIES.register(modBus);
        com.d4v1dx.cataclysm.registry.ModBlocks.MENUS.register(modBus);
        com.d4v1dx.cataclysm.registry.ModBlocks.ENTITIES.register(modBus);
        com.d4v1dx.cataclysm.registry.ModItems.ITEMS.register(modBus);
        com.d4v1dx.cataclysm.registry.ModItems.TABS.register(modBus);
        com.d4v1dx.cataclysm.registry.NuclearRegistry.BLOCKS.register(modBus);
        com.d4v1dx.cataclysm.registry.NuclearRegistry.ITEMS.register(modBus);
        com.d4v1dx.cataclysm.registry.NuclearRegistry.BLOCK_ENTITIES.register(modBus);
        com.d4v1dx.cataclysm.registry.NuclearRegistry.MENUS.register(modBus);
        com.d4v1dx.cataclysm.registry.NuclearRegistry.TABS.register(modBus);
        CataclysmConfig.register();
        CataclysmNetwork.register();
        modBus.addListener(this::commonSetup);
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.d4v1dx.cataclysm.client.ClientBootstrap.init(modBus));
    }

    private void commonSetup(FMLCommonSetupEvent event) {
        event.enqueueWork(MaterialRegistry::bootstrap);
    }

    public static ResourceLocation id(String path) {
        return new ResourceLocation(MODID, path);
    }
}
