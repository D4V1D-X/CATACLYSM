package com.d4v1dx.cataclysm.client;

import com.d4v1dx.cataclysm.client.fx.FxEngine;
import com.d4v1dx.cataclysm.client.fx.Particles;
import com.d4v1dx.cataclysm.client.render.FxAtlas;
import com.d4v1dx.cataclysm.client.sound.FxSounds;
import com.d4v1dx.cataclysm.item.StrikeDesignatorItem;
import com.d4v1dx.cataclysm.network.StrikePacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraftforge.client.event.RenderGuiEvent;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Countdown display (top-right corner) for strikes you called in, plus the arrival for everyone nearby:
 * warning beeps that speed up, a rising incoming whistle, and the glowing round streaking down out of the sky.
 */
public final class StrikeHud {
    private static final class Strike {
        int id;
        BlockPos pos;
        float power;
        long impact;
        boolean owned, whistled, round;
    }

    private static final List<Strike> ACTIVE = new ArrayList<>();

    private StrikeHud() {
    }

    public static void onStrike(StrikePacket pkt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Strike s = new Strike();
        s.id = pkt.id;
        s.pos = BlockPos.of(pkt.pos);
        s.power = pkt.power;
        s.impact = mc.level.getGameTime() + pkt.ticks;
        s.owned = pkt.owned;
        ACTIVE.add(s);
        if (s.owned) FxSounds.strikeBeep(1.6f);
        ClientSelfTest.onStrike();
    }

    public static void clear() {
        ACTIVE.clear();
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || ACTIVE.isEmpty()) return;
        long now = mc.level.getGameTime();
        Iterator<Strike> it = ACTIVE.iterator();
        while (it.hasNext()) {
            Strike s = it.next();
            long left = s.impact - now;
            if (left < -20) {
                it.remove();
                continue;
            }
            if (s.owned && left > 0) {
                if (left > 40 ? left % 20 == 0 : left % 5 == 0) FxSounds.strikeBeep(left > 40 ? 1.2f : 1.8f);
            }
            double x = s.pos.getX() + 0.5, y = s.pos.getY() + 1.0, z = s.pos.getZ() + 0.5;
            if (!s.whistled && left <= 50) { // the shell whistle is ~2.5 s long
                s.whistled = true;
                FxSounds.strikeIncoming(x, y, z, s.power);
            }
            if (!s.round && left <= 14) {
                s.round = true;
                // the incoming round: a glowing head with a hot trail, falling straight onto the target
                float speed = 2.6f;
                Particles p = FxEngine.INSTANCE.particles;
                int k = p.spawn(Particles.FRAGMENT, x, y + left * speed, z, 0f, -speed, 0f, left + 1, 0.45f, 0f, FxAtlas.GLOW_HOT, 1f);
                if (k >= 0) {
                    p.grav[k] = 0f;
                    p.drag[k] = 0f;
                    p.heat[k] = 1f;
                    p.flags[k] &= ~Particles.F_COLLIDE;
                }
            }
        }
    }

    public static void render(RenderGuiEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || ACTIVE.isEmpty() || mc.options.hideGui) return;
        GuiGraphics g = e.getGuiGraphics();
        Font font = mc.font;
        long now = mc.level.getGameTime();
        float partial = e.getPartialTick();
        int w = g.guiWidth();
        int y = 6;
        for (Strike s : ACTIVE) {
            if (!s.owned) continue;
            float left = (s.impact - now - partial) / 20f;
            if (left < 0f) continue;
            int boxW = 150, boxH = 38;
            int x0 = w - boxW - 6;
            boolean urgent = left < 2f;
            boolean blink = ((now / (urgent ? 3 : 8)) & 1) == 0;
            g.fill(x0, y, x0 + boxW, y + boxH, 0xB0101010);
            g.fill(x0, y, x0 + 3, y + boxH, urgent ? 0xFFFF3020 : 0xFFFF9020);
            g.drawString(font, "STRIKE INBOUND", x0 + 8, y + 4, blink ? 0xFFFF5040 : 0xFFAA3020, true);
            String yield = StrikeDesignatorItem.NAMES[Math.max(0, indexOf(s.power))];
            g.drawString(font, yield, x0 + boxW - 4 - font.width(yield), y + 4, 0xFFFFB040, true);
            // large countdown
            String t = String.format("T-%.1fs", left);
            g.pose().pushPose();
            g.pose().translate(x0 + 8, y + 15, 0);
            g.pose().scale(1.6f, 1.6f, 1f);
            g.drawString(font, t, 0, 0, urgent ? 0xFFFF6040 : 0xFFFFFFFF, true);
            g.pose().popPose();
            double d = Math.sqrt(mc.player.blockPosition().distSqr(s.pos));
            String dist = String.format("%.0fm", d);
            g.drawString(font, dist, x0 + boxW - 4 - font.width(dist), y + 22, d < s.power * 3 ? 0xFFFF4040 : 0xFFB0B0B0, true);
            y += boxH + 4;
        }
    }

    private static int indexOf(float power) {
        for (int i = 0; i < StrikeDesignatorItem.POWERS.length; i++) if (StrikeDesignatorItem.POWERS[i] == power) return i;
        return 0;
    }
}
