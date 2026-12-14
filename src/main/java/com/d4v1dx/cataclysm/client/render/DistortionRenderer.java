package com.d4v1dx.cataclysm.client.render;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.client.FxSettings;
import com.d4v1dx.cataclysm.client.fx.ExplosionEffect;
import com.d4v1dx.cataclysm.client.fx.FxEngine;
import com.d4v1dx.cataclysm.client.fx.Shockwaves;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.fml.ModList;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * Screen-space refraction of the strongest visible shock front, plus heat shimmer above a fresh fireball.
 * The frame is copied into a texture with a framebuffer blit and redrawn through fx_distort.fsh.
 * Disabled while an Oculus/Iris shader pack is active (those pipelines own the framebuffers).
 */
public final class DistortionRenderer {
    private static TextureTarget copy;
    private static final BufferBuilder BUFFER = new BufferBuilder(256);
    private static Boolean irisPresent;
    private static java.lang.reflect.Method irisInUse;
    private static Object irisApi;
    private static float clock;

    private DistortionRenderer() {
    }

    public static boolean shaderPackActive() {
        if (irisPresent == null) {
            irisPresent = ModList.get().isLoaded("oculus") || ModList.get().isLoaded("iris");
            if (irisPresent) {
                try {
                    Class<?> api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                    irisApi = api.getMethod("getInstance").invoke(null);
                    irisInUse = api.getMethod("isShaderPackInUse");
                } catch (Throwable t) {
                    CataclysmMod.LOGGER.info("CATACLYSM: Iris API not found, heat distortion disabled while Oculus is installed");
                }
            }
        }
        if (!irisPresent) return false;
        if (irisInUse == null) return true;
        try {
            return (Boolean) irisInUse.invoke(irisApi);
        } catch (Throwable t) {
            return true;
        }
    }

    public static String debug = "idle";

    /**
     * Switched off: the redraw samples one texel for the whole screen on some setups and blacks the picture out
     * (the cause of the black screen after nukes). The shock front still shows through the dust ring and the shake.
     */
    public static final boolean ENABLED = false;

    public static void render(RenderLevelStageEvent event, FxEngine engine) {
        debug = "off";
        if (!ENABLED || !FxSettings.distortion || FxShaders.distort == null) return;
        Shockwaves w = engine.waves;
        ExplosionEffect hot = null;
        float hotHeat = 0f;
        for (ExplosionEffect e : engine.effects) {
            float h = e.heat();
            if (h > hotHeat) {
                hotHeat = h;
                hot = e;
            }
        }
        float fisheye = com.d4v1dx.cataclysm.client.BodyCam.fisheye();
        if (w.count == 0 && hot == null && fisheye <= 0f) return;
        if (shaderPackActive()) return;

        Minecraft mc = Minecraft.getInstance();
        Vec3 cam = event.getCamera().getPosition();
        // camera space from the camera's own axes: the pose stack is already unwound at this stage
        var camera = event.getCamera();
        org.joml.Vector3f fw = camera.getLookVector(), upv = camera.getUpVector(), lf = camera.getLeftVector();
        Matrix4f view = new Matrix4f(
                -lf.x(), upv.x(), -fw.x(), 0f,
                -lf.y(), upv.y(), -fw.y(), 0f,
                -lf.z(), upv.z(), -fw.z(), 0f,
                0f, 0f, 0f, 1f);
        Matrix4f proj = event.getProjectionMatrix();
        float m11 = proj.m11();
        RenderTarget main = mc.getMainRenderTarget();
        float aspect = main.width / (float) Math.max(1, main.height);

        // strongest visible wave
        float bestStrength = 0f, cx = 0.5f, cy = 0.5f, radius = 0f, thick = 0.05f;
        Vector4f v = new Vector4f();
        for (int i = 0; i < w.count; i++) {
            float life = 1f - w.radius[i] / w.maxRadius[i];
            float s = Math.min(1f, w.power[i] / 6f + 0.25f) * life * life;
            if (s < 0.02f || !project(view, proj, w.x[i] - cam.x, w.y[i] - cam.y, w.z[i] - cam.z, v)) continue;
            if (s > bestStrength) {
                bestStrength = s;
                cx = v.x();
                cy = v.y();
                radius = w.radius[i] * m11 / v.w() * 0.5f;
                thick = Math.max(0.008f, radius * 0.22f + 0.006f);
            }
        }
        float haze = 0f, hx = 0.5f, hy = 0.5f, hr = 0.1f;
        if (hot != null && hotHeat > 0.02f && project(view, proj, hot.heatX() - cam.x, hot.heatY() - cam.y, hot.heatZ() - cam.z, v)) {
            haze = hotHeat;
            hx = v.x();
            hy = v.y();
            hr = Math.max(0.03f, hot.heatRadius() * m11 / v.w() * 0.5f);
        }
        if (bestStrength < 0.02f && haze < 0.02f && fisheye <= 0f) return;
        if (radius > 3f) bestStrength = 0f;

        // remember what to draw; the pass itself runs just before the HUD (see draw), the same way as the bodycam
        // lens, with nothing of ours left bound afterwards
        clock += 0.05f;
        pending = new float[]{cx, cy, radius, thick, bestStrength * 0.9f, aspect, clock, haze, hx, hy, hr, fisheye};
        debug = String.format("queued: centre %.3f,%.3f radius %.3f thick %.3f strength %.3f haze %.3f at %.3f,%.3f r %.3f fisheye %.2f", cx, cy, radius, thick,
                bestStrength * 0.9f, haze, hx, hy, hr, fisheye);
    }

