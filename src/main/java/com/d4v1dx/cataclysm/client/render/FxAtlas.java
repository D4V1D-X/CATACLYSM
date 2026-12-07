package com.d4v1dx.cataclysm.client.render;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.util.Noise;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import java.util.concurrent.CompletableFuture;
import java.util.stream.IntStream;

/**
 * Procedurally generated effect texture atlas (1024x1024). Smoke puffs are built from overlapping gaussian lobes and
 * fractal noise and then shaded with a fake light from above, which is what gives them a rounded, volumetric look.
 * Generated on a background thread at startup and uploaded on the render thread - no texture assets required.
 */
public final class FxAtlas {
    public static final ResourceLocation LOCATION = CataclysmMod.id("dynamic/fx_atlas");
    public static final int SIZE = 1024;
    private static final int CELL = 128;

    public static final int SMOKE = 0, SMOKE_COUNT = 8;
    public static final int FIRE = 8, FIRE_COUNT = 6;
    public static final int GLOW = 14, GLOW_HOT = 15;
    public static final int FLAME = 16, FLAME_COUNT = 4;
    public static final int SPARK = 20, EMBER = 21, DROPLET = 22, SOFT = 23;
    public static final int DUST = 24, DUST_COUNT = 4;
    public static final int SCORCH = 28, SCORCH_COUNT = 4;
    public static final int RING = 32, SHELL = 33, BURST = 34;
    public static final int SPRITES = 35;

    public static final float[] U0 = new float[SPRITES], V0 = new float[SPRITES], U1 = new float[SPRITES], V1 = new float[SPRITES];

    private static CompletableFuture<int[]> pending;
    private static boolean uploaded;

    static {
        for (int i = 0; i < 32; i++) {
            int cx = (i % 8) * CELL, cy = (i / 8) * CELL;
            setUv(i, cx, cy, CELL, CELL);
        }
        setUv(RING, 0, 512, 256, 256);
        setUv(SHELL, 256, 512, 256, 256);
        setUv(BURST, 512, 512, 256, 256);
    }

    private FxAtlas() {
    }

    private static void setUv(int id, int x, int y, int w, int h) {
        float inset = 0.5f;
        U0[id] = (x + inset) / SIZE;
        V0[id] = (y + inset) / SIZE;
        U1[id] = (x + w - inset) / SIZE;
        V1[id] = (y + h - inset) / SIZE;
    }

    /** Starts background generation (idempotent). */
    public static void startGeneration() {
        if (pending == null) {
            pending = CompletableFuture.supplyAsync(FxAtlas::generate, Util.backgroundExecutor());
        }
    }

    public static boolean isReady() {
        return uploaded;
    }

    /** Must be called on the render thread. Returns true once the texture is usable. */
    public static boolean ensureUploaded() {
        if (uploaded) return true;
        startGeneration();
        if (!pending.isDone()) return false;
        int[] px;
        try {
            px = pending.join();
        } catch (Exception e) {
            CataclysmMod.LOGGER.error("CATACLYSM effect atlas generation failed", e);
            pending = null;
            return false;
        }
        NativeImage img = new NativeImage(SIZE, SIZE, false);
        for (int y = 0; y < SIZE; y++) {
            for (int x = 0; x < SIZE; x++) {
                img.setPixelRGBA(x, y, px[y * SIZE + x]);
            }
        }
        DynamicTexture tex = new DynamicTexture(img);
        tex.setFilter(true, false);
        Minecraft.getInstance().getTextureManager().register(LOCATION, tex);
        uploaded = true;
        CataclysmMod.LOGGER.info("CATACLYSM effect atlas uploaded");
        return true;
    }

    // ------------------------------------------------------------------ generation

