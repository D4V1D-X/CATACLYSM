package com.d4v1dx.cataclysm.client.render;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.pipeline.TextureTarget;
import com.mojang.blaze3d.platform.GlStateManager;
import net.minecraft.client.Minecraft;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/** A shrunken copy of the finished picture, for effects that need to see it (light shafts through smoke). */
public final class SceneColor {
    private static TextureTarget target, full;

    private SceneColor() {
    }

    /** Copies the main colour buffer at 1/div size and returns its texture id, or -1 if unavailable. */
    public static int capture(int div) {
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        int prev = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING); // before anything: making a target rebinds and resizes the viewport
        int w = Math.max(1, main.width / div), h = Math.max(1, main.height / div);
        if (target == null || target.width != w || target.height != h) {
            if (target != null) target.destroyBuffers();
            target = new TextureTarget(w, h, false, Minecraft.ON_OSX);
            target.setFilterMode(GL11.GL_LINEAR);
        }
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, target.frameBufferId);
        GL30.glBlitFramebuffer(0, 0, main.width, main.height, 0, 0, w, h, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, prev);
        com.mojang.blaze3d.systems.RenderSystem.viewport(0, 0, main.width, main.height);
        return target.getColorTextureId();
    }

    /** A full-size copy of the main colour buffer (its own target, so it never clashes with the small one). */
    public static int captureFull() {
        RenderTarget main = Minecraft.getInstance().getMainRenderTarget();
        int prev = GL11.glGetInteger(GL30.GL_FRAMEBUFFER_BINDING);
        if (full == null || full.width != main.width || full.height != main.height) {
            if (full != null) full.destroyBuffers();
            full = new TextureTarget(main.width, main.height, false, Minecraft.ON_OSX);
            full.setFilterMode(GL11.GL_LINEAR);
        }
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        GlStateManager._glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, full.frameBufferId);
        GL30.glBlitFramebuffer(0, 0, main.width, main.height, 0, 0, main.width, main.height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_NEAREST);
        GlStateManager._glBindFramebuffer(GL30.GL_FRAMEBUFFER, prev);
        com.mojang.blaze3d.systems.RenderSystem.viewport(0, 0, main.width, main.height);
        return full.getColorTextureId();
    }
}
