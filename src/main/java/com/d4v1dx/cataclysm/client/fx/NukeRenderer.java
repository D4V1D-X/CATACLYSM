package com.d4v1dx.cataclysm.client.fx;

import com.d4v1dx.cataclysm.client.FxSettings;
import com.d4v1dx.cataclysm.client.render.FxShaders;
import com.d4v1dx.cataclysm.client.render.SoftDepth;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;

import java.util.ArrayList;
import java.util.List;

/** Draws every standing nuclear cloud with the per-pixel cloud shader (fx_nuke), far to near. */
public final class NukeRenderer {
    private static final List<NukeEffect> ACTIVE = new ArrayList<>();
    private static final int[] STEPS = {48, 72, 96, 128};
    private static final int[] LIGHT = {3, 4, 5, 6};
    private static final BufferBuilder BUF = new BufferBuilder(1024);
    /** frames drawn (self test) */
    public static int frames;

    private NukeRenderer() {
    }

    static void add(NukeEffect e) {
        if (!ACTIVE.contains(e)) ACTIVE.add(e);
        NukeNoise.prepare();
    }

    static void remove(NukeEffect e) {
        ACTIVE.remove(e);
    }

    public static void clear() {
        ACTIVE.clear();
    }

    /** True when clouds can be drawn this way (shader loaded, volumetrics on). */
    public static boolean lastInside;

    static boolean available() {
        return FxShaders.nuke != null && FxSettings.volumetric && !com.d4v1dx.cataclysm.client.render.DistortionRenderer.shaderPackActive();
    }