    private static int[] generate() {
        long t0 = System.nanoTime();
        int[] out = new int[SIZE * SIZE];
        IntStream.range(0, 32).parallel().forEach(i -> {
            int cx = (i % 8) * CELL, cy = (i / 8) * CELL;
            float[] rgba = new float[CELL * CELL * 2]; // [lum, alpha]
            if (i < FIRE) smoke(rgba, CELL, 1000 + i * 77, false);
            else if (i < GLOW) firePuff(rgba, CELL, 2000 + i * 91);
            else if (i == GLOW) radial(rgba, CELL, 0);
            else if (i == GLOW_HOT) radial(rgba, CELL, 1);
            else if (i < SPARK) flame(rgba, CELL, 3000 + i * 13);
            else if (i == SPARK) spark(rgba, CELL);
            else if (i == EMBER) radial(rgba, CELL, 2);
            else if (i == DROPLET) radial(rgba, CELL, 3);
            else if (i == SOFT) radial(rgba, CELL, 4);
            else if (i < SCORCH) dust(rgba, CELL, 4000 + i * 31);
            else scorch(rgba, CELL, 5000 + i * 17);
            write(out, rgba, cx, cy, CELL);
        });
        IntStream.range(0, 3).parallel().forEach(i -> {
            float[] rgba = new float[256 * 256 * 2];
            if (i < 2) ring(rgba, 256, i == 1);
            else burst(rgba, 256);
            write(out, rgba, i * 256, 512, 256);
        });
        CataclysmMod.LOGGER.info("CATACLYSM generated effect atlas in {} ms", (System.nanoTime() - t0) / 1_000_000);
        return out;
    }

    private static void write(int[] out, float[] la, int ox, int oy, int s) {
        for (int y = 0; y < s; y++) {
            for (int x = 0; x < s; x++) {
                int i = (y * s + x) * 2;
                int l = clamp255(la[i]);
                int a = clamp255(la[i + 1]);
                // NativeImage stores ABGR
                out[(oy + y) * SIZE + ox + x] = (a << 24) | (l << 16) | (l << 8) | l;
            }
        }
    }

    private static int clamp255(float v) {
        return Math.max(0, Math.min(255, Math.round(v * 255f)));
    }

    private static float smoothstep(float e0, float e1, float x) {
        float t = Math.max(0f, Math.min(1f, (x - e0) / (e1 - e0)));
        return t * t * (3f - 2f * t);
    }

    private static float edge(float u, float v) {
        return smoothstep(1.0f, 0.9f, Math.max(Math.abs(u), Math.abs(v)));
    }

    /**
     * Smoke puff: overlapping gaussian lobes give the billowy mass, domain-warped fractal noise gives fluffy, irregular
     * edges and internal density variation (which the erosion shader eats into as the puff ages). Smoke is stored
     * unshaded - it is lit at runtime from the real sun direction. Fire puffs keep a turbulent internal brightness.
     */
    private static void smoke(float[] la, int s, int seed, boolean fire) {
        int lobes = 9;
        float[] lx = new float[lobes], ly = new float[lobes], lr = new float[lobes];
        for (int k = 0; k < lobes; k++) {
            float ang = Noise.hash01(seed, k, 2, 0) * 6.2831855f;
            float d = Noise.hash01(seed, k, 3, 0) * 0.42f;
            lx[k] = (float) Math.cos(ang) * d;
            ly[k] = (float) Math.sin(ang) * d;
            lr[k] = 0.18f + Noise.hash01(seed, k, 4, 0) * 0.18f;
        }
        for (int y = 0; y < s; y++) {
            for (int x = 0; x < s; x++) {
                float u = (x + 0.5f) / s * 2f - 1f, v = (y + 0.5f) / s * 2f - 1f;
                float lob = 0f;
                for (int k = 0; k < lobes; k++) {
                    float dx = u - lx[k], dy = v - ly[k];
                    lob += (float) Math.exp(-(dx * dx + dy * dy) / (lr[k] * lr[k]) * 2.0f);
                }
                float wx = Noise.fbm2(u * 2f + seed, v * 2f, 4, seed) - 0.5f;
                float wy = Noise.fbm2(u * 2f, v * 2f + seed, 4, seed + 5) - 0.5f;
                float det = Noise.fbm2((u + wx * 0.9f) * 4.5f, (v + wy * 0.9f) * 4.5f, 6, seed + 9);
                float fine = Noise.fbm2(u * 11f + wx * 2f, v * 11f + wy * 2f, 4, seed + 21);
                float dens = Math.min(lob, 1.8f) * 0.66f + (det - 0.5f) * 1.2f + (fine - 0.5f) * 0.15f - 0.06f;
                if (fire) dens += (fine - 0.5f) * 0.4f;
                dens = Math.max(0f, Math.min(1f, dens));
                float r = (float) Math.sqrt(u * u + v * v);
                float e = smoothstep(0f, 1f, Math.max(0f, Math.min(1f, (1f - r) / 0.35f))) * edge(u, v);
                float a = (float) Math.pow(Math.min(1f, dens * 1.25f * e), 1.1);
                float lum = fire ? 0.55f + dens * 0.5f + (fine - 0.5f) * 0.5f : 0.9f + 0.2f * (det - 0.5f);
                la[(y * s + x) * 2] = Math.max(0f, Math.min(1f, lum));
                la[(y * s + x) * 2 + 1] = a;
            }
        }
    }

