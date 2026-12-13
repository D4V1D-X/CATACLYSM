package com.d4v1dx.cataclysm.client.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/** Copies the scene depth buffer each frame so effects can fade softly where they meet geometry. */
public final class SoftDepth {
    private static TextureTarget target;

    private SoftDepth() {
    }

    /** Returns the depth texture id of a fresh copy of the main depth buffer, or -1 if unavailable. */
    public static int capture() {
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        if (main.getDepthTextureId() <= 0) return -1;
        int prev = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING); // before anything: making a target rebinds and resizes the viewport
        if (target == null || target.width != main.width || target.height != main.height) {
            if (target != null) target.destroyBuffers();
            target = new TextureTarget(main.width, main.height, true, Minecraft.ON_OSX);
        }
        target.copyDepthFrom(main);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, prev);
        com.mojang.blaze3d.systems.RenderSystem.viewport(0, 0, main.width, main.height);
        return target.getDepthTextureId();
    }

    public static int width() {
        return target == null ? 1 : target.width;
    }

    public static int height() {
        return target == null ? 1 : target.height;
    }
}
