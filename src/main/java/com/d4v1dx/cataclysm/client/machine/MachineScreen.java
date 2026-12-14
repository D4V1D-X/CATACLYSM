package com.d4v1dx.cataclysm.client.machine;

import com.d4v1dx.cataclysm.machine.MachineKind;
import com.d4v1dx.cataclysm.machine.MachineMenu;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;

/** Industrial panel for the generator, centrifuge and reactor, drawn in code: steel, rivets, gauges and lamps. */
public class MachineScreen extends AbstractContainerScreen<MachineMenu> {
    private static final int STEEL = 0xFF5A5F66, STEEL_HI = 0xFF7D838B, STEEL_LO = 0xFF34383D, SLOT = 0xFF1E2124, SLOT_HI = 0xFF8A9098;

    public MachineScreen(MachineMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        imageWidth = 176;
        imageHeight = 166;
    }

    @Override
    protected void init() {
        super.init();
        if (menu.kind.isReactor()) {
            int x = leftPos + (menu.kind == MachineKind.LARGE_REACTOR ? 100 : 98), y = topPos + 22;
            addRenderableWidget(Button.builder(Component.literal("▲"), b -> click(0)).bounds(x, y, 18, 14)
                    .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("gui.cataclysmx.rods_out"))).build());
            addRenderableWidget(Button.builder(Component.literal("▼"), b -> click(1)).bounds(x, y + 16, 18, 14)
                    .tooltip(net.minecraft.client.gui.components.Tooltip.create(Component.translatable("gui.cataclysmx.rods_in"))).build());
            addRenderableWidget(Button.builder(Component.translatable("gui.cataclysmx.scram"), b -> click(2)).bounds(x, y + 34, 40, 14).build());
        }
    }

    private void click(int id) {
        if (minecraft != null && minecraft.gameMode != null) minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
    }

    private static void bevel(GuiGraphics g, int x, int y, int w, int h, int fill, int hi, int lo) {
        g.fill(x, y, x + w, y + h, fill);
        g.fill(x, y, x + w, y + 1, hi);
        g.fill(x, y, x + 1, y + h, hi);
        g.fill(x, y + h - 1, x + w, y + h, lo);
        g.fill(x + w - 1, y, x + w, y + h, lo);
    }

    private static void slotFrame(GuiGraphics g, int x, int y) {
        g.fill(x - 1, y - 1, x + 17, y + 17, SLOT_HI);
        g.fill(x - 1, y - 1, x + 16, y + 16, STEEL_LO);
        g.fill(x, y, x + 16, y + 16, SLOT);
    }

    /** Vertical gauge filled from the bottom. */
    private static void gauge(GuiGraphics g, int x, int y, int w, int h, float f, int lo, int hi) {
        bevel(g, x - 1, y - 1, w + 2, h + 2, 0xFF101214, STEEL_LO, SLOT_HI);
        int fh = Math.round(h * Math.max(0, Math.min(1, f)));
        for (int i = 0; i < fh; i++) {
            float t = i / (float) Math.max(1, h - 1);
            g.fill(x, y + h - 1 - i, x + w, y + h - i, lerp(lo, hi, t));
        }
        for (int i = 1; i < 5; i++) g.fill(x, y + h * i / 5, x + 2, y + h * i / 5 + 1, 0x80FFFFFF);
    }

    private static int lerp(int a, int b, float t) {
        int ar = a >> 16 & 255, ag = a >> 8 & 255, ab = a & 255, br = b >> 16 & 255, bg = b >> 8 & 255, bb = b & 255;
        return 0xFF000000 | (int) (ar + (br - ar) * t) << 16 | (int) (ag + (bg - ag) * t) << 8 | (int) (ab + (bb - ab) * t);
    }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mx, int my) {
        int x = leftPos, y = topPos;
        bevel(g, x, y, imageWidth, imageHeight, STEEL, STEEL_HI, STEEL_LO);
        // rivets
        for (int[] r : new int[][]{{4, 4}, {imageWidth - 6, 4}, {4, imageHeight - 6}, {imageWidth - 6, imageHeight - 6}}) {
            g.fill(x + r[0], y + r[1], x + r[0] + 2, y + r[1] + 2, STEEL_HI);
            g.fill(x + r[0] + 1, y + r[1] + 1, x + r[0] + 2, y + r[1] + 2, STEEL_LO);
        }
        // hazard stripe along the top
        for (int i = 0; i < imageWidth - 8; i += 8) {
            g.fill(x + 4 + i, y + 2, x + 8 + i, y + 3, 0xFFE8B81C);
            g.fill(x + 8 + i, y + 2, x + 12 + i, y + 3, 0xFF1A1A1A);
        }
        for (Slot s : menu.slots) slotFrame(g, x + s.x, y + s.y);
        // energy gauge
        gauge(g, x + 10, y + 17, 10, 52, menu.get(0) / 1000f, 0xB02020, 0x40E040);
        switch (menu.kind) {
            case GENERATOR -> {
                // flame window
                float b = menu.get(2) / 1000f;
                bevel(g, x + 79, y + 22, 18, 18, 0xFF101214, STEEL_LO, SLOT_HI);
                int fh = Math.round(16 * b);
                for (int i = 0; i < fh; i++) g.fill(x + 80, y + 39 - i, x + 96, y + 40 - i, lerp(0xFF5010, 0xFFE070, i / 16f));
            }
            case CENTRIFUGE -> {
                float p = menu.get(2) / 1000f;
                bevel(g, x + 70, y + 37, 26, 12, 0xFF101214, STEEL_LO, SLOT_HI);
                g.fill(x + 71, y + 38, x + 71 + Math.round(24 * p), y + 48, 0xFF40C0E0);
                // spinning rotor lamp
                long t = System.currentTimeMillis() / 60;
                if (menu.get(3) > 0) for (int i = 0; i < 4; i++) {
                    int k = (int) ((t + i * 2) % 8);
                    g.fill(x + 74 + k * 2, y + 22, x + 75 + k * 2, y + 30, 0x8040E0FF);
                }
            }
            case REACTOR -> {
                float heat = menu.get(2) / 1000f;
                gauge(g, x + 152, y + 17, 12, 52, heat, 0x3060E0, 0xFF2010);
                // control rods: drawn into the core window
                int rods = menu.get(4);
                bevel(g, x + 72, y + 17, 18, 52, 0xFF101214, STEEL_LO, SLOT_HI);
                int ins = Math.round(50 * rods / 10f);
                if (menu.get(3) > 0) g.fill(x + 73, y + 18, x + 89, y + 68, 0x603070FF); // Cherenkov glow
                for (int i = 0; i < 4; i++) g.fill(x + 74 + i * 4, y + 18, x + 76 + i * 4, y + 18 + ins, 0xFF9AA0A8);
                // lamps: overheat, cooling water
                boolean warn = heat >= 0.7f && (System.currentTimeMillis() / 300) % 2 == 0;
                g.fill(x + 122, y + 22, x + 130, y + 30, warn ? 0xFFFF2020 : 0xFF401010);
                g.fill(x + 122, y + 38, x + 130, y + 46, menu.get(5) > 0 ? 0xFF2060FF : 0xFF101840);
            }
            case LARGE_REACTOR -> {
                float heat = menu.get(2) / 1000f;
                int word = menu.get(5);
                boolean formed = word >= 10000;
                gauge(g, x + 152, y + 17, 12, 52, heat, 0x3060E0, 0xFF2010);
                // the pool, seen from above: Cherenkov blue while it runs, the control rods dropping into it
                bevel(g, x + 79, y + 17, 18, 52, 0xFF101214, STEEL_LO, SLOT_HI);
                if (menu.get(3) > 0) {
                    float pulse = 0.75f + 0.25f * (float) Math.sin(System.currentTimeMillis() / 400.0);
                    int a = (int) (0x90 * pulse);
                    g.fill(x + 80, y + 18, x + 96, y + 68, a << 24 | 0x3080FF);
                    g.fill(x + 83, y + 18, x + 93, y + 68, (a / 2) << 24 | 0x90D0FF);
                }
                int ins = Math.round(50 * menu.get(4) / 10f);
                for (int i = 0; i < 3; i++) g.fill(x + 82 + i * 5, y + 18, x + 84 + i * 5, y + 18 + ins, 0xFF9AA0A8);
                boolean warn = heat >= 0.7f && (System.currentTimeMillis() / 300) % 2 == 0;
                g.fill(x + 124, y + 22, x + 132, y + 30, warn ? 0xFFFF2020 : 0xFF401010);
                g.fill(x + 124, y + 38, x + 132, y + 46, formed ? 0xFF20D040 : 0xFFFF2020); // structure
            }
            default -> {
            }
        }
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {
        g.drawString(font, title, 26, 6, 0xFFE8E8E8, false);
        g.drawString(font, playerInventoryTitle, 8, 73, 0xFFC8C8C8, false);
        switch (menu.kind) {
            case GENERATOR -> g.drawString(font, Component.translatable("gui.cataclysmx.making", menu.get(3)), 104, 48, 0xFFB0F0B0, false);
            case CENTRIFUGE -> g.drawString(font, Component.translatable("gui.cataclysmx.using", menu.get(3)), 26, 62, 0xFFB0D8F0, false);
            case LARGE_REACTOR -> {
                int word = menu.get(5);
                if (word >= 10000) {
                    String p = menu.get(3) + " FE/t";
                    g.drawString(font, p, 170 - font.width(p), 6, 0xFFB0F0B0, false);
                } else {
                    g.drawString(font, Component.translatable("gui.cataclysmx.not_formed"), 100, 73, 0xFFFF5050, false);
                }
                if (word >= 10000) g.drawString(font, Component.translatable("gui.cataclysmx.heat", menu.get(2) / 10), 100, 73, menu.get(2) >= 700 ? 0xFFFF5050 : 0xFFF0D0A0, false);
            }
            case REACTOR -> {
                g.drawString(font, Component.translatable("gui.cataclysmx.making", menu.get(3)), 26, 63, 0xFFB0F0B0, false);
                g.drawString(font, Component.translatable("gui.cataclysmx.heat", menu.get(2) / 10), 98, 73, menu.get(2) >= 700 ? 0xFFFF5050 : 0xFFF0D0A0, false);
            }
            default -> {
            }
        }
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        renderBackground(g);
        super.render(g, mx, my, partial);
        renderTooltip(g, mx, my);
        if (mx >= leftPos + 10 && mx < leftPos + 20 && my >= topPos + 17 && my < topPos + 69)
            g.renderTooltip(font, Component.translatable("gui.cataclysmx.energy", menu.get(1) * 100), mx, my);
        if (menu.kind == MachineKind.REACTOR && mx >= leftPos + 152 && mx < leftPos + 164 && my >= topPos + 17 && my < topPos + 69)
            g.renderTooltip(font, Component.translatable("gui.cataclysmx.heat_tip", menu.get(2) / 10, menu.get(5)), mx, my);
        if (menu.kind == MachineKind.REACTOR && mx >= leftPos + 72 && mx < leftPos + 90 && my >= topPos + 17 && my < topPos + 69)
            g.renderTooltip(font, Component.translatable("gui.cataclysmx.rods", menu.get(4) * 10), mx, my);
        if (menu.kind == MachineKind.LARGE_REACTOR && mx >= leftPos + 79 && mx < leftPos + 97 && my >= topPos + 17 && my < topPos + 69) {
            int word = menu.get(5);
            g.renderComponentTooltip(font, java.util.List.of(Component.translatable("gui.cataclysmx.rods", menu.get(4) * 10),
                    Component.translatable("gui.cataclysmx.large_core", (word / 100) % 100, word % 100)), mx, my);
        }
        if (menu.kind == MachineKind.LARGE_REACTOR && mx >= leftPos + 124 && mx < leftPos + 132 && my >= topPos + 38 && my < topPos + 46)
            g.renderTooltip(font, Component.translatable(menu.get(5) >= 10000 ? "gui.cataclysmx.formed" : "gui.cataclysmx.not_formed_tip"), mx, my);
        if (menu.kind == MachineKind.LARGE_REACTOR && mx >= leftPos + 152 && mx < leftPos + 164 && my >= topPos + 17 && my < topPos + 69)
            g.renderTooltip(font, Component.translatable("gui.cataclysmx.heat", menu.get(2) / 10), mx, my);
    }
}