    /**
     * Fireball billow: many small gaussian lobes. Luminance is high on each lobe's crown and low in the crevices
     * between lobes, so the shader's per-texel fire ramp paints yellow-white crowns and deep red-brown folds.
     */
    private static void firePuff(float[] la, int s, int seed) {
        int lobes = 14;
        float[] lx = new float[lobes], ly = new float[lobes], lr = new float[lobes];
        for (int k = 0; k < lobes; k++) {
            float ang = Noise.hash01(seed, k, 2, 0) * 6.2831855f;
            float d = Noise.hash01(seed, k, 3, 0) * 0.5f;
            lx[k] = (float) Math.cos(ang) * d;
            ly[k] = (float) Math.sin(ang) * d;
            lr[k] = 0.12f + Noise.hash01(seed, k, 4, 0) * 0.18f;
        }
        for (int y = 0; y < s; y++) {
            for (int x = 0; x < s; x++) {
                float u = (x + 0.5f) / s * 2f - 1f, v = (y + 0.5f) / s * 2f - 1f;
                float lob = 0f, cauli = 0f;
                for (int k = 0; k < lobes; k++) {
                    float dx = u - lx[k], dy = v - ly[k];
                    float gk = (float) Math.exp(-(dx * dx + dy * dy) / (lr[k] * lr[k]) * 2.0f);
                    lob += gk;
                    cauli = Math.max(cauli, gk);
                }
                float wx = Noise.fbm2(u * 2f + seed, v * 2f, 4, seed) - 0.5f;
                float wy = Noise.fbm2(u * 2f, v * 2f + seed, 4, seed + 5) - 0.5f;
                float det = Noise.fbm2((u + wx * 0.8f) * 5f, (v + wy * 0.8f) * 5f, 6, seed + 9);
                float dens = Math.max(0f, Math.min(1f, Math.min(lob, 1.8f) * 0.75f + (det - 0.5f) * 0.9f - 0.05f));
                float r = (float) Math.sqrt(u * u + v * v);
                float e = smoothstep(0f, 1f, Math.max(0f, Math.min(1f, (1f - r) / 0.3f))) * edge(u, v);
                float a = Math.min(1f, dens * 1.6f * e);
                float lum = 0.15f + 0.95f * (float) Math.pow(cauli, 0.8) * (0.65f + 0.7f * (det - 0.5f));
                la[(y * s + x) * 2] = Math.max(0f, Math.min(1f, lum));
                la[(y * s + x) * 2 + 1] = a;
            }
        }
    }

    private static float sample(float[] d, int s, int x, int y) {
        x = Math.max(0, Math.min(s - 1, x));
        y = Math.max(0, Math.min(s - 1, y));
        return d[y * s + x];
    }

