package com.d4v1dx.cataclysm.client;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.client.fx.NukeEffect;
import com.mojang.blaze3d.platform.GlStateManager;
import net.minecraft.client.Minecraft;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL30;

/**
 * Self-test diagnostics: while a nuclear blast is live, reads the centre and a corner pixel of the main picture
 * between the render passes on every fifth frame, so a pass that spoils the picture shows up by name in the log.
 */
public final class FrameTrace {
    private static int frame, lines;
    private static StringBuilder row;

    private FrameTrace() {
    }

    private static boolean on() {
        return com.d4v1dx.cataclysm.selftest.SelfTest.ENABLED && lines < 400 && !NukeEffect.LIVE.isEmpty();
    }

    /** Called at the first pass of a frame. */
    public static void begin() {
        frame++;
        row = null;
        if (!on() || frame % 5 != 0) return;
        Minecraft mc = Minecraft.getInstance();
        StringBuilder effects = new StringBuilder();
        if (mc.player != null) mc.player.getActiveEffects().forEach(e -> effects.append(e.getDescriptionId()).append(' '));
        row = new StringBuilder("[cataclysmx selftest] trace f").append(frame).append(" | ").append(ScreenEffects.debug())
                .append(" | effects [").append(effects).append("] |");
    }

    public static void mark(String stage) {
        if (row == null) return;
        var main = Minecraft.getInstance().getMainRenderTarget();
        int prev = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, main.frameBufferId);
        row.append(' ').append(stage).append(' ').append(px(main.width / 2, main.height / 2)).append('/').append(px(8, 8));
        GlStateManager._glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, prev);
    }

    public static void end() {
        if (row == null) return;
        mark("gui");
        CataclysmMod.LOGGER.info(row.toString());
        lines++;
        row = null;
    }

    private static String px(int x, int y) {
        java.nio.ByteBuffer b = BufferUtils.createByteBuffer(4);
        GL11.glReadPixels(x, y, 1, 1, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, b);
        return (b.get(0) & 0xFF) + "," + (b.get(1) & 0xFF) + "," + (b.get(2) & 0xFF);
    }
}
