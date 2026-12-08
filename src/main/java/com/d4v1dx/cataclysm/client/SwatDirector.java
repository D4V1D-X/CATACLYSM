package com.d4v1dx.cataclysm.client;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.trailer.SwatScenes;
import com.d4v1dx.cataclysm.trailer.TrailerScenes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Films the SWAT raid (portrait, for TikTok): five shots on one script clock. Drone and ground shots fly a spectator
 * camera; the bodycam shot walks the player (adventure mode, pistol drawn, bodycam lens on) behind the team, into the
 * breach, and fires on cue. Frames are written as tr_S_FFFFF.png like the trailer.
 */
@Mod.EventBusSubscriber(modid = CataclysmMod.MODID, value = Dist.CLIENT)
public final class SwatDirector {
    // drone, street, bodycam, walk-away, crane
    private static final int[] FRAMES = {173, 173, 519, 173, 360};
    private static final int[] START = {0, 115, 230, 576, 691};
    private static final int POV = 2;

    private static int shot = -1, frame, stage, recTicks;
    private static long warmUntil;
    private static boolean finished;
    private static float fov = 70f;
    private static Vec3 smoothLook;
    private static double[][] povKeys;

    private SwatDirector() {
    }

    private static void log(String msg, Object... args) {
        CataclysmMod.LOGGER.info("[cataclysmx swat] " + msg, args);
    }

