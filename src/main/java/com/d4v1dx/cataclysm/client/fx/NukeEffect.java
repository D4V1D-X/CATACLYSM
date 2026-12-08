package com.d4v1dx.cataclysm.client.fx;

import com.d4v1dx.cataclysm.client.ScreenEffects;
import com.d4v1dx.cataclysm.client.render.FxAtlas;
import com.d4v1dx.cataclysm.network.NukeFxPacket;
import com.d4v1dx.cataclysm.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Nuclear surface burst as seen from anywhere in the dimension, following the real sequence:
 * <ol>
 * <li>the double flash (a blinding pulse, a brief dip, a second longer one) and a white-hot fireball swelling out of
 * the ground;</li>
 * <li>a white condensation dome racing out with the shock front, and a spray of dark ejecta from the crater;</li>
 * <li>the fireball rising and turning inside out into a rolling toroidal cap that glows orange from within and cools
 * to dirty brown, shaded by the sun on one side; a pale stem sucked up from a dust skirt; condensation rings; a thin
 * ice cap (pileus) above the top while it climbs fast;</li>
 * <li>the base surge: a wall of dust rolling outward across the land;</li>
 * <li>the sound and shock arriving late, at the speed of sound, with dust blowing past and a long rumble;</li>
 * <li>minutes later the cloud spreads, drifts with the wind, thins and fades away.</li>
 * </ol>
 */
public final class NukeEffect implements FxEffect {
    private static final int LIFE = 1600;
    private final double x, y, z;
    private final float R, S, fb, hCap;
    private final FastRand r = new FastRand(0x4E554B45L);
    private int age;
    private boolean heard, rumbled, flashed1, flashed2, shockDust;

    public NukeEffect(NukeFxPacket pkt) {
        x = pkt.x;
        y = pkt.y;
        z = pkt.z;
        R = pkt.radius;
        S = Math.max(0.5f, R / 110f);
        fb = 13.5f * S;
        hCap = 128f * S;
    }

    private double capY(float t) {
        return y + fb * 0.8 + hCap * (1 - Math.exp(-t / 260.0));
    }

    private float riseSpeed(float t) {
        return (float) (hCap / 260.0 * Math.exp(-t / 260.0));
    }

    private float capR(float t) {
        return fb * (0.8f + 2.3f * (float) (1 - Math.exp(-t / 240.0))) + Math.max(0, t - 700) * 0.02f * S; // keeps spreading
    }

    @Override
    public int particleBudget() {
        return age < LIFE ? 20000 : 0;
    }

    @Override
    public float viewDistance() {
        return 2400f;
    }

    private static float sunShade(double nx, double ny, double nz) {
        double d = nx * FxLight.sunX + ny * FxLight.sunY + nz * FxLight.sunZ;
        return (float) (0.5 + 0.5 * Math.max(0, d) * FxLight.day + 0.12);
    }