    private static float[] pending;

    /** Copies the finished world image and draws it back through the refraction shader. Called before the HUD. */
    public static void draw() {
        float[] p = pending;
        pending = null;
        if (!ENABLED || p == null || FxShaders.distort == null || !FxSettings.distortion) return;
        for (float f : p) if (!Float.isFinite(f)) return;
        Minecraft mc = Minecraft.getInstance();
        RenderTarget main = mc.getMainRenderTarget();
        int width = main.width, height = main.height;
        if (copy == null || copy.width != width || copy.height != height) {
            if (copy != null) copy.destroyBuffers();
            copy = new TextureTarget(width, height, false, Minecraft.ON_OSX);
            copy.setFilterMode(GL11.GL_LINEAR);
        }
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, copy.frameBufferId);
        GlStateManager._glBlitFrameBuffer(0, 0, width, height, 0, 0, width, height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        main.bindWrite(true);

        ShaderInstance sh = FxShaders.distort;
        sh.safeGetUniform("Center").set(p[0], p[1]);
        sh.safeGetUniform("Radius").set(p[2]);
        sh.safeGetUniform("Thickness").set(p[3]);
        sh.safeGetUniform("Strength").set(p[4]);
        sh.safeGetUniform("Aspect").set(p[5]);
        sh.safeGetUniform("Time").set(p[6]);
        sh.safeGetUniform("Haze").set(p[7]);
        sh.safeGetUniform("HazeCenter").set(p[8], p[9]);
        sh.safeGetUniform("HazeRadius").set(p[10]);
        sh.safeGetUniform("Fisheye").set(p[11]);

        RenderSystem.setShader(() -> sh);
        RenderSystem.setShaderTexture(0, copy.getColorTextureId());
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableBlend();
        RenderSystem.disableCull();
        BUFFER.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
        BUFFER.vertex(0, 0, 0).uv(0, 0).endVertex();
        BUFFER.vertex(1, 0, 0).uv(1, 0).endVertex();
        BUFFER.vertex(1, 1, 0).uv(1, 1).endVertex();
        BUFFER.vertex(0, 1, 0).uv(0, 1).endVertex();
        BufferUploader.drawWithShader(BUFFER.end());
        // leave nothing of ours bound: the HUD and the next frame must sample their own textures
        RenderSystem.setShaderTexture(0, 0);
        RenderSystem.activeTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0);
        RenderSystem.bindTexture(0);
        GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();
        debug = debug.replace("queued", "drawn");
    }

    /** Projects a camera-relative point to [0,1] screen coordinates; v.w keeps the clip w. */
    private static boolean project(Matrix4f view, Matrix4f proj, double rx, double ry, double rz, Vector4f v) {
        v.set((float) rx, (float) ry, (float) rz, 1f);
        view.transform(v);
        proj.transform(v);
        float wv = v.w();
        if (wv <= 0.1f) return false;
        float sx = v.x() / wv * 0.5f + 0.5f, sy = v.y() / wv * 0.5f + 0.5f;
        if (sx < -0.5f || sx > 1.5f || sy < -0.5f || sy > 1.5f) return false;
        v.set(sx, sy, 0f, wv);
        return true;
    }
}
