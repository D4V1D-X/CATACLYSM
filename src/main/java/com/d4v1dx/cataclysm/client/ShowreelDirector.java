package com.d4v1dx.cataclysm.client;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.client.fx.FxEngine;
import com.d4v1dx.cataclysm.client.fx.NukeEffect;
import com.d4v1dx.cataclysm.entity.MissileEntity;
import com.d4v1dx.cataclysm.network.NukeFxPacket;
import com.d4v1dx.cataclysm.trailer.ShowreelScenes;
import com.d4v1dx.cataclysm.trailer.TrailerScenes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Films the 0.3.0 trailer (portrait): the launch site, the missiles, and nuclear clouds at chosen ages. */
@Mod.EventBusSubscriber(modid = CataclysmMod.MODID, value = Dist.CLIENT)
public final class ShowreelDirector {
    // shot:                     0     1     2     3     4     5     6     7     8     9    10    11    12
    static final int[] PRE = {0, 0, 0, 27, 60, 66, 30, 0, 0, 0, 0, 0, 0};
    static final float[] PRE_RATE = {0, 0, 0, 0.667f, 0.667f, 0.667f, 3f, 0, 0, 0, 0, 0, 0};
    static final int[] FRAMES = {95, 95, 95, 80, 80, 75, 80, 85, 85, 95, 110, 95, 170};
    static final float[] RATE = {0.667f, 0.667f, 0.667f, 0.667f, 0.33f, 0.667f, 1.0f, 0.3f, 0.3f, 1.6f, 3f, 3f, 1.2f};
    static final long[] TIME = {23300, 14500, 23700, 300, 900, 1500, 2500, 5000, 5500, 6000, 12250, 11300, 12550};
    /** nuclear cloud per shot: age at the first frame (-1 none) */
    static final int[] NUKE_AGE = {-1, -1, -1, -1, -1, -1, -1, 0, 9, 25, 480, 430, 700};
    private static final int[] WARM = {25000, 6000, 5000, 5000, 5000, 5000, 5000, 6000, 6000, 6000, 8000, 8000, 9000};

    /** shots to film this run */
    static final int[] ONLY = {4, 6, 10, 12};
    private static int shot = -1, frame, stage;
    private static long warmUntil;
    private static boolean finished;
    private static float fov = 60f;
    private static long lastNs;
    private static double ema = 200;
    private static NukeEffect nuke;
    private static Vec3 gz;
    private static Vec3 lookSm;

    private ShowreelDirector() {
    }

    private static void log(String msg, Object... args) {
        CataclysmMod.LOGGER.info("[cataclysmx showreel] " + msg, args);
    }

    private static Vec3 B() {
        return new Vec3(ShowreelScenes.bx + 0.5, ShowreelScenes.by, ShowreelScenes.bz + 0.5);
    }