    @Override
    public boolean tick(ClientLevel level) {
        age++;
        Minecraft mc = Minecraft.getInstance();
        Particles p = FxEngine.INSTANCE.particles;
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        double dist = cam.distanceTo(new Vec3(x, y, z));
        Vec3 look = new Vec3(mc.gameRenderer.getMainCamera().getLookVector());
        Vec3 to = new Vec3(x - cam.x, y + fb - cam.y, z - cam.z).normalize();
        float facing = (float) Math.max(0, look.dot(to));
        float near = (float) Math.min(1.0, 5.0 * R / Math.max(1, dist));

        // ---- the double flash
        if (!flashed1) {
            flashed1 = true;
            ScreenEffects.addFlash(Math.min(1f, (0.4f + 0.6f * facing) * near), false);
        }
        if (!flashed2 && age >= 7) {
            flashed2 = true;
            ScreenEffects.addFlash(Math.min(0.9f, (0.3f + 0.6f * facing) * near), true);
        }
        // ---- sound and shock arrive at the speed of sound (~17 blocks a tick)
        double arrive = dist / 17.0;
        if (!heard && age >= arrive) {
            heard = true;
            play(mc, ModSounds.NUKE_BLAST.get(), (float) Math.max(0.35, Math.min(1.0, 1.7 - dist / (R * 6.0))));
            ScreenEffects.addTrauma((float) Math.max(0.2, Math.min(1.0, R * 1.0 / Math.max(1, dist))));
        }
        if (!rumbled && age >= arrive + 60) {
            rumbled = true;
            play(mc, ModSounds.NUKE_RUMBLE.get(), (float) Math.max(0.25, Math.min(0.8, 1.3 - dist / (R * 8.0))));
        }
        // dust and debris blowing past the camera when the front reaches you
        if (!shockDust && age >= arrive && dist < R * 1.4) {
            shockDust = true;
            Vec3 away = new Vec3(cam.x - x, 0, cam.z - z).normalize();
            float k = (float) Math.max(0.2, 1 - dist / (R * 1.4));
            for (int i = 0; i < (int) (90 * k) + 10; i++) {
                double px = cam.x + r.s() * 14, py = cam.y + r.s() * 4 - 1, pz = cam.z + r.s() * 14;
                float sp = (0.6f + r.f() * 0.8f) * k;
                int q = p.spawn(Particles.DUST, px - away.x * 10, py, pz - away.z * 10, (float) away.x * sp, 0.04f, (float) away.z * sp,
                        60 + r.f() * 80, 1.5f, 4.5f, FxAtlas.SMOKE + r.nextInt(FxAtlas.SMOKE_COUNT), 0.8f);
                if (q >= 0) p.color(q, 0.6f, 0.53f, 0.45f, 0.55f);
            }
        }

        float t = age;
        double cy = capY(t);
        float cr = capR(t), rm = cr * 0.44f, rise = riseSpeed(t);

        // ---- fireball: white-hot swelling sphere and blinding core
        if (age < 70) {
            float grow = 1f - (float) Math.exp(-age / 6.0);
            float rad = fb * grow;
            double fy = y + fb * 0.55 + Math.max(0, age - 20) * rise * 0.7;
            for (int i = 0; i < 30; i++) {
                float[] u = unit();
                if (u[1] < -0.2f) u[1] = -u[1] * 0.3f; // it sits on the ground
                int k = p.spawn(Particles.FIRE, x + u[0] * rad * 0.85, fy + u[1] * rad * 0.85, z + u[2] * rad * 0.85,
                        u[0] * 0.12f * S, u[1] * 0.12f * S + 0.06f, u[2] * 0.12f * S, 26 + r.f() * 20, fb * 0.32f, fb * 0.55f,
                        FxAtlas.FIRE + r.nextInt(FxAtlas.FIRE_COUNT), 1f);
                if (k >= 0) {
                    p.heat[k] = 1f - age / 140f;
                    sky(p, k);
                }
            }
            if (age < 18) {
                int g = p.spawn(Particles.GLOW, x, fy, z, 0, 0, 0, 6, fb * 2.6f, fb * 3.2f, FxAtlas.GLOW_HOT, 1f);
                if (g >= 0) p.color(g, 1f, 0.98f, 0.92f, 1f);
            }
        }
        // ---- condensation dome: a white shell riding out on the shock front, gone in seconds
        if (age > 2 && age < 46) {
            float rs = Math.min(R * 0.8f, 4f + age * 5.2f * S);
            float fade = 1f - (age - 2) / 44f;
            for (int i = 0; i < 26; i++) {
                float[] u = unit();
                u[1] = Math.abs(u[1]);
                int k = p.spawn(Particles.STEAM, x + u[0] * rs, y + u[1] * rs * 0.75, z + u[2] * rs, u[0] * 0.1f, 0.02f, u[2] * 0.1f,
                        18 + r.f() * 14, 8f * S, 14f * S, FxAtlas.SMOKE + r.nextInt(FxAtlas.SMOKE_COUNT), 0.8f);
                if (k >= 0) {
                    p.color(k, 0.98f, 0.98f, 1f, 0.42f * fade);
                    sky(p, k);
                }
            }
        }
        // ---- ejecta: dark debris thrown up and out of the crater
        if (age < 26) {
            for (int i = 0; i < 12; i++) {
                double a = r.f() * Math.PI * 2;
                float out = (0.5f + r.f() * 1.3f) * S, up = (0.8f + r.f() * 1.6f) * S;
                int k = p.spawn(Particles.DUST, x + Math.cos(a) * fb * 0.4, y + 1, z + Math.sin(a) * fb * 0.4,
                        (float) Math.cos(a) * out, up, (float) Math.sin(a) * out, 120 + r.f() * 120, 2.5f * S, 7f * S,
                        FxAtlas.SMOKE + r.nextInt(FxAtlas.SMOKE_COUNT), 0.9f);
                if (k >= 0) {
                    p.color(k, 0.28f, 0.23f, 0.19f, 0.9f);
                    p.grav[k] = 0.025f;
                    p.drag[k] = 0.02f;
                    sky(p, k);
                }
            }
        }
        // ---- glowing core inside the rising cap, cooling from orange to dull red
        if (age > 14 && age < 520) {
            float glow = 1f - age / 560f;
            for (int i = 0; i < 9; i++) {
                double th = r.f() * Math.PI * 2, ph = r.f() * Math.PI * 2;
                double rr = cr + rm * 0.5 * Math.cos(ph);
                int k = p.spawn(Particles.FIRE, x + Math.cos(th) * rr, cy + rm * 0.45 * Math.sin(ph), z + Math.sin(th) * rr,
                        0, rise, 0, 45 + r.f() * 45, rm * 0.7f, rm * 0.95f, FxAtlas.FIRE + r.nextInt(FxAtlas.FIRE_COUNT), 0.95f);
                if (k >= 0) {
                    p.heat[k] = 0.2f + 0.7f * glow;
                    p.buoy[k] = 0f;
                    p.drag[k] = 0.02f;
                    sky(p, k);
                }
            }
        }
        // ---- the rolling mushroom cap, sun-shaded
        if (age > 10 && age < 1000) {
            int n = age < 500 ? 12 : 5;
            float roll = 0.24f * S * Math.max(0.12f, 1f - age / 1000f);
            for (int i = 0; i < n; i++) {
                double th = r.f() * Math.PI * 2, ph = r.f() * Math.PI * 2;
                double ct = Math.cos(th), st = Math.sin(th), cp = Math.cos(ph), sp = Math.sin(ph);
                double rr = cr + rm * cp;
                double px = x + ct * rr, py = cy + rm * sp * 0.6, pz = z + st * rr;
                // up through the middle, out over the top, down the outside, back in underneath
                float vr = (float) (sp * roll), vy = (float) (-cp * roll) + rise;
                float size = rm * (0.75f + r.f() * 0.4f);
                int k = p.spawn(Particles.SMOKE, px, py, pz, (float) ct * vr, vy, (float) st * vr, 1300 + r.f() * 900,
                        size, size * 1.45f, FxAtlas.SMOKE + r.nextInt(FxAtlas.SMOKE_COUNT), 0.95f);
                if (k >= 0) {
                    float shade = sunShade(ct * cp, sp, st * cp) * (1f - 0.3f * (float) Math.max(0, -sp));
                    float hot = (float) Math.max(0, 1 - age / 420.0);
                    p.color(k, Math.min(1f, (0.56f + 0.14f * hot) * shade), Math.min(1f, (0.46f + 0.03f * hot) * shade), (0.38f - 0.06f * hot) * shade, 0.93f);
                    p.drag[k] = 0.011f;
                    p.buoy[k] = 0f;
                    p.turb[k] = 0.004f;
                    p.windK[k] = 0.012f;
                    sky(p, k);
                }
            }
        }
        // ---- pileus: a thin ice cap over the top while it climbs fast
        if (age > 45 && age < 300) {
            float fade = (float) Math.sin(Math.PI * (age - 45) / 255.0);
            double top = cy + rm * 0.75 + 5 * S;
            for (int i = 0; i < 5; i++) {
                double a = r.f() * Math.PI * 2, d = Math.sqrt(r.f()) * cr * 1.15;
                double dome = top + (1 - (d * d) / (cr * cr * 1.3)) * 6 * S;
                int k = p.spawn(Particles.STEAM, x + Math.cos(a) * d, dome, z + Math.sin(a) * d, 0, rise, 0, 120 + r.f() * 60,
                        9f * S, 14f * S, FxAtlas.SMOKE + r.nextInt(FxAtlas.SMOKE_COUNT), 0.8f);
                if (k >= 0) {
                    p.color(k, 0.97f, 0.97f, 1f, 0.4f * fade);
                    p.buoy[k] = 0f;
                    sky(p, k);
                }
            }
        }
        // ---- the stem, sucked up from a dust skirt into the cap
        if (age > 16 && age < 1000) {
            double top = cy - rm * 0.55;
            for (int i = 0; i < 8; i++) {
                double hgt = y + r.f() * (top - y);
                double frac = (hgt - y) / Math.max(1, top - y);
                double skirt = frac < 0.2 ? Math.pow(1 - frac / 0.2, 2) * fb * 1.3 : 0;
                double sr = fb * (0.24 + 0.1 * frac) + skirt;
                double a = r.f() * Math.PI * 2, d = Math.sqrt(r.f()) * sr;
                float up = rise * 1.3f + 0.07f * S;
                int k = p.spawn(Particles.DUST, x + Math.cos(a) * d, hgt, z + Math.sin(a) * d,
                        (float) -Math.cos(a) * 0.04f * S, up, (float) -Math.sin(a) * 0.04f * S, 500 + r.f() * 400,
                        fb * 0.7f, fb * 1.05f, FxAtlas.SMOKE + r.nextInt(FxAtlas.SMOKE_COUNT), 0.9f);
                if (k >= 0) {
                    // dusty grey-brown debris low down, paler condensation higher up
                    float sh = sunShade(Math.cos(a), 0, Math.sin(a));
                    float lr = (float) (0.5 + 0.22 * frac), lg = (float) (0.43 + 0.24 * frac), lb = (float) (0.36 + 0.26 * frac);
                    p.color(k, Math.min(1f, lr * sh), Math.min(1f, lg * sh), Math.min(1f, lb * sh), 0.88f);
                    p.drag[k] = 0.02f;
                    p.buoy[k] = 0.0006f;
                    p.grav[k] = 0f;
                    sky(p, k);
                }
            }
        }
        // ---- condensation rings around the stem
        if (age > 26 && age < 200) {
            float ringR = fb * 1.4f + (age - 26) * 0.65f * S;
            float fade = 1f - (age - 26) / 174f;
            for (int ring = 0; ring < 2; ring++) {
                double hy = y + hCap * (ring == 0 ? 0.4 : 0.6);
                for (int i = 0; i < 9; i++) {
                    double a = r.f() * Math.PI * 2, d = ringR * (0.82 + 0.18 * r.f());
                    int k = p.spawn(Particles.SMOKE, x + Math.cos(a) * d, hy + r.s() * 2 * S, z + Math.sin(a) * d,
                            (float) Math.cos(a) * 0.08f * S, 0.01f, (float) Math.sin(a) * 0.08f * S, 140 + r.f() * 120,
                            9f * S, 13f * S, FxAtlas.SMOKE + r.nextInt(FxAtlas.SMOKE_COUNT), 0.85f);
                    if (k >= 0) {
                        p.color(k, 0.97f, 0.97f, 0.98f, 0.72f * fade);
                        p.buoy[k] = 0f;
                        p.drag[k] = 0.03f;
                        sky(p, k);
                    }
                }
            }
        }
        // ---- base surge: a wall of dust rolling out across the land
        if (age > 4 && age < 340) {
            float rs = R * 0.9f * (float) (1 - Math.exp(-age / 85.0));
            for (int i = 0; i < 16; i++) {
                double a = r.f() * Math.PI * 2, d = rs * (0.85 + 0.15 * r.f());
                int gx = (int) Math.floor(x + Math.cos(a) * d), gz = (int) Math.floor(z + Math.sin(a) * d);
                double gy = level.hasChunk(gx >> 4, gz >> 4) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, gx, gz) : y;
                float out = 0.25f * S * (1f - age / 360f);
                int k = p.spawn(Particles.DUST, gx + 0.5, gy + 2 + r.f() * 7 * S, gz + 0.5,
                        (float) Math.cos(a) * out, 0.025f, (float) Math.sin(a) * out, 1200 + r.f() * 800,
                        9f * S, 18f * S, FxAtlas.SMOKE + r.nextInt(FxAtlas.SMOKE_COUNT), 0.9f);
                if (k >= 0) {
                    float sh = sunShade(Math.cos(a), 0.3, Math.sin(a));
                    p.color(k, 0.6f * sh, 0.53f * sh, 0.45f * sh, 0.85f);
                    p.buoy[k] = 0.0005f;
                    p.grav[k] = 0f;
                    p.drag[k] = 0.015f;
                    p.windK[k] = 0.01f;
                    sky(p, k);
                }
            }
        }
        if (com.d4v1dx.cataclysm.selftest.SelfTest.ENABLED && (age == 150 || age == 300)) {
            int cnt = 0, sample = -1;
            double top = cy - rm * 0.55;
            for (int i = 0; i < p.n; i++) {
                double dx = p.x[i] - x, dz = p.z[i] - z;
                if (dx * dx + dz * dz < (fb * 0.6) * (fb * 0.6) && p.y[i] > y + 25 && p.y[i] < top) {
                    cnt++;
                    if (sample < 0 || (p.kind[i] == Particles.DUST && p.kind[sample] != Particles.DUST)) sample = i;
                }
            }
            String info = sample < 0 ? "none" : String.format("kind %d pos %.1f %.1f %.1f v %.3f %.3f %.3f a %.2f light %.2f shadow %.2f age %.0f/%.0f size %.1f",
                    p.kind[sample], p.x[sample], p.y[sample], p.z[sample], p.vx[sample], p.vy[sample], p.vz[sample], p.a[sample],
                    p.light[sample], p.shadow[sample], p.age[sample], p.life[sample], p.s0[sample]);
            com.d4v1dx.cataclysm.CataclysmMod.LOGGER.info("[cataclysmx selftest] nuke t{} stem particles {} (cap y {}, top {}) sample {}", age, cnt,
                    (int) cy, (int) top, info);
        }
        return age < LIFE;
    }

    private static void play(Minecraft mc, SoundEvent ev, float vol) {
        mc.getSoundManager().play(new SimpleSoundInstance(ev.getLocation(), SoundSource.BLOCKS, vol, 1f,
                RandomSource.create(), false, 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true));
    }

    /** High in the sky (often over unloaded chunks): lit by the open sky, no terrain sampling or collisions. */
    private static void sky(Particles p, int k) {
        p.flags[k] &= ~(Particles.F_LIT | Particles.F_COLLIDE);
        p.light[k] = 0.07f + 0.93f * FxEngine.skyBrightness;
        p.aux[k] = 1e9f; // a cloud that climbs kilometres stays dense: no thinning with height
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
        if (t > 520) return;
        double cy = capY(t);
        if (t < 30) lights.add(x, y + fb, z, 200f * S, 5f * (1 - t / 30f) + 1.5f, 1f, 0.95f, 0.85f);
        else lights.add(x, cy, z, 150f * S, 1.8f * (1 - t / 520f), 1f, 0.52f, 0.22f);
    }
}
