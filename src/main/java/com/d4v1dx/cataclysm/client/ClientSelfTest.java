package com.d4v1dx.cataclysm.client;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.client.fx.FxEngine;
import com.d4v1dx.cataclysm.network.ExplosionFxPacket;
import com.d4v1dx.cataclysm.selftest.SelfTest;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;

import java.util.ArrayList;
import java.util.List;

/**
 * Client half of the automated self test: films the explosion sequence (screenshots at fixed delays after every
 * blast), logs effect statistics and closes the game. Only active with -Dcataclysmx.selftest=true.
 */
public final class ClientSelfTest {
    private static final int[] OFFSETS = {1, 4, 9, 18, 35, 70, 140};
    private static final int EXPECTED = 10;

    private record Shot(long tick, String name) {
    }

    private static final List<Shot> SHOTS = new ArrayList<>();
    private static long ticks;
    private static int explosions;
    private static long lastExplosionTick = -1;
    private static boolean done;

    private ClientSelfTest() {
    }

    private static boolean screenShots, doorShot, elevatorShot;
    private static long nukeTick;

    /** A blast door is most of the way open. */
    public static void onBlastDoor() {
        if (!SelfTest.ENABLED || done || doorShot || !nukeShots || ticks < nukeTick + 600) return; // the showcase door, not the silo's
        doorShot = true;
        SHOTS.add(new Shot(ticks + 1, "blastdoor_open.png"));
        SHOTS.add(new Shot(ticks + 30, "blastdoor_open2.png"));
        SHOTS.sort((a, b) -> Long.compare(a.tick, b.tick));
    }

    private static final java.util.Set<String> DOOR_SHOTS = new java.util.HashSet<>();

    /** An animated door started opening (the self test's door showcase). */
    public static void onAnimatedDoor(String type) {
        if (!SelfTest.ENABLED || done || !DOOR_SHOTS.add(type)) return;
        int[] at = switch (type) {
            case "vault" -> new int[]{10, 30, 55, 90, 125};
            case "sliding" -> new int[]{12, 30, 55};
            default -> new int[]{8, 20, 40};
        };
        for (int off : at) SHOTS.add(new Shot(ticks + off, String.format("door_%s_t%03d.png", type, off)));
        SHOTS.sort((a, b) -> Long.compare(a.tick, b.tick));
    }

    /** An elevator arrived after a long ride. */
    public static void onElevator() {
        if (!SelfTest.ENABLED || done || elevatorShot) return;
        elevatorShot = true;
        SHOTS.add(new Shot(ticks + 2, "elevator_arrived.png"));
        SHOTS.sort((a, b) -> Long.compare(a.tick, b.tick));
    }

    /** A smoke-screen cloud started: photograph it as it spreads. */
    public static void onSmokeScreen() {
        if (!SelfTest.ENABLED || done || screenShots) return;
        screenShots = true;
        for (int off : new int[]{40, 100}) SHOTS.add(new Shot(ticks + off, String.format("smokescreen_t%03d.png", off)));
        SHOTS.sort((a, b) -> Long.compare(a.tick, b.tick));
    }

    /** Called by the nuclear effect on its first tick, so the shots line up with its own clock. */
    private static boolean strikeShots, tacticalShots;
    private static long strikeTick = -1;

    /** The Strike Control screen opened (the self test opens it for the camera): photograph it, then the salvo. */
    public static void onStrikeScreen(com.d4v1dx.cataclysm.client.missile.StrikeControlScreen screen) {
        if (!SelfTest.ENABLED || done || strikeShots) return;
        strikeShots = true;
        strikeTick = ticks;
        screen.testSelectAll();
        SHOTS.add(new Shot(ticks + 20, "strike_control_gui.png"));
        SHOTS.add(new Shot(ticks + 42, "launch_site.png"));
        SHOTS.sort((a, b) -> Long.compare(a.tick, b.tick));
    }

    private static boolean closeShots;

