package com.d4v1dx.cataclysm.client;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.trailer.ReactorFilmScenes;
import com.d4v1dx.cataclysm.trailer.TrailerScenes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ViewportEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Films "How to build a Large Reactor": one shot per build step, then fuelling and the start-up. */
@Mod.EventBusSubscriber(modid = CataclysmMod.MODID, value = Dist.CLIENT)
public final class ReactorFilmDirector {
    // intro, floor, walls, assemblies, water, roof, fuel rods, start-up, outro
    static final int[] FRAMES = {120, 135, 150, 120, 135, 135, 150, 240, 150};
    private static final int[] WARM = {25000, 5000, 5000, 5000, 5000, 5000, 5000, 9000, 5000};

    private static int shot = -1, frame, stage;
    private static long warmUntil;
    private static boolean finished;
    private static float fov = 70f;
    private static long lastNs;
    private static double ema = 200;

    private ReactorFilmDirector() {
    }

    private static void log(String msg, Object... args) {
        CataclysmMod.LOGGER.info("[cataclysmx reactorfilm] " + msg, args);
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent e) {
        if (!TrailerScenes.REACTOR_FILM || finished) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null || !TrailerDirector.clockReady()) return;
        if (e.phase == TickEvent.Phase.START) {
            mc.options.hideGui = true;
            mc.options.bobView().set(false);
            direct(mc);
            if (shot >= 0 && stage >= 1) place(mc);
        } else if (stage == 2) {
            Screenshot.grab(mc.gameDirectory, String.format("tr_%d_%05d.png", shot, frame), mc.getMainRenderTarget(), m -> {
            });
            frame++;
            long now = System.nanoTime();
            if (lastNs != 0) ema = ema * 0.9 + 0.1 * Math.min(5000, (now - lastNs) / 1e6);
            lastNs = now;
            TrailerScenes.slowTickMs = (float) (ema / TrailerDirector.TICKS_PER_FRAME);
            TrailerDirector.nextFrame();
            if (frame % 30 == 0) log("shot {} frame {}/{}", shot, frame, FRAMES[shot]);
            if (frame >= FRAMES[shot]) {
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
                log("CATACLYSM TRAILER DONE");
                mc.execute(mc::stop);
                return;
            }
            shot++;
            frame = 0;
            int s = shot;
            if (shot == 0) server.execute(ReactorFilmScenes::build);
            server.execute(() -> ReactorFilmScenes.light(s));
            stage = -1;
            log("shot {} setting up", shot);
        } else if (stage == -1) {
            if (ReactorFilmScenes.built) {
                stage = 1;
                warmUntil = System.currentTimeMillis() + WARM[shot];
            }
        } else if (stage == 1) {
            if (System.currentTimeMillis() >= warmUntil) {
                stage = 2;
                lastNs = 0;
                TrailerDirector.lockClock(true);
                log("shot {} recording {} frames", shot, FRAMES[shot]);
            }
        } else if (stage == 2) {
            int s = shot, f = frame;
            server.execute(() -> ReactorFilmScenes.step(s, f));
        }
    }

    private static Vec3 lerp(Vec3 a, Vec3 b, double t) {
        return a.add(b.subtract(a).scale(t));
    }

    private static double ease(double t) {
        t = Mth.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    /** A point on a circle round the vessel: angle 0 is due north (the glass wall), -90 west (the controller). */
    private static Vec3 orbit(Vec3 c, double deg, double r, double h) {
        double a = Math.toRadians(deg);
        return c.add(Math.sin(a) * r, h, -Math.cos(a) * r);
    }

    private static void place(Minecraft mc) {
        Vec3 C = new Vec3(ReactorFilmScenes.ox + 2.5, ReactorFilmScenes.oy + 2.5, ReactorFilmScenes.oz + 2.5);
        double f = stage == 2 ? frame : 0;
        double t = ease(f / Math.max(1, FRAMES[shot] - 1));
        double lin = Mth.clamp(f / Math.max(1, FRAMES[shot] - 1), 0, 1);
        Vec3 pos, look;
        fov = 70f;
        switch (shot) {
            case 0 -> {
                pos = lerp(C.add(-15, 13, -19), C.add(-10, 8, -13.5), t);
                look = C.add(0, -2.2, 0);
                fov = 74f;
            }
            case 1 -> {
                pos = orbit(C, -60 + 40 * lin, 10.5, 7.5);
                look = C.add(0, -2.4, 0);
            }
            case 2 -> {
                pos = orbit(C, -115 + 95 * lin, 12, 4.5);
                look = C.add(0, -0.6, 0);
            }
            case 3 -> {
                pos = lerp(C.add(-3.5, 12.5, -6.5), C.add(-2, 11.5, -4.5), t);
                look = C.add(0, -0.4, 0);
            }
            case 4 -> {
                pos = lerp(C.add(3.5, 12, -6.5), C.add(2, 11, -4.5), t);
                look = C.add(0, -0.6, 0);
            }
            case 5 -> {
                pos = orbit(C, -45 + 55 * lin, 12, 7);
                look = C.add(0, 0.6, 0);
            }
            case 6 -> {
                Vec3 ctrl = new Vec3(ReactorFilmScenes.ox + 0.5, ReactorFilmScenes.oy + 2.5, ReactorFilmScenes.oz + 2.5);
                pos = lerp(ctrl.add(-3.6, 0.5, -1.6), ctrl.add(-2.7, 0.25, -0.7), t);
                look = ctrl.add(-0.5, 0, 0);
                fov = 66f;
            }
            case 7 -> {
                pos = orbit(C, -30 + 70 * lin, 8.5, 1.2 + 3.0 * t);
                look = C.add(0, -0.3, 0);
            }
            default -> {
                pos = lerp(orbit(C, 40, 10, 3.5), orbit(C, 55, 21, 9), t);
                look = C.add(0, 0.4, 0);
                fov = 72f;
            }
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
        if (TrailerScenes.REACTOR_FILM && !finished && shot >= 0) e.setFOV(fov);
    }
}
