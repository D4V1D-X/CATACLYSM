package com.d4v1dx.cataclysm.client.fx;

import com.d4v1dx.cataclysm.client.FxSettings;
import com.d4v1dx.cataclysm.client.ScreenEffects;
import com.d4v1dx.cataclysm.client.render.FxAtlas;
import com.d4v1dx.cataclysm.client.sound.FxSounds;
import com.d4v1dx.cataclysm.material.MaterialRegistry;
import com.d4v1dx.cataclysm.network.ExplosionFxPacket;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/**
 * Choreographs one explosion on the client: blinding flash, expanding layered fireball that cools into rolling smoke,
 * rising column and mushroom cap for big blasts, ground-hugging dust skirt, sparks and embers, shock ring and
 * condensation shell, debris launched in step with the server's progressive destruction, water columns and steam,
 * scorch marks, and a long lingering aftermath of smoke drifting from the crater.
 * Appearance scales with power and adapts to the environment (open air, underground, underwater, nether, burning fuel).
 */
public final class ExplosionEffect {
    private final FxEngine engine;
    private final ExplosionFxPacket pkt;
    private final FastRand rand;
    private final float[] u = new float[3];

    final double x, y, z;
    final float power, scale;
    private final boolean fire, water, burning, enclosed, interacts, nether;
    private final float dustR, dustG, dustB;
    private final double groundY;
    private final boolean nearGround;
    private final int lingerTicks;
    private final float lod;
    private final int[] order;
    private int nextEntry;
    private int maxDelay;
    private int debrisBudget;
    private float debrisChance;
    private boolean decalsDone;
    /** blast on or in the ground: dirt and dust dominate, the fireball is only a brief flash */
    private final boolean groundBurst;
    private float craterRadius;
    int age;
    /** the fireball is drawn by the fireball shader */
    private boolean vol;

    public ExplosionEffect(FxEngine engine, ClientLevel level, ExplosionFxPacket pkt, Vec3 cam, Vector3f look) {
        this.engine = engine;
        this.pkt = pkt;
        this.rand = new FastRand(pkt.seed * 0x9E3779B97F4A7C15L + 1);
        this.x = pkt.x;
        this.y = pkt.y;
        this.z = pkt.z;
        this.power = Math.max(0.5f, pkt.power);
        this.scale = this.power / 4f;
        this.fire = pkt.has(ExplosionFxPacket.FLAG_FIRE);
        boolean wet = pkt.has(ExplosionFxPacket.FLAG_WATER);
        for (int dyy = 0; dyy <= 2 && !wet; dyy++) {
            for (int dxx = -1; dxx <= 1 && !wet; dxx++)
                for (int dzz = -1; dzz <= 1 && !wet; dzz++)
                    wet = level.getFluidState(BlockPos.containing(x + dxx, y - dyy, z + dzz)).is(FluidTags.WATER);
        }
        this.water = wet;
        this.burning = pkt.has(ExplosionFxPacket.FLAG_BURNING);
        this.enclosed = pkt.has(ExplosionFxPacket.FLAG_ENCLOSED);
        this.interacts = pkt.has(ExplosionFxPacket.FLAG_INTERACTS);
        this.nether = level.dimensionType().ultraWarm();
        int dc = pkt.dustColor;
        float dr = ((dc >> 16) & 0xFF) / 255f, dg = ((dc >> 8) & 0xFF) / 255f, db = (dc & 0xFF) / 255f;
        // dust is lighter and less saturated than the block colour
        float lum = (dr + dg + db) / 3f;
        // pulverised earth reads as a desaturated tan-grey, much lighter than the blocks it came from
        this.dustR = Math.min(1f, (dr * 0.3f + lum * 0.7f) * 0.7f + 0.24f);
        this.dustG = Math.min(1f, (dg * 0.3f + lum * 0.7f) * 0.7f + 0.22f);
        this.dustB = Math.min(1f, (db * 0.3f + lum * 0.7f) * 0.7f + 0.19f);

        // find the ground below the blast
        BlockPos.MutableBlockPos m = BlockPos.containing(x, y, z).mutable();
        double gy = y - 0.5;
        boolean found = false;
        int maxDown = (int) (power * 1.3f) + 2;
        for (int i = 0; i <= maxDown; i++) {
            BlockState s = level.getBlockState(m);
            if (!s.isAir() && !s.getCollisionShape(level, m).isEmpty()) {
                gy = m.getY() + 1.0;
                found = true;
                break;
            }
            m.move(0, -1, 0);
        }
        this.groundY = gy;
        this.nearGround = found;
        this.groundBurst = found && interacts && !water && (y - gy) < 1.8 && !fire;

        double dist = cam.distanceTo(new Vec3(x, y, z));
        this.lod = (float) Math.max(0.25, Math.min(1.0, 1.15 - dist / (FxSettings.simDistance * 1.4)));
        this.lingerTicks = (int) ((150 + power * 45) * FxSettings.lingering * (burning || fire ? 1.5f : 1f));

        // order debris entries by delay so they can be released progressively
        int n = pkt.count;
        order = new int[n];
        for (int i = 0; i < n; i++) order[i] = i;
        sortByDelay(order, pkt.delays);
        for (int i = 0; i < n; i++) maxDelay = Math.max(maxDelay, pkt.delays[i]);
        debrisBudget = (int) (800 * FxSettings.debrisQuantity * lod * Math.min(2.5f, 0.6f + scale * 0.5f));
        int destroyEntries = 0;
        int shattered = 0;
        float[] dists = new float[n];
        int nd = 0;
        for (int i = 0; i < n; i++) {
            if (pkt.kinds[i] == ExplosionFxPacket.KIND_DESTROY) {
                destroyEntries++;
                long key = pkt.positions[i];
                double ddx = BlockPos.getX(key) + 0.5 - x, ddy = BlockPos.getY(key) + 0.5 - y, ddz = BlockPos.getZ(key) + 0.5 - z;
                dists[nd++] = (float) Math.sqrt(ddx * ddx + ddy * ddy + ddz * ddz);
            }
            else if (pkt.kinds[i] == ExplosionFxPacket.KIND_SHATTER) shattered++;
        }
        if (nd > 0) {
            java.util.Arrays.sort(dists, 0, nd);
            craterRadius = dists[Math.min(nd - 1, (int) (nd * 0.85f))]; // ignore stray grazing rays
        }
        float avgFrags = 5.4f * FxSettings.debrisQuantity;
        debrisChance = destroyEntries == 0 ? 1f : Math.min(1f, debrisBudget / (destroyEntries * Math.max(0.5f, avgFrags)));

        start(level, cam, look, dist, shattered);
    }

