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
            GunClient.preTick();
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        while (ClientBootstrap.OPEN_SETTINGS.consumeClick()) {
            mc.setScreen(new CataclysmConfigScreen(mc.screen));
        }
        if (mc.level == null) return;
        GunClient.tick();
        BodyCam.tick();
        ClientSelfTest.tick();
        if (mc.isPaused()) return;
        StrikeHud.tick();
        if (ClientSelfTest.frozen()) return;
        FxEngine.INSTANCE.tick();
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent event) {
        if (event.phase == TickEvent.Phase.START) {
            GunClient.frame();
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
            try {
                com.d4v1dx.cataclysm.client.fx.NukeGlare.render(event);
            } catch (Throwable t) {
                com.d4v1dx.cataclysm.CataclysmMod.LOGGER.error("CATACLYSM flash render failed", t);
            }
            com.d4v1dx.cataclysm.client.render.BodyCamPost.probeWorld();
        }
    }

    @SubscribeEvent
    public static void onRenderHand(net.minecraftforge.client.event.RenderHandEvent event) {
        com.d4v1dx.cataclysm.client.fps.FpsRenderer.onRenderHand(event);
    }

    @SubscribeEvent
    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles event) {
        ScreenEffects.onCameraAngles(event);
        BodyCam.onCameraAngles(event);
    }

    @SubscribeEvent
    public static void onFov(ViewportEvent.ComputeFov event) {
        ScreenEffects.onFov(event);
        BodyCam.onFov(event);
        GunClient.onFov(event);
        if (event.usedConfiguredFov()) worldFov = event.getFOV();
        else handFov = event.getFOV();
    }

    private static int guiDebug;

    /** last field of view used for the world and for the first-person hand (they differ with bodycam / zoom) */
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
    public static void onInteraction(net.minecraftforge.client.event.InputEvent.InteractionKeyMappingTriggered event) {
        GunClient.onInteraction(event);
    }

    @SubscribeEvent
    public static void onMovementInput(net.minecraftforge.client.event.MovementInputUpdateEvent event) {
        GunClient.onMovementInput(event);
    }

    @SubscribeEvent
    public static void onOverlay(net.minecraftforge.client.event.RenderGuiOverlayEvent.Pre event) {
        GunClient.onOverlay(event);
    }

    @SubscribeEvent
    public static void onGuiPre(RenderGuiEvent.Pre event) {
        com.d4v1dx.cataclysm.client.render.DistortionRenderer.draw();
        com.d4v1dx.cataclysm.client.render.BodyCamPost.render();
    }

    @SubscribeEvent
    public static void onGui(RenderGuiEvent.Post event) {
        if (com.d4v1dx.cataclysm.selftest.SelfTest.ENABLED && com.d4v1dx.cataclysm.client.render.BodyCamPost.active() && (++guiDebug % 20 == 0) && guiDebug < 400) {
            var mt = Minecraft.getInstance().getMainRenderTarget();
            com.d4v1dx.cataclysm.CataclysmMod.LOGGER.info("[cataclysmx selftest] gui-post pixel {}", com.d4v1dx.cataclysm.client.render.BodyCamPost.pixel(mt.frameBufferId, mt.width / 2, mt.height / 2));
            mt.bindWrite(false);
        }
        ScreenEffects.onGui(event);
        BodyCam.render(event);
        StrikeHud.render(event);
        GunClient.renderHud(event);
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
