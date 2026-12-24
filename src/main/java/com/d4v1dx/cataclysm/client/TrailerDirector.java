package com.d4v1dx.cataclysm.client;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.entity.CargoElevatorEntity;
import com.d4v1dx.cataclysm.entity.MissileEntity;
import com.d4v1dx.cataclysm.trailer.TrailerScenes;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;

/**
 * Films the trailer (-Ptrailer=true): for each scene it asks the server to build the set, flies the spectator camera
 * to the opening position, lets the chunks load, then records a frame per rendered frame while the game runs in lock
 * step at 2/3 of a tick per frame (30 fps footage of 20 tps action, however slow the renderer is). Cues (explosions,
 * launches, the nuke) are fired on exact frames. Frames are written as screenshots tr_SS_FFFFF.png.
 */
@Mod.EventBusSubscriber(modid = CataclysmMod.MODID, value = Dist.CLIENT)
public final class TrailerDirector {
    private static final int[] FRAMES = {210, 210, 330, 360, 180, 230, 540};
    private static final int[][] CUES = {{}, {}, {15, 75}, {30, 140, 230}, {10}, {10}, {20}};
    static final float TICKS_PER_FRAME = 20f / 30f;

    private static int scene = -1, frame, wait, stage; // stage 0 = setup, 1 = warm-up, 2 = recording
    private static long warmUntil;
    private static float fov = 60f;
    private static double frameMsEma = 200;
    private static long lastFrameNs;
    private static boolean finished;
    private static Vec3 smoothLook;
    private static double nukeCamY = Double.NaN;

    private static Object timer;
    private static Field msPerTick, lastMs;

    /** The next frame advances exactly this many ticks (slow motion below 2/3, time-lapse above). */
    static void nextFrame(float ticks) {
        try {
            lastMs.setLong(timer, Util.getMillis() - (long) (ticks * 1000f));
        } catch (Throwable ignored) {
        }
    }

    /** Called at the end of each recorded frame: the next frame advances exactly TICKS_PER_FRAME ticks. */
    static void nextFrame() {
        try {
            lastMs.setLong(timer, Util.getMillis() - (long) (TICKS_PER_FRAME * 1000f));
        } catch (Throwable ignored) {
        }
    }

    private TrailerDirector() {
    }

    private static void log(String msg, Object... args) {
        CataclysmMod.LOGGER.info("[cataclysmx trailer] " + msg, args);
    }

    // ------------------------------------------------------------------ game clock

    static boolean clockReady() {
        if (timer != null) return true;
        try {
            Minecraft mc = Minecraft.getInstance();
            for (Field f : Minecraft.class.getDeclaredFields()) {
                if (f.getType().getSimpleName().equals("Timer")) {
                    f.setAccessible(true);
                    timer = f.get(mc);
                    break;
                }
            }
            if (timer == null) return false;
            for (Field f : timer.getClass().getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                if (f.getType() == float.class && Modifier.isFinal(f.getModifiers())) msPerTick = f;
                if (f.getType() == long.class) lastMs = f;
            }
            msPerTick.setAccessible(true);
            lastMs.setAccessible(true);
            log("clock control via {} / {}", msPerTick.getName(), lastMs.getName());
            return true;
        } catch (Throwable t) {
            CataclysmMod.LOGGER.error("[cataclysmx trailer] no clock control", t);
            return false;
        }
    }

    /** Slow motion on: from now on every frame advances exactly TICKS_PER_FRAME ticks. */
    static void lockClock(boolean on) {
        try {
            msPerTick.setFloat(timer, on ? 1000f : 50f);
            lastMs.setLong(timer, Util.getMillis() - (on ? (long) (TICKS_PER_FRAME * 1000f) : 0));
        } catch (Throwable t) {
            CataclysmMod.LOGGER.error("[cataclysmx trailer] clock", t);
        }
        if (!on) TrailerScenes.slowTickMs = 0f;
    }