    private static void sortByDelay(int[] idx, byte[] delays) {
        // insertion sort is fine for <= 1200 entries with few distinct keys; use counting sort for speed
        int[] counts = new int[129];
        for (int i : idx) counts[delays[i] + 1]++;
        for (int k = 1; k < counts.length; k++) counts[k] += counts[k - 1];
        int[] out = new int[idx.length];
        for (int i = 0; i < idx.length; i++) out[counts[delays[i]]++] = i;
        System.arraycopy(out, 0, idx, 0, idx.length);
    }

    private float q() {
        return FxSettings.qualityMul * lod;
    }

    private void start(ClientLevel level, Vec3 cam, Vector3f look, double dist, int shattered) {
        Particles p = engine.particles;
        float q = q();
        float sdens = FxSettings.smokeDensity;
        float fbMul = (fire ? 1.3f : 1f) * (water ? 0.3f : 1f) * (enclosed ? 0.65f : 1f) * (groundBurst ? 0.55f : 1f);

        // --- flash
        int j = p.spawn(Particles.GLOW, x, y, z, 0, 0, 0, 7, power * 1.1f, power * 5.5f, FxAtlas.GLOW_HOT, 1f);
        if (j >= 0) p.color(j, 1f, 0.93f, 0.78f, water ? 0.5f : 1f);
        j = p.spawn(Particles.GLOW, x, y, z, 0, 0, 0, 16, power * 2.5f, power * 8.5f, FxAtlas.GLOW, 1f);
        if (j >= 0) p.color(j, 1f, 0.55f, 0.2f, water ? 0.3f : 0.65f);

        // --- fireball: ray-marched per pixel when volumetrics are on (a few sprite flames stay for flicker), else a dense
        //     mass of lumpy sprite billows flung outward that brake hard, roll upward and slowly cool
        vol = !water && BlastRenderer.available();
        if (vol) {
            // soot and pulverised earth: a neutral grey-brown, only nudged towards the ground's colour (grass must not
            // turn the smoke green)
            float lum = (dustR + dustG + dustB) / 3f;
            float tr = 0.34f + (dustR * 0.4f + lum * 0.6f - 0.34f) * 0.3f, tg = 0.3f + (dustG * 0.4f + lum * 0.6f - 0.3f) * 0.3f,
                    tb = 0.26f + (dustB * 0.4f + lum * 0.6f - 0.26f) * 0.3f;
            BlastRenderer.add(this, pkt.seed, nearGround ? (float) (groundY - y) : -1e4f, tr, tg, tb, groundBurst ? 0.5f : 0.1f);
        }
        int nFire = (int) ((70 * Math.pow(scale, 1.15) * q * fbMul) * (vol ? 0.08f : 1f)) + (vol ? 2 : 6);
        for (int i = 0; i < nFire; i++) {
            rand.unit(u);
            if (u[1] < -0.3f) u[1] = -u[1] * 0.4f; // the ground deflects the fireball upward and sideways
            float r0 = (float) Math.cbrt(rand.f()) * power * 0.35f;
            float sp = power * 0.1f * (0.25f + rand.f() * 0.75f);
            int k = p.spawn(Particles.FIRE, x + u[0] * r0, y + u[1] * r0 * 0.7f + 0.4f, z + u[2] * r0,
                    u[0] * sp, u[1] * sp * 0.6f + 0.03f * (float) Math.sqrt(scale), u[2] * sp,
                    (18 + rand.f() * 24) * (float) Math.pow(scale, 0.35) * (groundBurst ? 0.55f : 1f), power * 0.38f * (0.7f + rand.f() * 0.5f),
                    power * 0.82f * (0.8f + rand.f() * 0.45f), FxAtlas.FIRE + rand.nextInt(FxAtlas.FIRE_COUNT), 1f);
            if (k >= 0) {
                float edgeT = r0 / (power * 0.35f + 1e-3f);
                p.heat[k] = (0.62f + rand.f() * 0.38f) * (1f - edgeT * 0.25f);
                p.a[k] = 0.97f;
                p.buoy[k] = 0.012f * (float) Math.sqrt(scale);
                p.drag[k] = 0.11f;
            }
        }
        if (!water && !vol) for (int i = 0; i < (int) (9 * scale * q) + 2; i++) spawnSoot(0.5f);

        // --- ground burst: towering column of pulverised earth and rooster-tail jets of soil fanning upward
        if (groundBurst) {
            int nCol = (int) (55 * Math.pow(scale, 1.15) * q * Math.max(0.4f, sdens)) + 6;
            for (int i = 0; i < nCol; i++) {
                double[] at = craterPoint();
                float ang = rand.f() * 6.2831855f;
                float out = (0.04f + rand.f() * 0.16f) * (float) Math.sqrt(scale);
                float up = (0.12f + rand.f() * 0.38f) * (float) Math.sqrt(scale);
                int k = p.spawn(Particles.SMOKE, at[0], at[1] + 0.5 + rand.f() * power * 0.3, at[2], (float) Math.cos(ang) * out, up, (float) Math.sin(ang) * out,
                        (170 + rand.f() * 150) * FxSettings.lingering, power * 0.32f * (0.7f + rand.f() * 0.5f), power * 1.25f * (0.8f + rand.f() * 0.5f),
                        FxAtlas.SMOKE + rand.nextInt(FxAtlas.SMOKE_COUNT), 0.95f);
                if (k >= 0) {
                    p.a[k] = 0.72f;
                    float v = 0.85f + rand.f() * 0.3f;
                    float g = rand.f() < 0.35f ? 0.55f : 0.8f; // some darker, soil-rich billows
                    p.color(k, Math.min(1f, (dustR * 0.75f + 0.12f) * v * g), Math.min(1f, (dustG * 0.75f + 0.11f) * v * g), Math.min(1f, (dustB * 0.75f + 0.1f) * v * g), 0.72f);
                    p.buoy[k] = 0.006f;
                    p.drag[k] = 0.045f;
                    p.aux[k] = (float) groundY;
                }
            }
            int nJets = (int) ((25 + 32 * Math.pow(scale, 0.8)) * q);
            for (int i = 0; i < nJets; i++) {
                float az = rand.f() * 6.2831855f;
                float el = (float) Math.toRadians(52 + rand.f() * 36);
                float sp = (0.85f + rand.f() * 0.85f) * (float) Math.pow(scale, 0.4);
                float hx = (float) (Math.cos(az) * Math.cos(el)), hy = (float) Math.sin(el), hz = (float) (Math.sin(az) * Math.cos(el));
                double[] at = craterPoint();
                int k = p.spawn(Particles.FRAGMENT, at[0], at[1] + 0.3, at[2], hx * sp, hy * sp, hz * sp,
                        26 + rand.f() * 26, 0.3f + rand.f() * 0.25f, 0f, FxAtlas.SOFT, 0.9f);
                if (k >= 0) {
                    p.flags[k] |= Particles.F_DARK | Particles.F_LIT;
                    float v = rand.f() < 0.4f ? 0.45f + rand.f() * 0.2f : 0.8f + rand.f() * 0.25f;
                    p.color(k, Math.min(1f, (dustR * 0.8f + 0.1f) * v), Math.min(1f, (dustG * 0.8f + 0.09f) * v), Math.min(1f, (dustB * 0.8f + 0.08f) * v), 0.85f);
                    p.grav[k] = 0.034f;
                    p.drag[k] = 0.012f;
                }
            }
            if (!vol) { // the flat burst ring sprite; the volumetric fireball throws up its own dust
                int b = p.spawn(Particles.SHELL, x, groundY + power * 0.25, z, 0, 0, 0, 10, power * 0.8f, power * 4.5f, FxAtlas.BURST, 1f);
                if (b >= 0) p.color(b, Math.min(1f, dustR + 0.15f), Math.min(1f, dustG + 0.13f), Math.min(1f, dustB + 0.1f), 0.8f);
            }
        }

        // --- billowing smoke
        int nSmoke = (int) (40 * Math.pow(scale, 1.2) * q * sdens * (water ? 0.4f : 1f)) + 6;
        for (int i = 0; i < nSmoke; i++) spawnBillow(rand.f() < 0.5f ? 0 : 1);

        // --- incandescent fragments tracing long arcs, and dark clods of earth thrown up in jets
        int nFrag = (int) ((10 + 14 * Math.pow(scale, 0.7)) * q * (water ? 0.2f : 1f));
        for (int i = 0; i < nFrag; i++) {
            float az = rand.f() * 6.2831855f;
            float el = (float) Math.toRadians(25 + rand.f() * 60);
            float sp = (0.55f + rand.f() * 0.75f) * (float) Math.pow(scale, 0.35);
            float hx = (float) (Math.cos(az) * Math.cos(el)), hy = (float) Math.sin(el), hz = (float) (Math.sin(az) * Math.cos(el));
            int k = p.spawn(Particles.FRAGMENT, x + hx * power * 0.2, y + 0.5 + hy * power * 0.2, z + hz * power * 0.2,
                    hx * sp, hy * sp, hz * sp, 30 + rand.f() * 40, 0.13f + rand.f() * 0.08f, 0f, FxAtlas.EMBER, 0.9f);
            if (k >= 0) {
                p.heat[k] = 0.85f + rand.f() * 0.15f;
                p.grav[k] = 0.038f;
            }
        }
        if (interacts && nearGround && !water && pkt.destroyedTotal > 0 && !groundBurst) {
            int nJets = (int) ((8 + 10 * Math.pow(scale, 0.8)) * q);
            for (int i = 0; i < nJets; i++) {
                float az = rand.f() * 6.2831855f;
                float el = (float) Math.toRadians(55 + rand.f() * 30);
                float sp = (0.7f + rand.f() * 0.7f) * (float) Math.pow(scale, 0.4);
                float hx = (float) (Math.cos(az) * Math.cos(el)), hy = (float) Math.sin(el), hz = (float) (Math.sin(az) * Math.cos(el));
                double[] at = craterPoint();
                int k = p.spawn(Particles.FRAGMENT, at[0], at[1] + 0.4, at[2], hx * sp, hy * sp, hz * sp,
                        25 + rand.f() * 30, 0.22f + rand.f() * 0.12f, 0f, FxAtlas.SOFT, 0.85f);
                if (k >= 0) {
                    p.flags[k] |= Particles.F_DARK | Particles.F_LIT;
                    float v = 0.45f + rand.f() * 0.2f;
                    p.color(k, dustR * v * 0.7f, dustG * v * 0.62f, dustB * v * 0.55f, 0.9f);
                    p.grav[k] = 0.04f;
                }
            }
        }

        // --- small fast sparks and drifting embers
        int nSparks = (int) (35 * Math.pow(scale, 0.8) * q * (fire ? 1.5f : 1f) * (water ? 0.15f : 1f));
        for (int i = 0; i < nSparks; i++) {
            rand.unit(u);
            if (u[1] < -0.2f) u[1] = -u[1] * 0.5f;
            float sp = (0.45f + rand.f() * 0.9f) * (float) Math.pow(scale, 0.4);
            int k = p.spawn(Particles.SPARK, x + u[0] * 0.4, y + u[1] * 0.4 + 0.2, z + u[2] * 0.4, u[0] * sp, u[1] * sp + 0.1f, u[2] * sp,
                    12 + rand.f() * 24, 0.1f + rand.f() * 0.1f, 0f, FxAtlas.SPARK, 0.7f);
            if (k >= 0) p.heat[k] = 0.8f + rand.f() * 0.2f;
        }
        int nEmbers = (int) (24 * Math.pow(scale, 0.7) * q * (fire || burning ? 2f : 1f) * (water ? 0.1f : 1f));
        for (int i = 0; i < nEmbers; i++) spawnEmber(x, y, z, power * 0.5f, 0.15f + rand.f() * 0.25f);

        // --- dust skirt racing outward along the ground
        if (nearGround && y - groundY < power * 1.2 + 1) {
            int nDust = (int) (55 * scale * q * Math.max(0.3f, sdens)) + 6;
            for (int i = 0; i < nDust; i++) {
                float ang = rand.f() * 6.2831855f;
                float cs = (float) Math.cos(ang), sn = (float) Math.sin(ang);
                float r0 = power * 0.5f * (0.6f + rand.f() * 0.6f);
                float sp = (0.22f + rand.f() * 0.3f) * (float) Math.pow(scale, 0.6);
                int k = p.spawn(Particles.DUST, x + cs * r0, groundY + 0.3 + rand.f() * 0.6, z + sn * r0, cs * sp, 0.01f + rand.f() * 0.035f, sn * sp,
                        (90 + rand.f() * 110) * FxSettings.lingering, (float) Math.pow(scale, 0.7) * (0.9f + rand.f() * 0.4f),
                        (4.5f + rand.f() * 3f) * (float) Math.pow(scale, 0.8), FxAtlas.SMOKE + rand.nextInt(FxAtlas.SMOKE_COUNT), 0.8f);
                if (k >= 0) {
                    float v = 0.92f + rand.f() * 0.16f;
                    p.color(k, dustR * v, dustG * v, dustB * v, 0.62f);
                    p.aux[k] = (float) groundY;
                }
            }
        }

        // --- ejecta: a cone of soil and pulverised material thrown up out of the crater, falling back as it spreads
        if (interacts && pkt.destroyedTotal > 0 && !water && nearGround) {
            int nEj = (int) (70 * Math.pow(scale, 0.9) * q * Math.max(0.4f, sdens)) + 6;
            for (int i = 0; i < nEj; i++) {
                double[] at = craterPoint();
                float ang = rand.f() * 6.2831855f;
                float out = (0.04f + rand.f() * 0.18f) * (float) Math.sqrt(scale);
                float up = (0.16f + rand.f() * 0.32f) * (float) Math.sqrt(scale);
                int k = p.spawn(Particles.DUST, at[0], at[1] + 0.3, at[2], (float) Math.cos(ang) * out, up, (float) Math.sin(ang) * out,
                        (70 + rand.f() * 80) * FxSettings.lingering, 0.8f + rand.f() * 0.6f, (3.0f + rand.f() * 2.5f) * (float) Math.pow(scale, 0.6f),
                        FxAtlas.DUST + rand.nextInt(FxAtlas.DUST_COUNT), 0.85f);
                if (k >= 0) {
                    float v = 0.75f + rand.f() * 0.2f;
                    p.color(k, dustR * v, dustG * v, dustB * v, 0.7f);
                    p.grav[k] = 0.012f;  // heavy material arcs back down
                    p.drag[k] = 0.07f;
                    p.buoy[k] = 0f;
                    p.aux[k] = (float) groundY;
                }
            }
        }

        // --- shock ring and condensation shell
        if (FxSettings.shockwaves) {
            if (!engine.particles.mute) engine.waves.add(x, y, z, power);
            if (nearGround && y - groundY < power + 1) {
                int k = p.spawn(Particles.RING, x, groundY + 0.12, z, 0, 0, 0, 16, 1f, Math.min(power * 7.5f, power * 3f + 22f), FxAtlas.RING, 1f);
                if (k >= 0) p.color(k, dustR * 1.1f, dustG * 1.1f, dustB * 1.1f, 0.6f);
            }
            if (!water) {
                int k = p.spawn(Particles.SHELL, x, y, z, 0, 0, 0, 9, 1f, Math.min(power * 6f, power * 2.5f + 20f), FxAtlas.SHELL, 1f);
                if (k >= 0) p.color(k, 1f, 0.97f, 0.92f, 0.32f);
            }
        }

        // --- water: column of spray and steam
        if (water) {
            BlockPos.MutableBlockPos m = BlockPos.containing(x, y, z).mutable();
            int up = 0;
            while (up < 16 && level.getFluidState(m).is(FluidTags.WATER)) {
                m.move(0, 1, 0);
                up++;
            }
            double sy = m.getY();
            int nDrop = (int) (110 * scale * q) + 10;
            for (int i = 0; i < nDrop; i++) {
                float sp = (0.55f + rand.f() * 0.8f) * (float) Math.sqrt(scale);
                int k = p.spawn(Particles.DROPLET, x + rand.s() * power * 0.3, sy, z + rand.s() * power * 0.3,
                        rand.s() * 0.18f, sp, rand.s() * 0.18f, 30 + rand.f() * 30, 0.12f + rand.f() * 0.2f, 0f, FxAtlas.DROPLET, 0.8f);
                if (k >= 0) p.color(k, 0.85f, 0.92f, 1f, 0.85f);
            }
            int nSteam = (int) (30 * scale * q) + 4;
            for (int i = 0; i < nSteam; i++) {
                int k = p.spawn(Particles.STEAM, x + rand.s() * power * 0.4, sy + rand.f() * power * 0.6, z + rand.s() * power * 0.4,
                        rand.s() * 0.05f, 0.08f + rand.f() * 0.12f, rand.s() * 0.05f, 60 + rand.f() * 60, power * 0.4f, power * 1.4f,
                        FxAtlas.SMOKE + rand.nextInt(FxAtlas.SMOKE_COUNT), 0.8f);
                if (k >= 0) p.color(k, 0.95f, 0.96f, 1f, 0.55f);
            }
        }

        // --- camera, flash, sound
        Vec3 toBlast = new Vec3(x - cam.x, y - cam.y, z - cam.z);
        double len = toBlast.length() + 1e-3;
        float facing = (float) ((toBlast.x * look.x() + toBlast.y * look.y() + toBlast.z * look.z()) / len);
        float vis = Math.max(0f, Math.min(1f, (facing + 0.35f) / 1.35f));
        float distF = (float) Math.max(0.0, 1.0 - dist / (power * 24 + 24));
        float flash = vis * distF * distF * Math.min(1.3f, 0.35f + scale * 0.65f) * (water ? 0.3f : 1f) * (enclosed ? 0.6f : 1f);
        if (engine.particles.mute) return; // a nuke's ground-zero blast: the nuclear effect flashes, shakes and booms on its own clock
        ScreenEffects.addFlash(flash * FxSettings.flash, fire);
        if (dist < power * 3) ScreenEffects.addTrauma(Math.min(1f, scale * 0.6f)); // standing in it: shake now
        FxSounds.explosion(new Vec3(x, y, z), power, dist, water, enclosed, pkt.destroyedTotal, shattered);
    }

