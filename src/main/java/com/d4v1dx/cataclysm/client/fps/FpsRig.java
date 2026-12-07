package com.d4v1dx.cataclysm.client.fps;

import com.d4v1dx.cataclysm.CataclysmMod;
import net.minecraft.client.Minecraft;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;

import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * A skinned first-person rig (arms + weapon) loaded from the compact .fpsr format produced by tools/convert_glb.py.
 * Animation clips are stored as baked 3x4 skinning matrices per frame; skinning runs on the CPU into reusable buffers.
 */
public final class FpsRig {
    public record Clip(String name, float fps, int frames, float[] mats) {
        public float duration() {
            return (frames - 1) / fps;
        }
    }

    public final int meshes;
    public final int[] texSlot;
    public final float[][] pos, nor, uv, wts;
    public final byte[][] jnt;
    public final int[][] idx;
    public final int joints;
    public final Map<String, Clip> clips = new HashMap<>();
    public final float[][] skinPos, skinNor;
    /** a vertex at the very front of the slide, used to place the muzzle flash */
    public int muzzleMesh = -1, muzzleVert = -1;

    private static final Map<ResourceLocation, FpsRig> CACHE = new HashMap<>();
    private static final Map<ResourceLocation, Boolean> FAILED = new HashMap<>();

    public static FpsRig get(ResourceLocation loc) {
        FpsRig r = CACHE.get(loc);
        if (r != null || FAILED.containsKey(loc)) return r;
        try {
            Optional<Resource> res = Minecraft.getInstance().getResourceManager().getResource(loc);
            if (res.isEmpty()) throw new IllegalStateException("missing " + loc);
            byte[] data;
            try (InputStream in = res.get().open()) {
                data = in.readAllBytes();
            }
            r = new FpsRig(ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN));
            CACHE.put(loc, r);
            CataclysmMod.LOGGER.info("CATACLYSM loaded first-person rig {} ({} meshes, {} joints, clips {})", loc, r.meshes, r.joints, r.clips.keySet());
        } catch (Exception e) {
            CataclysmMod.LOGGER.error("CATACLYSM failed to load rig {}", loc, e);
            FAILED.put(loc, true);
        }
        return r;
    }

    private FpsRig(ByteBuffer b) {
        byte[] magic = new byte[4];
        b.get(magic);
        if (!"FPSR".equals(new String(magic, StandardCharsets.US_ASCII))) throw new IllegalStateException("bad rig file");
        b.getInt(); // version
        meshes = b.getInt();
        texSlot = new int[meshes];
        pos = new float[meshes][];
        nor = new float[meshes][];
        uv = new float[meshes][];
        wts = new float[meshes][];
        jnt = new byte[meshes][];
        idx = new int[meshes][];
        skinPos = new float[meshes][];
        skinNor = new float[meshes][];
        for (int m = 0; m < meshes; m++) {
            texSlot[m] = b.getInt();
            int n = b.getInt(), ni = b.getInt();
            float[] p = new float[n * 3], nn = new float[n * 3], t = new float[n * 2], w = new float[n * 4];
            byte[] j = new byte[n * 4];
            for (int v = 0; v < n; v++) {
                p[v * 3] = b.getFloat(); p[v * 3 + 1] = b.getFloat(); p[v * 3 + 2] = b.getFloat();
                nn[v * 3] = b.getFloat(); nn[v * 3 + 1] = b.getFloat(); nn[v * 3 + 2] = b.getFloat();
                t[v * 2] = b.getFloat(); t[v * 2 + 1] = b.getFloat();
                for (int k = 0; k < 4; k++) j[v * 4 + k] = b.get();
                for (int k = 0; k < 4; k++) w[v * 4 + k] = (b.get() & 0xFF) / 255f;
            }
            int[] ix = new int[ni];
            for (int i = 0; i < ni; i++) ix[i] = b.getInt();
            pos[m] = p; nor[m] = nn; uv[m] = t; wts[m] = w; jnt[m] = j; idx[m] = ix;
            skinPos[m] = new float[n * 3];
            skinNor[m] = new float[n * 3];
        }
        joints = b.getInt();
        int nc = b.getInt();
        for (int c = 0; c < nc; c++) {
            int len = b.getShort() & 0xFFFF;
            byte[] nb = new byte[len];
            b.get(nb);
            String name = new String(nb, StandardCharsets.UTF_8);
            float fps = b.getFloat();
            int frames = b.getInt();
            float[] mats = new float[frames * joints * 12];
            for (int i = 0; i < mats.length; i++) mats[i] = b.getFloat();
            clips.put(name, new Clip(name, fps, frames, mats));
        }
        findMuzzle();
    }

    private void findMuzzle() {
        Clip idle = clip("Idle");
        if (idle == null) return;
        float[] pose = new float[joints * 12];
        System.arraycopy(idle.mats, 0, pose, 0, pose.length);
        skin(pose);
        float best = -1e9f;
        for (int m = 0; m < meshes; m++) {
            if (texSlot[m] == 0) continue; // arms
            float[] p = skinPos[m];
            for (int v = 0; v < p.length / 3; v++) {
                if (p[v * 3 + 2] > best) {
                    best = p[v * 3 + 2];
                    muzzleMesh = m;
                    muzzleVert = v;
                }
            }
        }
    }

    /** Finds a clip by suffix, e.g. "Idle" matches "FPS_Pistol_Idle". */
    public Clip clip(String suffix) {
        for (Clip c : clips.values()) if (c.name.endsWith(suffix)) return c;
        return null;
    }

    /** Samples a clip into out (joints*12), linearly interpolating between baked frames. */
    public void sample(Clip c, float time, boolean loop, float[] out) {
        float f = time * c.fps;
        int last = c.frames - 1;
        if (loop) {
            f %= last;
            if (f < 0) f += last;
        } else {
            f = Math.max(0f, Math.min(last, f));
        }
        int i0 = (int) f, i1 = Math.min(last, i0 + 1);
        float t = f - i0;
        int stride = joints * 12;
        int a = i0 * stride, b = i1 * stride;
        float[] m = c.mats;
        for (int k = 0; k < stride; k++) out[k] = m[a + k] + (m[b + k] - m[a + k]) * t;
    }

    /** Linear skinning of every mesh into skinPos/skinNor. */
    public void skin(float[] pose) {
        for (int m = 0; m < meshes; m++) {
            float[] p = pos[m], nn = nor[m], w = wts[m], sp = skinPos[m], sn = skinNor[m];
            byte[] j = jnt[m];
            int n = p.length / 3;
            for (int v = 0; v < n; v++) {
                float x = p[v * 3], y = p[v * 3 + 1], z = p[v * 3 + 2];
                float nx = nn[v * 3], ny = nn[v * 3 + 1], nz = nn[v * 3 + 2];
                float ox = 0, oy = 0, oz = 0, qx = 0, qy = 0, qz = 0;
                for (int k = 0; k < 4; k++) {
                    float wk = w[v * 4 + k];
                    if (wk <= 0f) continue;
                    int o = (j[v * 4 + k] & 0xFF) * 12;
                    ox += wk * (pose[o] * x + pose[o + 1] * y + pose[o + 2] * z + pose[o + 3]);
                    oy += wk * (pose[o + 4] * x + pose[o + 5] * y + pose[o + 6] * z + pose[o + 7]);
                    oz += wk * (pose[o + 8] * x + pose[o + 9] * y + pose[o + 10] * z + pose[o + 11]);
                    qx += wk * (pose[o] * nx + pose[o + 1] * ny + pose[o + 2] * nz);
                    qy += wk * (pose[o + 4] * nx + pose[o + 5] * ny + pose[o + 6] * nz);
                    qz += wk * (pose[o + 8] * nx + pose[o + 9] * ny + pose[o + 10] * nz);
                }
                float l = (float) Math.sqrt(qx * qx + qy * qy + qz * qz) + 1e-6f;
                sp[v * 3] = ox; sp[v * 3 + 1] = oy; sp[v * 3 + 2] = oz;
                sn[v * 3] = qx / l; sn[v * 3 + 1] = qy / l; sn[v * 3 + 2] = qz / l;
            }
        }
    }
}
