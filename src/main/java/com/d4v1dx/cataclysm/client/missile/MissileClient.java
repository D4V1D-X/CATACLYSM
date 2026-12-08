package com.d4v1dx.cataclysm.client.missile;

import com.d4v1dx.cataclysm.client.fx.FastRand;
import com.d4v1dx.cataclysm.client.fx.FxEngine;
import com.d4v1dx.cataclysm.client.fx.LightSources;
import com.d4v1dx.cataclysm.client.fx.Particles;
import com.d4v1dx.cataclysm.client.render.FxAtlas;
import com.d4v1dx.cataclysm.client.smoke.SmokeSystem;
import com.d4v1dx.cataclysm.entity.MissileEntity;
import com.d4v1dx.cataclysm.item.MissileItem;
import com.d4v1dx.cataclysm.registry.ModSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

import java.util.Collections;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * Client effects of a missile: ignition on the pad (engine light-up, a ground cloud blasted out of the pad that is a
 * real smoke volume, so it fills a silo or a courtyard), the exhaust flame and a long, lit smoke trail through the
 * sky, the engine roar that follows the missile, and the whistle of the descent near the target.
 */
public final class MissileClient {
    private static final Set<MissileEntity> ACTIVE = Collections.newSetFromMap(new WeakHashMap<>());
    private static final Map<MissileEntity, Vec3> LAST_TAIL = new WeakHashMap<>();
    private static final Set<MissileEntity> WHISTLED = Collections.newSetFromMap(new WeakHashMap<>());
    private static final FastRand R = new FastRand(0x4D15);

    private MissileClient() {
    }

