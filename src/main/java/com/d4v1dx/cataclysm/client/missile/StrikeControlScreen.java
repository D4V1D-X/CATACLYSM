package com.d4v1dx.cataclysm.client.missile;

import com.d4v1dx.cataclysm.block.StrikeControlBlockEntity;
import com.d4v1dx.cataclysm.block.StrikeControlBlockEntity.Entry;
import com.d4v1dx.cataclysm.item.MissileItem;
import com.d4v1dx.cataclysm.menu.StrikeControlMenu;
import com.d4v1dx.cataclysm.network.CataclysmNetwork;
import com.d4v1dx.cataclysm.network.StrikeControlActionPacket;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

/**
 * Strike Control console: the targeting map on the left; on the right the mode (SINGLE or SALVO), the target, the
 * linked launchers and the launch button. In SINGLE mode click a launcher to pick it; in SALVO mode click to add or
 * remove launchers from the salvo, which spreads its impacts around the target.
 */
public class StrikeControlScreen extends AbstractContainerScreen<StrikeControlMenu> {
    private static final int MAP = 206, MAP_X = 8, MAP_Y = 8;
    private static final int PX = 224, PW = 188, LIST_Y = 88, ROW = 15, ROWS = 7;
    private final TargetMap map;
    private final TreeSet<Integer> selected = new TreeSet<>();
    private EditBox boxX, boxZ;
    private Button single, salvo, all, none, launch;
    private int scroll, seenVersion = -1;

    public StrikeControlScreen(StrikeControlMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        imageWidth = 420;
        imageHeight = 224;
        map = new TargetMap(menu.pos, MAP, "cataclysmx_strike_map");
    }

    private StrikeControlBlockEntity.State st() {
        return menu.state;
    }

    @Override
    protected void init() {
        super.init();
        map.init();
        int x = leftPos + PX, y = topPos;
        single = addRenderableWidget(Button.builder(Component.literal("SINGLE"), b -> send(StrikeControlActionPacket.MODE, 0, 0))
                .bounds(x, y + 20, 66, 16).build());
        salvo = addRenderableWidget(Button.builder(Component.literal("SALVO"), b -> send(StrikeControlActionPacket.MODE, 1, 0))
                .bounds(x + 70, y + 20, 66, 16).build());
        boxX = new EditBox(font, x, y + 54, 56, 14, Component.literal("X"));
        boxZ = new EditBox(font, x + 60, y + 54, 56, 14, Component.literal("Z"));
        boxX.setHint(Component.literal("X"));
        boxZ.setHint(Component.literal("Z"));
        boxX.setFilter(s -> s.matches("-?\\d{0,7}"));
        boxZ.setFilter(s -> s.matches("-?\\d{0,7}"));
        if (st().hasTarget) {
            boxX.setValue(String.valueOf(st().targetX));
            boxZ.setValue(String.valueOf(st().targetZ));
        }
        addRenderableWidget(boxX);
        addRenderableWidget(boxZ);
        addRenderableWidget(Button.builder(Component.literal("SET"), b -> typedTarget()).bounds(x + 120, y + 53, 40, 16).build());
        all = addRenderableWidget(Button.builder(Component.literal("ALL"), b -> {
            for (int i = 0; i < st().entries.size(); i++) if (ready(st().entries.get(i))) selected.add(i);
        }).bounds(x + PW - 70, y + 72, 34, 13).build());
        none = addRenderableWidget(Button.builder(Component.literal("NONE"), b -> selected.clear()).bounds(x + PW - 34, y + 72, 34, 13).build());
        launch = addRenderableWidget(Button.builder(Component.literal("LAUNCH"), b -> fire()).bounds(x, y + 198, PW, 20).build());
        com.d4v1dx.cataclysm.client.ClientSelfTest.onStrikeScreen(this);
    }

    @Override
    public void removed() {
        super.removed();
        map.release();
    }

    private static boolean ready(Entry e) {
        return e.status() == StrikeControlBlockEntity.OK && e.kind() >= 0;
    }

    private void send(int action, int a, int b) {
        CataclysmNetwork.CHANNEL.sendToServer(new StrikeControlActionPacket(menu.pos, action, a, b, new int[0]));
    }

    private void typedTarget() {
        try {
            setTarget(Integer.parseInt(boxX.getValue()), Integer.parseInt(boxZ.getValue()));
        } catch (NumberFormatException ignored) {
        }
    }

