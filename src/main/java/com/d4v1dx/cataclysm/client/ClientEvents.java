package com.d4v1dx.cataclysm.client;

import com.d4v1dx.cataclysm.client.fx.FastRand;
import com.d4v1dx.cataclysm.client.fx.FxEngine;
import com.d4v1dx.cataclysm.client.fx.Particles;
import com.d4v1dx.cataclysm.client.gui.CataclysmConfigScreen;
import com.d4v1dx.cataclysm.client.render.DistortionRenderer;
import com.d4v1dx.cataclysm.client.render.FxAtlas;
import com.d4v1dx.cataclysm.client.sound.FxSounds;
import com.mojang.brigadier.Command;
import net.minecraft.client.Minecraft;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.client.event.sound.PlaySoundEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;

/** Forge-bus client events. */
public final class ClientEvents {
    private static final FastRand RAND = new FastRand(0xC11E47L);

    private ClientEvents() {
    }

    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        while (ClientBootstrap.OPEN_SETTINGS.consumeClick()) {
            mc.setScreen(new CataclysmConfigScreen(mc.screen));
        }
        if (mc.level == null) return;
        ClientSelfTest.tick();
        if (mc.isPaused()) return;
        StrikeHud.tick();
        if (ClientSelfTest.frozen()) return;
        FxEngine.INSTANCE.tick();
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            ClientSelfTest.beforeFrame();
        }
        if (event.phase == TickEvent.Phase.END) ClientSelfTest.onFrame();
    }

    @SubscribeEvent
    public static void onRenderStage(RenderLevelStageEvent event) {
        RenderLevelStageEvent.Stage stage = event.getStage();
        if (stage == RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS) {
            FxEngine.INSTANCE.renderSolids(event);
        } else if (stage == RenderLevelStageEvent.Stage.AFTER_PARTICLES) {
            FxEngine.INSTANCE.renderParticles(event);
        } else if (stage == RenderLevelStageEvent.Stage.AFTER_LEVEL) {
            DistortionRenderer.render(event, FxEngine.INSTANCE);
            FrameTrace.mark("pre-shock");
            try {
                com.d4v1dx.cataclysm.client.fx.ShockRefraction.render(event);
            } catch (Throwable t) {
                com.d4v1dx.cataclysm.CataclysmMod.LOGGER.error("CATACLYSM shock front render failed", t);
            }
            FrameTrace.mark("shock");
            try {
                com.d4v1dx.cataclysm.client.fx.NukeGlare.render(event);
            } catch (Throwable t) {
                com.d4v1dx.cataclysm.CataclysmMod.LOGGER.error("CATACLYSM flash render failed", t);
            }
            FrameTrace.mark("flash");
            resyncBlend();
        }
    }

    @SubscribeEvent
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        ScreenEffects.onCameraAngles(event);
    }

    @SubscribeEvent
    public static void onFov(ViewportEvent.ComputeFov event) {
        ScreenEffects.onFov(event);
        if (event.usedConfiguredFov()) worldFov = event.getFOV();
        else handFov = event.getFOV();
    }

    private static int guiDebug;

    /** last field of view used for the world and for the first-person hand (they differ with zoom) */
    public static double worldFov = 70, handFov = 70;

    @SubscribeEvent
    public static void onFog(ViewportEvent.RenderFog event) {
        ScreenEffects.onFog(event);
    }

    @SubscribeEvent
    public static void onFogColor(ViewportEvent.ComputeFogColor event) {
        ScreenEffects.onFogColor(event);
    }

    @SubscribeEvent
    public static void onGuiPre(RenderGuiEvent.Pre event) {
        FrameTrace.mark("gui-pre");
        com.d4v1dx.cataclysm.client.render.DistortionRenderer.draw();
        resyncBlend();
    }

    /**
     * Minecraft remembers the last shader blend mode it applied and skips re-applying one it thinks is active. Our
     * passes change the blend state directly, so the remembered mode can disagree with the real one; the HUD's
     * vignette then draws with blending off and paints the whole picture black. Put both back in step: an opaque
     * mode remembered, blending off, the default function, exactly what the HUD expects to start from.
     */
    public static void resyncBlend() {
        new com.mojang.blaze3d.shaders.BlendMode().apply();
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
    }

    @SubscribeEvent
    public static void onGui(RenderGuiEvent.Post event) {
        ScreenEffects.onGui(event);
        StrikeHud.render(event);
        FrameTrace.end();
    }

    @SubscribeEvent
    public static void onSound(PlaySoundEvent event) {
        VanillaSuppression.onSound(event);
        if (com.d4v1dx.cataclysm.config.CataclysmConfig.getB(com.d4v1dx.cataclysm.config.CataclysmConfig.CLIENT.customFootsteps)) Footsteps.onSound(event);
    }

    @SubscribeEvent
    public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
        FxEngine.INSTANCE.clear();
        StrikeHud.clear();
    }

    /** Collapsing blocks (and any falling block) throw up dust where they land. */
    @SubscribeEvent
    public static void onEntityLeave(EntityLeaveLevelEvent event) {
        if (!event.getLevel().isClientSide() || !(event.getEntity() instanceof FallingBlockEntity fb)) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.gameRenderer == null) return;
        if (fb.position().distanceToSqr(mc.gameRenderer.getMainCamera().getPosition()) > 96 * 96) return;
        BlockState state = fb.getBlockState();
        int col = state.getMapColor(mc.level, fb.blockPosition()).col;
        float r = ((col >> 16) & 0xFF) / 255f * 0.7f + 0.22f, g = ((col >> 8) & 0xFF) / 255f * 0.7f + 0.2f, b = (col & 0xFF) / 255f * 0.7f + 0.18f;
        Particles p = FxEngine.INSTANCE.particles;
        for (int i = 0; i < 3; i++) {
            int j = p.spawn(Particles.DUST, fb.getX() + RAND.s() * 0.5, fb.getY() + 0.3, fb.getZ() + RAND.s() * 0.5,
                    RAND.s() * 0.08f, 0.02f + RAND.f() * 0.03f, RAND.s() * 0.08f, 50 + RAND.f() * 50, 0.6f, 2.4f,
                    FxAtlas.DUST + RAND.nextInt(FxAtlas.DUST_COUNT), 0.4f);
            if (j >= 0) p.color(j, r, g, b, 0.5f);
        }
        FxSounds.debrisImpact((byte) 0, fb.getX(), fb.getY(), fb.getZ(), 0.6f, 0.8f);
    }

    @SubscribeEvent
    public static void onClientCommands(RegisterClientCommandsEvent event) {
        event.getDispatcher().register(Commands.literal("cataclysmfx")
                .then(Commands.literal("stats").executes(ctx -> {
                    ctx.getSource().sendSystemMessage(Component.literal(FxEngine.INSTANCE.stats()));
                    return Command.SINGLE_SUCCESS;
                }))
                .then(Commands.literal("clear").executes(ctx -> {
                    FxEngine.INSTANCE.clear();
                    ctx.getSource().sendSystemMessage(Component.literal("CATACLYSM effects cleared"));
                    return Command.SINGLE_SUCCESS;
                }))
                .then(Commands.literal("settings").executes(ctx -> {
                    Minecraft mc = Minecraft.getInstance();
                    mc.tell(() -> mc.setScreen(new CataclysmConfigScreen(null)));
                    return Command.SINGLE_SUCCESS;
                })));
    }
}