    public static void onNuke(double x, double y, double z, float radius, boolean tactical) {
        if (!SelfTest.ENABLED || done) return;
        Minecraft mcc = Minecraft.getInstance();
        if (!tactical && nukeShots && !closeShots && mcc.player != null && mcc.player.distanceToSqr(x, y, z) < 150 * 150) {
            closeShots = true; // the close-range run: the camera is moved by the server at +130 and +165 ticks
            String[] names = {"close_t004", "close_t012", "close_t030", "close_t080", "inside_t135", "inside_t160", "under_t170", "under_t200"};
            int[] offs = {4, 12, 30, 80, 135, 160, 170, 200};
            for (int i = 0; i < offs.length; i++) SHOTS.add(new Shot(ticks + offs[i] - 1, names[i] + ".png"));
            SHOTS.sort((a, b) -> Long.compare(a.tick, b.tick));
            return;
        }
        if (tactical) {
            if (tacticalShots) return;
            tacticalShots = true;
            for (int off : new int[]{12, 40, 90, 160, 260, 380}) SHOTS.add(new Shot(ticks + off - 1, String.format("tactical_t%03d.png", off)));
            SHOTS.sort((a, b) -> Long.compare(a.tick, b.tick));
            return;
        }
        if (nukeShots) return;
        nukeShots = true;
        FxSettings.probeNoDistortion = false; // A/B: the distortion pass comes back on from here
        FxSettings.refresh();
        CataclysmMod.LOGGER.info("[cataclysmx selftest] A/B: distortion back on");
        nukeTick = ticks;
        gz = new double[]{x, y, z, radius};
        // view-bob check: the same view with the walking bob off and on; the smoke must move exactly like the terrain
        SHOTS.add(new Shot(ticks + 476, "bob_off.png"));
        SHOTS.add(new Shot(ticks + 484, "bob_on.png"));
        SHOTS.add(new Shot(ticks + 492, "bob_on_oldray.png"));
        for (int off : new int[]{8, 14, 22, 120, 200, 320, 420}) SHOTS.add(new Shot(ticks + off - 1, String.format("nuke_t%03d.png", off)));
        SHOTS.sort((a, b) -> Long.compare(a.tick, b.tick));
    }

    public static void onExplosion(ExplosionFxPacket pkt) {
        if (!SelfTest.ENABLED || done) return;
        explosions++;
        lastExplosionTick = ticks;
        if (explosions == 8) smokeCenter = new double[]{pkt.x, pkt.y, pkt.z, ticks};
        if (explosions == 1 || explosions == 5) {
            SHOTS.add(new Shot(ticks + 36, String.format("blast%d_vol_t036.png", explosions)));
            SHOTS.add(new Shot(ticks + 100, String.format("blast%d_vol_t100.png", explosions)));
            SHOTS.sort((a, b) -> Long.compare(a.tick, b.tick));
        }
        for (int off : OFFSETS) SHOTS.add(new Shot(ticks + off, String.format("blast%d_t%03d.png", explosions, off)));
        CataclysmMod.LOGGER.info("[cataclysmx selftest] client received explosion {} power {} with {} debris entries",
                explosions, pkt.power, pkt.count);
    }

    private static boolean salvoShots;

    public static void onMissile(int kind) {
        if (!SelfTest.ENABLED || done) return;
        if (strikeShots) { // the salvo from the strike control test: film the first launch from the pads
            if (salvoShots) return;
            salvoShots = true;
            SHOTS.add(new Shot(ticks + 30, "salvo_ignition.png"));
            SHOTS.add(new Shot(ticks + 56, "salvo_liftoff.png"));
            SHOTS.add(new Shot(ticks + 76, "salvo_climb.png"));
            SHOTS.sort((a, b) -> Long.compare(a.tick, b.tick));
            return;
        }
        String k = kind == 1 ? "nuclear" : "missile";
        SHOTS.add(new Shot(ticks + 20, k + "_ignition.png"));
        SHOTS.add(new Shot(ticks + 52, k + "_liftoff.png"));
        SHOTS.add(new Shot(ticks + 80, k + "_climb.png"));
        SHOTS.add(new Shot(ticks + 120, k + "_flight.png"));
        if (kind == 1) {
            SHOTS.add(new Shot(ticks + 150, k + "_pitchover.png"));
            SHOTS.add(new Shot(ticks + 190, k + "_cruise.png"));
        }
        SHOTS.sort((a, b) -> Long.compare(a.tick, b.tick));
        CataclysmMod.LOGGER.info("[cataclysmx selftest] missile kind {} seen on the client", kind);
    }

    public static void onStrike() {
        if (!SelfTest.ENABLED || done) return;
        SHOTS.add(new Shot(ticks + 40, "strike_hud_countdown.png"));
        SHOTS.add(new Shot(ticks + 92, "strike_round_incoming.png"));
        SHOTS.sort((a, b) -> Long.compare(a.tick, b.tick));
    }

    private static double[] gz;
    private static float bobForce = -1f;