    private void setTarget(int x, int z) {
        send(StrikeControlActionPacket.TARGET, x, z);
        boxX.setValue(String.valueOf(x));
        boxZ.setValue(String.valueOf(z));
    }

    private void fire() {
        int[] sel = selectedReady().stream().mapToInt(Integer::intValue).toArray();
        CataclysmNetwork.CHANNEL.sendToServer(new StrikeControlActionPacket(menu.pos, StrikeControlActionPacket.FIRE, 0, 0, sel));
    }

    private List<Integer> selectedReady() {
        List<Integer> out = new ArrayList<>();
        for (int i : selected) if (i < st().entries.size() && ready(st().entries.get(i))) out.add(i);
        if (!st().salvo && out.size() > 1) out = out.subList(0, 1);
        return out;
    }

    /** Keeps the selection sensible when the state changes: in SINGLE mode exactly one, preferably a loaded one. */
    private void refreshSelection() {
        selected.removeIf(i -> i >= st().entries.size());
        if (!st().salvo) {
            if (selected.size() > 1) {
                int first = selected.first();
                selected.clear();
                selected.add(first);
            }
            if (selected.isEmpty()) for (int i = 0; i < st().entries.size(); i++) if (ready(st().entries.get(i))) {
                selected.add(i);
                break;
            }
        }
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        map.tick();
        if (seenVersion != menu.version) {
            seenVersion = menu.version;
            refreshSelection();
        }
        boolean sal = st().salvo;
        single.setMessage(Component.literal(sal ? "SINGLE" : "> SINGLE <"));
        salvo.setMessage(Component.literal(sal ? "> SALVO <" : "SALVO"));
        all.visible = none.visible = sal;
        int n = selectedReady().size();
        launch.active = st().hasTarget && n > 0;
        launch.setMessage(Component.literal(sal ? "FIRE SALVO (" + n + ")" : "LAUNCH"));
        int maxScroll = Math.max(0, st().entries.size() - ROWS);
        scroll = Math.max(0, Math.min(scroll, maxScroll));
    }