    /** Pockets of black soot churning inside the fireball. */
    private void spawnSoot(float spread) {
        Particles p = engine.particles;
        rand.unit(u);
        if (u[1] < -0.2f) u[1] = -u[1];
        float r0 = (0.3f + rand.f() * 0.7f) * power * spread;
        float sp = power * 0.06f * (0.3f + rand.f() * 0.7f);
        int k = p.spawn(Particles.SMOKE, x + u[0] * r0, y + 0.6 + u[1] * r0 * 0.8f, z + u[2] * r0, u[0] * sp, u[1] * sp * 0.5f + 0.05f * (float) Math.sqrt(scale), u[2] * sp,
                (35 + rand.f() * 35) * FxSettings.lingering, power * 0.3f, power * 0.8f, FxAtlas.SMOKE + rand.nextInt(FxAtlas.SMOKE_COUNT), 0.9f);
        if (k < 0) return;
        float c = 0.09f + rand.f() * 0.06f;
        p.color(k, c * 1.35f, c * 0.95f, c * 0.7f, 0.55f);
        p.buoy[k] = 0.01f;
    }

    /** kind 0: main billow thrown out with the fireball, 1: slower inner cloud */
    private void spawnBillow(int kind) {
        Particles p = engine.particles;
        rand.unit(u);
        float r0 = rand.f() * power * 0.45f;
        float sp = power * 0.07f * (0.3f + rand.f() * 0.7f) * (kind == 1 ? 0.45f : 1f);
        float rise = (0.025f + rand.f() * 0.05f) * (float) Math.sqrt(scale) * (enclosed ? 0.5f : 1f);
        int k = p.spawn(Particles.SMOKE, x + u[0] * r0, y + Math.abs(u[1]) * r0 * 0.6f + 0.3f, z + u[2] * r0,
                u[0] * sp, u[1] * sp * 0.4f + rise, u[2] * sp,
                (140 + rand.f() * 140) * FxSettings.lingering, power * 0.32f * (0.8f + rand.f() * 0.4f),
                power * 1.1f * (0.8f + rand.f() * 0.5f), FxAtlas.SMOKE + rand.nextInt(FxAtlas.SMOKE_COUNT), 0.95f);
        if (k < 0) return;
        setSmokeColor(p, k, burning || fire ? 0.25f : 0f);
        p.a[k] = 0.62f;
        p.buoy[k] = 0.0045f * (enclosed ? 0.4f : 1f);
    }