    public static void tick(MissileEntity m) {
        Minecraft mc = Minecraft.getInstance();
        Particles p = FxEngine.INSTANCE.particles;
        float age = m.age(0f);
        boolean nuke = MissileItem.nuclear(m.kind());
        float scale = m.kind() == MissileItem.NUCLEAR ? 1.7f : nuke ? 1.25f : 1f;
        Vec3 start = m.start();
        if (ACTIVE.add(m)) {
            mc.getSoundManager().play(new EngineSound(m));
            com.d4v1dx.cataclysm.client.ClientSelfTest.onMissile(m.kind());
            if (age < MissileEntity.IGNITION) {
                SmokeSystem.INSTANCE.emit(start.x, start.y + 0.5, start.z, 3f * scale, 140f * scale, new float[]{0.78f, 0.77f, 0.75f}, 1.0f, MissileEntity.IGNITION + 30);
            }
        }
        Vec3 tail = m.posAt(age);
        Vec3 dir = m.dirAt(age);
        if (age < MissileEntity.IGNITION) {
            float k = age / MissileEntity.IGNITION;
            // engine lighting up under the missile and the pad blasting smoke out sideways
            for (int i = 0; i < 1 + (int) (4 * k); i++) {
                int f = p.spawn(Particles.FIRE, tail.x + R.s() * 0.2, tail.y + 0.1, tail.z + R.s() * 0.2, R.s() * 0.05f, -0.02f, R.s() * 0.05f,
                        5 + R.f() * 5, 0.6f * scale, 1.6f * scale * (0.4f + k), FxAtlas.FIRE + R.nextInt(FxAtlas.FIRE_COUNT), 0.9f);
                if (f >= 0) p.heat[f] = 0.8f + 0.2f * k;
            }
            for (int i = 0; i < 2 + (int) (6 * k); i++) {
                double a = R.f() * Math.PI * 2;
                float sp = (0.12f + R.f() * 0.25f) * (0.4f + k);
                int s = p.spawn(Particles.SMOKE, tail.x + Math.cos(a) * 0.8, tail.y + 0.2, tail.z + Math.sin(a) * 0.8,
                        (float) Math.cos(a) * sp, 0.02f + R.f() * 0.03f, (float) Math.sin(a) * sp, 160 + R.f() * 200,
                        1.5f * scale, (5f + R.f() * 3f) * scale, FxAtlas.SMOKE + R.nextInt(FxAtlas.SMOKE_COUNT), 0.8f);
                if (s >= 0) p.color(s, 0.82f, 0.81f, 0.79f, 0.75f);
            }
            return;
        }
        // flight: flame plume and a continuous trail between this tick and the last one
        Vec3 prev = LAST_TAIL.getOrDefault(m, tail);
        LAST_TAIL.put(m, tail);
        double seg = prev.distanceTo(tail);
        int n = (int) Math.max(1, Math.min(10, Math.ceil(seg / 0.9)));
        float since = age - MissileEntity.IGNITION;
        for (int i = 0; i < n; i++) {
            double t = (i + R.f()) / n;
            double x = prev.x + (tail.x - prev.x) * t - dir.x * 0.3, y = prev.y + (tail.y - prev.y) * t - dir.y * 0.3, z = prev.z + (tail.z - prev.z) * t - dir.z * 0.3;
            int f = p.spawn(Particles.FIRE, x, y, z, (float) -dir.x * 0.35f, (float) -dir.y * 0.35f, (float) -dir.z * 0.35f,
                    4 + R.f() * 3, 1.1f * scale, 0.4f * scale, FxAtlas.FIRE + R.nextInt(FxAtlas.FIRE_COUNT), 1f);
            if (f >= 0) p.heat[f] = 1f;
            int s = p.spawn(Particles.SMOKE, x - dir.x * 0.6, y - dir.y * 0.6, z - dir.z * 0.6,
                    (float) -dir.x * 0.06f + R.s() * 0.02f, (float) -dir.y * 0.06f + R.s() * 0.02f, (float) -dir.z * 0.06f + R.s() * 0.02f,
                    260 + R.f() * 260, 0.9f * scale, (4.5f + R.f() * 3f) * scale, FxAtlas.SMOKE + R.nextInt(FxAtlas.SMOKE_COUNT), 0.75f);
            if (s >= 0) {
                p.color(s, 0.86f, 0.85f, 0.83f, 0.7f);
                p.drag[s] = 0.06f;
                p.buoy[s] = 0.0008f;
            }
        }
        if (since < 26) {
            // lift-off: the exhaust hits the pad and blasts a ring of smoke outward
            for (int i = 0; i < 6; i++) {
                double a = R.f() * Math.PI * 2;
                float sp = 0.35f + R.f() * 0.3f;
                int s = p.spawn(Particles.SMOKE, start.x + Math.cos(a), start.y + 0.3, start.z + Math.sin(a),
                        (float) Math.cos(a) * sp, 0.03f, (float) Math.sin(a) * sp, 200 + R.f() * 200, 2f * scale, 7f * scale,
                        FxAtlas.SMOKE + R.nextInt(FxAtlas.SMOKE_COUNT), 0.8f);
                if (s >= 0) p.color(s, 0.8f, 0.79f, 0.77f, 0.8f);
            }
        }
        // descent whistle for anyone near the target
        int flight = m.flightTicks();
        if (mc.player != null && age > MissileEntity.IGNITION + flight - 70 && WHISTLED.add(m)) {
            Vec3 tg = m.target();
            if (mc.player.position().distanceTo(tg) < 260) {
                mc.getSoundManager().play(new SimpleSoundInstance(ModSounds.MISSILE_INCOMING.get(), SoundSource.BLOCKS, 3f, 1f,
                        RandomSource.create(), tg.x, tg.y + 20, tg.z));
            }
        }
    }

    public static void contributeLights(LightSources lights, float partial) {
        for (MissileEntity m : ACTIVE) {
            if (m.isRemoved()) continue;
            float age = m.age(partial);
            float k = age < MissileEntity.IGNITION ? age / MissileEntity.IGNITION : 1f;
            Vec3 t = m.posAt(age);
            lights.add(t.x, t.y - 0.5, t.z, 14f, 1.4f * k, 1f, 0.62f, 0.3f);
        }
    }

    /** Engine roar that rides with the missile. */
    private static final class EngineSound extends AbstractTickableSoundInstance {
        private final MissileEntity m;

        EngineSound(MissileEntity m) {
            super(ModSounds.MISSILE_FLIGHT.get(), SoundSource.BLOCKS, RandomSource.create());
            this.m = m;
            this.looping = true;
            this.delay = 0;
            this.volume = 0.01f;
            this.x = m.getX();
            this.y = m.getY();
            this.z = m.getZ();
        }

        @Override
        public void tick() {
            if (m.isRemoved()) {
                stop();
                return;
            }
            float age = m.age(0f);
            x = m.getX();
            y = m.getY();
            z = m.getZ();
            volume = age < MissileEntity.IGNITION ? 4f * age / MissileEntity.IGNITION : 5f;
            pitch = 0.9f + Math.min(0.25f, (age - MissileEntity.IGNITION) * 0.002f);
        }
    }
}