    // ------------------------------------------------------------------ drawing

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mx, int my) {
        int x = leftPos, y = topPos;
        g.fill(x, y, x + imageWidth, y + imageHeight, 0xFF2B2F33);
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + imageHeight - 1, 0xFF3A3F44);
        for (int i = 0; i < imageWidth - 2; i += 8) g.fill(x + 1 + i, y + imageHeight - 4, x + 5 + i, y + imageHeight - 1, 0xFFE0B020);
        map.draw(g, x + MAP_X, y + MAP_Y);
        drawOverlay(g, x + MAP_X, y + MAP_Y, mx, my);
        // launcher list well
        int lx = x + PX, ly = y + LIST_Y;
        g.fill(lx - 1, ly - 1, lx + PW + 1, ly + ROW * ROWS + 1, 0xFF15181A);
        g.fill(lx, ly, lx + PW, ly + ROW * ROWS, 0xFF24282B);
        List<Entry> es = st().entries;
        if (es.isEmpty()) {
            g.drawString(font, "No launchers linked.", lx + 4, ly + 6, 0xFFB0B0B0, false);
            g.drawString(font, "Crouch + right-click a launcher", lx + 4, ly + 22, 0xFF8A9096, false);
            g.drawString(font, "or launch pad with a Link, then", lx + 4, ly + 33, 0xFF8A9096, false);
            g.drawString(font, "crouch + right-click this console.", lx + 4, ly + 44, 0xFF8A9096, false);
        }
        for (int r = 0; r < ROWS; r++) {
            int i = r + scroll;
            if (i >= es.size()) break;
            Entry e = es.get(i);
            int ry = ly + r * ROW;
            boolean sel = selected.contains(i);
            boolean hover = mx >= lx && mx < lx + PW && my >= ry && my < ry + ROW;
            if (sel) g.fill(lx, ry, lx + PW, ry + ROW, 0x55FFC830);
            else if (hover) g.fill(lx, ry, lx + PW, ry + ROW, 0x22FFFFFF);
            // salvo check box / single radio
            int bx = lx + 3, by = ry + 3;
            g.fill(bx, by, bx + 9, by + 9, 0xFF8A8F94);
            g.fill(bx + 1, by + 1, bx + 8, by + 8, 0xFF15181A);
            if (sel) g.fill(bx + 2, by + 2, bx + 7, by + 7, 0xFFFFC830);
            String name = e.kind() >= 0 ? MissileItem.spec(e.kind()).name() : "Empty";
            int col = e.status() != StrikeControlBlockEntity.OK ? 0xFF7A7F84 : e.kind() < 0 ? 0xFFA0A4A8
                    : MissileItem.nuclear(e.kind()) ? 0xFFFFD84A : 0xFFFFFFFF;
            g.drawString(font, (i + 1) + "  " + name, lx + 16, ry + 4, col, false);
            String right;
            if (e.status() != StrikeControlBlockEntity.OK) right = "NO CONTACT";
            else if (st().hasTarget) {
                double dx = st().targetX + 0.5 - (e.pos().getX() + 0.5), dz = st().targetZ + 0.5 - (e.pos().getZ() + 0.5);
                int d = (int) Math.sqrt(dx * dx + dz * dz);
                right = d > st().range ? "OUT OF RANGE" : d + " m";
            } else right = e.pad() ? "PAD" : "LAUNCHER";
            int rw = font.width(right);
            g.drawString(font, right, lx + PW - 16 - rw, ry + 4, right.startsWith("OUT") || right.startsWith("NO") ? 0xFFFF7060 : 0xFF9AA0A6, false);
            // unlink
            int ux = lx + PW - 12;
            boolean overX = mx >= ux && mx < ux + 10 && my >= ry + 2 && my < ry + 12;
            g.drawString(font, "x", ux + 2, ry + 3, overX ? 0xFFFF5040 : 0xFF707478, false);
        }
        if (es.size() > ROWS) {
            int h = ROW * ROWS, bar = Math.max(10, h * ROWS / es.size());
            int by = ly + (h - bar) * scroll / Math.max(1, es.size() - ROWS);
            g.fill(lx + PW - 2, by, lx + PW, by + bar, 0xFF8A8F94);
        }
    }

    private void drawOverlay(GuiGraphics g, int ox, int oy, int mx, int my) {
        List<Entry> es = st().entries;
        g.enableScissor(ox, oy, ox + MAP, oy + MAP);
        double cxs = map.screenX(ox, menu.pos.getX() + 0.5), czs = map.screenZ(oy, menu.pos.getZ() + 0.5);
        // the selected launchers' impacts, as the server will compute them
        List<Integer> sel = selectedReady();
        if (st().hasTarget && !sel.isEmpty()) {
            int smallest = Integer.MAX_VALUE;
            for (int i : sel) smallest = Math.min(smallest, MissileItem.blastRadius(es.get(i).kind()));
            int[][] aim = sel.size() == 1 ? new int[][]{{st().targetX, st().targetZ}}
                    : StrikeControlBlockEntity.salvoPattern(st().targetX, st().targetZ, sel.size(), StrikeControlBlockEntity.salvoSpacing(smallest));
            for (int k = 0; k < sel.size(); k++) {
                Entry e = es.get(sel.get(k));
                double ax = map.screenX(ox, aim[k][0] + 0.5), az = map.screenZ(oy, aim[k][1] + 0.5);
                double lx = map.screenX(ox, e.pos().getX() + 0.5), lz = map.screenZ(oy, e.pos().getZ() + 0.5);
                TargetMap.line(g, lx, lz, ax, az, 0x90FFFFFF);
                boolean nuke = MissileItem.nuclear(e.kind());
                TargetMap.ring(g, ax, az, Math.max(2, MissileItem.blastRadius(e.kind()) * map.ppb()), nuke ? 0xC0FFD020 : 0xC0FF3030);
            }
            if (sel.size() == 1) {
                Entry e = es.get(sel.get(0));
                TargetMap.ring(g, map.screenX(ox, e.pos().getX() + 0.5), map.screenZ(oy, e.pos().getZ() + 0.5), st().range * map.ppb(), 0x70FF5040);
            }
        }
        // launchers
        for (int i = 0; i < es.size(); i++) {
            Entry e = es.get(i);
            int lx = (int) map.screenX(ox, e.pos().getX() + 0.5), lz = (int) map.screenZ(oy, e.pos().getZ() + 0.5);
            int c = selected.contains(i) ? 0xFFFFC830 : e.status() != StrikeControlBlockEntity.OK ? 0xFF606468 : 0xFFC8CCD0;
            int r = e.pad() ? 3 : 2;
            g.fill(lx - r - 1, lz - r - 1, lx + r + 1, lz + r + 1, 0xFF000000);
            g.fill(lx - r, lz - r, lx + r, lz + r, c);
        }
        // the console itself
        g.fill((int) cxs - 3, (int) czs - 3, (int) cxs + 4, (int) czs + 4, 0xFF000000);
        g.fill((int) cxs - 2, (int) czs - 2, (int) cxs + 3, (int) czs + 3, 0xFF40C8FF);
        // target
        if (st().hasTarget) {
            int tx = (int) map.screenX(ox, st().targetX + 0.5), tz = (int) map.screenZ(oy, st().targetZ + 0.5);
            g.fill(tx - 6, tz, tx + 7, tz + 1, 0xFFFF2020);
            g.fill(tx, tz - 6, tx + 1, tz + 7, 0xFFFF2020);
        }
        g.disableScissor();
        if (mx >= ox && my >= oy && mx < ox + MAP && my < oy + MAP) {
            int[] w = map.toWorld(mx - ox, my - oy);
            g.fill(mx - 4, my, mx + 5, my + 1, 0x80FFFFFF);
            g.fill(mx, my - 4, mx + 1, my + 5, 0x80FFFFFF);
            g.drawString(font, w[0] + ", " + w[1], ox + 3, oy + MAP - 11, 0xFFFFFFFF, true);
        }
        g.drawString(font, "1 px = " + map.scale() + (map.scale() == 1 ? " block" : " blocks") + "  (scroll: zoom, right-drag: pan)", ox + 3, oy + 3, 0xFFE0E0E0, true);
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {
        g.drawString(font, "STRIKE CONTROL", PX, 8, 0xFFFFD040, false);
        String tgt = st().hasTarget ? "Target  " + st().targetX + ", " + st().targetZ : "No target: click the map";
        g.drawString(font, tgt, PX, 42, st().hasTarget ? 0xFF80FF80 : 0xFFFF9070, false);
        g.drawString(font, "LINKED (" + st().entries.size() + ")", PX, 75, 0xFF9AA0A6, false);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        renderBackground(g);
        super.render(g, mx, my, partial);
        renderTooltip(g, mx, my);
    }

    // ------------------------------------------------------------------ input

    private boolean overMap(double mx, double my) {
        return mx >= leftPos + MAP_X && my >= topPos + MAP_Y && mx < leftPos + MAP_X + MAP && my < topPos + MAP_Y + MAP;
    }

    private int rowAt(double mx, double my) {
        int lx = leftPos + PX, ly = topPos + LIST_Y;
        if (mx < lx || mx >= lx + PW || my < ly || my >= ly + ROW * ROWS) return -1;
        int i = (int) ((my - ly) / ROW) + scroll;
        return i < st().entries.size() ? i : -1;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && overMap(mx, my)) {
            int[] w = map.toWorld(mx - leftPos - MAP_X, my - topPos - MAP_Y);
            setTarget(w[0], w[1]);
            return true;
        }
        int row = rowAt(mx, my);
        if (button == 0 && row >= 0) {
            if (mx >= leftPos + PX + PW - 12) {
                send(StrikeControlActionPacket.UNLINK, row, 0);
                selected.clear();
                return true;
            }
            if (st().salvo) {
                if (!selected.remove(row)) selected.add(row);
            } else {
                selected.clear();
                selected.add(row);
            }
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (button == 1 && overMap(mx, my)) {
            map.drag(dx, dy);
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (overMap(mx, my)) {
            map.scroll(delta);
            return true;
        }
        if (rowAt(mx, my) >= 0 || (mx >= leftPos + PX && mx < leftPos + PX + PW && my >= topPos + LIST_Y && my < topPos + LIST_Y + ROW * ROWS)) {
            scroll -= (int) Math.signum(delta);
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if ((boxX.isFocused() || boxZ.isFocused()) && key != 256) {
            if (key == 257 || key == 335) {
                typedTarget();
                return true;
            }
            return getFocused() != null && getFocused().keyPressed(key, scan, mods);
        }
        return super.keyPressed(key, scan, mods);
    }

    /** For the self test: select every loaded launcher except the strategic nuke. */
    public void testSelectAll() {
        for (int i = 0; i < st().entries.size(); i++) {
            Entry e = st().entries.get(i);
            if (ready(e) && e.kind() != MissileItem.NUCLEAR) selected.add(i);
        }
    }

    /** For the self test: the console position this screen controls. */
    public BlockPos consolePos() {
        return menu.pos;
    }
}
