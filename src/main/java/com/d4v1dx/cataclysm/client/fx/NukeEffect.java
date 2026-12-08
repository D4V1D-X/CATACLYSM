package com.d4v1dx.cataclysm.client.fx;

import com.d4v1dx.cataclysm.client.ScreenEffects;
import com.d4v1dx.cataclysm.client.render.FxAtlas;
import com.d4v1dx.cataclysm.network.NukeFxPacket;
import com.d4v1dx.cataclysm.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Nuclear detonation, seen from anywhere in the dimension: a blinding flash, a white-hot fireball that swells and
 * rises, cooling into an orange-glowing, rolling mushroom cap (gas rises through the middle, spreads over the top,
 * rolls down the outside and is drawn back in underneath), a pale stem sucked up from the ground, condensation rings
 * that flash white around the stem, and a dirty base surge racing outward along the ground. The sound arrives late, at
 * the speed of sound, followed by the shock.
 */
public final class NukeEffect implements FxEffect {
    private static final int LIFE = 1100;
    private final double x, y, z;
    private final float R, S, fb, hCap;
    private final FastRand r = new FastRand(0x4E554B45L);
    private int age;
    private boolean heard, flashed;

    public NukeEffect(NukeFxPacket pkt) {
        x = pkt.x;
        y = pkt.y;
        z = pkt.z;
        R = pkt.radius;
        S = Math.max(0.5f, R / 110f);
        fb = 16f * S;
        hCap = 135f * S;
    }

    private double capY(float t) {
        return y + fb * 0.9 + hCap * (1 - Math.exp(-t / 230.0));
    }

    private float riseSpeed(float t) {
        return (float) (hCap / 230.0 * Math.exp(-t / 230.0));
    }

    private float capR(float t) {
        return fb * (0.8f + 1.9f * (float) (1 - Math.exp(-t / 210.0)));
    }

    @Override
    public int particleBudget() {
        return age < LIFE ? 12000 : 0;
    }

    @Override
    public float viewDistance() {
        return 1400f;
    }

