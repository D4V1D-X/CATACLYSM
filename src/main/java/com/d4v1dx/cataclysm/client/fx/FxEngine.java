package com.d4v1dx.cataclysm.client.fx;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.client.FxSettings;
import com.d4v1dx.cataclysm.client.ScreenEffects;
import com.d4v1dx.cataclysm.client.VanillaSuppression;
import com.d4v1dx.cataclysm.client.render.FxAtlas;
import com.d4v1dx.cataclysm.client.render.FxShaders;
import com.d4v1dx.cataclysm.client.sound.FxSounds;
import com.d4v1dx.cataclysm.network.EnvFxPacket;
import com.d4v1dx.cataclysm.network.ExplosionFxPacket;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/** Owns and drives every client-side effect system. */
public final class FxEngine {
    public static final FxEngine INSTANCE = new FxEngine();
    public static float skyBrightness = 1f;

    public final Particles particles = new Particles();
    public final Debris debris = new Debris();
    public final Decals decals = new Decals();
    public final FireEffects fire = new FireEffects();
    public final Shockwaves waves = new Shockwaves();
    public final LightSources lights = new LightSources();
    public final List<ExplosionEffect> effects = new ArrayList<>();
    public final List<FxEffect> extras = new ArrayList<>();
    /** raised while a nuclear cloud is up: more particles, drawn much further away */
    public static int budgetBoost;
    public static float viewBoost;

    private final BufferBuilder particleBuffer = new BufferBuilder(1 << 20);
    private final BufferBuilder solidBuffer = new BufferBuilder(1 << 19);
    private final FastRand rand = new FastRand(0xE11E);
    private float time;
    private int smokeCheck;
    private final float[] smokeColor = new float[3];

    private FxEngine() {
    }

    /** self test: draw the smoke volumes without the sprite particles */
    public static boolean debugHideParticles;

    public void clear() {
        particles.clear();
        debris.clear();
        decals.clear();
        fire.clear();
        waves.clear();
        lights.clear();
        effects.clear();
        extras.clear();
        NukeEffect.restoreVanillaClouds();
        NukeRenderer.clear();
        BlastRenderer.clear();
        NukeGlare.clear();
        budgetBoost = 0;
        viewBoost = 0f;
        com.d4v1dx.cataclysm.client.smoke.SmokeSystem.INSTANCE.clear();
        ScreenEffects.reset();
    }

    public String stats() {
        return String.format("CATACLYSM fx: %d particles (limit %d), %d debris, %d decals, %d fire sites, %d active explosions, %d smoke volumes %s",
                particles.n, particles.limit(), debris.n, decals.n, fire.count(), effects.size(),
                com.d4v1dx.cataclysm.client.smoke.SmokeSystem.INSTANCE.count(), com.d4v1dx.cataclysm.client.smoke.SmokeSystem.INSTANCE.stats());
    }

    // ------------------------------------------------------------------ packets

    public void onExplosion(ExplosionFxPacket pkt) {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        VanillaSuppression.register(pkt.x, pkt.y, pkt.z, level.getGameTime());
        Camera cam = mc.gameRenderer.getMainCamera();
        // a nuke's own ground-zero explosion: the nuclear effect draws the fireball, cloud and smoke itself, so this
        // one only throws debris and leaves scorch marks (no second fireball, column, soot or smoke volume)
        boolean nuclear = false, buried = false;
        for (FxEffect e : extras) {
            if (e instanceof NukeEffect n && n.covers(pkt.x, pkt.y, pkt.z)) {
                nuclear = true;
                break;
            }
        }
        // a smaller blast going off inside a nuke's fireball or dust surge (a mixed salvo): the dust swallows it whole
        if (!nuclear) for (FxEffect e : extras) {
            if (e instanceof NukeEffect n && n.engulfs(pkt.x, pkt.y, pkt.z)) {
                nuclear = buried = true;
                break;
            }
        }
        try {
            particles.mute = nuclear;
            ExplosionEffect fx = new ExplosionEffect(this, level, pkt, cam.getPosition(), cam.getLookVector());
            fx.quiet = nuclear;
            if (buried) fx.bury();
            effects.add(fx);
        } catch (Throwable t) {
            CataclysmMod.LOGGER.error("CATACLYSM failed to start explosion effect", t);
        } finally {
            particles.mute = false;
        }
        if (effects.size() > 64) effects.remove(0);
        if (!nuclear) com.d4v1dx.cataclysm.client.smoke.SmokeSystem.INSTANCE.onExplosion(pkt);
    }

    /** Film use: a visual-only cloud, started at a given age. */
    public NukeEffect spawnNuke(com.d4v1dx.cataclysm.network.NukeFxPacket pkt, int age) {
        NukeEffect n = new NukeEffect(pkt).preAge(age);
        extras.add(n);
        return n;
    }