    private static void flame(float[] la, int s, int seed) {
        for (int y = 0; y < s; y++) {
            for (int x = 0; x < s; x++) {
                float u = (x + 0.5f) / s * 2f - 1f;
                float vv = 1f - (y + 0.5f) / s; // 0 bottom .. 1 top
                float width = 0.5f * (float) Math.pow(1f - vv, 0.65f) + 0.04f;
                float disp = (Noise.fbm2(vv * 3f + seed, seed * 0.1f, 3, seed) - 0.5f) * 0.7f * vv;
                float uu = u - disp;
                float core = smoothstep(width, width * 0.15f, Math.abs(uu)) * smoothstep(1.0f, 0.7f, vv) * smoothstep(0f, 0.1f, vv);
                float flick = Noise.fbm2(u * 3f, vv * 5f - seed, 4, seed + 1);
                float d = Math.max(0f, Math.min(1f, core * (0.8f + (flick - 0.5f) * 0.9f))) * edge(u, vv * 2f - 1f);
                la[(y * s + x) * 2] = 0.6f + 0.4f * core;
                la[(y * s + x) * 2 + 1] = d;
            }
        }
    }

    private static void spark(float[] la, int s) {
        for (int y = 0; y < s; y++) {
            for (int x = 0; x < s; x++) {
                float u = (x + 0.5f) / s * 2f - 1f, v = (y + 0.5f) / s * 2f - 1f;
                float a = (float) Math.exp(-(v * 7f) * (v * 7f)) * smoothstep(1f, 0.25f, Math.abs(u)) * (u > 0 ? 1f : 0.55f);
                la[(y * s + x) * 2] = 1f;
                la[(y * s + x) * 2 + 1] = a * edge(u, v);
            }
        }
    }

    /** 0 glow, 1 hot glow, 2 ember, 3 droplet, 4 soft disc */
    private static void radial(float[] la, int s, int type) {
        for (int y = 0; y < s; y++) {
            for (int x = 0; x < s; x++) {
                float u = (x + 0.5f) / s * 2f - 1f, v = (y + 0.5f) / s * 2f - 1f;
                float r2 = u * u + v * v, r = (float) Math.sqrt(r2);
                float a, l = 1f;
                switch (type) {
                    case 0 -> a = (float) Math.exp(-r2 * 4.5f) * smoothstep(1f, 0.85f, r);
                    case 1 -> a = Math.min(1f, (float) (Math.exp(-r2 * 20f) + Math.exp(-r2 * 4f) * 0.35f)) * smoothstep(1f, 0.85f, r);
                    case 2 -> a = (float) Math.exp(-r2 * 9f) * smoothstep(1f, 0.8f, r);
                    case 3 -> {
                        a = smoothstep(0.8f, 0.5f, r) * 0.9f;
                        l = 0.8f + 0.2f * smoothstep(0.5f, 0f, (float) Math.sqrt((u + 0.25f) * (u + 0.25f) + (v + 0.25f) * (v + 0.25f)));
                    }
                    default -> a = (float) Math.pow(smoothstep(1f, 0f, r), 1.6f) * (0.7f + 0.3f * Noise.fbm2(u * 3f, v * 3f, 4, 77));
                }
                la[(y * s + x) * 2] = l;
                la[(y * s + x) * 2 + 1] = a * edge(u, v);
            }
        }
    }

    private static void dust(float[] la, int s, int seed) {
        for (int y = 0; y < s; y++) {
            for (int x = 0; x < s; x++) {
                float u = (x + 0.5f) / s * 2f - 1f, v = (y + 0.5f) / s * 2f - 1f;
                float r = (float) Math.sqrt(u * u + v * v);
                float warp = Noise.fbm2(u * 1.7f + seed, v * 1.7f, 4, seed);
                float dens = smoothstep(1.0f, 0.2f, r + 0.5f * (warp - 0.5f));
                float grain = Noise.hash01(x, y, seed, 3);
                float n = Noise.fbm2(u * 6f, v * 6f, 4, seed + 9);
                float a = dens * (0.5f + 0.5f * n) * (0.78f + 0.22f * grain);
                la[(y * s + x) * 2] = 0.82f + 0.18f * grain - v * 0.06f;
                la[(y * s + x) * 2 + 1] = a * edge(u, v);
            }
        }
    }