    /** Render-tick start: pin the walking bob for the view-bob check. */
    public static void beforeFrame() {
        Minecraft mc = Minecraft.getInstance();
        if (!SelfTest.ENABLED || bobForce < 0f || mc.player == null) return;
        mc.player.bob = mc.player.oBob = bobForce;
        mc.player.walkDist = mc.player.walkDistO = 0.25f;
        if (pin != null) {
            var pl = mc.player;
            pl.setPos(pin[0], pin[1], pin[2]);
            pl.xo = pl.xOld = pin[0];
            pl.yo = pl.yOld = pin[1];
            pl.zo = pl.zOld = pin[2];
            pl.setYRot((float) pin[3]);
            pl.yRotO = (float) pin[3];
            pl.setXRot((float) pin[4]);
            pl.xRotO = (float) pin[4];
            pl.setDeltaMovement(net.minecraft.world.phys.Vec3.ZERO);
        }
    }

    private static double[] pin;

    /** True while the view-bob check holds the effects still. */
    public static boolean frozen() {
        return SelfTest.ENABLED && pin != null;
    }

    private static void bobCheck(Minecraft mc, long n) {
        if (n == 466 && mc.player != null) {
            mc.options.bobView().set(true);
            var pl = mc.player;
            pin = new double[]{pl.getX(), pl.getY(), pl.getZ(), pl.getYRot(), pl.getXRot()};
            CataclysmMod.LOGGER.info("[cataclysmx selftest] bob check at {} {} {} (ground zero {})", pin[0], pin[1], pin[2], gz == null ? "?" : gz[0] + " " + gz[1] + " " + gz[2]);
        }
        bobForce = n >= 466 && n < 480 ? 0f : n >= 480 && n < 500 ? 0.1f : -1f;
        com.d4v1dx.cataclysm.client.smoke.SmokeSystem.legacyRay = n >= 488 && n < 500;
        if (n == 500) {
            mc.options.bobView().set(false);
            pin = null;
        }
    }

    public static void tick() {
        if (!SelfTest.ENABLED || done) return;
        ticks++;
        if (nukeShots) bobCheck(Minecraft.getInstance(), ticks - nukeTick);
        if (ticks % 100 == 0) CataclysmMod.LOGGER.info("[cataclysmx selftest] {}", FxEngine.INSTANCE.stats());
        FxEngine.debugHideParticles = !SHOTS.isEmpty() && SHOTS.get(0).name.contains("_vol") && SHOTS.get(0).tick <= ticks + 1;
        if (smokeCenter != null) {
            long st = ticks - (long) smokeCenter[3];
            if (st == 40 || st == 100 || st == 180 || st == 260) measureSmoke(st);
        }
        Minecraft mc0 = Minecraft.getInstance();
        boolean explosionsDone = explosions >= EXPECTED && ticks > lastExplosionTick + OFFSETS[OFFSETS.length - 1] + 30;
        if (explosionsDone && gunStart < 0 && mc0.player != null
                && mc0.player.getMainHandItem().getItem() instanceof com.d4v1dx.cataclysm.item.PistolItem) {
            gunStart = ticks;
            CataclysmMod.LOGGER.info("[cataclysmx selftest] weapon phase started");
        }
        BodyCam.forceOff = gunStart < 0 || noBodycam || (nukeShots && ticks - nukeTick >= 440 && ticks - nukeTick <= 502);
        if (gunStart >= 0) gunPhase(mc0, ticks - gunStart);
        boolean waitingForSalvo = strikeTick >= 0 && !tacticalShots && ticks < strikeTick + 900;
        boolean finished = explosionsDone && gunDone && SHOTS.isEmpty() && !waitingForSalvo;
        boolean timeout = ticks > 20 * 60 * 12;
        if (finished || timeout) {
            done = true;
            CataclysmMod.LOGGER.info("[cataclysmx selftest] {}", FxEngine.INSTANCE.stats());
            if (timeout && !finished) CataclysmMod.LOGGER.error("[cataclysmx selftest] client timed out after {} explosions", explosions);
            else CataclysmMod.LOGGER.info("CATACLYSM CLIENT SELFTEST DONE");
            Minecraft.getInstance().stop();
        }
    }

    private static double[] smokeCenter;
    private static boolean nukeShots;