    @Override
    public boolean tick(ClientLevel level) {
        age++;
        Minecraft mc = Minecraft.getInstance();
        Particles p = FxEngine.INSTANCE.particles;
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        double dist = cam.distanceTo(new Vec3(x, y, z));

        if (!flashed) {
            flashed = true;
            Vec3 look = new Vec3(mc.gameRenderer.getMainCamera().getLookVector());
            Vec3 to = new Vec3(x - cam.x, y + fb - cam.y, z - cam.z).normalize();
            float facing = (float) Math.max(0, look.dot(to));
            ScreenEffects.addFlash(Math.min(1f, (float) (0.35 + 0.65 * facing) * (float) Math.min(1.0, 4.0 * R / Math.max(1, dist))), false);
        }
        // sound and shock arrive at the speed of sound (~17 blocks a tick)
        if (!heard && age >= dist / 17.0) {
            heard = true;
            float vol = (float) Math.max(0.35, Math.min(1.0, 1.6 - dist / (R * 6.0)));
            mc.getSoundManager().play(new SimpleSoundInstance(ModSounds.NUKE_BLAST.get().getLocation(), SoundSource.BLOCKS, vol, 1f,
                    RandomSource.create(), false, 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true));
            ScreenEffects.addTrauma((float) Math.max(0.15, Math.min(1.0, R * 0.9 / Math.max(1, dist))));
        }

        float t = age;
        double cy = capY(t);
        float cr = capR(t), rm = cr * 0.46f, rise = riseSpeed(t);

        // fireball: white-hot shell swelling in the first two seconds
        if (age < 40) {
            float rad = fb * (1f - (float) Math.exp(-age / 5.0));
            for (int i = 0; i < 26; i++) {
                float[] u = unit();
                int k = p.spawn(Particles.FIRE, x + u[0] * rad * 0.85, y + fb * 0.6 + u[1] * rad * 0.85 + age * 0.1, z + u[2] * rad * 0.85,
                        u[0] * 0.1f * S, u[1] * 0.1f * S + 0.05f, u[2] * 0.1f * S, 22 + r.f() * 16, fb * 0.35f, fb * 0.6f, FxAtlas.FIRE + r.nextInt(FxAtlas.FIRE_COUNT), 1f);
                if (k >= 0) p.heat[k] = 1f;
            }
            if (age < 14) {
                int g = p.spawn(Particles.GLOW, x, y + fb * 0.7, z, 0, 0, 0, 6, fb * 2.2f, fb * 2.6f, FxAtlas.GLOW_HOT, 1f);
                if (g >= 0) p.color(g, 1f, 0.97f, 0.9f, 1f);
            }
        }
        // glowing core inside the rising cap, cooling from orange to dull red
        if (age > 12 && age < 420) {
            float glow = 1f - age / 450f;
            for (int i = 0; i < 6; i++) {
                double th = r.f() * Math.PI * 2, ph = r.f() * Math.PI * 2;
                double rr = cr + rm * 0.55 * Math.cos(ph);
                int k = p.spawn(Particles.FIRE, x + Math.cos(th) * rr, cy + rm * 0.55 * Math.sin(ph), z + Math.sin(th) * rr,
                        0, rise, 0, 40 + r.f() * 40, rm * 0.55f, rm * 0.8f, FxAtlas.FIRE + r.nextInt(FxAtlas.FIRE_COUNT), 0.95f);
                if (k >= 0) {
                    p.heat[k] = 0.25f + 0.65f * glow;
                    p.buoy[k] = 0f;
                    p.drag[k] = 0.02f;
                }
            }
        }
        // the rolling mushroom cap
        if (age > 8 && age < 760) {
            int n = age < 420 ? 9 : 4;
            float roll = 0.22f * S * Math.max(0.15f, 1f - age / 900f);
            for (int i = 0; i < n; i++) {
                double th = r.f() * Math.PI * 2, ph = r.f() * Math.PI * 2;
                double ct = Math.cos(th), st = Math.sin(th), cp = Math.cos(ph), sp = Math.sin(ph);
                double rr = cr + rm * cp;
                double px = x + ct * rr, py = cy + rm * sp * 0.62, pz = z + st * rr;
                // poloidal roll: up through the middle, out over the top, down the outside, in underneath
                float vr = (float) (sp * roll), vy = (float) (-cp * roll) + rise;
                float size = rm * (0.55f + r.f() * 0.35f);
                int k = p.spawn(Particles.SMOKE, px, py, pz, (float) ct * vr, vy, (float) st * vr, 900 + r.f() * 600,
                        size, size * 1.45f, FxAtlas.SMOKE + r.nextInt(FxAtlas.SMOKE_COUNT), 0.95f);
                if (k >= 0) {
                    float under = (float) Math.max(0, -sp);
                    float shade = 0.95f - under * 0.35f;
                    p.color(k, 0.58f * shade, 0.47f * shade, 0.38f * shade, 0.92f);
                    p.drag[k] = 0.012f;
                    p.buoy[k] = 0f;
                    p.turb[k] = 0.004f;
                    p.windK[k] = 0.006f;
                    sky(p, k);
                }
            }
        }
        // the stem, sucked up from the ground into the cap
        if (age > 14 && age < 820) {
            double top = cy - rm * 0.6;
            for (int i = 0; i < 6; i++) {
                double hgt = y + r.f() * (top - y);
                double frac = (hgt - y) / Math.max(1, top - y);
                double skirt = frac < 0.22 ? Math.pow(1 - frac / 0.22, 2) * fb * 1.1 : 0;
                double sr = fb * (0.26 + 0.1 * frac) + skirt;
                double a = r.f() * Math.PI * 2, d = Math.sqrt(r.f()) * sr;
                float up = rise * 1.25f + 0.06f * S;
                int k = p.spawn(Particles.SMOKE, x + Math.cos(a) * d, hgt, z + Math.sin(a) * d,
                        (float) -Math.cos(a) * 0.03f * S, up, (float) -Math.sin(a) * 0.03f * S, 420 + r.f() * 360,
                        fb * 0.5f, fb * 0.8f, FxAtlas.SMOKE + r.nextInt(FxAtlas.SMOKE_COUNT), 0.9f);
                if (k >= 0) {
                    float c = (float) (0.86 - 0.16 * frac);
                    p.color(k, c, c * 0.97f, c * 0.93f, 0.8f);
                    p.drag[k] = 0.02f;
                    p.buoy[k] = 0.0006f;
                    sky(p, k);
                }
            }
        }
        // condensation (Wilson) rings flashing white around the stem
        if (age > 22 && age < 170) {
            float ringR = fb * 1.3f + (age - 22) * 0.6f * S;
            float fade = 1f - (age - 22) / 148f;
            for (int ring = 0; ring < 2; ring++) {
                double hy = y + hCap * (ring == 0 ? 0.42 : 0.62);
                for (int i = 0; i < 8; i++) {
                    double a = r.f() * Math.PI * 2, d = ringR * (0.82 + 0.18 * r.f());
                    int k = p.spawn(Particles.SMOKE, x + Math.cos(a) * d, hy + r.s() * 2 * S, z + Math.sin(a) * d,
                            (float) Math.cos(a) * 0.08f * S, 0.01f, (float) Math.sin(a) * 0.08f * S, 120 + r.f() * 120,
                            9f * S, 13f * S, FxAtlas.SMOKE + r.nextInt(FxAtlas.SMOKE_COUNT), 0.85f);
                    if (k >= 0) {
                        p.color(k, 0.97f, 0.97f, 0.98f, 0.75f * fade);
                        p.buoy[k] = 0f;
                        p.drag[k] = 0.03f;
                        sky(p, k);
                    }
                }
            }
        }
        // base surge: a ring of dust racing out along the ground
        if (age > 4 && age < 280) {
            float rs = R * 0.95f * (float) (1 - Math.exp(-age / 70.0));
            for (int i = 0; i < 10; i++) {
                double a = r.f() * Math.PI * 2, d = rs * (0.85 + 0.15 * r.f());
                int gx = (int) Math.floor(x + Math.cos(a) * d), gz = (int) Math.floor(z + Math.sin(a) * d);
                double gy = level.hasChunk(gx >> 4, gz >> 4) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, gx, gz) : y;
                float out = 0.22f * S * (1f - age / 300f);
                int k = p.spawn(Particles.DUST, gx + 0.5, gy + 1.5 + r.f() * 4 * S, gz + 0.5,
                        (float) Math.cos(a) * out, 0.02f, (float) Math.sin(a) * out, 1000 + r.f() * 700,
                        8f * S, 16f * S, FxAtlas.SMOKE + r.nextInt(FxAtlas.SMOKE_COUNT), 0.9f);
                if (k >= 0) {
                    p.color(k, 0.58f, 0.51f, 0.43f, 0.85f);
                    p.buoy[k] = 0.0004f;
                    p.grav[k] = 0f;
                    p.drag[k] = 0.015f;
                    sky(p, k);
                }
            }
        }
        return age < LIFE;
    }

    /** High in the sky (often over unloaded chunks): lit by the open sky, no terrain sampling or collisions. */
    private static void sky(Particles p, int k) {
        p.flags[k] &= ~(Particles.F_LIT | Particles.F_COLLIDE);
        p.light[k] = 0.07f + 0.93f * FxEngine.skyBrightness;
    }

    private float[] unit() {
        float ux, uy, uz, l;
        do {
            ux = r.s();
            uy = r.s();
            uz = r.s();
            l = ux * ux + uy * uy + uz * uz;
        } while (l > 1f || l < 1e-4f);
        l = (float) Math.sqrt(l);
        return new float[]{ux / l, uy / l, uz / l};
    }

    @Override
    public void contributeLight(LightSources lights, float partial) {
        float t = age + partial;
        if (t > 420) return;
        double cy = capY(t);
        if (t < 20) lights.add(x, y + fb, z, 160f * S, 4f * (1 - t / 20f) + 1.5f, 1f, 0.95f, 0.85f);
        else lights.add(x, cy, z, 120f * S, 1.6f * (1 - t / 420f), 1f, 0.55f, 0.25f);
    }
}
