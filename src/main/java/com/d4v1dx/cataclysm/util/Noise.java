package com.d4v1dx.cataclysm.util;

/**
 * Small, allocation-free hashed value noise used by both the crater solver (server) and the effects (client).
 * Thread safe (pure functions).
 */
public final class Noise {
    private Noise() {
    }

    public static int hash(int x, int y, int z, int seed) {
        int h = seed * 0x27d4eb2d;
        h ^= x * 0x165667b1;
        h = Integer.rotateLeft(h, 13) * 0x85ebca6b;
        h ^= y * 0xc2b2ae35;
        h = Integer.rotateLeft(h, 15) * 0x27d4eb2f;
        h ^= z * 0x9e3779b1;
        h ^= h >>> 16;
        h *= 0x7feb352d;
        h ^= h >>> 15;
        return h;
    }

    /** Uniform value in [0,1). */
    public static float hash01(int x, int y, int z, int seed) {
        return (hash(x, y, z, seed) >>> 8) * (1.0f / 16777216f);
    }

    private static float fade(float t) {
        return t * t * t * (t * (t * 6 - 15) + 10);
    }

    private static float lerp(float a, float b, float t) {
        return a + (b - a) * t;
    }

    /** Smooth 3D value noise in [0,1). */
    public static float value3(float x, float y, float z, int seed) {
        int xi = floor(x), yi = floor(y), zi = floor(z);
        float xf = fade(x - xi), yf = fade(y - yi), zf = fade(z - zi);
        float c000 = hash01(xi, yi, zi, seed), c100 = hash01(xi + 1, yi, zi, seed);
        float c010 = hash01(xi, yi + 1, zi, seed), c110 = hash01(xi + 1, yi + 1, zi, seed);
        float c001 = hash01(xi, yi, zi + 1, seed), c101 = hash01(xi + 1, yi, zi + 1, seed);
        float c011 = hash01(xi, yi + 1, zi + 1, seed), c111 = hash01(xi + 1, yi + 1, zi + 1, seed);
        float x00 = lerp(c000, c100, xf), x10 = lerp(c010, c110, xf);
        float x01 = lerp(c001, c101, xf), x11 = lerp(c011, c111, xf);
        return lerp(lerp(x00, x10, yf), lerp(x01, x11, yf), zf);
    }

    public static float value2(float x, float y, int seed) {
        int xi = floor(x), yi = floor(y);
        float xf = fade(x - xi), yf = fade(y - yi);
        float a = hash01(xi, yi, 0, seed), b = hash01(xi + 1, yi, 0, seed);
        float c = hash01(xi, yi + 1, 0, seed), d = hash01(xi + 1, yi + 1, 0, seed);
        return lerp(lerp(a, b, xf), lerp(c, d, xf), yf);
    }

    /** Fractal noise in roughly [0,1). */
    public static float fbm3(float x, float y, float z, int octaves, int seed) {
        float sum = 0, amp = 0.5f, norm = 0;
        for (int i = 0; i < octaves; i++) {
            sum += value3(x, y, z, seed + i * 1013) * amp;
            norm += amp;
            x *= 2.03f;
            y *= 2.03f;
            z *= 2.03f;
            amp *= 0.5f;
        }
        return sum / norm;
    }

    public static float fbm2(float x, float y, int octaves, int seed) {
        float sum = 0, amp = 0.5f, norm = 0;
        for (int i = 0; i < octaves; i++) {
            sum += value2(x, y, seed + i * 1013) * amp;
            norm += amp;
            x *= 2.03f;
            y *= 2.03f;
            amp *= 0.5f;
        }
        return sum / norm;
    }

    public static int floor(float v) {
        int i = (int) v;
        return v < i ? i - 1 : i;
    }
}
