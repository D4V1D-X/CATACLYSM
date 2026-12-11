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

/** Films "village war" (portrait): two villages, their launches, an ICBM chase, the strikes, two nukes, the aftermath. */
@Mod.EventBusSubscriber(modid = CataclysmMod.MODID, value = Dist.CLIENT)
public final class NukeFilmDirector {
    // A street, B street, A silo launch, B salvo, ICBM chase, strikes on B, tactical nuke on A, strategic nuke on B, aftermath
    private static final int[] FRAMES = {150, 150, 210, 210, 300, 260, 330, 480, 180};
    private static final int[][] CUES = {{}, {}, {10, 209}, {10, 209}, {5, 299}, {20, 55, 90, 130, 175}, {30}, {45}, {}};
    private static final int[] WARM = {35000, 15000, 8000, 10000, 8000, 10000, 12000, 15000, 40000};

    private static int shot = -1, frame, stage;
    private static long warmUntil;
    private static boolean finished;
    private static float fov = 70f;
    private static Vec3 smoothLook, smoothPos;
    private static double camY = Double.NaN;
    private static long lastNs;
    private static double ema = 200;

    private NukeFilmDirector() {
    }

    private static void log(String msg, Object... args) {
        CataclysmMod.LOGGER.info("[cataclysmx warfilm] " + msg, args);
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
            smoothPos = null;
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

    private static double high(Minecraft mc, double x, double z, double above, double min) {
        return Math.max(mc.level.getHeight(Heightmap.Types.WORLD_SURFACE, (int) x, (int) z) + above, min);
    }

    private static void place(Minecraft mc, float partial) {
        Vec3 A = new Vec3(NukeFilmScenes.ax + 0.5, NukeFilmScenes.ay, NukeFilmScenes.az + 0.5);
        Vec3 B = new Vec3(NukeFilmScenes.bx + 0.5, NukeFilmScenes.by, NukeFilmScenes.bz + 0.5);
        double f = stage == 2 ? frame : 0;
        double t = ease(f / Math.max(1, FRAMES[shot] - 1));
        double lin = Mth.clamp(f / Math.max(1, FRAMES[shot] - 1), 0, 1);
        Vec3 pos, look;
        double follow = 0.3, posFollow = 1.0;
        switch (shot) {
            case 0 -> { // down A's street at eye level, villagers about
                pos = lerp(A.add(-0.6, 1.65, -9), A.add(-0.3, 1.8, 5), t);
                look = A.add(0.5 + 2.5 * Math.sin(lin * Math.PI), 1.3, 40);
                fov = 72f;
            }
            case 1 -> { // B from the rooftops, craning down
                pos = lerp(B.add(10, 8.5, -11), B.add(6, 5, -1), t);
                look = B.add(0, 1, 26);
                fov = 70f;
            }
            case 2 -> { // A's silo launch, seen over the rooftops
                Vec3 S = new Vec3(NukeFilmScenes.sx + 0.5, NukeFilmScenes.sy, NukeFilmScenes.sz + 0.5);
                pos = lerp(A.add(-1.5, 9, 22), A.add(-2.5, 9.6, 19), t);
                look = S.add(0, 3, 0);
                Entity m = nearest(mc, S.add(0, -8, 0), 80);
                if (m != null && m.getY() > S.y + 3) {
                    look = m.getPosition(partial).add(0, 2, 0);
                    follow = 0.3;
                }
                fov = 74f;
            }
            case 3 -> { // B's salvo from behind the Strike Control
                Vec3 Q = new Vec3(NukeFilmScenes.qx + 0.5, NukeFilmScenes.qy, NukeFilmScenes.qz + 0.5);
                pos = lerp(Q.add(1.5, 2.1, 24), Q.add(0.8, 2.4, 22), t);
                look = Q.add(0, 3, 0);
                Vec3 avg = average(mc, Q, 120, Q.y + 6, partial);
                if (avg != null) {
                    look = avg;
                    follow = 0.2;
                }
                fov = 80f;
            }
            case 4 -> { // ride along with A's ICBM
                Vec3 P = new Vec3(NukeFilmScenes.px + 0.5, NukeFilmScenes.py, NukeFilmScenes.pz + 0.5);
                pos = lerp(P.add(-13, 2.5, 11), P.add(-11, 3.5, 9), Math.min(1, f / 70.0));
                look = P.add(0, 5, 0);
                Entity m = nearest(mc, P, 2000);
                if (m != null && m.getY() > P.y + 6) {
                    Vec3 mp = m.getPosition(partial);
                    Vec3 d = new Vec3(m.getX() - m.xo, m.getY() - m.yo, m.getZ() - m.zo);
                    if (d.lengthSqr() < 1e-4) d = new Vec3(0, 1, 0);
                    d = d.normalize();
                    Vec3 side = d.cross(new Vec3(0, 1, 0));
                    if (side.lengthSqr() < 1e-4) side = new Vec3(1, 0, 0);
                    side = side.normalize();
                    pos = mp.subtract(d.scale(15)).add(side.scale(4)).add(0, -2.5, 0);
                    look = mp.add(d.scale(10));
                    follow = 0.35;
                    posFollow = 0.35;
                }
                fov = 78f;
            }
            case 5 -> { // strikes rain on B
                pos = lerp(B.add(-34, 12, -18), B.add(-30, 10, -14), t);
                look = B.add(0, 2, 22);
                fov = 72f;
            }
            case 6 -> { // tactical nuke on A, from the hills to the south-east
                Vec3 G = A.add(0, 0, 24);
                double cx = G.x + 115, cz = G.z + 100;
                if (Double.isNaN(camY)) camY = high(mc, cx, cz, 22, A.y + 30);
                pos = lerp(new Vec3(cx, camY, cz), new Vec3(cx - 4, camY + 2, cz - 3), lin);
                double tk = Math.max(0, (f - 30) * TrailerDirector.TICKS_PER_FRAME);
                look = G.add(0, 4 + 80 * (1 - Math.exp(-tk / 200.0)), 0);
                fov = 72f;
                follow = 0.2;
            }
            case 7 -> { // strategic nuke on B, the far shot
                Vec3 G = B.add(0, 0, 24);
                double cx = G.x - 125, cz = G.z - 130;
                if (Double.isNaN(camY)) camY = high(mc, cx, cz, 28, B.y + 40);
                pos = lerp(new Vec3(cx, camY, cz), new Vec3(cx + 6, camY + 3, cz + 8), lin);
                double tk = Math.max(0, (f - 45) * TrailerDirector.TICKS_PER_FRAME);
                look = G.add(0, 2 + 190 * (1 - Math.exp(-tk / 230.0)), 0);
                fov = 74f;
                follow = 0.2;
            }
            default -> { // over what is left of B
                Vec3 G = B.add(0, 0, 24);
                pos = lerp(G.add(-95, 22, -95), G.add(-75, 34, -55), t);
                look = lerp(G.add(0, -2, 0), G.add(0, -6, 10), t);
                fov = 70f;
            }
        }
        if (smoothLook == null || stage != 2) smoothLook = look;
        else smoothLook = lerp(smoothLook, look, follow);
        if (smoothPos == null || stage != 2) smoothPos = pos;
        else smoothPos = lerp(smoothPos, pos, posFollow);
        pos = smoothPos;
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

    private static Entity nearest(Minecraft mc, Vec3 at, double within) {
        Entity best = null;
        double bd = within * within;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof MissileEntity)) continue;
            double d = e.distanceToSqr(at);
            if (d < bd) {
                bd = d;
                best = e;
            }
        }
        return best;
    }

    /** Mean position of the missiles near {@code at} that have climbed above {@code aboveY}, or null. */
    private static Vec3 average(Minecraft mc, Vec3 at, double within, double aboveY, float partial) {
        Vec3 sum = Vec3.ZERO;
        int n = 0;
        for (Entity e : mc.level.entitiesForRendering()) {
            if (!(e instanceof MissileEntity) || e.distanceToSqr(at) > within * within || e.getY() < aboveY) continue;
            sum = sum.add(e.getPosition(partial));
            n++;
        }
        return n == 0 ? null : sum.scale(1.0 / n).add(0, 2, 0);
    }

    @SubscribeEvent
    public static void onFov(ViewportEvent.ComputeFov e) {
        if (TrailerScenes.NUKE_FILM && !finished && shot >= 0) e.setFOV(fov);
    }
}
