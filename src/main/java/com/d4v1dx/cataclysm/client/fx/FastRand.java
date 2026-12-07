package com.d4v1dx.cataclysm.client.fx;

/** Tiny xorshift RNG for effect spawning (not thread safe; one instance per owner). */
public final class FastRand {
    private long s;

    public FastRand(long seed) {
        s = seed == 0 ? 0x9E3779B97F4A7C15L : seed;
    }

    public long nextLong() {
        s ^= s << 13;
        s ^= s >>> 7;
        s ^= s << 17;
        return s;
    }

    public float f() {
        return (nextLong() >>> 40) * (1.0f / 16777216f);
    }

    /** uniform in [a,b) */
    public float range(float a, float b) {
        return a + (b - a) * f();
    }

    /** uniform in [-1,1) */
    public float s() {
        return f() * 2f - 1f;
    }

    public int nextInt(int bound) {
        return (int) ((nextLong() >>> 33) % bound);
    }

    public boolean chance(float p) {
        return f() < p;
    }

    /** writes a uniformly distributed unit vector into out */
    public void unit(float[] out) {
        float u = s(), phi = f() * 6.2831855f, r = (float) Math.sqrt(1 - u * u);
        out[0] = (float) Math.cos(phi) * r;
        out[1] = u;
        out[2] = (float) Math.sin(phi) * r;
    }
}