    /**
     * Realistic explosion smoke albedo: grey-brown mixed with the dust of whatever was destroyed; soot-black only in
     * proportion to {@code soot} (burning fuel). Lighting is applied at render time.
     */
    private void setSmokeColor(Particles p, int k, float soot) {
        float v = 0.9f + rand.f() * 0.2f;
        float r0 = (0.47f * 0.55f + dustR * 0.45f) * v, g0 = (0.43f * 0.55f + dustG * 0.45f) * v, b0 = (0.39f * 0.55f + dustB * 0.45f) * v;
        if (water) {
            r0 = 0.86f * v;
            g0 = 0.88f * v;
            b0 = 0.9f * v;
        }
        float sootV = 0.11f + rand.f() * 0.05f;
        float mix = Math.min(1f, soot * (0.6f + rand.f() * 0.6f));
        float r = r0 + (sootV - r0) * mix, g = g0 + (sootV * 0.95f - g0) * mix, b = b0 + (sootV * 0.9f - b0) * mix;
        if (nether) r += 0.06f;
        p.color(k, r, g, b, p.a[k]);
    }

    private void spawnEmber(double px, double py, double pz, float spread, float speed) {
        Particles p = engine.particles;
        rand.unit(u);
        if (u[1] < 0) u[1] = -u[1];
        int k = p.spawn(Particles.EMBER, px + u[0] * spread * 0.3, py + u[1] * 0.5, pz + u[2] * spread * 0.3,
                u[0] * speed, u[1] * speed + 0.05f, u[2] * speed, 60 + rand.f() * 90, 0.08f + rand.f() * 0.06f, 0f, FxAtlas.EMBER, 0.35f);
        if (k >= 0) p.heat[k] = 0.6f + rand.f() * 0.4f;
    }