    // ------------------------------------------------------------------ frame loop

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent e) {
        if (!TrailerScenes.ENABLED || TrailerScenes.NUKE_FILM || TrailerScenes.SHOWREEL || finished) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null || !clockReady()) return;
        if (e.phase == TickEvent.Phase.START) {
            long now = System.nanoTime();
            if (lastFrameNs != 0) frameMsEma = frameMsEma * 0.9 + 0.1 * Math.min(5000, (now - lastFrameNs) / 1e6);
            lastFrameNs = now;
            mc.options.hideGui = true;
            mc.options.bobView().set(false);
            direct(mc);
            if (scene >= 0 && stage >= 1) place(mc, e.renderTickTime);
        } else if (stage == 2) {
            String name = String.format("tr_%d_%05d.png", scene, frame);
            Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), m -> {
            });
            frame++;
            // the server follows the client's pace: one game tick per 1.5 rendered frames
            TrailerScenes.slowTickMs = (float) (frameMsEma / TICKS_PER_FRAME);
            try {
                lastMs.setLong(timer, Util.getMillis() - (long) (TICKS_PER_FRAME * 1000f));
            } catch (Throwable ignored) {
            }
            if (frame % 30 == 0) log("scene {} frame {}/{} ({} ms/frame)", scene, frame, FRAMES[scene], (int) frameMsEma);
            if (frame >= FRAMES[scene]) {
                lockClock(false);
                log("scene {} recorded", scene);
                stage = 0;
            }
        }
    }

    private static void direct(Minecraft mc) {
        MinecraftServer server = mc.getSingleplayerServer();
        if (stage == 0) {
            if (wait > 0) {
                wait--;
                return;
            }
            if (scene + 1 >= FRAMES.length) {
                finished = true;
                log("CATACLYSM TRAILER DONE");
                mc.execute(mc::stop);
                return;
            }
            scene++;
            frame = 0;
            smoothLook = null;
            nukeCamY = Double.NaN;
            int s = scene;
            server.execute(() -> TrailerScenes.setup(s));
            stage = -1;
            log("scene {} setting up", s);
        } else if (stage == -1) {
            if (TrailerScenes.ready == scene) {
                stage = 1;
                warmUntil = System.currentTimeMillis() + (scene == TrailerScenes.NUKE ? 40000 : scene == 0 ? 25000 : 18000);
            }
        } else if (stage == 1) {
            if (System.currentTimeMillis() >= warmUntil) {
                stage = 2;
                lockClock(true);
                log("scene {} recording {} frames", scene, FRAMES[scene]);
            }
        } else if (stage == 2) {
            for (int i = 0; i < CUES[scene].length; i++) {
                if (CUES[scene][i] == frame) {
                    int s = scene, n = i;
                    server.execute(() -> TrailerScenes.cue(s, n));
                }
            }
        }
    }

    // ------------------------------------------------------------------ camera

    private static double ease(double t) {
        t = Mth.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static Vec3 lerp(Vec3 a, Vec3 b, double t) {
        return a.add(b.subtract(a).scale(t));
    }

    /** Puts the camera (the spectator player) where this frame of the shot wants it. */
    private static void place(Minecraft mc, float partial) {
        int[] a = TrailerScenes.ANCHOR[scene];
        double ax = a[0] + 0.5, ay = a[1], az = a[2] + 0.5;
        double f = stage == 2 ? frame + 0 : 0;
        double t = ease(f / Math.max(1, FRAMES[scene] - 1));
        double lin = Mth.clamp(f / Math.max(1, FRAMES[scene] - 1), 0, 1);
        Vec3 pos, look;
        fov = 60f;
        switch (scene) {
            case TrailerScenes.OVERTURE -> {
                pos = lerp(new Vec3(ax - 95, ay + 48, az - 70), new Vec3(ax + 15, ay + 30, az + 20), t);
                look = lerp(new Vec3(ax - 10, ay + 8, az + 10), new Vec3(ax + 95, ay + 2, az + 85), t);
                fov = 62f;
            }
            case TrailerScenes.BUNKER -> {
                pos = new Vec3(ax - 1.2 + 2.4 * t, ay + 1.75, az + 1 + 18 * t);
                look = new Vec3(ax + 0.8 * Math.sin(lin * Math.PI), ay + 1.4, az + 30);
                fov = 70f;
            }
            case TrailerScenes.SILO -> {
                // swing up and over the door as it opens, look down the shaft, then follow the missile out
                double k1 = ease(f / 110.0);
                pos = lerp(new Vec3(ax - 15, ay + 3, az + 13), new Vec3(ax - 8, ay + 11, az + 8), k1);
                look = lerp(new Vec3(ax, ay, az), new Vec3(ax, ay - 7, az), k1);
                Entity m = nearest(mc, MissileEntity.class, ax, ay, az, 600);
                if (m != null && frame > 135) {
                    Vec3 mp = m.getPosition(partial);
                    double k = Mth.clamp((frame - 135) / 25.0, 0, 1);
                    look = lerp(look, mp, k);
                    fov = (float) (60 - 26 * ease((frame - 150) / 90.0));
                } else {
                    fov = 60f;
                }
            }
            case TrailerScenes.DESTRUCTION -> {
                pos = lerp(new Vec3(ax - 30, ay + 11, az + 28), new Vec3(ax - 8, ay + 16, az + 37), t);
                look = lerp(new Vec3(ax - 6, ay + 3, az), new Vec3(ax + 2, ay + 5, az - 3), t);
                fov = 64f;
            }
            case TrailerScenes.SMOKE -> {
                pos = lerp(new Vec3(ax - 27, ay + 1.7, az - 15), new Vec3(ax - 20, ay + 2.4, az - 6), t);
                look = new Vec3(ax, ay + 3, az);
                fov = 66f;
            }
            case TrailerScenes.ELEVATOR -> {
                // orbit the glass tower, rising with the car
                Entity car = nearest(mc, CargoElevatorEntity.class, ax, ay + 12, az, 40);
                double cy = car != null ? Mth.lerp(partial, car.yo, car.getY()) + CargoElevatorEntity.HEIGHT : ay;
                double ang = Math.toRadians(150 + 70 * t);
                pos = new Vec3(ax + Math.cos(ang) * 11, cy + 3.5, az + Math.sin(ang) * 11);
                look = new Vec3(ax, cy + 0.6, az);
                fov = 62f;
            }
            default -> { // nuke, seen from 470 blocks away
                double cx = ax - 70, cz = az + 470;
                if (Double.isNaN(nukeCamY)) {
                    int g = mc.level.getHeight(Heightmap.Types.WORLD_SURFACE, (int) cx, (int) cz);
                    nukeCamY = Math.max(g + 8, ay + 22);
                }
                pos = lerp(new Vec3(cx, nukeCamY, cz), new Vec3(cx + 10, nukeCamY + 4, cz - 40), lin);
                double tk = Math.max(0, (f - 20) * TICKS_PER_FRAME);
                look = new Vec3(ax, ay + 40 + 230 * (1 - Math.exp(-tk / 260.0)) * 0.8, az);
                fov = 52f;
            }
        }
        if (smoothLook == null || stage != 2) smoothLook = look;
        else smoothLook = lerp(smoothLook, look, scene == TrailerScenes.SILO ? 0.15 : 0.5);
        Vec3 d = smoothLook.subtract(pos);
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

    private static Entity nearest(Minecraft mc, Class<? extends Entity> type, double x, double y, double z, double r) {
        Entity best = null;
        double bd = r * r;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!type.isInstance(e)) continue;
            double d = e.distanceToSqr(x, y, z);
            if (d < bd) {
                bd = d;
                best = e;
            }
        }
        return best;
    }

    @SubscribeEvent
    public static void onFov(ViewportEvent.ComputeFov e) {
        if (TrailerScenes.ENABLED && !TrailerScenes.NUKE_FILM && !TrailerScenes.SHOWREEL && scene >= 0 && !finished) e.setFOV(fov);
    }
}
