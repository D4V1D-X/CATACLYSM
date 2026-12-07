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
    public static final int RING = 32, SHELL = 33;
    public static final int SPRITES = 34;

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
            else if (i < GLOW) smoke(rgba, CELL, 2000 + i * 91, true);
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
        IntStream.range(0, 2).parallel().forEach(i -> {
            float[] rgba = new float[256 * 256 * 2];
            ring(rgba, 256, i == 1);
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

    /** Cauliflower-like puff: gaussian lobes + fbm, shaded by its own density gradient. */
    private static void smoke(float[] la, int s, int seed, boolean fire) {
        float[] dens = new float[s * s];
        int lobes = 7 + (int) (Noise.hash01(seed, 1, 0, 0) * 6);
        float[] lx = new float[lobes], ly = new float[lobes], lr = new float[lobes];
        for (int k = 0; k < lobes; k++) {
            float ang = Noise.hash01(seed, k, 2, 0) * 6.2831855f;
            float d = Noise.hash01(seed, k, 3, 0) * 0.42f;
            lx[k] = (float) Math.cos(ang) * d;
            ly[k] = (float) Math.sin(ang) * d;
            lr[k] = 0.2f + Noise.hash01(seed, k, 4, 0) * 0.24f;
        }
        for (int y = 0; y < s; y++) {
            for (int x = 0; x < s; x++) {
                float u = (x + 0.5f) / s * 2f - 1f, v = (y + 0.5f) / s * 2f - 1f;
                float d = 0f;
                for (int k = 0; k < lobes; k++) {
                    float dx = u - lx[k], dy = v - ly[k];
                    d += (float) Math.exp(-(dx * dx + dy * dy) / (lr[k] * lr[k]) * 2.0f);
                }
                float warp = Noise.fbm2(u * 2.2f + seed, v * 2.2f, 4, seed);
                float n = Noise.fbm2(u * (fire ? 5.5f : 4f) + warp * 1.3f, v * (fire ? 5.5f : 4f) - warp, 5, seed + 7);
                float f = d * 0.7f + (n - 0.5f) * (fire ? 1.3f : 1.0f) + (warp - 0.5f) * 0.35f;
                float r = (float) Math.sqrt(u * u + v * v);
                float e = smoothstep(1.0f, 0.68f, r) * edge(u, v);
                dens[y * s + x] = Math.max(0f, Math.min(1f, (f - 0.24f) * 1.7f)) * e;
            }
        }
        for (int y = 0; y < s; y++) {
            for (int x = 0; x < s; x++) {
                float d = dens[y * s + x];
                float gx = (sample(dens, s, x + 4, y) - sample(dens, s, x - 4, y)) * 0.5f;
                float gy = (sample(dens, s, x, y + 4) - sample(dens, s, x, y - 4)) * 0.5f;
                float v = (y + 0.5f) / s * 2f - 1f;
                float lum;
                if (fire) {
                    float detail = Noise.fbm2(x * 0.09f, y * 0.09f, 3, seed + 3);
                    lum = 0.55f + d * 0.55f + (detail - 0.5f) * 0.45f;
                } else {
                    // lit from above-left, self-shadowed underneath
                    lum = 0.68f + gy * 1.5f - gx * 0.45f - v * 0.14f;
                    lum += (Noise.fbm2(x * 0.11f, y * 0.11f, 3, seed + 5) - 0.5f) * 0.18f;
                    lum = 0.4f + 0.6f * Math.max(0f, Math.min(1.1f, lum));
                }
                la[(y * s + x) * 2] = lum;
                la[(y * s + x) * 2 + 1] = (float) Math.pow(d, fire ? 0.8 : 0.95);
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
