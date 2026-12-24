package com.d4v1dx.cataclysm.client.fx;

import com.d4v1dx.cataclysm.client.FxSettings;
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
    /** how fast the cap climbs and spreads (ticks): a steady climb of a minute or more, like real footage */
    private static final double RISE = 440.0, SPREAD = 420.0;
    private static final int LIFE = 2400; // the cloud stands about two minutes before it has drifted apart
    final double x, y, z;
    final float R, S, fb, hCap;
    /** low-yield tactical warhead (orange cauliflower cloud, billowing dust skirt) */
    final boolean tactical;
    /** this detonation's variant, rolled from the packet seed: no two clouds alike */
    private final float vH, vW, vFlat, vDome, vA, vB, vStem, vSkirt, vSurge, vSurgeH, vHeatT, vFire, vWarm, vRoll,
            vOx, vOy, vOz, vLean, vLeanX, vLeanZ, vCollar, vCollarY, vCollarR, vStemRing, vStemRingY, vPile, vStemTop;
    private boolean registered;
    private final FastRand r = new FastRand(0x4E554B45L);
    private int age;
    private boolean heard, rumbled, flashed1, flashed2, shockDust;
    private final int soundPick;
    private float vWilson;

    public NukeEffect(NukeFxPacket pkt) {
        x = pkt.x;
        y = pkt.y;
        z = pkt.z;
        R = pkt.radius;
        tactical = pkt.tactical;
        S = Math.max(0.5f, R / 110f);
        // real proportions: the cap stabilises some 25-35 fireball radii up and spreads a dozen or more across, far bigger
        // than the fireball and the zone it flattens (the fireball itself stays in step with the blast radius)
        fb = 19f * S;
        hCap = 420f * S;
        FastRand v = new FastRand(0x9E3779B97F4A7C15L * (pkt.seed + 1L) + 0x51ED27L);
        soundPick = Math.floorMod(pkt.seed * 0x2545F491 + 7, 3);
        vH = 0.84f + v.f() * 0.32f;
        vW = 0.85f + v.f() * 0.35f;
        vFlat = tactical ? 0.85f + v.f() * 0.15f : 0.66f + v.f() * 0.26f;
        vDome = tactical ? 0.82f + v.f() * 0.18f : 0.6f + v.f() * 0.32f;
        vA = tactical ? 0.18f + v.f() * 0.18f : 0.4f + v.f() * 0.2f;
        vB = tactical ? 0.84f + v.f() * 0.14f : 0.5f + v.f() * 0.16f;
        vStem = tactical ? 0.26f + v.f() * 0.14f : 0.14f + v.f() * 0.13f;
        vSkirt = 0.6f + v.f() * 0.55f;
        vSurge = tactical ? 0.62f + v.f() * 0.25f : 0.48f + v.f() * 0.3f;
        vSurgeH = 0.75f + v.f() * 0.6f;
        vHeatT = tactical ? 200f + v.f() * 130f : 320f + v.f() * 240f;
        vFire = (v.f() - 0.5f) * 0.16f;
        vWarm = v.f();
        vRoll = 0.0007f + v.f() * 0.0012f;
        vOx = v.f();
        vOy = v.f();
        vOz = v.f();
        float lean = v.f() < 0.35f ? 0f : v.f() * 0.14f;
        double ld = v.f() * Math.PI * 2;
        vLean = lean;
        vLeanX = (float) Math.cos(ld);
        vLeanZ = (float) Math.sin(ld);
        vCollar = tactical ? (v.f() < 0.3f ? 0.12f + v.f() * 0.1f : 0f) : (v.f() < 0.78f ? 0.1f + v.f() * 0.14f : 0f);
        vCollarY = 0.35f + v.f() * 0.4f;
        vCollarR = 1.22f + v.f() * 0.35f;
        vStemRing = !tactical && v.f() < 0.4f ? 0.08f + v.f() * 0.12f : 0f;
        vStemRingY = 0.3f + v.f() * 0.4f;
        vPile = !tactical && v.f() < 0.55f ? 0.3f + v.f() * 0.4f : 0f;
        vWilson = v.f() < (tactical ? 0.5f : 0.75f) ? 0.55f + v.f() * 0.45f : 0f; // humid air: a condensation dome
        vStemTop = 0.2f + v.f() * 0.25f;
        LIVE.add(this);
    }

    private static int hiding;
    private static net.minecraft.client.CloudStatus savedClouds;
    private boolean hidClouds;

    /**
     * The flat vanilla cloud layer would slice through the mushroom (drawn over it as pale blocks): the blast
     * clears it while the cloud stands, and the player's setting comes back afterwards.
     */
    private void hideVanillaClouds(boolean hide) {
        var opt = Minecraft.getInstance().options.cloudStatus();
        if (hide && !hidClouds) {
            hidClouds = true;
            if (hiding++ == 0) {
                savedClouds = opt.get();
                opt.set(net.minecraft.client.CloudStatus.OFF);
            }
        } else if (!hide && hidClouds) {
            hidClouds = false;
            if (--hiding == 0) restoreVanillaClouds();
        }
    }

    /** Called when the effect is dropped early (or ends): release the cloud layer and the volumes. */
    void discard() {
        LIVE.remove(this);
        hideVanillaClouds(false);
        NukeRenderer.remove(this);
    }

    /** Every detonation still standing (the shock-front pass reads it). */
    public static final java.util.List<NukeEffect> LIVE = new java.util.concurrent.CopyOnWriteArrayList<>();

    /**
     * The blast front at time t (ticks) as seen from the camera: {radius, thickness, bend, dust, haze}, or null once
     * it has gone past you or died away. It travels with the sound, about 17 blocks a tick.
     */
    public float[] shockFront(float t, double camDist) {
        float rs = t * 17f;
        if (rs < 1f) return null;
        float end = (float) Math.min(R * 14.0, camDist + R * 2.5);
        if (rs >= end) return null;
        float fade = Math.min(1f, t / 3f) * (1f - sstep(end * 0.7f, end, rs));
        float bend = 0.013f * Math.min(1f, 1.6f * R / rs) * fade * (tactical ? 0.75f : 1f);
        float dust = 0.45f * Math.min(1f, 2.5f * R / rs) * fade;
        float haze = (0.06f + 0.16f * vWilson) * Math.min(1f, 1.2f * R / rs) * fade;
        return new float[]{rs, 2.5f + rs * 0.02f, bend, dust, haze};
    }

    int age() {
        return age;
    }

    private static float sstep(float a, float b, float v) {
        float t = Math.max(0f, Math.min(1f, (v - a) / (b - a)));
        return t * t * (3 - 2 * t);
    }

    /**
     * The cloud's shape at time t (ticks, fractional) for the cloud shader: cap height and radius, ring and tube
     * radii, stem, skirt, surge, heat, collar and pileus, then the box half-width, height and the time in seconds.
     */
    private final float[] probe = new float[48];

    /** Height of the fireball (the cap's core) above the burst point at time t: the flash rides up with it. */
    float fireballHeight(float t) {
        volume(t, probe);
        return probe[0];
    }

    void volume(float t, float[] u) {
        boolean tac = tactical;
        // the fireball swells out of a point (radius ~ t^0.5 early, like a real blast front), sitting on the ground
        // while it grows, then lifts off; the cap's smoke rolls up out of it instead of being there from the start
        float fbR = fb * (float) Math.sqrt(1 - Math.exp(-t / 5.0));
        float Hc = (fbR * 0.85f + hCap * (1 - (float) Math.exp(-t / RISE))) * vH;
        float Rc = (fb * (0.2f + 0.6f * sstep(2, 40, t) + 5.0f * (1 - (float) Math.exp(-t / SPREAD))) + Math.max(0, t - 1000) * 0.05f * S) * vW;
        if (tac) {
            Hc *= 0.75f;
            Rc *= 0.9f;
        }
        float A = Rc * vA * sstep(6, 140, t);
        float B = Rc * vB - A * 0.15f;
        u[0] = Hc;
        u[1] = Rc;
        u[2] = A;
        u[3] = B;
        u[4] = vFlat;
        u[5] = vDome;
        u[6] = t * vRoll;
        u[7] = fbR;
        // the stem is there from lift-off: a column of dust and smoke from the ground right up into the underside of the
        // fireball, carried up with it (thin at first, thickening as more is drawn in), never chasing it up afterwards
        float stemR = Rc * vStem * (0.55f + 0.45f * sstep(20, 160, t)) * sstep(3, 22, t);
        float skirtR = Rc * (tac ? 1.1f : 0.85f) * vSkirt * sstep(6, 160, t);
        u[8] = stemR;
        u[9] = Math.max(0f, Hc - B * vStemTop);
        u[10] = skirtR;
        u[11] = Rc * 0.35f;
        float surgeR = Math.max(R, fb * 7f) * vSurge * (1 - (float) Math.exp(-t / 40.0));
        u[12] = surgeR;
        u[13] = (tac ? 0.12f : 0.07f) * vSurgeH * R * sstep(0, 60, t);
        u[45] = sstep(1300, 2250, t); // the base surge breaks up and drifts away the same way
        u[14] = t > 2260 ? 0f : sstep(0, 25, t);
        u[15] = sstep(LIFE - 500, LIFE, t);
        u[16] = (float) Math.exp(-t / vHeatT);
        u[17] = (float) Math.exp(-t / 25.0) * sstep(0, 1.0f, t);
        u[18] = vPile * sstep(10, 40, t) * (1 - sstep(80, 200, t));
        u[19] = tac ? 1f : 0f;
        // condensation collar: carried up by the updraft toward the cap, spreading and thinning as it goes, then it
        // evaporates gradually (never just switches off)
        float cRise = sstep(110, 700, t);
        u[20] = Hc - B * vCollarY * (1f - 0.75f * cRise);
        u[21] = Rc * 0.92f * (1f + 0.25f * cRise);
        u[22] = Rc * vCollarR * (1f + 0.45f * cRise);
        // it does not just turn see-through: it tears into wisps and thins away like smoke (Fade.x drives that)
        u[43] = sstep(250, 820, t);
        u[23] = t > 830 ? 0f : vCollar * sstep(40, 120, t) * (1f - 0.25f * cRise);
        float lean = vLean * sstep(60, 600, t);
        u[24] = Math.max(Math.max(Rc * 1.7f, surgeR * 1.15f), skirtR * 1.3f) + 10f + lean * (Hc + Rc);
        u[25] = Hc + Rc * 1.3f + 10f;
        u[26] = t / 20f;
        // Var: noise offset, lean; Var2: lean direction, fire threshold shift, warmth; Ring2: stem ring
        u[27] = vOx;
        u[28] = vOy;
        u[29] = vOz;
        u[30] = lean;
        u[31] = vLeanX;
        u[32] = vLeanZ;
        u[33] = vFire;
        u[34] = vWarm;
        // ring round the stem: rises up the stem with the inflowing air, widens and puffs out, fading slowly
        float rRise = sstep(130, 720, t);
        u[35] = Hc * (vStemRingY + (0.9f - vStemRingY) * rRise);
        u[36] = Rc * 0.7f * (1f + 0.5f * rRise);
        u[44] = sstep(250, 840, t);
        u[37] = t > 850 ? 0f : vStemRing * sstep(60, 140, t) * (1f - 0.2f * rRise);
        u[38] = Rc * 0.2f * (1f + 1.1f * rRise);
        u[24] = Math.max(u[24], Math.max(u[22] * 1.3f + 0.2f * Rc, u[36] + u[38]) + 10f + lean * (Hc + Rc)); // keep the spreading rings in the box
        // Wilson condensation dome: forms round the fireball in the first second in humid air, then evaporates;
        // and how far the cap's own smoke has formed
        float wR = fb * (1.3f + 1.5f * sstep(1, 30, t));
        u[39] = wR;
        u[40] = vWilson * sstep(2, 8, t) * (1 - sstep(16, 48, t));
        u[41] = wR * 0.5f;
        u[42] = sstep(3, 30, t);
        if (u[40] > 0.01f) {
            u[24] = Math.max(u[24], wR * 1.4f + 10f);
            u[25] = Math.max(u[25], wR * 1.4f + 10f);
        }
    }

    /** Puts the player's cloud setting back (also when effects are cleared on leaving a world). */
    static void restoreVanillaClouds() {
        hiding = 0;
        if (savedClouds != null) {
            Minecraft.getInstance().options.cloudStatus().set(savedClouds);
            savedClouds = null;
        }
    }

    /** True for the ordinary explosion the server sets off at ground zero, which this effect replaces. */
    boolean covers(double px, double py, double pz) {
        double dx = px - x, dy = py - y, dz = pz - z;
        return age < 80 && dx * dx + dy * dy + dz * dz < Math.max(64.0, fb * fb);
    }

    /**
     * True if a small explosion at this point is swallowed by this nuke: inside its fireball, or inside the dust surge
     * while it is rolling out. Its own smoke and debris would only show as black blots in the nuclear dust.
     */
    boolean engulfs(double px, double py, double pz) {
        if (age > LIFE * 0.7) return false;
        double dx = px - x, dz = pz - z, h = Math.sqrt(dx * dx + dz * dz);
        float t = Math.max(age, 1);
        double surge = tactical ? R * 0.95 * (1 - Math.exp(-t / 46.0)) : R * 1.1 * (1 - Math.exp(-t / 32.0));
        double reach = Math.max(fb * 2.5, surge * 1.15 + 6 * S);
        return h < reach && py - y < Math.max(40, fb * 4);
    }

    double capYAt(float t) {
        return capY(t);
    }

    float capRAt(float t) {
        return capR(t);
    }

    private double capY(float t) {
        return y + fb * 0.8 + hCap * (1 - Math.exp(-t / RISE));
    }

    private float riseSpeed(float t) {
        return (float) (hCap / RISE * Math.exp(-t / RISE));
    }

    private float capR(float t) {
        return fb * (0.8f + 5.0f * (float) (1 - Math.exp(-t / SPREAD))) + Math.max(0, t - 1000) * 0.05f * S; // keeps spreading
    }

    @Override
    public int particleBudget() {
        return age < LIFE ? 20000 : 0;
    }

    @Override
    public float viewDistance() {
        return 2400f;
    }

    /** Smoke already hanging around ground zero (the missile's own trail) is torn away when the blast front reaches it. */
    private void clearOldSmoke() {
        Particles p = FxEngine.INSTANCE.particles;
        double reach = Math.max(R * 1.2, 60);
        for (int i = 0; i < p.n; i++) {
            byte k = p.kind[i];
            if (k != Particles.SMOKE && k != Particles.STEAM && k != Particles.DUST && k != Particles.FIRE) continue;
            double dx = p.x[i] - x, dz = p.z[i] - z, d = Math.sqrt(dx * dx + dz * dz + Math.max(0, p.y[i] - y) * Math.max(0, p.y[i] - y) * 0.25);
            if (d > reach) continue;
            p.life[i] = Math.min(p.life[i], p.age[i] + 3f + (float) (d / 17.0) + r.f() * 5f);
        }
    }

    private static float sunShade(double nx, double ny, double nz) {
        double d = nx * FxLight.sunX + ny * FxLight.sunY + nz * FxLight.sunZ;
        return (float) (0.5 + 0.5 * Math.max(0, d) * FxLight.day + 0.12);
    }

    private boolean started;

    /** Film use: start this cloud part-way through its life (no flash). */
    public NukeEffect preAge(int a) {
        age = a;
        if (a > 0) flashed1 = flashed2 = true;
        return this;
    }

    /** Height of the fireball / cap centre above ground zero at a given age. */
    public double fireballY(float t) {
        return fireballHeight(t);
    }

    @Override
    public boolean tick(ClientLevel level) {
        age++;
        if (!started) {
            started = true;
            hideVanillaClouds(true);
            if (NukeRenderer.available()) {
                NukeRenderer.add(this);
                registered = true;
            }
            clearOldSmoke();
            com.d4v1dx.cataclysm.client.ClientSelfTest.onNuke(x, y, z, R, tactical);
            if (com.d4v1dx.cataclysm.selftest.SelfTest.ENABLED || Boolean.getBoolean("cataclysmx.clientselftest")) {
                com.d4v1dx.cataclysm.CataclysmMod.LOGGER.info("[cataclysmx selftest] nuke cloud {}", registered ? "ray-marched per pixel" : "particles (volumetrics off)");
            }
        }
        // the ray-marched cloud replaces the particle cap, stem, rings and surge when volumetrics are on
        boolean vol = registered && NukeRenderer.available();
        Minecraft mc = Minecraft.getInstance();
        Particles p = FxEngine.INSTANCE.particles;
        Vec3 cam = mc.gameRenderer.getMainCamera().getPosition();
        double dist = cam.distanceTo(new Vec3(x, y, z));
        Vec3 look = new Vec3(mc.gameRenderer.getMainCamera().getLookVector());
        Vec3 to = new Vec3(x - cam.x, y + fb - cam.y, z - cam.z).normalize();
        float facing = (float) Math.max(0, look.dot(to));
        float near = (float) Math.min(1.0, 5.0 * R / Math.max(1, dist));

        // ---- the flash: white-out, then the glare of the fireball (double pulse, long cooling tail)
        if (!flashed1) {
            flashed1 = flashed2 = true;
            NukeGlare.add(x, y, z, tactical ? 0.75f : 1f, t -> fireballHeight((float) t));
            if (FxSettings.sound) RingingSound.start(RingingSound.strengthAt(dist, R, tactical));
        }
        // ---- sound and shock arrive at the speed of sound (~17 blocks a tick)
        double arrive = dist / 17.0;
        if (!heard && age >= arrive) {
            // the boom arrives with the shock front: the full blast up close, a muffled echoing roll far away,
            // both blended in between. Same recording either way, picked per detonation.
            heard = true;
            float nearV = (float) Math.max(0, Math.min(1.0, 1.6 - dist / (R * 4.0)));
            float farV = (float) (Math.max(0, Math.min(1.0, dist / (R * 1.5))) * Math.max(0.12, Math.min(1.0, 1.25 - dist / (R * 40.0))));
            if (tactical) {
                nearV *= 0.85f;
                farV *= 0.8f;
            }
            float pitch = (float) (1.0 - Math.min(0.12, dist / (R * 300.0)));
            if (nearV > 0.02f) play(mc, ModSounds.NUKE_NEAR[soundPick].get(), nearV, 1f);
            if (farV > 0.02f) play(mc, ModSounds.NUKE_FAR[soundPick].get(), farV, pitch);
            if (dist < R * 2.2 && FxSettings.shockwaves) {
                play(mc, ModSounds.SHOCKWAVE.get(), (float) Math.min(1.0, 1.3 - dist / (R * 2.2)), 0.7f);
            }
            ScreenEffects.addTrauma((float) Math.max(0.2, Math.min(1.0, R * 1.0 / Math.max(1, dist))));
        }
        if (!rumbled && age >= arrive + 90) {
            rumbled = true;
            play(mc, ModSounds.NUKE_RUMBLE.get(), (float) Math.max(0.12, Math.min(0.45, 0.8 - dist / (R * 10.0))), 0.85f);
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
            for (int i = 0; i < (vol ? 0 : 30); i++) {
                float[] u = unit();
                if (u[1] < -0.2f) u[1] = -u[1] * 0.3f; // it sits on the ground
                int k = p.spawn(Particles.FIRE, x + u[0] * rad * 0.85, fy + u[1] * rad * 0.85, z + u[2] * rad * 0.85,
                        u[0] * 0.12f * S, u[1] * 0.12f * S + 0.06f, u[2] * 0.12f * S, vol ? 10 + r.f() * 6 : 26 + r.f() * 20, fb * 0.32f, fb * 0.55f,
                        FxAtlas.FIRE + r.nextInt(FxAtlas.FIRE_COUNT), 1f);
                if (k >= 0) {
                    p.heat[k] = 1f - age / 140f;
                    sky(p, k);
                }
            }
            if (age < 18 && !vol) {
                int g = p.spawn(Particles.GLOW, x, fy, z, 0, 0, 0, 6, fb * 2.6f, fb * 3.2f, FxAtlas.GLOW_HOT, 1f);
                if (g >= 0) p.color(g, 1f, 0.98f, 0.92f, 1f);
            }
        }
        // ---- shock dome: a white condensation shell racing out at the speed of sound (~17 blocks a tick),
        // the same front that brings the bang and the shake when it reaches the camera
        float shockR = (float) (age * 17.0), shockMax = R * 1.7f;
        if (!vol && age > 1 && shockR < shockMax) {
            float life01 = shockR / shockMax;
            float fade = (float) Math.pow(1f - life01, 0.7);
            // fade it out as the front closes on the camera so you are never inside a flat disc
            float nearFade = (float) Math.max(0, Math.min(1, (dist - shockR) / (0.25 * dist + 10)));
            float alpha = 0.95f * fade * nearFade;
            if (alpha > 0.01f) {
                // bright limb of the condensation shell...
                float d0 = 2.44f * shockR, d1 = 2.44f * (shockR + 17f);
                int b = p.spawn(Particles.SHELL, x, y, z, 0, 0, 0, 2, d0, d1, FxAtlas.SHELL, 1f);
                if (b >= 0) {
                    p.color(b, 0.98f, 0.98f, 1f, alpha);
                    p.flags[b] |= Particles.F_NOSHADOW;
                    sky(p, b);
                }
                // ...and its milky body, so it reads as a solid white dome over the land
                int g = p.spawn(Particles.SHELL, x, y, z, 0, 0, 0, 2, d0 * 0.82f, d1 * 0.82f, FxAtlas.GLOW, 1f);
                if (g >= 0) {
                    p.color(g, 0.95f, 0.96f, 1f, alpha * 0.55f);
                    p.flags[g] |= Particles.F_NOSHADOW;
                    sky(p, g);
                }
            }
            // cloudy texture on the hemisphere surface, riding the front
            int puffs = shockR < R ? 150 : 80;
            for (int i = 0; i < puffs; i++) {
                float[] u = unit();
                u[1] = Math.abs(u[1]);
                double px = x + u[0] * shockR, py = y + u[1] * shockR, pz = z + u[2] * shockR;
                double cdx = px - cam.x, cdy = py - cam.y, cdz = pz - cam.z;
                if (cdx * cdx + cdy * cdy + cdz * cdz < 900) continue; // never right in your face
                float sz = Math.max(8f, shockR * 0.24f);
                int k = p.spawn(Particles.STEAM, px, py, pz, u[0] * 17f, u[1] * 17f, u[2] * 17f,
                        3 + r.f() * 3, sz, sz * 1.3f, FxAtlas.SMOKE + r.nextInt(FxAtlas.SMOKE_COUNT), 0.75f);
                if (k >= 0) {
                    p.color(k, 1f, 1f, 1f, 0.8f * fade);
                    p.drag[k] = 0f;
                    p.buoy[k] = 0f;
                    p.grav[k] = 0f;
                    p.turb[k] = 0f;
                    p.windK[k] = 0f;
                    p.flags[k] |= Particles.F_NOSHADOW;
                    sky(p, k);
                }
            }
        }
        // ---- ejecta: earth thrown up and out of the crater in a low, wide spray that falls back
        if (age < 18) {
            for (int i = 0; i < 6; i++) {
                double a = r.f() * Math.PI * 2;
                float out = (0.7f + r.f() * 1.3f) * S, up = (0.3f + r.f() * 0.6f) * S;
                int k = p.spawn(Particles.DUST, x + Math.cos(a) * fb * 0.5, y + 1, z + Math.sin(a) * fb * 0.5,
                        (float) Math.cos(a) * out, up, (float) Math.sin(a) * out, 70 + r.f() * 70, 2.5f * S, 6f * S,
                        FxAtlas.SMOKE + r.nextInt(FxAtlas.SMOKE_COUNT), 0.9f);
                if (k >= 0) {
                    p.color(k, 0.47f, 0.4f, 0.33f, 0.7f);
                    p.grav[k] = 0.03f;
                    p.drag[k] = 0.03f;
                    p.flags[k] |= Particles.F_NOSHADOW;
                    sky(p, k);
                }
            }
        }
        // ---- glowing core inside the rising cap, cooling from orange to dull red
        if (!vol && age > 14 && age < 520) {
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
        if (!vol && age > 10 && age < 1000) {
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
        if (!vol && age > 45 && age < 300) {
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
        if (!vol && age > 16 && age < 1000) {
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
                    p.flags[k] |= Particles.F_NOSHADOW;
                    sky(p, k);
                }
            }
        }
        // ---- three white condensation rings (skirts) stacked just under the cap, climbing with it
        if (!vol && age > 50 && age < 950) {
            float fin = Math.min(1f, (age - 50) / 40f), fout = age > 700 ? 1f - (age - 700) / 250f : 1f;
            for (int ring = 0; ring < 3; ring++) {
                double hy = cy - rm * (0.95 + 0.6 * ring);
                if (hy < y + fb) continue;
                float ringR = cr * (1.2f - 0.2f * ring);
                float thick = rm * (0.32f - 0.05f * ring);
                for (int i = 0; i < 7; i++) {
                    double a = r.f() * Math.PI * 2, d = ringR * (0.9 + 0.1 * r.f());
                    int k = p.spawn(Particles.STEAM, x + Math.cos(a) * d, hy + r.s() * thick * 0.25, z + Math.sin(a) * d,
                            (float) Math.cos(a) * 0.02f * S, rise, (float) Math.sin(a) * 0.02f * S, 120 + r.f() * 80,
                            thick, thick * 1.35f, FxAtlas.SMOKE + r.nextInt(FxAtlas.SMOKE_COUNT), 0.9f);
                    if (k >= 0) {
                        float sh = 0.75f + 0.25f * sunShade(Math.cos(a), 0.2, Math.sin(a));
                        p.color(k, Math.min(1f, 0.99f * sh), Math.min(1f, 0.99f * sh), Math.min(1f, 1f * sh), 0.78f * fin * fout);
                        p.buoy[k] = 0f;
                        p.grav[k] = 0f;
                        p.drag[k] = 0f;
                        p.turb[k] = 0.002f;
                        p.windK[k] = 0.006f;
                        p.flags[k] |= Particles.F_NOSHADOW;
                        sky(p, k);
                    }
                }
            }
        }
        // ---- base surge: a wall of dust rolling out across the land
        if (!vol && age > 4 && age < 340) {
            float rs = R * 1.1f * (float) (1 - Math.exp(-age / 32.0));
            for (int i = 0; i < 16; i++) {
                double a = r.f() * Math.PI * 2, d = rs * (0.85 + 0.15 * r.f());
                int gx = (int) Math.floor(x + Math.cos(a) * d), gz = (int) Math.floor(z + Math.sin(a) * d);
                double gy = level.hasChunk(gx >> 4, gz >> 4) ? level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, gx, gz) : y;
                float out = 0.25f * S * (1f - age / 360f);
                int k = p.spawn(Particles.DUST, gx + 0.5, gy + 1 + r.f() * 2.5 * S, gz + 0.5,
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
        if (age >= LIFE) {
            LIVE.remove(this);
            NukeRenderer.remove(this);
            hideVanillaClouds(false);
        }
        return age < LIFE;
    }

    private static void play(Minecraft mc, SoundEvent ev, float vol, float pitch) {
        if (!FxSettings.sound) return;
        mc.getSoundManager().play(new SimpleSoundInstance(ev.getLocation(), SoundSource.BLOCKS, vol, pitch,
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