    /** the nuclear effect draws this blast itself: only debris and scorch marks from here */
    public boolean quiet;

    /** Swallowed by a nuclear dust cloud: no debris either (only the scorch marks). */
    public void bury() {
        quiet = true;
        debrisChance = 0f;
    }

    /** Returns false when the effect has completely finished. */
    public boolean tick(ClientLevel level) {
        age++;
        Particles p = engine.particles;
        float q = q();

        // sustained fireball / rising column
        if (age <= 10 && !water) {
            if (age % 2 == 0 && !vol) for (int i = 0; i < Math.max(1, (int) (2 * scale * q)); i++) spawnSoot(0.7f);
            int k = vol ? 0 : (int) (4 * scale * q * (1f - age / 12f));
            for (int i = 0; i < k; i++) {
                rand.unit(u);
                float r0 = power * 0.3f * rand.f();
                int idx = p.spawn(Particles.FIRE, x + u[0] * r0, y + 0.6 + age * 0.12 * Math.sqrt(scale) * power * 0.25, z + u[2] * r0,
                        u[0] * 0.05f, 0.08f * (float) Math.sqrt(scale), u[2] * 0.05f,
                        16 + rand.f() * 16, power * 0.32f, power * 0.7f, FxAtlas.FIRE + rand.nextInt(FxAtlas.FIRE_COUNT), 0.8f);
                if (idx >= 0) {
                    p.heat[idx] = 0.55f + rand.f() * 0.35f;
                    p.a[idx] = 0.95f;
                }
            }
            if (age % 2 == 0) for (int i = 0; i < Math.max(1, (int) (3 * scale * q * FxSettings.smokeDensity * FxSettings.particleSmoke)); i++) spawnBillow(1);
        }
        if (power >= 7.5f && !water && !enclosed) {
            int colTicks = (int) (18 + power * 2.2f);
            if (age < colTicks) {
                float t = age / (float) colTicks;
                double top = y + power * 0.5 + age * 0.32 * Math.sqrt(scale);
                int k = Math.max(1, (int) (2.2f * scale * q));
                for (int i = 0; i < k; i++) {
                    int idx = t > 0.35f || vol ? -1 : p.spawn(Particles.FIRE, x + rand.s() * power * 0.18, top - power * 0.5 - rand.f() * power * 0.4, z + rand.s() * power * 0.18,
                            rand.s() * 0.03f, 0.22f * (float) Math.sqrt(scale) * (1 - t), rand.s() * 0.03f, 14 + rand.f() * 12,
                            power * 0.3f, power * 0.65f, FxAtlas.FIRE + rand.nextInt(FxAtlas.FIRE_COUNT), 0.7f);
                    if (idx >= 0) p.heat[idx] = 0.65f + 0.3f * (1 - t);
                    int s = p.spawn(Particles.SMOKE, x + rand.s() * power * 0.22, top - power * 0.3, z + rand.s() * power * 0.22,
                            rand.s() * 0.02f, 0.18f * (float) Math.sqrt(scale) * (1 - t * 0.7f), rand.s() * 0.02f,
                            (200 + rand.f() * 150) * FxSettings.lingering, power * 0.45f, power * 1.4f, FxAtlas.SMOKE + rand.nextInt(FxAtlas.SMOKE_COUNT), 0.75f);
                    if (s >= 0) {
                        p.a[s] = 0.6f;
                        setSmokeColor(p, s, 0.45f);
                        p.buoy[s] = 0.003f;
                    }
                }
                // mushroom cap: rolling torus at the top of the column
                if (power >= 12f && age > colTicks / 3) {
                    int ring = Math.max(2, (int) (5 * scale * q * FxSettings.smokeDensity * FxSettings.particleSmoke));
                    for (int i = 0; i < ring; i++) {
                        float ang = rand.f() * 6.2831855f;
                        float cs = (float) Math.cos(ang), sn = (float) Math.sin(ang);
                        float rr = power * (0.45f + 0.35f * t);
                        float out = 0.06f * (float) Math.sqrt(scale);
                        int s = p.spawn(Particles.SMOKE, x + cs * rr, top, z + sn * rr, cs * out, 0.05f + rand.f() * 0.05f, sn * out,
                                (220 + rand.f() * 160) * FxSettings.lingering, power * 0.6f, power * 1.8f,
                                FxAtlas.SMOKE + rand.nextInt(FxAtlas.SMOKE_COUNT), 0.7f);
                        if (s >= 0) {
                            p.a[s] = 0.6f;
                            setSmokeColor(p, s, 0.25f);
                            p.buoy[s] = 0.002f;
                            p.turb[s] = 0.02f;
                        }
                    }
                }
            }
        }

        // progressive debris in step with the server's travelling destruction front
        Debris d = engine.debris;
        while (nextEntry < order.length && pkt.delays[order[nextEntry]] <= age - 1) {
            int i = order[nextEntry++];
            spawnEntry(level, i, d, p);
        }

        // scorch marks once the crater has formed
        if (!decalsDone && age >= maxDelay + 4) {
            decalsDone = true;
            if (interacts && pkt.destroyedTotal > 0 && !water) {
                engine.decals.scorch(level, x, y, z, power, pkt.seed, fire || burning, craterRadius);
            }
        }

        // lingering aftermath
        if (age > 12 && age < lingerTicks) {
            float t = age / (float) lingerTicks;
            float rate = 0.8f * (1f - t) * q * FxSettings.smokeDensity * FxSettings.lingerParticles * Math.min(2.5f, 0.6f + scale * 0.5f);
            int count = (int) rate + (rand.chance(rate - (int) rate) ? 1 : 0);
            for (int i = 0; i < count; i++) spawnLinger(level, p, t);
            if ((fire || burning) && rand.chance(0.12f * (1 - t) * q)) {
                double[] at = craterPoint();
                spawnEmber(at[0], at[1], at[2], 1f, 0.05f + rand.f() * 0.1f);
            }
        }
        return age < Math.max(lingerTicks, maxDelay + 10) || nextEntry < order.length;
    }

