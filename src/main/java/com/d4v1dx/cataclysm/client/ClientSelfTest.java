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
    private static final int EXPECTED = 7;

    private record Shot(long tick, String name) {
    }

    private static final List<Shot> SHOTS = new ArrayList<>();
    private static long ticks;
    private static int explosions;
    private static long lastExplosionTick = -1;
    private static boolean done;

    private ClientSelfTest() {
    }

    public static void onExplosion(ExplosionFxPacket pkt) {
        if (!SelfTest.ENABLED || done) return;
        explosions++;
        lastExplosionTick = ticks;
        for (int off : OFFSETS) SHOTS.add(new Shot(ticks + off, String.format("blast%d_t%03d.png", explosions, off)));
        CataclysmMod.LOGGER.info("[cataclysmx selftest] client received explosion {} power {} with {} debris entries",
                explosions, pkt.power, pkt.count);
    }

    public static void onStrike() {
        if (!SelfTest.ENABLED || done) return;
        SHOTS.add(new Shot(ticks + 40, "strike_hud_countdown.png"));
        SHOTS.add(new Shot(ticks + 92, "strike_round_incoming.png"));
        SHOTS.sort((a, b) -> Long.compare(a.tick, b.tick));
    }

    public static void tick() {
        if (!SelfTest.ENABLED || done) return;
        ticks++;
        if (ticks % 100 == 0) CataclysmMod.LOGGER.info("[cataclysmx selftest] {}", FxEngine.INSTANCE.stats());
        Minecraft mc0 = Minecraft.getInstance();
        boolean explosionsDone = explosions >= EXPECTED && ticks > lastExplosionTick + OFFSETS[OFFSETS.length - 1] + 30;
        if (explosionsDone && gunStart < 0 && mc0.player != null
                && mc0.player.getMainHandItem().getItem() instanceof com.d4v1dx.cataclysm.item.PistolItem) {
            gunStart = ticks;
            CataclysmMod.LOGGER.info("[cataclysmx selftest] weapon phase started");
        }
        BodyCam.forceOff = gunStart < 0;
        if (gunStart >= 0) gunPhase(mc0, ticks - gunStart);
        boolean finished = explosionsDone && gunDone && SHOTS.isEmpty();
        boolean timeout = ticks > 20 * 60 * 12;
        if (finished || timeout) {
            done = true;
            CataclysmMod.LOGGER.info("[cataclysmx selftest] {}", FxEngine.INSTANCE.stats());
            if (timeout && !finished) CataclysmMod.LOGGER.error("[cataclysmx selftest] client timed out after {} explosions", explosions);
            else CataclysmMod.LOGGER.info("CATACLYSM CLIENT SELFTEST DONE");
            Minecraft.getInstance().stop();
        }
    }

    private static long gunStart = -1;
    private static boolean gunDone;

    private static void shot(long at, String name) {
        SHOTS.add(new Shot(at, name));
        SHOTS.sort((a, b) -> Long.compare(a.tick, b.tick));
    }

    private static void fire(Minecraft mc) {
        if (mc.gameMode != null && mc.player != null) mc.gameMode.useItem(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND);
    }

    private static void gunPhase(Minecraft mc, long g) {
        if (g == 40) shot(ticks, "fps_idle.png");
        if (g == 50) {
            fire(mc);
            shot(ticks + 1, "fps_fire.png");
        }
        if (g == 62 || g == 70 || g == 78) fire(mc);
        if (g == 90) shot(ticks, "fps_after_shots.png");
        if (g == 100) {
            GunClient.requestReload();
            shot(ticks + 22, "fps_reload_magout.png");
            shot(ticks + 50, "fps_reload_magin.png");
        }
        if (g == 170) mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
        if (g == 180) shot(ticks, "third_person.png");
        if (g == 186) mc.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_BACK);
        if (g == 194) shot(ticks, "third_person_back.png");
        if (g == 198) mc.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
        if (g == 202) {
            mc.setScreen(new net.minecraft.client.gui.screens.inventory.InventoryScreen(mc.player));
            shot(ticks + 5, "inventory_icon.png");
        }
        if (g == 215) {
            mc.setScreen(null);
            CataclysmMod.LOGGER.info("[cataclysmx selftest] weapon phase done, pistol ammo {}",
                    com.d4v1dx.cataclysm.item.PistolItem.ammo(mc.player.getMainHandItem()));
            gunDone = true;
        }
    }

    public static void onFrame() {
        if (!SelfTest.ENABLED || SHOTS.isEmpty()) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        while (!SHOTS.isEmpty() && SHOTS.get(0).tick <= ticks) {
            Shot s = SHOTS.remove(0);
            try {
                Screenshot.grab(mc.gameDirectory, s.name, mc.getMainRenderTarget(), msg -> {
                });
                CataclysmMod.LOGGER.info("[cataclysmx selftest] screenshot {} ({})", s.name, FxEngine.INSTANCE.stats());
            } catch (Throwable t) {
                CataclysmMod.LOGGER.error("[cataclysmx selftest] screenshot failed", t);
            }
            break; // one per frame
        }
    }
}