    public static void render(RenderLevelStageEvent event) {
        if (ACTIVE.isEmpty() || !available()) return;
        int noise = NukeNoise.texture();
        if (noise < 0) return;
        ShaderInstance sh = FxShaders.nuke;
        int depth;
        try {
            depth = SoftDepth.capture();
        } catch (Throwable t) {
            depth = -1;
        }
        if (depth <= 0) return;
        Camera camera = event.getCamera();
        Vec3 cp = camera.getPosition();
        float partial = event.getPartialTick();
        FxLight.update(Minecraft.getInstance().level, cp, partial);
        int q = Math.max(0, Math.min(3, FxSettings.quality));

        List<NukeEffect> order = new ArrayList<>(ACTIVE);
        order.sort((a, b) -> Double.compare(cp.distanceToSqr(b.x, b.y, b.z), cp.distanceToSqr(a.x, a.y, a.z)));

        sh.safeGetUniform("ScreenSize").set((float) SoftDepth.width(), (float) SoftDepth.height());
        sh.safeGetUniform("SunDir").set(FxLight.sunX, FxLight.sunY, FxLight.sunZ);
        sh.safeGetUniform("SunColor").set(FxLight.sunR * FxLight.day * 1.15f, FxLight.sunG * FxLight.day * 1.1f, FxLight.sunB * FxLight.day);
        sh.safeGetUniform("Ambient").set(FxLight.ambR * 0.85f, FxLight.ambG * 0.9f, FxLight.ambB);
        float[] fog = RenderSystem.getShaderFogColor();
        sh.safeGetUniform("HazeColor").set(fog[0], fog[1], fog[2]);
        sh.safeGetUniform("Steps").set((float) STEPS[q]);
        sh.safeGetUniform("LightSteps").set((float) LIGHT[q]);
        sh.safeGetUniform("NoiseTex").set(3);

        PoseStack mv = RenderSystem.getModelViewStack();
        mv.pushPose();
        mv.mulPoseMatrix(event.getPoseStack().last().pose());
        RenderSystem.applyModelViewMatrix();
        sh.safeGetUniform("InvViewProj").set(new Matrix4f(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix()).invert());
        RenderSystem.setShader(() -> sh);
        RenderSystem.setShaderTexture(0, depth);
        RenderSystem.enableBlend();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        GlStateManager._activeTexture(GL13.GL_TEXTURE3);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, noise);
        GlStateManager._activeTexture(GL13.GL_TEXTURE0);
        float[] u = new float[48];
        try {
            for (NukeEffect e : order) {
                float t = e.age() + partial;
                e.volume(t, u);
                // Cap(4) Cap2(4) Stem(4) Surge(4) Fire(4) Ring(4) box(2) time(1)
                sh.safeGetUniform("Cap").set(u[0], u[1], u[2], u[3]);
                sh.safeGetUniform("Cap2").set(u[4], u[5], u[6], u[7]);
                sh.safeGetUniform("Stem").set(u[8], u[9], u[10], u[11]);
                sh.safeGetUniform("Surge").set(u[12], u[13], u[14], u[15]);
                sh.safeGetUniform("Fire").set(u[16], u[17], u[18], u[19]);
                sh.safeGetUniform("Ring").set(u[20], u[21], u[22], u[23]);
                sh.safeGetUniform("Time").set(u[26]);
                sh.safeGetUniform("Var").set(u[27], u[28], u[29], u[30]);
                sh.safeGetUniform("Var2").set(u[31], u[32], u[33], u[34]);
                sh.safeGetUniform("Ring2").set(u[35], u[36], u[37], u[38]);
                sh.safeGetUniform("Wilson").set(u[39], u[40], u[41], u[42]);
                sh.safeGetUniform("Fade").set(u[43], u[44], u[45], 0f);
                float half = u[24], height = u[25];
                float cx = (float) (e.x - cp.x), cy = (float) (e.y - cp.y), cz = (float) (e.z - cp.z);
                sh.safeGetUniform("Center").set(cx, cy, cz);
                float bx = cx - half, by = cy - 8f, bz = cz - half, sx = 2 * half, sy = height + 8f, sz = 2 * half;
                sh.safeGetUniform("BoxMin").set(bx, by, bz);
                sh.safeGetUniform("BoxSize").set(sx, sy, sz);
                boolean inside = bx < 1f && by < 1f && bz < 1f && bx + sx > -1f && by + sy > -1f && bz + sz > -1f;
                sh.safeGetUniform("Inside").set(inside ? 1f : 0f);
                lastInside = inside;
                float geo = 1f;
                BUF.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
                if (inside) {
                    Vector3f f = camera.getLookVector(), rt = new Vector3f(1f, 0f, 0f).rotate(camera.rotation()),
                            up = new Vector3f(0f, 1f, 0f).rotate(camera.rotation());
                    float k = 6f;
                    quad(f.x() - rt.x() * k - up.x() * k, f.y() - rt.y() * k - up.y() * k, f.z() - rt.z() * k - up.z() * k,
                            f.x() + rt.x() * k - up.x() * k, f.y() + rt.y() * k - up.y() * k, f.z() + rt.z() * k - up.z() * k,
                            f.x() + rt.x() * k + up.x() * k, f.y() + rt.y() * k + up.y() * k, f.z() + rt.z() * k + up.z() * k,
                            f.x() - rt.x() * k + up.x() * k, f.y() - rt.y() * k + up.y() * k, f.z() - rt.z() * k + up.z() * k);
                } else {
                    // past the far plane the box would be clipped away: draw it pulled in toward the camera (same
                    // directions on screen), the shader still marches the real cloud along each view ray
                    double far = 0;
                    for (int c = 0; c < 8; c++) {
                        double qx = (c & 1) == 0 ? bx : bx + sx, qy = (c & 2) == 0 ? by : by + sy, qz = (c & 4) == 0 ? bz : bz + sz;
                        far = Math.max(far, Math.sqrt(qx * qx + qy * qy + qz * qz));
                    }
                    float k = (float) Math.min(1.0, 0.85 * Minecraft.getInstance().gameRenderer.getDepthFar() / Math.max(1.0, far));
                    geo = k;
                    box(bx * k, by * k, bz * k, (bx + sx) * k, (by + sy) * k, (bz + sz) * k);
                }
                sh.safeGetUniform("GeoScale").set(geo);
                BufferUploader.drawWithShader(BUF.end());
                frames++;
            }
        } finally {
            GlStateManager._activeTexture(GL13.GL_TEXTURE3);
            GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);
            GlStateManager._activeTexture(GL13.GL_TEXTURE0);
            RenderSystem.setShaderTexture(0, 0);
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.enableCull();
            mv.popPose();
            RenderSystem.applyModelViewMatrix();
        }
    }

    private static void box(float x0, float y0, float z0, float x1, float y1, float z1) {
        quad(x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
        quad(x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
        quad(x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0);
        quad(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
        quad(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
        quad(x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1);
    }

    private static void quad(float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz) {
        BUF.vertex(ax, ay, az).endVertex();
        BUF.vertex(bx, by, bz).endVertex();
        BUF.vertex(cx, cy, cz).endVertex();
        BUF.vertex(dx, dy, dz).endVertex();
    }
}