    /**
     * Smoke containment check for the obsidian bunker (7x4x7 room, one doorway in the +Z wall): the room should hold
     * the smoke, the doorway should vent it, and nothing may appear behind the solid walls at ground level.
     */
    private static void measureSmoke(long st) {
        var s = com.d4v1dx.cataclysm.client.smoke.SmokeSystem.INSTANCE;
        double x = smokeCenter[0], y = smokeCenter[1], z = smokeCenter[2];
        double room = s.massIn(x - 3.5, y - 0.5, z - 3.5, x + 3.5, y + 3.5, z + 3.5);
        double behind = s.massIn(x - 7.5, y - 1.5, z - 11.5, x + 7.5, y + 2.5, z - 4.6);   // past the back wall
        double side = s.massIn(x - 11.5, y - 1.5, z - 3.5, x - 4.6, y + 2.5, z + 3.5);     // past the west wall
        double door = s.massIn(x - 3.5, y - 1.5, z + 4.6, x + 3.5, y + 4.5, z + 10.5);     // in front of the doorway
        boolean ok = room > 5 && door > 0.5 && behind < 0.05 * room && side < 0.05 * room;
        CataclysmMod.LOGGER.info("[cataclysmx selftest] smoke t+{}: room {} doorway {} behindWall {} sideWall {} -> {}", st,
                String.format("%.1f", room), String.format("%.1f", door), String.format("%.2f", behind), String.format("%.2f", side),
                ok ? "CONTAINED" : "LEAKING");
    }

    private static long gunStart = -1;
    private static boolean noBodycam;
    private static boolean gunDone;

    private static void shot(long at, String name) {
        SHOTS.add(new Shot(at, name));
        SHOTS.sort((a, b) -> Long.compare(a.tick, b.tick));
    }

    private static void gunPhase(Minecraft mc, long g) {
        if (g == 40) shot(ticks, "fps_idle.png");
        if (g == 43) com.d4v1dx.cataclysm.client.render.BodyCamPost.disabled = true;
        if (g == 45) shot(ticks, "fps_idle_nolens.png");
        if (g == 47) noBodycam = true;
        if (g == 49) shot(ticks, "fps_idle_nobodycam.png");
        if (g == 50) {
            noBodycam = false;
            com.d4v1dx.cataclysm.client.render.BodyCamPost.disabled = false;
            GunClient.pullTrigger();
            shot(ticks, "fps_fire.png");
        }
        if (g == 60 || g == 68) GunClient.pullTrigger();
        if (g == 80) GunClient.forceAim = true;
        if (g == 96) shot(ticks, "fps_ads.png");
        if (g == 100) {
            GunClient.pullTrigger();
            shot(ticks, "fps_ads_fire.png");
        }
        if (g == 112) GunClient.forceAim = false;
        if (g == 118) GunClient.forceSprint = true;
        if (g == 130) shot(ticks, "fps_sprint.png");
        if (g == 134) GunClient.forceSprint = false;
        if (g == 144) GunClient.inspect();
        if (g == 154) shot(ticks, "fps_inspect_left.png");
        if (g == 178) shot(ticks, "fps_inspect_right.png");
        if (g == 191) shot(ticks, "fps_inspect_presscheck.png");
        if (g == 214) {
            GunClient.melee();
            shot(ticks + 4, "fps_melee.png");
        }
        if (g == 230) {
            GunClient.switchFireMode();
            shot(ticks + 3, "fps_firemode.png");
        }
        // burst mode: empty the magazine to see the slide lock
        if (g == 244 || g == 254 || g == 264 || g == 274) GunClient.pullTrigger();
        if (g == 290) shot(ticks, "fps_slide_lock.png");
        if (g == 296) {
            GunClient.requestReload();
            shot(ticks + 22, "fps_reload_magout.png");
            shot(ticks + 50, "fps_reload_magin.png");
        }
        if (g == 345) mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
        if (g == 352) shot(ticks, "third_person.png");
        if (g == 356) mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
        if (g == 362) shot(ticks, "third_person_back.png");
        if (g == 366) mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
        if (g == 368 && mc.getSingleplayerServer() != null) {
            java.util.UUID id = mc.player.getUUID();
            mc.getSingleplayerServer().execute(() -> {
                var sp = mc.getSingleplayerServer().getPlayerList().getPlayer(id);
                if (sp != null) sp.setGameMode(net.minecraft.world.level.GameType.CREATIVE);
            });
        }
        if (g == 378) {
            try {
                var screen = new net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen(mc.player,
                        mc.player.connection.enabledFeatures(), mc.options.operatorItemsTab().get());
                mc.setScreen(screen);
                for (var m : screen.getClass().getDeclaredMethods()) {
                    if (m.getReturnType() == void.class && m.getParameterCount() == 1
                            && m.getParameterTypes()[0] == net.minecraft.world.item.CreativeModeTab.class) {
                        m.setAccessible(true);
                        m.invoke(screen, com.d4v1dx.cataclysm.registry.ModItems.TAB.get());
                        CataclysmMod.LOGGER.info("[cataclysmx selftest] creative tab selected via {}", m.getName());
                    }
                }
            } catch (Throwable t) {
                CataclysmMod.LOGGER.error("[cataclysmx selftest] creative tab", t);
            }
            shot(ticks + 6, "creative_tab.png");
        }
        if (g == 392) {
            mc.setScreen(null);
            CataclysmMod.LOGGER.info("[cataclysmx selftest] weapon phase done, pistol ammo {}, mode {}",
                    com.d4v1dx.cataclysm.item.PistolItem.ammo(mc.player.getMainHandItem()),
                    com.d4v1dx.cataclysm.item.PistolItem.fireMode(mc.player.getMainHandItem()));
            gunDone = true;
        }
    }