    /** Film use: every cloud gone. */
    public void clearNukes() {
        for (java.util.Iterator<FxEffect> it = extras.iterator(); it.hasNext(); ) {
            FxEffect e = it.next();
            if (e instanceof NukeEffect n) {
                n.discard();
                it.remove();
            }
        }
    }

    public void onNuke(com.d4v1dx.cataclysm.network.NukeFxPacket pkt) {
        if (Minecraft.getInstance().level == null) return;
        extras.add(new NukeEffect(pkt));
        if (extras.size() > 6) {
            FxEffect old = extras.remove(0);
            if (old instanceof NukeEffect n) n.discard();
        }
    }

    public void onEnvironment(EnvFxPacket pkt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        for (int i = 0; i < pkt.kinds.length; i++) {
            BlockPos p = BlockPos.of(pkt.positions[i]);
            double x = p.getX() + 0.5, y = p.getY() + 0.2, z = p.getZ() + 0.5;
            switch (pkt.kinds[i]) {
                case EnvFxPacket.STEAM -> {
                    for (int k = 0; k < 3; k++) {
                        int j = particles.spawn(Particles.STEAM, x + rand.s() * 0.4, y + 0.6, z + rand.s() * 0.4, rand.s() * 0.02f, 0.06f + rand.f() * 0.05f,
                                rand.s() * 0.02f, 40 + rand.f() * 40, 0.6f, 2.2f, FxAtlas.SMOKE + rand.nextInt(FxAtlas.SMOKE_COUNT), 0.4f);
                        if (j >= 0) particles.color(j, 0.95f, 0.96f, 1f, 0.5f);
                    }
                    if (rand.chance(0.3f)) FxSounds.steam(x, y, z);
                }
                case EnvFxPacket.EXTINGUISH -> {
                    int j = particles.spawn(Particles.SMOKE, x, y + 0.3, z, rand.s() * 0.01f, 0.04f, rand.s() * 0.01f, 60 + rand.f() * 40,
                            0.4f, 1.8f, FxAtlas.SMOKE + rand.nextInt(FxAtlas.SMOKE_COUNT), 0.3f);
                    if (j >= 0) particles.color(j, 0.3f, 0.29f, 0.28f, 0.5f);
                }
                default -> { // IGNITE flare-up
                    for (int k = 0; k < 3; k++) {
                        int j = particles.spawn(Particles.FIRE, x + rand.s() * 0.3, y + 0.3, z + rand.s() * 0.3, 0f, 0.05f, 0f, 10 + rand.f() * 8,
                                0.5f, 1.2f, FxAtlas.FIRE + rand.nextInt(FxAtlas.FIRE_COUNT), 0.4f);
                        if (j >= 0) particles.heat[j] = 0.9f;
                    }
                }
            }
        }
    }

    // ------------------------------------------------------------------ tick

    public void tick() {
        Minecraft mc = Minecraft.getInstance();
        ClientLevel level = mc.level;
        if (level == null) return;
        FxSettings.refresh();
        FxSounds.tick();
        Wind.tick(level);
        com.d4v1dx.cataclysm.client.smoke.SmokeSystem.INSTANCE.tick(level);
        skyBrightness = level.getSkyDarken(1.0f);
        time += 1f;
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();

        Iterator<ExplosionEffect> it = effects.iterator();
        while (it.hasNext()) {
            ExplosionEffect e = it.next();
            boolean alive;
            try {
                particles.mute = e.quiet;
                alive = e.tick(level);
            } catch (Throwable t) {
                CataclysmMod.LOGGER.error("CATACLYSM explosion effect failed", t);
                alive = false;
            } finally {
                particles.mute = false;
            }
            if (!alive) it.remove();
        }
        int boost = 0;
        float view = 0f;
        Iterator<FxEffect> xit = extras.iterator();
        while (xit.hasNext()) {
            FxEffect e = xit.next();
            boolean alive;
            try {
                alive = e.tick(level);
            } catch (Throwable t) {
                CataclysmMod.LOGGER.error("CATACLYSM effect failed", t);
                alive = false;
            }
            if (!alive) {
                xit.remove();
                if (e instanceof NukeEffect n) n.discard();
            }
            else {
                boost += e.particleBudget();
                view = Math.max(view, e.viewDistance());
            }
        }
        budgetBoost = Math.min(20000, boost);
        viewBoost = view;
        float hit = waves.tick(cam.x, cam.y, cam.z);
        if (hit > 0f) ScreenEffects.onShockArrival(hit);
        particles.tick(level, cam.x, cam.y, cam.z, time, waves);
        debris.tick(level, particles, cam.x, cam.y, cam.z);
        decals.tick(level);
        fire.tick(level, particles, cam.x, cam.y, cam.z);

        if (++smokeCheck % 3 == 0 && FxSettings.cameraEffects) {
            float dens = particles.densityAt(cam.x, cam.y, cam.z, smokeColor);
            ScreenEffects.setSmoke(dens, smokeColor);
        }
        ScreenEffects.tick();
        NukeGlare.tick();
    }

