package com.d4v1dx.cataclysm.client.fx;

import com.d4v1dx.cataclysm.client.FxSettings;
import com.d4v1dx.cataclysm.client.ScreenEffects;
import com.d4v1dx.cataclysm.client.render.FxShaders;
import com.d4v1dx.cataclysm.client.render.SceneColor;
import com.d4v1dx.cataclysm.client.render.SoftDepth;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import java.util.ArrayList;
import java.util.List;

/**
 * The nuclear flash: a second sun where the bomb hit. A blown-out white star with spikes and god rays that the terrain
 * cuts into, a blinding white-out for the first instant, then the star slowly cools and fades.
 * Follows the real double flash: a first pulse, a short dip, a second longer one.
 */
public final class NukeGlare {
    private static final class Flash {
        final double x, y, z;
        final float strength;
        final java.util.function.DoubleUnaryOperator height;
        int age;

        Flash(double x, double y, double z, float strength, java.util.function.DoubleUnaryOperator height) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.strength = strength;
            this.height = height;
        }
    }

    private static final List<Flash> FLASHES = new ArrayList<>();
    private static final BufferBuilder BUF = new BufferBuilder(256);
    private static final int LIFE = 300;

    private NukeGlare() {
    }

    /** A detonation: strength 1 for a strategic warhead, less for a tactical one; height(t) = fireball centre above ground. */
    public static void add(double x, double y, double z, float strength, java.util.function.DoubleUnaryOperator height) {
        FLASHES.add(new Flash(x, y, z, strength, height));
    }

    public static void clear() {
        FLASHES.clear();
    }

    /** Glare strength over time (ticks): blinding pulse, dip, second pulse, then a long cooling tail. */
    static float glare(float t) {
        float attack = sm(0f, 2.5f, t);
        float dip = (float) Math.exp(-Math.pow((t - 6.0) / 1.8, 2)); // the dip between the two pulses of the double flash
        float tail = (float) (2.6 * Math.exp(-t / 12.0) + 1.6 * Math.exp(-t / 45.0) + 0.5 * Math.exp(-t / 160.0));
        return attack * tail * (1f - 0.3f * dip) * (1f - sm(LIFE * 0.7f, LIFE, t));
    }

    /** White-out over time (ticks): swells in over a tick or two, then fades. */
    static float wash(float t) {
        return sm(0f, 1.5f, t) * (float) (0.85 * Math.exp(-t / 6.0) + 0.2 * Math.exp(-t / 25.0)) * (1f - sm(LIFE * 0.5f, LIFE, t));
    }

    private static float sm(float a, float b, float v) {
        float x = Math.max(0f, Math.min(1f, (v - a) / (b - a)));
        return x * x * (3 - 2 * x);
    }

    public static void tick() {
        FLASHES.removeIf(f -> ++f.age > LIFE);
        if (FLASHES.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        Vec3 look = new Vec3(mc.gameRenderer.getMainCamera().getLookVector());
        float wash = 0f;
        for (Flash f : FLASHES) {
            Vec3 to = new Vec3(f.x - cam.x, f.y + f.height.applyAsDouble(f.age) - cam.y, f.z - cam.z);
            double dist = to.length();
            float facing = (float) Math.max(0, look.dot(to.scale(1 / Math.max(1e-3, dist))));
            float near = (float) Math.max(0.3, Math.min(1.0, 2600.0 / Math.max(1, dist)));
            wash = Math.max(wash, wash(f.age) * f.strength * near * (0.6f + 0.4f * facing));
        }
        ScreenEffects.setNukeWash(Math.min(1f, wash));
    }

    /** What the last frame's flash pass did (self-test diagnostics). */
    private static String state = "idle";
    /** self-test probe: skip the flash pass for a frame */
    public static boolean probeOff;

    public static String debug() {
        return state;
    }

    public static void render(RenderLevelStageEvent event) {
        if (FLASHES.isEmpty() || probeOff) {
            state = probeOff ? "probe off" : "no flash";
            return;
        }
        if (FxShaders.glare == null || !FxSettings.cameraEffects || com.d4v1dx.cataclysm.client.render.DistortionRenderer.shaderPackActive()) {
            state = "off: shader " + (FxShaders.glare != null) + " camera fx " + FxSettings.cameraEffects;
            return;
        }
        int depth;
        try {
            depth = SoftDepth.capture();
        } catch (Throwable t) {
            depth = -1;
        }
        if (depth <= 0) {
            state = "no depth copy";
            return;
        }
        int color;
        try {
            color = SceneColor.capture(4);
        } catch (Throwable t) {
            color = -1;
        }
        if (color <= 0) {
            state = "no colour copy";
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        Vec3 cam = event.getCamera().getPosition();
        float partial = event.getPartialTick();
        // the brightest flash in view drives the glare
        Flash best = null;
        float bestG = 0f;
        float sx = -9f, sy = -9f, sd = 1f;
        for (Flash f : FLASHES) {
            float t = f.age + partial;
            double dist = Math.sqrt((f.x - cam.x) * (f.x - cam.x) + (f.y - cam.y) * (f.y - cam.y) + (f.z - cam.z) * (f.z - cam.z));
            float near = (float) Math.max(0.35, Math.min(1.0, 3000.0 / Math.max(1, dist)));
            float g = glare(t) * f.strength * near;
            if (g > bestG) {
                bestG = g;
                best = f;
            }
        }
        if (best == null || bestG < 0.01f) {
            state = "faded";
            return;
        }
        // into camera space from the camera itself (the pose stack is already unwound at this stage), then the
        // level's projection
        var camera = event.getCamera();
        org.joml.Vector3f fwd = camera.getLookVector(), up = camera.getUpVector(), left = camera.getLeftVector();
        float tx = (float) (best.x - cam.x), ty = (float) (best.y + best.height.applyAsDouble(best.age + partial) - cam.y), tz = (float) (best.z - cam.z);
        float vx = -(tx * left.x() + ty * left.y() + tz * left.z());
        float vy = tx * up.x() + ty * up.y() + tz * up.z();
        float vz = -(tx * fwd.x() + ty * fwd.y() + tz * fwd.z());
        Vector4f v = new Vector4f(vx, vy, vz, 1f);
        new Matrix4f(event.getProjectionMatrix()).transform(v);
        if (v.w <= 0.01f) {
            sx = -9f;
            sy = -9f;
        } else {
            sx = (v.x / v.w) * 0.5f + 0.5f;
            sy = (v.y / v.w) * 0.5f + 0.5f;
            sd = Math.min(1f, (v.z / v.w) * 0.5f + 0.5f);
        }
        state = String.format("drawn: age %d glare %.2f wash %.2f at %.3f,%.3f depth %.5f", best.age, bestG, ScreenEffects.nukeWash(), sx, sy, sd);
        var sh = FxShaders.glare;
        var window = mc.getWindow();
        sh.safeGetUniform("Sun").set(sx, sy);
        sh.safeGetUniform("SunDepth").set(sd);
        sh.safeGetUniform("Aspect").set((float) window.getWidth() / Math.max(1, window.getHeight()));
        sh.safeGetUniform("Glare").set(bestG);
        sh.safeGetUniform("Wash").set(0.8f * ScreenEffects.nukeWash());
        sh.safeGetUniform("Day").set(Math.max(0f, Math.min(1f, (FxEngine.skyBrightness - 0.25f) / 0.5f)));
        sh.safeGetUniform("Time").set((best.age + partial) / 20f);
        float hot = Math.max(0f, 1f - (best.age + partial) / 120f);
        sh.safeGetUniform("Tint").set(1f, 0.82f + 0.15f * hot, 0.62f + 0.33f * hot);
        RenderSystem.setShader(() -> sh);
        // purely additive, set here as well as in the shader's json (Minecraft skips re-applying a blend mode it
        // believes is already active)
        RenderSystem.enableBlend();
        RenderSystem.blendEquation(org.lwjgl.opengl.GL14.GL_FUNC_ADD);
        RenderSystem.blendFuncSeparate(com.mojang.blaze3d.platform.GlStateManager.SourceFactor.ONE, com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE,
                com.mojang.blaze3d.platform.GlStateManager.SourceFactor.ZERO, com.mojang.blaze3d.platform.GlStateManager.DestFactor.ONE);
        RenderSystem.setShaderTexture(0, depth);
        RenderSystem.setShaderTexture(1, color);
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.enableBlend();
        RenderSystem.disableCull();
        try {
            BUF.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
            BUF.vertex(-1, -1, 0).endVertex();
            BUF.vertex(1, -1, 0).endVertex();
            BUF.vertex(1, 1, 0).endVertex();
            BUF.vertex(-1, 1, 0).endVertex();
            BufferUploader.drawWithShader(BUF.end());
        } finally {
            RenderSystem.setShaderTexture(0, 0);
            RenderSystem.setShaderTexture(1, 0);
            for (int unit = 1; unit >= 0; unit--) { // leave nothing of ours bound
                RenderSystem.activeTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0 + unit);
                RenderSystem.bindTexture(0);
                org.lwjgl.opengl.GL11.glBindTexture(org.lwjgl.opengl.GL11.GL_TEXTURE_2D, 0);
            }
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
        }
    }
}
