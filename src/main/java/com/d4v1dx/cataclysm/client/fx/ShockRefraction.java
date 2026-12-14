package com.d4v1dx.cataclysm.client.fx;

import com.d4v1dx.cataclysm.client.FxSettings;
import com.d4v1dx.cataclysm.client.render.FxShaders;
import com.d4v1dx.cataclysm.client.render.SceneColor;
import com.d4v1dx.cataclysm.client.render.SoftDepth;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL13;

import java.util.ArrayList;
import java.util.List;

/**
 * The visible blast front of a nuclear detonation: the picture is redrawn through fx_shock.fsh wherever a view ray
 * grazes the expanding shell of compressed air, so the world behind its edge bends like a lens, shimmers behind
 * it and is scoured by dust along the ground. Pixels away from the front are discarded, so the rest of the
 * picture is never touched. Screen coordinates come from the quad's own position (no texture coordinates), the same
 * way as the flash pass.
 */
public final class ShockRefraction {
    private static final BufferBuilder BUF = new BufferBuilder(256);
    private static String state = "idle";
    private static float clock;

    private ShockRefraction() {
    }

    public static String debug() {
        return state;
    }

    public static void render(RenderLevelStageEvent event) {
        if (NukeEffect.LIVE.isEmpty()) {
            state = "no blast";
            return;
        }
        ShaderInstance sh = FxShaders.shock;
        if (sh == null || !FxSettings.shockwaves || com.d4v1dx.cataclysm.client.render.DistortionRenderer.shaderPackActive()) {
            state = "off";
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            NukeEffect.LIVE.clear();
            return;
        }
        Vec3 cam = event.getCamera().getPosition();
        float partial = event.getPartialTick();
        // the (up to) three strongest fronts in play
        List<float[]> fronts = new ArrayList<>();
        for (NukeEffect e : NukeEffect.LIVE) {
            double dx = e.x - cam.x, dy = e.y - cam.y, dz = e.z - cam.z;
            float[] f = e.shockFront(e.age() + partial, Math.sqrt(dx * dx + dy * dy + dz * dz));
            if (f == null || f[2] < 1e-4f) continue;
            fronts.add(new float[]{(float) dx, (float) dy, (float) dz, f[0], f[1], f[2], f[3], f[4]});
        }
        if (fronts.isEmpty()) {
            state = "fronts gone";
            return;
        }
        fronts.sort((a, b) -> Float.compare(b[5], a[5]));

        int depth, color;
        try {
            depth = SoftDepth.capture();
            color = SceneColor.captureFull();
        } catch (Throwable t) {
            state = "copy failed";
            return;
        }
        if (depth <= 0 || color <= 0) {
            state = "no copies";
            return;
        }
        var camera = event.getCamera();
        Vector3f fwd = camera.getLookVector(), up = camera.getUpVector(), left = camera.getLeftVector();
        var main = mc.getMainRenderTarget();
        float aspect = main.width / (float) Math.max(1, main.height);
        float tanY = 1f / Math.max(1e-3f, event.getProjectionMatrix().m11());
        clock += 0.05f;
        sh.safeGetUniform("Fwd").set(fwd.x(), fwd.y(), fwd.z());
        sh.safeGetUniform("Up").set(up.x(), up.y(), up.z());
        sh.safeGetUniform("Left").set(left.x(), left.y(), left.z());
        sh.safeGetUniform("TanY").set(tanY);
        sh.safeGetUniform("Aspect").set(aspect);
        sh.safeGetUniform("Near").set(0.05f);
        sh.safeGetUniform("Far").set(mc.gameRenderer.getDepthFar());
        sh.safeGetUniform("PixelAngle").set(2f * tanY / Math.max(1, main.height));
        sh.safeGetUniform("Time").set(clock);
        sh.safeGetUniform("ScreenSize").set((float) main.width, (float) main.height);
        sh.safeGetUniform("Day").set(Math.max(0f, Math.min(1f, (FxEngine.skyBrightness - 0.2f) / 0.5f)));
        StringBuilder sb = new StringBuilder("drawn:");
        for (int i = 0; i < 3; i++) {
            if (i < fronts.size()) {
                float[] f = fronts.get(i);
                sh.safeGetUniform("S" + i).set(f[0], f[1], f[2], f[3]);
                sh.safeGetUniform("P" + i).set(f[4], f[5], f[6], f[7]);
                sb.append(String.format(" [r %.0f w %.1f bend %.4f dust %.2f haze %.2f]", f[3], f[4], f[5], f[6], f[7]));
            } else {
                sh.safeGetUniform("S" + i).set(0f, 0f, 0f, 0f);
                sh.safeGetUniform("P" + i).set(0f, 0f, 0f, 0f);
            }
        }
        state = sb.toString();

        RenderSystem.setShader(() -> sh);
        RenderSystem.setShaderTexture(0, depth);
        RenderSystem.setShaderTexture(1, color);
        RenderSystem.disableBlend();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        RenderSystem.colorMask(true, true, true, false); // the picture's alpha stays as it was
        try {
            BUF.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
            BUF.vertex(-1, -1, 0).endVertex();
            BUF.vertex(1, -1, 0).endVertex();
            BUF.vertex(1, 1, 0).endVertex();
            BUF.vertex(-1, 1, 0).endVertex();
            BufferUploader.drawWithShader(BUF.end());
        } finally {
            RenderSystem.colorMask(true, true, true, true);
            RenderSystem.setShaderTexture(0, 0);
            RenderSystem.setShaderTexture(1, 0);
            for (int unit = 1; unit >= 0; unit--) { // leave nothing of ours bound
                RenderSystem.activeTexture(GL13.GL_TEXTURE0 + unit);
                RenderSystem.bindTexture(0);
                GL11.glBindTexture(GL11.GL_TEXTURE_2D, 0);
            }
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.enableCull();
        }
    }
}
