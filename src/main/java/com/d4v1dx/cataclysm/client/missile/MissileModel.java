package com.d4v1dx.cataclysm.client.missile;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.item.MissileItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * Procedural missile: body tube, ogive nose, nozzle and four tail fins, painted with vertex colours. Drawn along +Y with
 * the nozzle at the origin. Conventional: white with a red nose; nuclear: bigger, white with yellow-black hazard bands
 * and a dark nose.
 */
public final class MissileModel {
    public static final ResourceLocation TEXTURE = CataclysmMod.id("textures/entity/missile.png");
    private static final int SIDES = 14;

    private MissileModel() {
    }

    public static float length(int kind) {
        return MissileItem.spec(kind).length();
    }

    private static float[] rgb(int c) {
        return new float[]{((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f};
    }

    public static void draw(PoseStack ps, MultiBufferSource buffers, int light, int kind) {
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE));
        MissileItem.Spec sp = MissileItem.spec(kind);
        float len = sp.length(), r = sp.radius(), nose = sp.nose();
        Matrix4f m = ps.last().pose();
        Matrix3f nm = ps.last().normal();
        float[] body = rgb(sp.body()), band = rgb(sp.band()), noseC = rgb(sp.noseColor());
        float[] band2 = sp.band2() >= 0 ? rgb(sp.band2()) : body;
        // nozzle
        tube(vc, m, nm, light, 0f, 0.22f, r * 0.62f, r * 0.8f, 0.18f, 0.18f, 0.2f);
        float y0 = 0.22f, y1 = len - nose;
        java.util.List<float[]> bands = new java.util.ArrayList<>();
        if (sp.hazard()) {
            // yellow and black warning bands near the tail and under the nose
            float[][] seq = {{0f, 0.1f}, {0.1f, 0.15f}, {0.15f, 0.2f}, {0.2f, 0.25f}, {0.25f, 0.78f}, {0.78f, 0.83f}, {0.83f, 0.88f}, {0.88f, 1f}};
            int[] col = {0, 1, 2, 1, 0, 1, 2, 0};
            for (int i = 0; i < seq.length; i++) {
                float[] c = col[i] == 0 ? body : col[i] == 1 ? band : band2;
                bands.add(new float[]{seq[i][0], seq[i][1], c[0], c[1], c[2]});
            }
        } else {
            bands.add(new float[]{0f, 0.09f, band[0], band[1], band[2]});
            bands.add(new float[]{0.09f, 0.55f, body[0], body[1], body[2]});
            bands.add(new float[]{0.55f, 0.6f, band2[0], band2[1], band2[2]});
            bands.add(new float[]{0.6f, 0.84f, body[0], body[1], body[2]});
            bands.add(new float[]{0.84f, 0.9f, band[0], band[1], band[2]});
            bands.add(new float[]{0.9f, 1f, body[0], body[1], body[2]});
        }
        for (float[] b : bands) {
            float a = y0 + (y1 - y0) * b[0], c = y0 + (y1 - y0) * b[1];
            tube(vc, m, nm, light, a, c, r, r, b[2], b[3], b[4]);
        }
        // nose: ogive (a long sharp one for the penetrator)
        boolean sharp = kind == MissileItem.BUNKER_BUSTER;
        float prevY = y1, prevR = r;
        for (int i = 1; i <= 6; i++) {
            float t = i / 6f;
            float yy = y1 + nose * t;
            float rr = sharp ? r * (1 - t) : r * (float) Math.sqrt(Math.max(0, 1 - t * t)) * (1 - 0.15f * t);
            if (i == 6) rr = 0.0f;
            tube(vc, m, nm, light, prevY, yy, prevR, rr, noseC[0], noseC[1], noseC[2]);
            prevY = yy;
            prevR = rr;
        }
        // fins
        float fh = len * 0.29f, fw = r * 1.5f;
        for (int k = 0; k < 4; k++) {
            double ang = k * Math.PI / 2 + Math.PI / 4;
            float cx = (float) Math.cos(ang), cz = (float) Math.sin(ang);
            float ix = cx * r * 0.95f, iz = cz * r * 0.95f, ox = cx * (r + fw), oz = cz * (r + fw);
            float fr = 0.24f;
            quad(vc, m, nm, light, -cz, 0, cx,
                    ix, 0.25f, iz, ox, 0.2f, oz, ox, 0.2f + fh * 0.45f, oz, ix, 0.25f + fh, iz, fr, fr, fr + 0.02f);
        }
    }

    /** Truncated cone between two heights. */
    private static void tube(VertexConsumer vc, Matrix4f m, Matrix3f nm, int light, float ya, float yb, float ra, float rb, float cr, float cg, float cb) {
        for (int i = 0; i < SIDES; i++) {
            double a0 = i * Math.PI * 2 / SIDES, a1 = (i + 1) * Math.PI * 2 / SIDES;
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
            float nx = (float) Math.cos((a0 + a1) * 0.5), nz = (float) Math.sin((a0 + a1) * 0.5);
            float slope = (ra - rb) / Math.max(0.01f, yb - ya);
            float shade = 0.92f + 0.08f * nx;
            quad(vc, m, nm, light, nx, slope, nz,
                    c0 * ra, ya, s0 * ra, c1 * ra, ya, s1 * ra, c1 * rb, yb, s1 * rb, c0 * rb, yb, s0 * rb, cr * shade, cg * shade, cb * shade);
        }
    }

    private static void quad(VertexConsumer vc, Matrix4f m, Matrix3f nm, int light, float nx, float ny, float nz,
                             float x0, float y0, float z0, float x1, float y1, float z1, float x2, float y2, float z2, float x3, float y3, float z3,
                             float r, float g, float b) {
        float l = (float) Math.sqrt(nx * nx + ny * ny + nz * nz);
        nx /= l;
        ny /= l;
        nz /= l;
        v(vc, m, nm, light, x0, y0, z0, 0f, 1f, nx, ny, nz, r, g, b);
        v(vc, m, nm, light, x1, y1, z1, 1f, 1f, nx, ny, nz, r, g, b);
        v(vc, m, nm, light, x2, y2, z2, 1f, 0f, nx, ny, nz, r, g, b);
        v(vc, m, nm, light, x3, y3, z3, 0f, 0f, nx, ny, nz, r, g, b);
    }

    private static void v(VertexConsumer vc, Matrix4f m, Matrix3f nm, int light, float x, float y, float z, float u, float vv,
                          float nx, float ny, float nz, float r, float g, float b) {
        vc.vertex(m, x, y, z).color(r, g, b, 1f).uv(u, vv).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nm, nx, ny, nz).endVertex();
    }
}
