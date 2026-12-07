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
        boolean finished = explosions >= EXPECTED && ticks > lastExplosionTick + OFFSETS[OFFSETS.length - 1] + 30 && SHOTS.isEmpty();
        boolean timeout = ticks > 20 * 60 * 12;
        if (finished || timeout) {
            done = true;
            CataclysmMod.LOGGER.info("[cataclysmx selftest] {}", FxEngine.INSTANCE.stats());
            if (timeout && !finished) CataclysmMod.LOGGER.error("[cataclysmx selftest] client timed out after {} explosions", explosions);
            else CataclysmMod.LOGGER.info("CATACLYSM CLIENT SELFTEST DONE");
            Minecraft.getInstance().stop();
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
