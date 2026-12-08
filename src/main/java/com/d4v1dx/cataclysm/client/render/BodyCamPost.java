package com.d4v1dx.cataclysm.client.render;

import com.d4v1dx.cataclysm.client.BodyCam;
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
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * Bodycam lens pass over the finished 3D frame (world, effects and the gun in your hands), before the HUD is drawn:
 * fisheye, chromatic aberration, sharpening, grading, motion blur, vignette and noise (fx_bodycam.fsh).
 */
public final class BodyCamPost {
    private static TextureTarget cur, prev;
    private static boolean prevValid;
    private static final BufferBuilder BUFFER = new BufferBuilder(256);
    private static float clock;

    private BodyCamPost() {
    }

    /** True when the lens is applied this frame (the HUD then skips its own vignette and grain). */
    public static boolean disabled;

    public static boolean active() {
        return !disabled && BodyCam.active() && FxShaders.bodycam != null && !DistortionRenderer.shaderPackActive();
    }

    public static void render() {
        if (!active()) {
            prevValid = false;
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        RenderTarget main = mc.getMainRenderTarget();
        int w = main.width, h = main.height;
        if (cur == null || cur.width != w || cur.height != h) {
            if (cur != null) cur.destroyBuffers();
            if (prev != null) prev.destroyBuffers();
            cur = new TextureTarget(w, h, false, Minecraft.ON_OSX);
            prev = new TextureTarget(w, h, false, Minecraft.ON_OSX);
            cur.setFilterMode(GL11.GL_LINEAR);
            prev.setFilterMode(GL11.GL_LINEAR);
            prevValid = false;
        }
        blit(main.frameBufferId, cur.frameBufferId, w, h);
        int err1 = GL11.glGetError();
        main.bindWrite(false);

        clock += 0.016f;
        ShaderInstance sh = FxShaders.bodycam;
        sh.safeGetUniform("Aspect").set(w / (float) Math.max(1, h));
        sh.safeGetUniform("Time").set(clock % 100f);
        sh.safeGetUniform("Fisheye").set(BodyCam.FISHEYE);
        sh.safeGetUniform("Aberration").set(0.0042f);
        sh.safeGetUniform("Blur").set(prevValid ? BodyCam.motionBlur() : 0f);
        sh.safeGetUniform("Grain").set(0.045f);
        sh.safeGetUniform("Sharpen").set(0.55f);
        sh.safeGetUniform("TexelSize").set(1f / w, 1f / h);
        sh.safeGetUniform("Vignette").set(0.62f);
        sh.safeGetUniform("Exposure").set(BodyCam.exposure());

        RenderSystem.setShader(() -> sh);
        RenderSystem.setShaderTexture(0, cur.getColorTextureId());
        RenderSystem.setShaderTexture(1, prevValid ? prev.getColorTextureId() : cur.getColorTextureId());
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
        int err2 = GL11.glGetError();
        // leave no lens textures bound: the HUD (vignette, hotbar) must sample its own textures
        RenderSystem.setShaderTexture(0, 0);
        RenderSystem.setShaderTexture(1, 0);
        for (int unit = 1; unit >= 0; unit--) {
            RenderSystem.activeTexture(org.lwjgl.opengl.GL13.GL_TEXTURE0 + unit);
            RenderSystem.bindTexture(0);
            GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
        }
        RenderSystem.enableCull();
        RenderSystem.depthMask(true);
        RenderSystem.enableDepthTest();
        if (com.d4v1dx.cataclysm.selftest.SelfTest.ENABLED && debug++ % 20 == 0 && debug < 400) {
            com.d4v1dx.cataclysm.CataclysmMod.LOGGER.info("[cataclysmx selftest] bodycam pass {}x{} errs {} {} world {} cur {} main {} blur {} exp {} cam {}", w, h, err1, err2,
                    worldPixel, pixel(cur.frameBufferId, w / 2, h / 2), pixel(main.frameBufferId, w / 2, h / 2), BodyCam.motionBlur(), BodyCam.exposure(), BodyCam.debugCam);
            main.bindWrite(false);
        }
        RenderSystem.enableBlend();
        RenderSystem.defaultBlendFunc();

        blit(main.frameBufferId, prev.frameBufferId, w, h);
        prevValid = true;
        main.bindWrite(false);
    }

    private static int debug;
    public static String worldPixel = "?";

    /** self test: centre pixel right after the level (before hands and lens) */
    public static void probeWorld() {
        if (!com.d4v1dx.cataclysm.selftest.SelfTest.ENABLED || debug % 20 != 0) return;
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        worldPixel = pixel(main.frameBufferId, main.width / 2, main.height / 2);
        main.bindWrite(false);
    }

    public static String pixel(int fbo, int x, int y) {
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, fbo);
        java.nio.ByteBuffer b = org.lwjgl.BufferUtils.createByteBuffer(4);
        GL11.glReadPixels(x, y, 1, 1, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, b);
        return (b.get(0) & 0xFF) + "," + (b.get(1) & 0xFF) + "," + (b.get(2) & 0xFF);
    }

    private static void blit(int from, int to, int w, int h) {
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, from);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, to);
        GlStateManager._glBlitFrameBuffer(0, 0, w, h, 0, 0, w, h, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
    }
}