    private static void scorch(float[] la, int s, int seed) {
        for (int y = 0; y < s; y++) {
            for (int x = 0; x < s; x++) {
                float u = (x + 0.5f) / s * 2f - 1f, v = (y + 0.5f) / s * 2f - 1f;
                float r = (float) Math.sqrt(u * u + v * v);
                float blob = smoothstep(1.0f, 0.1f, r + 0.6f * (Noise.fbm2(u * 1.8f + seed, v * 1.8f, 4, seed) - 0.5f));
                float ang = (float) Math.atan2(v, u);
                float rays = Noise.fbm2((float) Math.cos(ang) * 4f + seed, (float) Math.sin(ang) * 4f, 3, seed + 1);
                float streak = smoothstep(1.0f, 0.2f, r) * smoothstep(0.45f, 0.8f, rays);
                float a = Math.max(0f, Math.min(0.97f, blob * 0.9f + streak * 0.55f - 0.04f));
                a *= 0.75f + 0.25f * Noise.fbm2(u * 7f, v * 7f, 3, seed + 2);
                la[(y * s + x) * 2] = 0.04f + 0.1f * Noise.fbm2(u * 9f, v * 9f, 3, seed + 3);
                la[(y * s + x) * 2 + 1] = a * edge(u, v);
            }
        }
    }

    /** Radial streak burst: the instant the blast hurls material outward in every direction. */
    private static void burst(float[] la, int s) {
        for (int y = 0; y < s; y++) {
            for (int x = 0; x < s; x++) {
                float u = (x + 0.5f) / s * 2f - 1f, v = (y + 0.5f) / s * 2f - 1f;
                float r = (float) Math.sqrt(u * u + v * v);
                float ang = (float) Math.atan2(v, u);
                float cs = (float) Math.cos(ang), sn = (float) Math.sin(ang);
                float streak = Noise.fbm2(cs * 9f + 3f, sn * 9f - 2f, 4, 501);
                streak = (float) Math.pow(Math.max(0f, streak - 0.35f) / 0.65f, 1.6);
                float fine = Noise.fbm2(cs * 25f, sn * 25f, 3, 502);
                float rays = smoothstep(1.0f, 0.25f, r) * (0.25f + 1.2f * streak * (0.6f + 0.4f * fine));
                float core = (float) Math.exp(-r * r * 7f) * 0.9f;
                float clump = smoothstep(0.9f, 0.3f, r + 0.35f * (Noise.fbm2(u * 4f, v * 4f, 4, 503) - 0.5f)) * 0.35f;
                float a = Math.min(1f, rays + core + clump) * edge(u, v) * smoothstep(1f, 0.85f, r);
                la[(y * s + x) * 2] = 0.8f + 0.2f * fine;
                la[(y * s + x) * 2 + 1] = a;
            }
        }
    }

    private static void ring(float[] la, int s, boolean shell) {
        for (int y = 0; y < s; y++) {
            for (int x = 0; x < s; x++) {
                float u = (x + 0.5f) / s * 2f - 1f, v = (y + 0.5f) / s * 2f - 1f;
                float r = (float) Math.sqrt(u * u + v * v);
                float ang = (float) Math.atan2(v, u);
                float n = 0.6f + 0.4f * Noise.fbm2((float) Math.cos(ang) * 5f, (float) Math.sin(ang) * 5f + r * 3f, 4, shell ? 91 : 92);
                float a;
                if (shell) {
                    float q = (r - 0.82f) / 0.13f;
                    a = (float) Math.exp(-q * q) * 0.9f + smoothstep(0.82f, 0f, r) * 0.1f;
                } else {
                    float q = (r - 0.78f) / 0.075f;
                    a = ((float) Math.exp(-q * q) + smoothstep(0.78f, 0.0f, r) * 0.18f) * n;
                }
                a *= smoothstep(1f, 0.93f, r) * edge(u, v);
                la[(y * s + x) * 2] = 1f;
                la[(y * s + x) * 2 + 1] = Math.min(1f, a);
            }
        }
    }
}
