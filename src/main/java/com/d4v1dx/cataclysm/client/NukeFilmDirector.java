package com.d4v1dx.cataclysm.client;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.entity.MissileEntity;
import com.d4v1dx.cataclysm.trailer.NukeFilmScenes;
import com.d4v1dx.cataclysm.trailer.TrailerScenes;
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

/** Films "the village": villagers, the silo launch, the far shot of the nuke, and the aftermath (portrait). */
@Mod.EventBusSubscriber(modid = CataclysmMod.MODID, value = Dist.CLIENT)
public final class NukeFilmDirector {
    // village, silo (inside), silo (outside, second launch), village again, far shot + nuke, aftermath
    private static final int[] FRAMES = {150, 150, 220, 120, 480, 150};
    private static final int[][] CUES = {{}, {10, 45}, {8}, {}, {45}, {}};
    private static final int[] WARM = {30000, 14000, 8000, 8000, 15000, 40000};

    private static int shot = -1, frame, stage;
    private static long warmUntil;
    private static boolean finished;
    private static float fov = 70f;
    private static Vec3 smoothLook;
    private static double camY = Double.NaN;
    private static long lastNs;
    private static double ema = 200;

    private NukeFilmDirector() {
    }

    private static void log(String msg, Object... args) {
        CataclysmMod.LOGGER.info("[cataclysmx nukefilm] " + msg, args);
    }

    @SubscribeEvent
    public static void onRenderTick(TickEvent.RenderTickEvent e) {
        if (!TrailerScenes.NUKE_FILM || finished) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null || !TrailerDirector.clockReady()) return;
        if (e.phase == TickEvent.Phase.START) {
            mc.options.hideGui = true;
            mc.options.bobView().set(false);
            BodyCam.forceOff = true;
            direct(mc);
            if (shot >= 0 && stage >= 1) place(mc, e.renderTickTime);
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
            smoothLook = null;
            camY = Double.NaN;
            if (shot == 0) server.execute(NukeFilmScenes::build);
            stage = -1;
            log("shot {} setting up", shot);
        } else if (stage == -1) {
            if (NukeFilmScenes.built) {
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
            for (int i = 0; i < CUES[shot].length; i++) {
                if (CUES[shot][i] == frame) {
                    int s = shot, n = i;
                    server.execute(() -> NukeFilmScenes.cue(s, n));
                }
            }
        }
    }

    private static Vec3 lerp(Vec3 a, Vec3 b, double t) {
        return a.add(b.subtract(a).scale(t));
    }

    private static double ease(double t) {
        t = Mth.clamp(t, 0, 1);
        return t * t * (3 - 2 * t);
    }

    private static void place(Minecraft mc, float partial) {
        double X = NukeFilmScenes.vx + 0.5, Y = NukeFilmScenes.vy, Z = NukeFilmScenes.vz + 0.5;
        double f = stage == 2 ? frame : 0;
        double t = ease(f / Math.max(1, FRAMES[shot] - 1));
        double lin = Mth.clamp(f / Math.max(1, FRAMES[shot] - 1), 0, 1);
        Vec3 G = new Vec3(X, Y, Z + 30);
        Vec3 pos, look;
        double follow = 0.3;
        switch (shot) {
            case 0 -> {
                pos = lerp(new Vec3(X - 1.0, Y + 1.6, Z + 1), new Vec3(X - 0.4, Y + 1.75, Z + 13), t);
                look = new Vec3(X + 0.5 + 2.5 * Math.sin(lin * Math.PI), Y + 1.4, Z + 42);
                fov = 72f;
            }
            case 1 -> {
                double cx = NukeFilmScenes.sx + 0.5, cz = NukeFilmScenes.sz + 0.5, sy = NukeFilmScenes.sy;
                pos = lerp(new Vec3(cx - 2.5, sy - 11.3, cz - 2.5), new Vec3(cx - 2.3, sy - 10.9, cz - 2.3), t);
                double up = ease((f - 15) / 60.0);
                look = lerp(new Vec3(cx, sy - 8, cz), new Vec3(cx, sy + 8, cz), up * 0.55);
                Entity m = nearest(mc, cx, sy - 8, cz);
                if (m != null && m.getY() > sy - 10.5) {
                    look = m.getPosition(partial).add(0, 1.5, 0);
                    follow = 0.35;
                }
                fov = 80f;
            }
            case 2 -> {
                double cx = NukeFilmScenes.sx + 0.5, cz = NukeFilmScenes.sz + 0.5, sy = NukeFilmScenes.sy;
                pos = lerp(new Vec3(cx - 17, sy + 1.4, cz + 13), new Vec3(cx - 15.5, sy + 2.2, cz + 11.5), t);
                look = new Vec3(cx, sy + 1, cz);
                Entity m = nearest(mc, cx, sy - 8, cz);
                if (m != null && m.getY() > sy - 3) {
                    look = m.getPosition(partial).add(0, 1.5, 0);
                    follow = 0.3;
                }
                fov = 76f;
            }
            case 3 -> {
                pos = lerp(new Vec3(X + 1.5, Y + 1.5, Z + 21), new Vec3(X + 1.0, Y + 1.6, Z + 23.5), t);
                look = new Vec3(X - 2, Y + 1.2, Z + 30);
                fov = 70f;
            }
            case 4 -> {
                double bx = G.x - 125, bz = G.z - 130;
                if (Double.isNaN(camY)) camY = Math.max(mc.level.getHeight(Heightmap.Types.WORLD_SURFACE, (int) bx, (int) bz) + 28, Y + 40);
                pos = lerp(new Vec3(bx, camY, bz), new Vec3(bx + 6, camY + 3, bz + 8), lin);
                double tk = Math.max(0, (f - 45) * TrailerDirector.TICKS_PER_FRAME);
                look = G.add(0, 2 + 190 * (1 - Math.exp(-tk / 230.0)), 0);
                fov = 74f;
                follow = 0.2;
            }
            default -> {
                pos = lerp(G.add(-95, 22, -95), G.add(-75, 34, -55), t);
                look = lerp(G.add(0, -2, 0), G.add(0, -6, 10), t);
                fov = 70f;
            }
        }
        if (smoothLook == null || stage != 2) smoothLook = look;
        else smoothLook = lerp(smoothLook, look, follow);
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

    private static Entity nearest(Minecraft mc, double x, double y, double z) {
        Entity best = null;
        double bd = 600 * 600;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof MissileEntity)) continue;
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
        if (TrailerScenes.NUKE_FILM && !finished && shot >= 0) e.setFOV(fov);
    }
}
