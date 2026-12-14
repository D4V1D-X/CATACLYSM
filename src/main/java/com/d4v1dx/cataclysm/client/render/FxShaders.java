package com.d4v1dx.cataclysm.client.render;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraftforge.client.event.RegisterShadersEvent;

import java.io.IOException;

/** Custom core shaders (see assets/cataclysmx/shaders/core). */
public final class FxShaders {
    public static ShaderInstance particle;
    public static ShaderInstance distort;
    public static ShaderInstance smoke;
    public static ShaderInstance nuke;
    public static ShaderInstance blast;
    public static ShaderInstance glare;
    public static ShaderInstance shock;

    private FxShaders() {
    }

    public static void register(RegisterShadersEvent event) {
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), CataclysmMod.id("fx_particle"), DefaultVertexFormat.PARTICLE),
                    s -> particle = s);
            event.registerShader(new ShaderInstance(event.getResourceProvider(), CataclysmMod.id("fx_distort"), DefaultVertexFormat.POSITION_TEX),
                    s -> distort = s);
        } catch (IOException e) {
            CataclysmMod.LOGGER.error("CATACLYSM failed to load shaders", e);
        }
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), CataclysmMod.id("fx_smoke"), DefaultVertexFormat.POSITION),
                    sh -> smoke = sh);
        } catch (Throwable t) {
            smoke = null;
            CataclysmMod.LOGGER.error("CATACLYSM volumetric smoke shader unavailable", t);
        }
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), CataclysmMod.id("fx_nuke"), DefaultVertexFormat.POSITION),
                    sh -> nuke = sh);
            com.d4v1dx.cataclysm.client.fx.NukeNoise.prepare();
        } catch (Throwable t) {
            nuke = null;
            CataclysmMod.LOGGER.error("CATACLYSM nuke cloud shader unavailable", t);
        }
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), CataclysmMod.id("fx_blast"), DefaultVertexFormat.POSITION),
                    sh -> blast = sh);
        } catch (Throwable t) {
            blast = null;
            CataclysmMod.LOGGER.error("CATACLYSM fireball shader unavailable", t);
        }
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), CataclysmMod.id("fx_glare"), DefaultVertexFormat.POSITION),
                    sh -> glare = sh);
        } catch (Throwable t) {
            glare = null;
            CataclysmMod.LOGGER.error("CATACLYSM flash shader unavailable", t);
        }
        try {
            event.registerShader(new ShaderInstance(event.getResourceProvider(), CataclysmMod.id("fx_shock"), DefaultVertexFormat.POSITION),
                    sh -> shock = sh);
        } catch (Throwable t) {
            shock = null;
            CataclysmMod.LOGGER.error("CATACLYSM shock front shader unavailable", t);
        }
    }
}