    private static int scriptTick() {
        return START[shot] + recTicks;
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent e) {
        if (!TrailerScenes.SWAT_FILM || finished) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null || !TrailerDirector.clockReady()) return;
        if (e.phase == TickEvent.Phase.START) {
            direct(mc);
            boolean pov = shot == POV;
            mc.options.hideGui = !pov;
            mc.options.bobView().set(false);
            BodyCam.forceOff = !pov;
            GunClient.hideHud = true;
            if (shot >= 0 && stage >= 1 && !pov) place(mc, e.renderTickTime);
        } else if (stage == 2) {
            Screenshot.grab(mc.gameDirectory, String.format("tr_%d_%05d.png", shot, frame), mc.getMainRenderTarget(), m -> {
            });
            frame++;
            TrailerScenes.slowTickMs = (float) (frameMs() / TrailerDirector.TICKS_PER_FRAME);
            TrailerDirector.nextFrame();
            if (frame % 30 == 0) log("shot {} frame {}/{} script {}", shot, frame, FRAMES[shot], scriptTick());
            if (frame >= FRAMES[shot]) {
                TrailerDirector.lockClock(false);
                GunClient.forceAim = false;
                log("shot {} recorded", shot);
                stage = 0;
            }
        }
    }

    private static long lastNs;
    private static double ema = 200;

    private static double frameMs() {
        long now = System.nanoTime();
        if (lastNs != 0) ema = ema * 0.9 + 0.1 * Math.min(5000, (now - lastNs) / 1e6);
        lastNs = now;
        return ema;
    }

    /** Script clock: advances one tick per client tick while recording. */
    @SubscribeEvent
    public static void onClientTick(TickEvent.ClientTickEvent e) {
        if (!TrailerScenes.SWAT_FILM || finished || e.phase != TickEvent.Phase.END || shot < 0) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        if (stage == 2) {
            recTicks++;
            SwatScenes.clientTick = scriptTick();
        }
        if (shot == POV && stage >= 1) pov(mc, stage == 2 ? scriptTick() : START[POV]);
    }

    private static void direct(Minecraft mc) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (stage == 0) {
            if (shot + 1 >= FRAMES.length) {
                finished = true;
                log("CATACLYSM TRAILER DONE");
                mc.execute(mc::stop);
                return;
            }
            shot++;
            frame = 0;
            recTicks = 0;
            smoothLook = null;
            int s = shot;
            server.execute(() -> {
                if (s == 0) SwatScenes.build();
                SwatScenes.cameraMode(s == POV);
            });
            stage = -1;
            log("shot {} setting up", s);
        } else if (stage == -1) {
            if (SwatScenes.built) {
                stage = 1;
                warmUntil = System.currentTimeMillis() + (shot == 0 ? 30000 : shot == POV ? 8000 : 4000);
                SwatScenes.clientTick = START[shot];
                if (shot == POV) buildPov();
            }
        } else if (stage == 1) {
            if (System.currentTimeMillis() >= warmUntil) {
                stage = 2;
                lastNs = 0;
                TrailerDirector.lockClock(true);
                log("shot {} recording {} frames from script {}", shot, FRAMES[shot], START[shot]);
            }
        }
    }

    // ------------------------------------------------------------------ cameras

    private static Vec3 lerp(Vec3 a, Vec3 b, double t) {
        return a.add(b.subtract(a).scale(t));
    }

    private static double ease(double t) {
        t = Mth.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static void place(Minecraft mc, float partial) {
        double X = SwatScenes.vx + 0.5, Y = SwatScenes.vy, Z = SwatScenes.vz + 0.5;
        double t = ease((frame + (stage == 2 ? 0 : 0)) / (double) Math.max(1, FRAMES[shot] - 1));
        double st = scriptTick() + (stage == 2 ? partial : 0);
        Vec3 pos, look;
        switch (shot) {
            case 0 -> {
                pos = lerp(new Vec3(X - 24, Y + 24, Z - 36), new Vec3(X - 9, Y + 11, Z - 22), t);
                look = lerp(new Vec3(X + 4, Y + 1, Z - 15), new Vec3(X + 1, Y + 2, Z + 8), t);
                fov = 72f;
            }
            case 1 -> {
                pos = lerp(new Vec3(X + 1.25, Y + 0.7, Z + 15), new Vec3(X + 1.15, Y + 0.9, Z + 12), t);
                Vec3 lead = SwatScenes.officer(0, st);
                look = new Vec3(lead.x, Y + 1.4, Math.max(lead.z, Z - 6));
                fov = 66f;
            }
            case 3 -> {
                pos = lerp(new Vec3(X + 0.2, Y + 1.25, Z + 20), new Vec3(X + 0.2, Y + 1.2, Z + 18), t);
                look = new Vec3(X + 1.5, Y + 2.4, Z + 36);
                fov = 70f;
            }
            default -> {
                pos = lerp(new Vec3(X - 1.5, Y + 2, Z + 13), new Vec3(X - 24, Y + 34, Z + 2), t);
                look = lerp(new Vec3(X + 1, Y + 2, Z + 28), new Vec3(X + 3, Y + 1, Z + 24), t);
                fov = 72f;
            }
        }
        if (smoothLook == null || stage != 2) smoothLook = look;
        else smoothLook = lerp(smoothLook, look, 0.25);
        aimCamera(mc.player, pos, smoothLook, true);
    }

    private static void aimCamera(LocalPlayer p, Vec3 eyePos, Vec3 look, boolean snapOld) {
        Vec3 d = look.subtract(eyePos);
        float yaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90f;
        float pitch = (float) (-Mth.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)) * Mth.RAD_TO_DEG);
        double eye = p.getEyeHeight();
        if (snapOld) {
            p.setPos(eyePos.x, eyePos.y - eye, eyePos.z);
            p.xo = p.xOld = eyePos.x;
            p.yo = p.yOld = eyePos.y - eye;
            p.zo = p.zOld = eyePos.z;
            p.yRotO = yaw;
            p.xRotO = pitch;
            p.yHeadRotO = yaw;
        }
        p.setDeltaMovement(Vec3.ZERO);
        p.setYRot(yaw);
        p.setXRot(pitch);
        p.yHeadRot = yaw;
    }

    // ------------------------------------------------------------------ bodycam walk

    private static void buildPov() {
        double X = SwatScenes.vx, Z = SwatScenes.vz;
        Vec3 tail = SwatScenes.officer(3, START[POV]);
        double z0 = tail.z - 3.0;
        java.util.List<double[]> k = new java.util.ArrayList<>();
        k.add(new double[]{START[POV], X - 0.3, z0});
        double t = START[POV] + ((Z + 33.0) - z0) / 0.16;
        k.add(new double[]{t, X - 0.3, Z + 33.0});         // up the street behind the stack
        double t2 = Math.max(t, 464);
        k.add(new double[]{t2, X - 0.3, Z + 33.0});        // hold for the breach
        t2 += Math.hypot(2.65, 4.5) / 0.2;
        k.add(new double[]{t2, X + 2.35, Z + 37.5});       // into the doorway
        t2 += 1.2 / 0.08;
        k.add(new double[]{t2, X + 3.55, Z + 37.5});       // a step inside
        double t3 = Math.max(t2, 522);
        k.add(new double[]{t3, X + 3.55, Z + 37.5});
        k.add(new double[]{t3 + 12, X + 4.3, Z + 37.5});
        povKeys = k.toArray(new double[0][]);
        log("bodycam path: stack point {}, doorway {}, inside {}", (int) povKeys[1][0], (int) povKeys[3][0], (int) povKeys[4][0]);
    }

    private static double[] povAt(double t) {
        double[] a = povKeys[0];
        if (t <= a[0]) return new double[]{a[1], a[2]};
        for (int i = 1; i < povKeys.length; i++) {
            double[] b = povKeys[i];
            if (t <= b[0]) {
                double f = (t - a[0]) / Math.max(1e-6, b[0] - a[0]);
                return new double[]{a[1] + (b[1] - a[1]) * f, a[2] + (b[2] - a[2]) * f};
            }
            a = b;
        }
        return new double[]{a[1], a[2]};
    }

    private static void pov(Minecraft mc, int t) {
        if (povKeys == null) return;
        LocalPlayer p = mc.player;
        double Y = SwatScenes.vy, X = SwatScenes.vx, Z = SwatScenes.vz;
        double[] q = povAt(t), q0 = povAt(t - 1);
        // never walk into the back of the stack while it is still in the street
        for (int dt = 0; dt <= 1; dt++) {
            double[] qq = dt == 0 ? q : q0;
            Vec3 tail = SwatScenes.officer(3, t - dt);
            if (tail.x < X + 1.0 && qq[1] > tail.z - 2.2) qq[1] = tail.z - 2.2;
        }
        Vec3 feet = new Vec3(q[0], Y, q[1]);
        Vec3 eye = feet.add(0, p.getEyeHeight(), 0);
        Vec3 look;
        LivingEntity target = null;
        for (int id : new int[]{SwatScenes.pillagerB, SwatScenes.pillagerA}) {
            Entity e = mc.level.getEntity(id);
            if (e instanceof LivingEntity le && le.isAlive() && le.deathTime == 0) {
                target = le;
                break;
            }
        }
        if (t < 420) {
            look = eye.add(2.6 * Math.sin(t / 37.0), 0.1 * Math.sin(t / 23.0) - 0.15, 9);
        } else if (t < 476 || target == null && t < 515) {
            look = new Vec3(X + 3.2, Y + 1.5, Z + 37.5);
        } else if (t < 515 && target != null) {
            look = target.getEyePosition();
        } else {
            look = new Vec3(X + 7.5, Y + 1.2, Z + 37 + 2.2 * Math.sin((t - 515) / 20.0));
        }
        if (smoothLook == null) smoothLook = look;
        smoothLook = lerp(smoothLook, look, t >= 476 && t < 515 ? 0.45 : 0.18);
        // move: keep the previous position as the interpolation start, land exactly on the path
        p.setPos(feet.x, feet.y, feet.z);
        Vec3 v = new Vec3(q[0] - q0[0], 0, q[1] - q0[1]);
        p.setDeltaMovement(v);
        p.setOnGround(true);
        p.fallDistance = 0;
        double sp = v.horizontalDistance();
        p.walkDist += (float) (sp * 0.6);
        p.bob += (Math.min(0.1f, (float) sp) - p.bob) * 0.4f;
        Vec3 d = smoothLook.subtract(eye);
        float yaw = (float) (Mth.atan2(d.z, d.x) * Mth.RAD_TO_DEG) - 90f;
        float pitch = (float) (-Mth.atan2(d.y, Math.sqrt(d.x * d.x + d.z * d.z)) * Mth.RAD_TO_DEG);
        p.setYRot(yaw);
        p.setXRot(pitch);
        p.yHeadRot = yaw;
        p.yBodyRot = yaw;
        if (stage != 2) {
            p.xo = p.xOld = feet.x;
            p.yo = p.yOld = feet.y;
            p.zo = p.zOld = feet.z;
            p.yRotO = yaw;
            p.xRotO = pitch;
            return;
        }
        GunClient.forceAim = t >= 472 && t < 532;
        if ((t == 496 || t == 501 || t == 506 || t == 511) && target != null) GunClient.pullTrigger();
    }

    @SubscribeEvent
    public static void onOverlay(RenderGuiOverlayEvent.Pre e) {
        if (TrailerScenes.SWAT_FILM && !finished) e.setCanceled(true);
    }

    @SubscribeEvent
    public static void onFov(ViewportEvent.ComputeFov e) {
        if (TrailerScenes.SWAT_FILM && !finished && shot >= 0 && shot != POV) e.setFOV(fov);
    }
}