    private final double[] pt = new double[3];

    private double[] craterPoint() {
        if (pkt.count > 0 && rand.chance(0.8f)) {
            long key = pkt.positions[rand.nextInt(pkt.count)];
            pt[0] = BlockPos.getX(key) + 0.5 + rand.s() * 0.4;
            pt[1] = BlockPos.getY(key) + 0.3;
            pt[2] = BlockPos.getZ(key) + 0.5 + rand.s() * 0.4;
        } else {
            pt[0] = x + rand.s() * power * 0.6;
            pt[1] = Math.max(groundY, y - power * 0.4);
            pt[2] = z + rand.s() * power * 0.6;
        }
        return pt;
    }

    private void spawnLinger(ClientLevel level, Particles p, float t) {
        double[] at = craterPoint();
        boolean dust = !(fire || burning) && rand.chance(0.45f);
        int k = p.spawn(dust ? Particles.DUST : Particles.SMOKE, at[0], at[1], at[2], rand.s() * 0.01f, 0.02f + rand.f() * 0.03f, rand.s() * 0.01f,
                120 + rand.f() * 120, 0.7f + rand.f() * 0.5f, (2.5f + rand.f() * 2.5f) * Math.min(2f, 0.7f + scale * 0.3f),
                dust ? FxAtlas.DUST + rand.nextInt(FxAtlas.DUST_COUNT) : FxAtlas.SMOKE + rand.nextInt(FxAtlas.SMOKE_COUNT), 0.15f);
        if (k < 0) return;
        if (dust) {
            p.color(k, dustR, dustG, dustB, 0.28f * (1 - t * 0.5f));
        } else {
            p.a[k] = 0.32f * (1 - t * 0.6f);
            setSmokeColor(p, k, fire || burning ? 0.7f : 0.1f);
            p.buoy[k] = 0.005f;
        }
    }