    // black-screen probe: after selected shots, retake the frame with one effect off at a time
    private static final java.util.Set<String> PROBE = java.util.Set.of("nuke_t022.png", "nuke_t120.png", "tactical_t040.png", "close_t030.png", "door_vault_t090.png");
    private static String probeName;
    private static int probeStep;


    /** Saves the main framebuffer straight from glReadPixels (no texture binding involved), plus the GL texture state. */
    static void capture(Minecraft mc, String name) {
        var mt = mc.getMainRenderTarget();
        int w = mt.width, h = mt.height;
        int glUnit = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL13.GL_ACTIVE_TEXTURE) - org.lwjgl.opengl.GL13.GL_TEXTURE0;
        int glTex = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL11.GL_TEXTURE_BINDING_2D);
        int pbo = org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL21.GL_PIXEL_PACK_BUFFER_BINDING);
        int cacheUnit = com.mojang.blaze3d.platform.GlStateManager._getActiveTexture() - org.lwjgl.opengl.GL13.GL_TEXTURE0;
        com.mojang.blaze3d.platform.GlStateManager._glBindFramebuffer(org.lwjgl.opengl.GL30.GL_READ_FRAMEBUFFER, mt.frameBufferId);
        if (pbo != 0) org.lwjgl.opengl.GL15.glBindBuffer(org.lwjgl.opengl.GL21.GL_PIXEL_PACK_BUFFER, 0);
        org.lwjgl.opengl.GL11.glPixelStorei(org.lwjgl.opengl.GL11.GL_PACK_ALIGNMENT, 1);
        java.nio.ByteBuffer buf = org.lwjgl.BufferUtils.createByteBuffer(w * h * 4);
        org.lwjgl.opengl.GL11.glReadPixels(0, 0, w, h, org.lwjgl.opengl.GL11.GL_RGBA, org.lwjgl.opengl.GL11.GL_UNSIGNED_BYTE, buf);
        if (pbo != 0) org.lwjgl.opengl.GL15.glBindBuffer(org.lwjgl.opengl.GL21.GL_PIXEL_PACK_BUFFER, pbo);
        try (com.mojang.blaze3d.platform.NativeImage img = new com.mojang.blaze3d.platform.NativeImage(w, h, false)) {
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++) {
                int i = ((h - 1 - y) * w + x) * 4;
                int r = buf.get(i) & 0xFF, g = buf.get(i + 1) & 0xFF, b = buf.get(i + 2) & 0xFF;
                img.setPixelRGBA(x, y, 0xFF000000 | (b << 16) | (g << 8) | r);
            }
            java.io.File dir = new java.io.File(mc.gameDirectory, "screenshots");
            dir.mkdirs();
            img.writeToFile(new java.io.File(dir, name));
        } catch (Exception e) {
            CataclysmMod.LOGGER.error("[cataclysmx selftest] capture failed", e);
        }
        mt.bindWrite(false);
        CataclysmMod.LOGGER.info("[cataclysmx selftest] capture {}: gl unit {} tex {} pbo {} | cache unit {}", name, glUnit, glTex, pbo, cacheUnit);
    }

    private static void grab(Minecraft mc, String name) {
        var mt = mc.getMainRenderTarget();
        int[] vp = new int[4];
        org.lwjgl.opengl.GL11.glGetIntegerv(org.lwjgl.opengl.GL11.GL_VIEWPORT, vp);
        CataclysmMod.LOGGER.info("[cataclysmx selftest] probe {}: viewport {} {} {} {} fb {} main {} {}x{} blend {} pixel {}", name, vp[0], vp[1], vp[2], vp[3],
                org.lwjgl.opengl.GL11.glGetInteger(org.lwjgl.opengl.GL30.GL_FRAMEBUFFER_BINDING), mt.frameBufferId, mt.width, mt.height,
                org.lwjgl.opengl.GL11.glIsEnabled(org.lwjgl.opengl.GL11.GL_BLEND),
                com.d4v1dx.cataclysm.client.render.BodyCamPost.pixel(mt.frameBufferId, mt.width / 2, mt.height / 2));
        CataclysmMod.LOGGER.info("[cataclysmx selftest] probe {}: screen {} | player {} effects {} | day {} sky {} | fog {} | bodycam {}", name,
                ScreenEffects.debug(), mc.player == null ? "-" : mc.player.position(), mc.player == null ? "-" : mc.player.getActiveEffects(),
                mc.level.getDayTime(), com.d4v1dx.cataclysm.client.fx.FxEngine.skyBrightness, mc.options.cloudStatus().get(),
                com.d4v1dx.cataclysm.client.BodyCam.fisheye());
        mt.bindWrite(false);
        capture(mc, name);
    }

    private static boolean abStarted;

    public static void onFrame() {
        if (!SelfTest.ENABLED) return;
        if (!abStarted) { // A/B: no distortion pass until the first strategic nuke
            abStarted = true;
            FxSettings.probeNoDistortion = true;
            FxSettings.refresh();
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        if (probeStep > 0) {
            String base = probeName.substring(0, probeName.length() - 4);
            switch (probeStep) {
                case 1 -> { // this frame was drawn without the distortion pass
                    grab(mc, base + "_nodist.png");
                    FxSettings.probeNoDistortion = !nukeShots;
                    com.d4v1dx.cataclysm.client.fx.NukeGlare.probeOff = true;
                }
                case 2 -> {
                    grab(mc, base + "_noglare.png");
                    com.d4v1dx.cataclysm.client.fx.NukeGlare.probeOff = false;
                    FxSettings.probeNoVolumetric = true;
                }
                case 3 -> {
                    grab(mc, base + "_novol.png");
                    FxSettings.probeNoVolumetric = false;
                    FxSettings.probeNoDistortion = true;
                    com.d4v1dx.cataclysm.client.fx.NukeGlare.probeOff = true;
                }
                case 4 -> {
                    grab(mc, base + "_none.png");
                    FxSettings.probeNoDistortion = !nukeShots;
                    com.d4v1dx.cataclysm.client.fx.NukeGlare.probeOff = false;
                }
            }
            FxSettings.refresh();
            probeStep = probeStep >= 4 ? 0 : probeStep + 1;
            return;
        }
        if (SHOTS.isEmpty()) return;
        while (!SHOTS.isEmpty() && SHOTS.get(0).tick <= ticks) {
            Shot s = SHOTS.remove(0);
            try {
                var mt = mc.getMainRenderTarget();
                CataclysmMod.LOGGER.info("[cataclysmx selftest] frame-end pixel {} for {}", com.d4v1dx.cataclysm.client.render.BodyCamPost.pixel(mt.frameBufferId, mt.width / 2, mt.height / 2), s.name);
                mt.bindWrite(false);
                capture(mc, s.name);
                if (PROBE.contains(s.name) || s.name.startsWith("nuke_") || s.name.startsWith("blast2")) {
                    mc.getMainRenderTarget().bindWrite(false);
                    Screenshot.grab(mc.gameDirectory, "vanilla_" + s.name, mc.getMainRenderTarget(), msg -> {
                    });
                }
                if (PROBE.contains(s.name)) {
                    probeName = s.name;
                    probeStep = 1;
                    FxSettings.probeNoDistortion = true;
                    FxSettings.refresh();
                }
                CataclysmMod.LOGGER.info("[cataclysmx selftest] screenshot {} ({}) flash: {}", s.name, FxEngine.INSTANCE.stats(),
                        com.d4v1dx.cataclysm.client.fx.NukeGlare.debug() + " | inside cloud " + com.d4v1dx.cataclysm.client.fx.NukeRenderer.lastInside
                        + " | distort " + com.d4v1dx.cataclysm.client.render.DistortionRenderer.debug);
            } catch (Throwable t) {
                CataclysmMod.LOGGER.error("[cataclysmx selftest] screenshot failed", t);
            }
            break; // one per frame
        }
    }
}