    // ------------------------------------------------------------------ world helpers

    /** True when the point lies inside a block's collision box. */
    public static boolean solid(ClientLevel level, BlockPos.MutableBlockPos m, double x, double y, double z) {
        m.set(x, y, z);
        BlockState s = level.getBlockState(m);
        if (s.isAir()) return false;
        VoxelShape shape = s.getCollisionShape(level, m);
        if (shape.isEmpty()) return false;
        if (shape == Shapes.block()) return true;
        AABB bb = shape.bounds();
        double lx = x - m.getX(), ly = y - m.getY(), lz = z - m.getZ();
        return lx >= bb.minX && lx <= bb.maxX && ly >= bb.minY && ly <= bb.maxY && lz >= bb.minZ && lz <= bb.maxZ;
    }

    /** Perceived brightness (0.07..1) of the light at a position. */
    public static float brightness(ClientLevel level, BlockPos pos, float sky) {
        int packed = LevelRenderer.getLightColor(level, pos);
        float bl = LightTexture.block(packed) / 15f;
        float sl = LightTexture.sky(packed) / 15f;
        float v = Math.max(bl * 0.95f, sl * sky);
        return 0.07f + 0.93f * (float) Math.pow(v, 1.25);
    }

    // ------------------------------------------------------------------ rendering

    private void beginWorldSpace(PoseStack pose) {
        PoseStack mv = RenderSystem.getModelViewStack();
        mv.pushPose();
        mv.mulPoseMatrix(pose.last().pose());
        RenderSystem.applyModelViewMatrix();
    }

    private void endWorldSpace() {
        RenderSystem.getModelViewStack().popPose();
        RenderSystem.applyModelViewMatrix();
    }

