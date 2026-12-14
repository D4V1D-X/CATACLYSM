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

/** Draws the fireballs of conventional explosions with the per-pixel fireball shader (fx_blast), far to near. */
public final class BlastRenderer {
    /** ticks a fireball is drawn for; by then it has cooled to smoke and thinned away */
    static final int LIFE = 95;
    private static final int[] STEPS = {32, 40, 48, 64};
    private static final int MAX = 24;
    private static final List<Ball> ACTIVE = new ArrayList<>();
    private static final BufferBuilder BUF = new BufferBuilder(1024);
    public static int frames;

    private BlastRenderer() {
    }

    static final class Ball {
        final ExplosionEffect fx;
        final float[] lobes = new float[20];
        final float ground, tintR, tintG, tintB, dust;

        Ball(ExplosionEffect fx, long seed, float ground, float r, float g, float b, float dust) {
            this.fx = fx;
            this.ground = ground;
            this.tintR = r;
            this.tintG = g;
            this.tintB = b;
            this.dust = dust;
            FastRand rnd = new FastRand(seed * 0x2545F4914F6CDD1DL + 7);
            for (int i = 0; i < 5; i++) {
                float a = rnd.f() * 6.2831855f, e = rnd.f();
                float d = i == 0 ? 0f : 0.45f + 0.25f * e;
                lobes[i * 4] = (float) Math.cos(a) * d;
                lobes[i * 4 + 1] = i == 0 ? 0f : 0.15f + 0.5f * e;
                lobes[i * 4 + 2] = (float) Math.sin(a) * d;
                lobes[i * 4 + 3] = i == 0 ? 0.75f : 0.45f + 0.2f * e;
            }
        }
    }

    static boolean available() {
        return FxShaders.blast != null && FxSettings.volumetric && !com.d4v1dx.cataclysm.client.render.DistortionRenderer.shaderPackActive();
    }

    /**
     * Registers an explosion's fireball. ground is the ground height relative to the blast (or very low for an air
     * burst); the tint is the soot / dust colour and dust how much of it is pulverised earth rather than soot.
     */
    static void add(ExplosionEffect fx, long seed, float ground, float r, float g, float b, float dust) {
        if (ACTIVE.size() >= MAX) ACTIVE.remove(0);
        ACTIVE.add(new Ball(fx, seed, ground, r, g, b, dust));
        NukeNoise.prepare();
    }

    public static void clear() {
        ACTIVE.clear();
    }

    private static float sstep(float a, float b, float v) {
        float t = Math.max(0f, Math.min(1f, (v - a) / (b - a)));
        return t * t * (3 - 2 * t);
    }

    public static void render(RenderLevelStageEvent event) {
        ACTIVE.removeIf(b -> b.fx.age > LIFE || b.fx.quiet);
        if (ACTIVE.isEmpty() || !available()) return;
        int noise = NukeNoise.texture();
        if (noise < 0) return;
        ShaderInstance sh = FxShaders.blast;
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
        List<Ball> order = new ArrayList<>(ACTIVE);
        order.sort((a, b) -> Double.compare(cp.distanceToSqr(b.fx.x, b.fx.y, b.fx.z), cp.distanceToSqr(a.fx.x, a.fx.y, a.fx.z)));

        sh.safeGetUniform("ScreenSize").set((float) SoftDepth.width(), (float) SoftDepth.height());
        sh.safeGetUniform("SunDir").set(FxLight.sunX, FxLight.sunY, FxLight.sunZ);
        sh.safeGetUniform("SunColor").set(FxLight.sunR * FxLight.day * 1.15f, FxLight.sunG * FxLight.day * 1.1f, FxLight.sunB * FxLight.day);
        sh.safeGetUniform("Ambient").set(FxLight.ambR, FxLight.ambG, FxLight.ambB);
        sh.safeGetUniform("Steps").set((float) STEPS[q]);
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
        try {
            for (Ball b : order) {
                ExplosionEffect e = b.fx;
                float t = e.age + partial;
                float power = e.power;
                float R0 = power * 0.9f;
                float rad = R0 * (float) Math.pow(1 - Math.exp(-t / 1.8), 0.45) * (1 + t * 0.006f); // swells out of a point over the first few frames
                float heat = (float) (Math.exp(-t / 6.0) * 1.4 + Math.exp(-t / 20.0) * 0.4);
                float rise = t * 0.04f * R0 * (power >= 7.5f ? 1.6f : 1f);
                sh.safeGetUniform("Blast").set(rad, heat, sstep(2, 18, t), rise);
                sh.safeGetUniform("Blast2").set(sstep(40, LIFE, t), b.ground, t / 20f, b.dust);
                sh.safeGetUniform("Tint").set(b.tintR, b.tintG, b.tintB);
                for (int i = 0; i < 5; i++)
                    sh.safeGetUniform("L" + i).set(b.lobes[i * 4], b.lobes[i * 4 + 1], b.lobes[i * 4 + 2], b.lobes[i * 4 + 3]);
                float cx = (float) (e.x - cp.x), cy = (float) (e.y - cp.y), cz = (float) (e.z - cp.z);
                sh.safeGetUniform("Center").set(cx, cy, cz);
                float half = rad * 2.6f + 2f, low = Math.max(b.ground, -rad * 1.5f) - 1f, high = rise + rad * 2.6f + 2f;
                float bx = cx - half, by = cy + low, bz = cz - half, sx = 2 * half, sy = high - low, sz = 2 * half;
                sh.safeGetUniform("BoxMin").set(bx, by, bz);
                sh.safeGetUniform("BoxSize").set(sx, sy, sz);
                boolean inside = bx < 1f && by < 1f && bz < 1f && bx + sx > -1f && by + sy > -1f && bz + sz > -1f;
                sh.safeGetUniform("Inside").set(inside ? 1f : 0f);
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
                    quad(bx, by, bz, bx + sx, by, bz, bx + sx, by, bz + sz, bx, by, bz + sz);
                    quad(bx, by + sy, bz, bx, by + sy, bz + sz, bx + sx, by + sy, bz + sz, bx + sx, by + sy, bz);
                    quad(bx, by, bz, bx, by + sy, bz, bx + sx, by + sy, bz, bx + sx, by, bz);
                    quad(bx, by, bz + sz, bx + sx, by, bz + sz, bx + sx, by + sy, bz + sz, bx, by + sy, bz + sz);
                    quad(bx, by, bz, bx, by, bz + sz, bx, by + sy, bz + sz, bx, by + sy, bz);
                    quad(bx + sx, by, bz, bx + sx, by + sy, bz, bx + sx, by + sy, bz + sz, bx + sx, by, bz + sz);
                }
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

    private static void quad(float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz) {
        BUF.vertex(ax, ay, az).endVertex();
        BUF.vertex(bx, by, bz).endVertex();
        BUF.vertex(cx, cy, cz).endVertex();
        BUF.vertex(dx, dy, dz).endVertex();
    }
}
