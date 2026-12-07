package com.d4v1dx.cataclysm.client.fx;

/** Up to 16 transient point lights (fireballs, flare-ups) used to tint nearby smoke and debris. Rebuilt every frame. */
public final class LightSources {
    public static final int MAX = 16;
    public int count;
    public final double[] x = new double[MAX], y = new double[MAX], z = new double[MAX];
    public final float[] radius = new float[MAX], intensity = new float[MAX], r = new float[MAX], g = new float[MAX], b = new float[MAX];

    public void clear() {
        count = 0;
    }

    public void add(double px, double py, double pz, float rad, float inten, float cr, float cg, float cb) {
        if (inten <= 0.01f) return;
        int i;
        if (count < MAX) {
            i = count++;
        } else {
            // replace the weakest
            i = 0;
            for (int k = 1; k < MAX; k++) if (intensity[k] < intensity[i]) i = k;
            if (intensity[i] >= inten) return;
        }
        x[i] = px;
        y[i] = py;
        z[i] = pz;
        radius[i] = rad;
        intensity[i] = inten;
        r[i] = cr;
        g[i] = cg;
        b[i] = cb;
    }

    /** Total light (0..~2) at a point, used for debris and decals. */
    public float at(double px, double py, double pz) {
        float sum = 0;
        for (int l = 0; l < count; l++) {
            double dx = px - x[l], dy = py - y[l], dz = pz - z[l];
            float q = 1f - (float) ((dx * dx + dy * dy + dz * dz) / (radius[l] * radius[l]));
            if (q > 0) sum += q * q * intensity[l];
        }
        return sum;
    }
}
