package com.d4v1dx.cataclysm.client.fx;

/**
 * Expanding blast fronts. Each front displaces every CATACLYSM particle it sweeps over (smoke from earlier blasts gets
 * blown away), triggers camera shake when it reaches the player and drives the screen-space refraction ring.
 */
public final class Shockwaves {
    public static final int MAX = 8;
    public int count;
    public final double[] x = new double[MAX], y = new double[MAX], z = new double[MAX];
    public final float[] radius = new float[MAX], prevRadius = new float[MAX], maxRadius = new float[MAX], strength = new float[MAX];
    public final float[] speed = new float[MAX], power = new float[MAX], age = new float[MAX];
    public final boolean[] reachedCamera = new boolean[MAX];

    public void add(double px, double py, double pz, float pw) {
        int i;
        if (count < MAX) {
            i = count++;
        } else {
            i = 0;
            for (int k = 1; k < MAX; k++) if (strength[k] < strength[i]) i = k;
        }
        x[i] = px;
        y[i] = py;
        z[i] = pz;
        power[i] = pw;
        radius[i] = prevRadius[i] = 0.5f;
        maxRadius[i] = pw * 9f + 12f;
        speed[i] = 2.4f + pw * 0.35f; // blocks per tick (slowed down from reality so it can be seen)
        strength[i] = Math.min(0.9f, 0.08f + pw * 0.04f);
        age[i] = 0;
        reachedCamera[i] = false;
    }

    /** Advances fronts. Returns the strength of any front that just passed the camera (0 if none). */
    public float tick(double camX, double camY, double camZ) {
        float hit = 0f;
        for (int i = 0; i < count; ) {
            age[i]++;
            prevRadius[i] = radius[i];
            radius[i] += speed[i] * Math.max(0.35f, 1f - radius[i] / maxRadius[i]);
            strength[i] *= 0.9f;
            double dx = camX - x[i], dy = camY - y[i], dz = camZ - z[i];
            double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (!reachedCamera[i] && d <= radius[i]) {
                reachedCamera[i] = true;
                float falloff = (float) Math.max(0.0, 1.0 - d / (power[i] * 10.0 + 10.0));
                hit = Math.max(hit, falloff * Math.min(1.6f, power[i] / 4f));
            }
            if (radius[i] >= maxRadius[i] || strength[i] < 0.004f && reachedCamera[i]) {
                remove(i);
            } else {
                i++;
            }
        }
        return hit;
    }

    private void remove(int i) {
        int last = --count;
        x[i] = x[last];
        y[i] = y[last];
        z[i] = z[last];
        radius[i] = radius[last];
        prevRadius[i] = prevRadius[last];
        maxRadius[i] = maxRadius[last];
        strength[i] = strength[last];
        speed[i] = speed[last];
        power[i] = power[last];
        age[i] = age[last];
        reachedCamera[i] = reachedCamera[last];
    }

    public void clear() {
        count = 0;
    }
}