    /** Debris (opaque boxes) and scorch decals, drawn after the cutout terrain. */
    public void renderSolids(RenderLevelStageEvent event) {
        if (debris.n == 0 && decals.n == 0) return;
        Camera camera = event.getCamera();
        Vec3 cp = camera.getPosition();
        float partial = event.getPartialTick();
        Minecraft mc = Minecraft.getInstance();
        float maxDist = Math.max(Math.max(64f, FxSettings.simDistance * 2.5f), viewBoost);
        beginWorldSpace(event.getPoseStack());
        try {
            if (debris.n > 0) {
                solidBuffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR_TEX_LIGHTMAP);
                int q = debris.render(solidBuffer, cp.x, cp.y, cp.z, partial, lights, maxDist);
                BufferBuilder.RenderedBuffer rb = solidBuffer.end();
                if (q > 0) {
                    RenderSystem.setShader(GameRenderer::getPositionColorTexLightmapShader);
                    RenderSystem.setShaderTexture(0, TextureAtlas.LOCATION_BLOCKS);
                    mc.gameRenderer.lightTexture().turnOnLightLayer();
                    RenderSystem.disableBlend();
                    RenderSystem.enableDepthTest();
                    RenderSystem.depthMask(true);
                    RenderSystem.disableCull();
                    BufferUploader.drawWithShader(rb);
                    mc.gameRenderer.lightTexture().turnOffLightLayer();
                } else {
                    rb.release();
                }
            }
            if (decals.n > 0 && FxShaders.particle != null && FxAtlas.ensureUploaded()) {
                particleBuffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
                int q = decals.render(particleBuffer, cp.x, cp.y, cp.z, mc.level.getGameTime(), partial, maxDist);
                BufferBuilder.RenderedBuffer rb = particleBuffer.end();
                if (q > 0) {
                    setupFxState();
                    setSoft(false);
                    RenderSystem.enablePolygonOffset();
                    RenderSystem.polygonOffset(-2f, -6f);
                    BufferUploader.drawWithShader(rb);
                    RenderSystem.polygonOffset(0f, 0f);
                    RenderSystem.disablePolygonOffset();
                } else {
                    rb.release();
                }
            }
        } finally {
            restoreState();
            endWorldSpace();
        }
    }

    /** All particles in one sorted, premultiplied-alpha pass. */
    public void renderParticles(RenderLevelStageEvent event) {
        // our passes set blend state directly: leave Minecraft's remembered blend mode exactly as we found it
        com.d4v1dx.cataclysm.client.render.BlendGuard.save();
        try {
            renderParticles0(event);
        } finally {
            com.d4v1dx.cataclysm.client.render.BlendGuard.restore();
        }
    }

    private void renderParticles0(RenderLevelStageEvent event) {
        float partial = event.getPartialTick();
        lights.clear();
        for (ExplosionEffect e : effects) e.contributeLight(lights, partial);
        for (FxEffect e : extras) e.contributeLight(lights, partial);
        com.d4v1dx.cataclysm.client.missile.MissileClient.contributeLights(lights, partial);
        com.d4v1dx.cataclysm.client.FrameTrace.begin();
        com.d4v1dx.cataclysm.client.FrameTrace.mark("pre-cloud");
        try {
            NukeRenderer.render(event);
        } catch (Throwable t) {
            CataclysmMod.LOGGER.error("CATACLYSM nuke cloud render failed", t);
        }
        com.d4v1dx.cataclysm.client.FrameTrace.mark("cloud");
        try {
            BlastRenderer.render(event);
        } catch (Throwable t) {
            CataclysmMod.LOGGER.error("CATACLYSM fireball render failed", t);
        }
        try {
            com.d4v1dx.cataclysm.client.smoke.SmokeSystem.INSTANCE.render(event);
        } catch (Throwable t) {
            CataclysmMod.LOGGER.error("CATACLYSM smoke render failed", t);
        }
        if (particles.n == 0 || debugHideParticles) return;
        if (FxShaders.particle == null || !FxAtlas.ensureUploaded()) return;
        Camera camera = event.getCamera();
        Vec3 cp = camera.getPosition();
        FxLight.update(Minecraft.getInstance().level, cp, partial);
        Vector3f right = new Vector3f(1f, 0f, 0f).rotate(camera.rotation());
        Vector3f up = new Vector3f(0f, 1f, 0f).rotate(camera.rotation());
        Vector3f fwd = camera.getLookVector();
        float maxDist = Math.max(Math.max(64f, FxSettings.simDistance * 2.5f), viewBoost);
        beginWorldSpace(event.getPoseStack());
        try {
            particleBuffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.PARTICLE);
            int q = particles.render(particleBuffer, cp.x, cp.y, cp.z, right, up, fwd, partial, lights, maxDist);
            BufferBuilder.RenderedBuffer rb = particleBuffer.end();
            if (q > 0) {
                setupFxState();
                setSoft(true);
                // a nuclear cloud towers far beyond the terrain fog: push the fog out for the effects pass
                float fs = RenderSystem.getShaderFogStart(), fe = RenderSystem.getShaderFogEnd();
                if (viewBoost > 0f) {
                    RenderSystem.setShaderFogStart(Math.max(fs, viewBoost * 0.6f));
                    RenderSystem.setShaderFogEnd(Math.max(fe, viewBoost * 1.2f));
                }
                BufferUploader.drawWithShader(rb);
                RenderSystem.setShaderFogStart(fs);
                RenderSystem.setShaderFogEnd(fe);
            } else {
                rb.release();
            }
        } finally {
            restoreState();
            endWorldSpace();
        }
    }

    /** Soft particles: fade sprites where they meet terrain, using a copy of the scene depth. */
    private static void setSoft(boolean wanted) {
        var sh = FxShaders.particle;
        int tex = -1;
        if (wanted && !com.d4v1dx.cataclysm.client.render.DistortionRenderer.shaderPackActive()) {
            try {
                tex = com.d4v1dx.cataclysm.client.render.SoftDepth.capture();
            } catch (Throwable t) {
                tex = -1;
            }
        }
        float far = Minecraft.getInstance().gameRenderer.getDepthFar();
        sh.safeGetUniform("SoftParams").set(0.05f, far, 1.4f, tex > 0 ? 1f : 0f);
        sh.safeGetUniform("DepthSize").set((float) com.d4v1dx.cataclysm.client.render.SoftDepth.width(),
                (float) com.d4v1dx.cataclysm.client.render.SoftDepth.height());
        if (tex > 0) RenderSystem.setShaderTexture(1, tex);
    }

    private static void setupFxState() {
        RenderSystem.setShader(() -> FxShaders.particle);
        RenderSystem.setShaderTexture(0, FxAtlas.LOCATION);
        RenderSystem.enableBlend();
        RenderSystem.blendFuncSeparate(GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA,
                GlStateManager.SourceFactor.ONE, GlStateManager.DestFactor.ONE_MINUS_SRC_ALPHA);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
    }

    private static void restoreState() {
        RenderSystem.depthMask(true);
        RenderSystem.defaultBlendFunc();
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
    }
}