    private void spawnEntry(ClientLevel level, int i, Debris d, Particles p) {
        BlockState state = Block.stateById(pkt.states[i]);
        BlockPos pos = BlockPos.of(pkt.positions[i]);
        byte kind = pkt.kinds[i];
        double dx = pos.getX() + 0.5 - x, dy = pos.getY() + 0.5 - y, dz = pos.getZ() + 0.5 - z;
        double dist = Math.sqrt(dx * dx + dy * dy + dz * dz);
        float energy = (float) Math.max(0.1, Math.min(1.0, 1.0 - dist / (power * 1.4 + 1)));
        switch (kind) {
            case ExplosionFxPacket.KIND_DESTROY -> {
                if (rand.chance(debrisChance)) d.spawnBlock(level, state, pos, x, y, z, power, energy, fire || burning, -1);
                var mat = MaterialRegistry.get(state);
                if (mat.dustAmount > 0.2f && rand.chance(Math.min(1f, 0.25f * mat.dustAmount * FxSettings.qualityMul * lod * Math.max(0.3f, FxSettings.smokeDensity)))) {
                    int col = state.getMapColor(level, pos).col;
                    float r = ((col >> 16) & 0xFF) / 255f, g = ((col >> 8) & 0xFF) / 255f, b = (col & 0xFF) / 255f;
                    float sp = 0.05f + energy * 0.12f;
                    int k = p.spawn(Particles.DUST, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                            (float) (dx / (dist + 1e-3)) * sp, 0.03f + rand.f() * 0.05f, (float) (dz / (dist + 1e-3)) * sp,
                            (70 + rand.f() * 90) * FxSettings.lingering, 0.8f, 2.2f + mat.dustAmount, FxAtlas.DUST + rand.nextInt(FxAtlas.DUST_COUNT), 0.5f);
                    if (k >= 0) p.color(k, r * 0.7f + 0.22f, g * 0.7f + 0.2f, b * 0.7f + 0.18f, 0.5f);
                }
            }
            case ExplosionFxPacket.KIND_SHATTER -> d.spawnBlock(level, state, pos, x, y, z, power, energy * 0.5f, false, 5 + rand.nextInt(4));
            default -> {
                if (rand.chance(0.7f)) d.spawnBlock(level, state, pos, x, y, z, power, energy * 0.4f, fire, 2 + rand.nextInt(3));
            }
        }
    }

    public void contributeLight(LightSources lights, float partial) {
        float t = age + partial;
        float inten = (float) (Math.exp(-t / (6.0 + power * 0.8)) * 1.7 + Math.exp(-t / 30.0) * 0.4);
        if (water) inten *= 0.35f;
        if (inten < 0.02f) return;
        lights.add(x, y + 0.5, z, power * 4.5f + 6f, inten, 1.0f, 0.55f, 0.22f);
    }

    public double heatX() {
        return x;
    }

    public double heatY() {
        return y + power * 0.8 + age * 0.05;
    }

    public double heatZ() {
        return z;
    }

    public float heatRadius() {
        return power * 1.7f + 1f;
    }

    /** Heat shimmer strength for the distortion pass. */
    public float heat() {
        return water ? 0f : Math.max(0f, 1f - age / (60f + power * 6f));
    }
}
