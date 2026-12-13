package com.d4v1dx.cataclysm.client.fx;

import com.d4v1dx.cataclysm.CataclysmMod;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL30;

import java.nio.ByteBuffer;

/**
 * A tiling 64³ noise volume for the ray-marched clouds: red is Perlin-Worley (billowy cauliflower lumps), green is
 * Worley fbm (for eroding the edges into wisps). It tiles in all three axes, so the clouds can wrap it a whole number
 * of times round a ring without a seam. Built once on a worker thread, uploaded on the render thread.
 */
public final class NukeNoise {
    static final int N = 64;
    private static volatile ByteBuffer data;
    private static int tex = -1;
    private static boolean started;

    private NukeNoise() {
    }

    /** Starts building the volume in the background (cheap to call repeatedly). */
    public static synchronized void prepare() {
        if (started) return;
        started = true;
        Thread t = new Thread(() -> {
            long t0 = System.nanoTime();
            data = build();
            CataclysmMod.LOGGER.info("CATACLYSM cloud noise ready in {} ms", (System.nanoTime() - t0) / 1_000_000);
        }, "cataclysmx-cloud-noise");
        t.setDaemon(true);
        t.setPriority(Thread.MIN_PRIORITY);
        t.start();
    }

    /** GL texture id, or -1 while still building. Render thread only. */
    public static int texture() {
        if (tex >= 0) return tex;
        prepare();
        ByteBuffer d = data;
        if (d == null) return -1;
        tex = GL11.glGenTextures();
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, tex);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_WRAP_S, GL11.GL_REPEAT);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_WRAP_T, GL11.GL_REPEAT);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL12.GL_TEXTURE_WRAP_R, GL11.GL_REPEAT);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 1);
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GL11.glPixelStorei(GL12.GL_UNPACK_IMAGE_HEIGHT, 0);
        GL11.glPixelStorei(GL12.GL_UNPACK_SKIP_IMAGES, 0);
        GL12.glTexImage3D(GL12.GL_TEXTURE_3D, 0, GL30.GL_RG8, N, N, N, 0, GL30.GL_RG, GL11.GL_UNSIGNED_BYTE, d);
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);
        return tex;
    }

    // ------------------------------------------------------------------ generation

    private static int hsh(int x) {
        x ^= x >>> 16;
        x *= 0x7feb352d;
        x ^= x >>> 15;
        x *= 0x846ca68b;
        x ^= x >>> 16;
        return x;
    }

    private static float rnd(int x, int y, int z, int s) {
        return (hsh((x * 73856093) ^ (y * 19349663) ^ (z * 83492791) ^ (s * -1640531535)) & 0xffffff) / 16777216f;
    }

    private static int wrap(int v, int p) {
        return ((v % p) + p) % p;
    }

    private static float worley(float x, float y, float z, int cells, int seed) {
        x *= cells;
        y *= cells;
        z *= cells;
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y), iz = (int) Math.floor(z);
        float best = 9f;
        for (int dz = -1; dz <= 1; dz++)
            for (int dy = -1; dy <= 1; dy++)
                for (int dx = -1; dx <= 1; dx++) {
                    int cx = ix + dx, cy = iy + dy, cz = iz + dz;
                    int wx = wrap(cx, cells), wy = wrap(cy, cells), wz = wrap(cz, cells);
                    float px = cx + rnd(wx, wy, wz, seed), py = cy + rnd(wx, wy, wz, seed + 1), pz = cz + rnd(wx, wy, wz, seed + 2);
                    float d = (px - x) * (px - x) + (py - y) * (py - y) + (pz - z) * (pz - z);
                    if (d < best) best = d;
                }
        return (float) Math.sqrt(best);
    }

    private static float grad(int x, int y, int z, int p, float fx, float fy, float fz) {
        int h = hsh((wrap(x, p) * 73856093) ^ (wrap(y, p) * 19349663) ^ (wrap(z, p) * 83492791)) & 15;
        float u = h < 8 ? fx : fy, v = h < 4 ? fy : (h == 12 || h == 14 ? fx : fz);
        return ((h & 1) != 0 ? -u : u) + ((h & 2) != 0 ? -v : v);
    }

    private static float fade(float t) {
        return t * t * t * (t * (t * 6 - 15) + 10);
    }

    private static float perlin(float x, float y, float z, int p) {
        x *= p;
        y *= p;
        z *= p;
        int ix = (int) Math.floor(x), iy = (int) Math.floor(y), iz = (int) Math.floor(z);
        float fx = x - ix, fy = y - iy, fz = z - iz, u = fade(fx), v = fade(fy), w = fade(fz);
        float g000 = grad(ix, iy, iz, p, fx, fy, fz), g100 = grad(ix + 1, iy, iz, p, fx - 1, fy, fz);
        float g010 = grad(ix, iy + 1, iz, p, fx, fy - 1, fz), g110 = grad(ix + 1, iy + 1, iz, p, fx - 1, fy - 1, fz);
        float g001 = grad(ix, iy, iz + 1, p, fx, fy, fz - 1), g101 = grad(ix + 1, iy, iz + 1, p, fx - 1, fy, fz - 1);
        float g011 = grad(ix, iy + 1, iz + 1, p, fx, fy - 1, fz - 1), g111 = grad(ix + 1, iy + 1, iz + 1, p, fx - 1, fy - 1, fz - 1);
        float x00 = g000 + (g100 - g000) * u, x10 = g010 + (g110 - g010) * u, x01 = g001 + (g101 - g001) * u, x11 = g011 + (g111 - g011) * u;
        float y0 = x00 + (x10 - x00) * v, y1 = x01 + (x11 - x01) * v;
        return y0 + (y1 - y0) * w;
    }

    static ByteBuffer build() {
        ByteBuffer b = BufferUtils.createByteBuffer(N * N * N * 2);
        for (int z = 0; z < N; z++)
            for (int y = 0; y < N; y++)
                for (int x = 0; x < N; x++) {
                    float fx = (x + 0.5f) / N, fy = (y + 0.5f) / N, fz = (z + 0.5f) / N;
                    float pf = 0.5f + 0.5f * (perlin(fx, fy, fz, 4) * 0.6f + perlin(fx, fy, fz, 8) * 0.3f + perlin(fx, fy, fz, 16) * 0.1f) * 1.4f;
                    float wf = (1 - worley(fx, fy, fz, 4, 11)) * 0.625f + (1 - worley(fx, fy, fz, 8, 23)) * 0.25f + (1 - worley(fx, fy, fz, 16, 37)) * 0.125f;
                    float pw = Math.max(0f, Math.min(1f, wf + (pf - 0.5f) * 0.6f));
                    float ef = (1 - worley(fx, fy, fz, 8, 51)) * 0.625f + (1 - worley(fx, fy, fz, 16, 67)) * 0.25f + (1 - worley(fx, fy, fz, 32, 79)) * 0.125f;
                    b.put((byte) Math.round(pw * 255f));
                    b.put((byte) Math.round(Math.max(0f, Math.min(1f, ef)) * 255f));
                }
        b.flip();
        return b;
    }
}