    private static Vec3 reactor() {
        return B().add(22 + 2, 2.5, -2 + 2);
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent e) {
        if (!TrailerScenes.SHOWREEL || finished) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null || !TrailerDirector.clockReady()) return;
        if (e.phase == TickEvent.Phase.START) {
            mc.options.hideGui = true;
            mc.options.bobView().set(false);
            direct(mc);
            if (shot >= 0 && stage >= 1) place(mc, e.renderTickTime);
        } else if (stage == 2) {
            boolean pre = frame < PRE[shot];
            if (!pre) Screenshot.grab(mc.gameDirectory, String.format("tr_%d_%05d.png", shot, frame - PRE[shot]), mc.getMainRenderTarget(), m -> {
            });
            frame++;
            float rate = frame < PRE[shot] ? PRE_RATE[shot] : RATE[shot];
            long now = System.nanoTime();
            if (lastNs != 0) ema = ema * 0.9 + 0.1 * Math.min(5000, (now - lastNs) / 1e6);
            lastNs = now;
            TrailerScenes.slowTickMs = (float) (ema / Math.max(0.05f, rate));
            TrailerDirector.nextFrame(rate);
            if (frame % 30 == 0) log("shot {} frame {}/{}", shot, frame, PRE[shot] + FRAMES[shot]);
            if (frame >= PRE[shot] + FRAMES[shot]) {
                TrailerDirector.lockClock(false);
                log("shot {} recorded", shot);
                stage = 0;
            }
        }
    }

    private static void direct(Minecraft mc) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (stage == 0) {
            if (shot + 1 >= FRAMES.length) {
                finished = true;
                FxEngine.INSTANCE.clearNukes();
                log("CATACLYSM TRAILER DONE");
                mc.execute(mc::stop);
                return;
            }
            shot++;
            while (shot < FRAMES.length && java.util.Arrays.stream(ONLY).noneMatch(x -> x == shot)) shot++;
            if (shot >= FRAMES.length) {
                finished = true;
                FxEngine.INSTANCE.clearNukes();
                log("CATACLYSM TRAILER DONE");
                mc.execute(mc::stop);
                return;
            }
            frame = 0;
            lookSm = null;
            int s = shot;
            FxEngine.INSTANCE.clearNukes();
            nuke = null;
            server.execute(() -> {
                ShowreelScenes.setup(s);
                ShowreelScenes.time(TIME[s]);
            });
            stage = -1;
            log("shot {} setting up", shot);
        } else if (stage == -1) {
            if (ShowreelScenes.ready) {
                stage = 1;
                warmUntil = System.currentTimeMillis() + WARM[shot];
            }
        } else if (stage == 1) {
            if (System.currentTimeMillis() >= warmUntil) {
                stage = 2;
                lastNs = 0;
                TrailerDirector.lockClock(true);
                TrailerDirector.nextFrame(PRE[shot] > 0 ? PRE_RATE[shot] : RATE[shot]);
                log("shot {} recording {} frames (+{} run-up)", shot, FRAMES[shot], PRE[shot]);
                cue(mc, server, 0); // the first frame's cues (launches, the cloud) happen now
            }
        } else if (stage == 2) {
            cue(mc, server, frame);
        }
    }

    /** Launches and detonations, by frame (run-up frames included). */
    private static void cue(Minecraft mc, MinecraftServer server, int f) {
        int s = shot;
        if (f == 0 && (s == 3 || s == 4 || s == 6)) server.execute(() -> ShowreelScenes.launch(0));
        if (s == 5) {
            if (f == 0) server.execute(() -> ShowreelScenes.launch(-1));
            if (f == 8) server.execute(() -> ShowreelScenes.launch(0));
            if (f == 16) server.execute(() -> ShowreelScenes.launch(1));
        }
        if (f == 0 && NUKE_AGE[s] >= 0) {
            gz = groundZero(s);
            nuke = FxEngine.INSTANCE.spawnNuke(new NukeFxPacket(gz.x, gz.y, gz.z, 60f, 260, false, 4400 + s * 97), NUKE_AGE[s]);
            log("shot {} nuke at {} age {} ({} blocks away)", s, gz, NUKE_AGE[s], (int) gz.distanceTo(mc.gameRenderer.getMainCamera().getPosition()));
        }
    }

    private static Vec3 cam8() {
        return B().add(-30, 16, -36); // above the treetops
    }

    private static Vec3 groundZero(int s) {
        Vec3 b = B();
        Vec3 g = switch (s) {
            case 7 -> b.add(120, 0, -1150);
            case 8 -> cam8().add(-210, 0, -300);
            case 9 -> b.add(-20, 0, -40).add(230, 0, -715);
            case 10 -> b.add(12, 0, 32).add(-1150, 0, -1150);
            case 11 -> b.add(0, 0, -20).add(300, 0, -850);
            default -> reactor().add(-300, 0, -4500);
        };
        return new Vec3(g.x, b.y, g.z);
    }

    private static Vec3 lerp(Vec3 a, Vec3 b, double t) {
        return a.add(b.subtract(a).scale(t));
    }

    private static double ease(double t) {
        t = Mth.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static Vec3 orbit(Vec3 c, double deg, double r, double h) {
        double a = Math.toRadians(deg);
        return c.add(Math.sin(a) * r, h, -Math.cos(a) * r);
    }

    /** The missile launched from the middle pad (or any, for the salvo), and its position now. */
    private static Vec3[] missiles(Minecraft mc, float partial) {
        java.util.List<Vec3> out = new java.util.ArrayList<>();
        for (Entity en : mc.level.entitiesForRendering()) {
            if (en instanceof MissileEntity m) out.add(m.posAt(m.age(partial)));
        }
        return out.toArray(new Vec3[0]);
    }

    private static MissileEntity middle(Minecraft mc) {
        MissileEntity best = null;
        for (Entity en : mc.level.entitiesForRendering())
            if (en instanceof MissileEntity m && Math.abs(m.start().x - (ShowreelScenes.bx + 0.5)) < 2) if (best == null || m.tickCount < best.tickCount) best = m;
        return best;
    }

    private static void place(Minecraft mc, float partial) {
        Vec3 b = B();
        double f = stage == 2 ? Math.max(0, frame - PRE[shot]) : 0;
        double t = ease(f / Math.max(1, FRAMES[shot] - 1));
        double lin = Mth.clamp(f / Math.max(1, FRAMES[shot] - 1), 0, 1);
        Vec3 pos, look;
        fov = 60f;
        switch (shot) {
            case 0 -> { // dawn: the nuclear missile on its pad
                pos = lerp(b.add(-8, 2.4, 13), b.add(-5.5, 2.8, 9), t);
                look = b.add(0, 4.5, 0);
            }
            case 1 -> { // the Large Reactor glowing at night
                Vec3 r = reactor();
                pos = orbit(r, 150 + 50 * lin, 9.5, 3.2);
                look = r.add(0, -0.3, 0);
                fov = 62f;
            }
            case 2 -> { // tilt up the missile
                pos = lerp(b.add(-2.6, 0.9, 3.0), b.add(-2.3, 1.0, 2.7), t);
                look = lerp(b.add(0, 1.8, 0), b.add(0, 9.5, 0), t);
                fov = 66f;
            }
            case 3, 4 -> { // ignition close, then lift-off from the ground in slow motion
                MissileEntity m = middle(mc);
                Vec3 mp = m != null ? m.posAt(m.age(partial)) : b.add(0, 1, 0);
                pos = shot == 3 ? b.add(-7.5, 1.6, 8) : b.add(-23, 3.2, 15);
                look = mp.add(0, shot == 3 ? 3 : 4, 0);
                fov = shot == 3 ? 62f : 56f;
            }
            case 5 -> { // the salvo
                Vec3[] ms = missiles(mc, partial);
                double top = b.y + 10;
                for (Vec3 v : ms) top = Math.max(top, v.y + 4);
                pos = lerp(b.add(-26, 9, 30), b.add(-24, 10, 28), t);
                look = new Vec3(b.x, Math.min(top, b.y + 70), b.z);
                fov = 66f;
            }
            case 6 -> { // a long shot from the side: the missile curving over above the clouds
                MissileEntity m = middle(mc);
                Vec3 mp = m != null ? m.posAt(m.age(partial)) : b.add(0, 220, -40);
                pos = b.add(-185, 175, -120);
                Vec3 tgt = mp.add(0, 0, -25);
                lookSm = lookSm == null ? tgt : lookSm.add(tgt.subtract(lookSm).scale(0.12));
                look = lookSm;
                fov = 50f;
            }
            case 7 -> { // the flash, far off
                pos = lerp(b.add(-12, 16, -22), b.add(-12, 16.5, -24), t);
                look = gz != null ? gz.add(0, 110, 0) : b.add(0, 100, -1000);
                fov = 55f;
            }
            case 8 -> { // the shockwave rolling over the land
                Vec3 c = cam8();
                Vec3 g = gz != null ? gz : c.add(-210, 0, -300);
                Vec3 dir = new Vec3(g.x - c.x, 0, g.z - c.z).normalize();
                pos = c;
                look = c.add(dir.scale(150)).add(0, -6, 0);
                fov = 70f;
            }
            case 9 -> { // the fireball rising on its stem
                pos = b.add(-20, 12, -40);
                double fy = nuke != null ? nuke.fireballY(Math.max(0, NUKE_AGE[shot] + (float) (f * RATE[shot]))) : b.y + 150;
                Vec3 g = gz != null ? gz : b.add(210, 0, -755);
                look = new Vec3(g.x, b.y + 0.72 * (fy - b.y) + 20, g.z);
            }
            case 10 -> { // a towering cloud at sunset
                pos = lerp(b.add(12, 22, 32), b.add(8, 23, 28), t);
                look = (gz != null ? gz : b.add(-1138, 0, -1118)).add(0, 560, 0);
                fov = 44f;
            }
            case 11 -> { // its rings breaking up like smoke
                pos = b.add(0, 30, -20);
                double fy = nuke != null ? nuke.fireballY(NUKE_AGE[shot] + (float) (f * RATE[shot])) : b.y + 700;
                Vec3 g = gz != null ? gz : b.add(300, 0, -870);
                look = new Vec3(g.x, b.y + 0.86 * (fy - b.y), g.z);
                fov = 48f;
            }
            default -> { // the reactor glowing in the foreground, the cloud on the horizon
                Vec3 r = reactor();
                // back and a little above the vessel: it sits low in the frame, the far cloud on the horizon over it
                pos = lerp(r.add(3.0, 4.2, 24), r.add(2.4, 4.0, 21), t);
                look = pos.add(-0.07, 0.95, -10);
                fov = 62f;
            }
        }
        // a little smoothing on shots that track something moving
        if (shot >= 3 && shot <= 5) {
            lookSm = lookSm == null ? look : lookSm.add(look.subtract(lookSm).scale(0.35));
            look = lookSm;
        }
        Vec3 d = look.subtract(pos);
        float yaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90f;
        float pitch = (float) (-Mth.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)) * Mth.RAD_TO_DEG);
        LocalPlayer p = mc.player;
        double eye = p.getEyeHeight();
        p.setPos(pos.x, pos.y - eye, pos.z);
        p.xo = p.xOld = pos.x;
        p.yo = p.yOld = pos.y - eye;
        p.zo = p.zOld = pos.z;
        p.setDeltaMovement(Vec3.ZERO);
        p.setYRot(yaw);
        p.yRotO = yaw;
        p.setXRot(pitch);
        p.xRotO = pitch;
        p.yHeadRot = p.yHeadRotO = yaw;
    }

    @SubscribeEvent
    public static void onFov(ViewportEvent.ComputeFov e) {
        if (TrailerScenes.SHOWREEL && !finished && shot >= 0) e.setFOV(fov);
    }
}
