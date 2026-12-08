package com.d4v1dx.cataclysm.client.missile;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.config.CataclysmConfig;
import com.d4v1dx.cataclysm.item.MissileItem;
import com.d4v1dx.cataclysm.menu.MissileLauncherMenu;
import com.d4v1dx.cataclysm.network.CataclysmNetwork;
import com.d4v1dx.cataclysm.network.MissileTargetPacket;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

/**
 * Launcher console: a live top-down terrain map around the launcher (shaded like a Minecraft map, from the chunks your
 * client has loaded). Click the map to set the target; scroll to zoom out to a few kilometres; drag with the right mouse
 * button to pan; or type exact coordinates. Load the missile in the slot, then give the launcher a redstone signal.
 */
public class MissileLauncherScreen extends AbstractContainerScreen<MissileLauncherMenu> {
    private static final int MAP = 200, TEX = 128, MAP_X = 8, MAP_Y = 8;
    private static final int[] SCALES = {1, 2, 4, 8, 16, 32};
    private DynamicTexture texture;
    private ResourceLocation texId;
    private int scaleIdx = 1;
    private double panX, panZ;
    private boolean dirty = true;
    private int rebuildTimer;
    private EditBox boxX, boxZ;

    public MissileLauncherScreen(MissileLauncherMenu menu, Inventory inv, Component title) {
        super(menu, inv, title);
        imageWidth = 392;
        imageHeight = 214;
        inventoryLabelX = MissileLauncherMenu.INV_X;
        inventoryLabelY = MissileLauncherMenu.INV_Y - 11;
        titleLabelX = MissileLauncherMenu.INV_X;
        titleLabelY = 8;
    }

    @Override
    protected void init() {
        super.init();
        texture = new DynamicTexture(TEX, TEX, false);
        texId = Minecraft.getInstance().getTextureManager().register("cataclysmx_launcher_map", texture);
        int bx = leftPos + MissileLauncherMenu.INV_X, by = topPos + 82;
        boxX = new EditBox(font, bx, by, 58, 16, Component.literal("X"));
        boxZ = new EditBox(font, bx + 62, by, 58, 16, Component.literal("Z"));
        boxX.setHint(Component.literal("X"));
        boxZ.setHint(Component.literal("Z"));
        boxX.setFilter(s -> s.matches("-?\\d{0,7}"));
        boxZ.setFilter(s -> s.matches("-?\\d{0,7}"));
        addRenderableWidget(boxX);
        addRenderableWidget(boxZ);
        addRenderableWidget(Button.builder(Component.literal("SET"), b -> {
            try {
                sendTarget(Integer.parseInt(boxX.getValue()), Integer.parseInt(boxZ.getValue()));
            } catch (NumberFormatException ignored) {
            }
        }).bounds(bx + 124, by, 38, 16).build());
        dirty = true;
    }

    @Override
    public void removed() {
        super.removed();
        if (texId != null) Minecraft.getInstance().getTextureManager().release(texId);
    }

    private int scale() {
        return SCALES[scaleIdx];
    }

    private double centerX() {
        return menu.pos.getX() + 0.5 + panX;
    }

    private double centerZ() {
        return menu.pos.getZ() + 0.5 + panZ;
    }

    private void rebuild() {
        dirty = false;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        NativeImage img = texture.getPixels();
        if (img == null) return;
        int s = scale();
        double cx = centerX(), cz = centerZ();
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int[] prevH = new int[TEX];
        for (int pz = 0; pz < TEX; pz++) {
            for (int px = 0; px < TEX; px++) {
                int wx = Mth.floor(cx + (px - TEX / 2 + 0.5) * s), wz = Mth.floor(cz + (pz - TEX / 2 + 0.5) * s);
                int argb;
                if (!level.hasChunk(wx >> 4, wz >> 4)) {
                    boolean grid = ((wx >> 4) + (wz >> 4) & 1) == 0;
                    argb = grid ? 0xFF1C2024 : 0xFF181B1F;
                    prevH[px] = Integer.MIN_VALUE;
                } else {
                    int h = level.getHeight(Heightmap.Types.WORLD_SURFACE, wx, wz) - 1;
                    m.set(wx, h, wz);
                    BlockState st = level.getBlockState(m);
                    MapColor mc = st.getMapColor(level, m);
                    int col = mc == MapColor.NONE ? 0x202020 : mc.col;
                    float shade;
                    if (!st.getFluidState().isEmpty()) {
                        int depth = 0;
                        while (depth < 12 && !level.getBlockState(m.move(0, -1, 0)).getFluidState().isEmpty()) depth++;
                        shade = 1.05f - depth * 0.04f;
                    } else {
                        int ph = prevH[px] == Integer.MIN_VALUE ? h : prevH[px];
                        shade = h > ph ? 1.12f : h < ph ? 0.82f : 1f;
                    }
                    prevH[px] = h;
                    int r = Math.min(255, (int) (((col >> 16) & 255) * shade)), g = Math.min(255, (int) (((col >> 8) & 255) * shade)), b = Math.min(255, (int) ((col & 255) * shade));
                    argb = 0xFF000000 | r << 16 | g << 8 | b;
                }
                // NativeImage is ABGR
                int abgr = (argb & 0xFF00FF00) | ((argb >> 16) & 0xFF) | ((argb & 0xFF) << 16);
                img.setPixelRGBA(px, pz, abgr);
            }
        }
        texture.upload();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        if (++rebuildTimer % 40 == 0) dirty = true;
    }

    @Override
    protected void renderBg(GuiGraphics g, float partial, int mx, int my) {
        if (dirty) rebuild();
        int x = leftPos, y = topPos;
        // console body
        g.fill(x, y, x + imageWidth, y + imageHeight, 0xFF2B2F33);
        g.fill(x + 1, y + 1, x + imageWidth - 1, y + imageHeight - 1, 0xFF3A3F44);
        // hazard stripe
        for (int i = 0; i < imageWidth - 2; i += 8) g.fill(x + 1 + i, y + imageHeight - 5, x + 5 + i, y + imageHeight - 1, 0xFFE0B020);
        // map frame and map
        g.fill(x + MAP_X - 2, y + MAP_Y - 2, x + MAP_X + MAP + 2, y + MAP_Y + MAP + 2, 0xFF111315);
        g.blit(texId, x + MAP_X, y + MAP_Y, MAP, MAP, 0f, 0f, TEX, TEX, TEX, TEX);
        drawOverlay(g, x + MAP_X, y + MAP_Y, mx, my);
        // slot well
        int sx = x + MissileLauncherMenu.SLOT_X - 1, sy = y + MissileLauncherMenu.SLOT_Y - 1;
        g.fill(sx - 1, sy - 1, sx + 19, sy + 19, 0xFF8A8F94);
        g.fill(sx, sy, sx + 18, sy + 18, 0xFF1E2124);
        for (int r = 0; r < 4; r++) for (int c = 0; c < 9; c++) {
            int ix = x + MissileLauncherMenu.INV_X + c * 18 - 1, iy = y + MissileLauncherMenu.INV_Y + (r == 3 ? 58 : r * 18) - 1;
            g.fill(ix, iy, ix + 18, iy + 18, 0xFF24282B);
            g.fill(ix + 1, iy + 1, ix + 17, iy + 17, 0xFF34393D);
        }
    }

    private void drawOverlay(GuiGraphics g, int ox, int oy, int mx, int my) {
        double ppb = MAP / (double) (TEX * scale()); // pixels per block
        // range ring
        int range = CataclysmConfig.getI(CataclysmConfig.COMMON.missileMaxRange);
        double lx = ox + MAP / 2.0 + (menu.pos.getX() + 0.5 - centerX()) * ppb, lz = oy + MAP / 2.0 + (menu.pos.getZ() + 0.5 - centerZ()) * ppb;
        g.enableScissor(ox, oy, ox + MAP, oy + MAP);
        double rr = range * ppb;
        for (int i = 0; i < 180; i++) {
            double a = i * Math.PI / 90;
            int px = (int) (lx + Math.cos(a) * rr), py = (int) (lz + Math.sin(a) * rr);
            g.fill(px, py, px + 1, py + 1, 0xA0FF5040);
        }
        // launcher
        g.fill((int) lx - 3, (int) lz - 3, (int) lx + 3, (int) lz + 3, 0xFF000000);
        g.fill((int) lx - 2, (int) lz - 2, (int) lx + 2, (int) lz + 2, 0xFFFFFFFF);
        // target
        if (menu.hasTarget()) {
            double tx = ox + MAP / 2.0 + (menu.targetX() + 0.5 - centerX()) * ppb, tz = oy + MAP / 2.0 + (menu.targetZ() + 0.5 - centerZ()) * ppb;
            int ix = (int) tx, iz = (int) tz;
            boolean nuke = menu.missile().getItem() instanceof MissileItem mi && mi.kind == MissileItem.NUCLEAR;
            int radius = nuke ? CataclysmConfig.getI(CataclysmConfig.COMMON.nukeBlastRadius) : (int) (CataclysmConfig.getD(CataclysmConfig.COMMON.missilePower) * 1.3);
            double br = Math.max(3, radius * ppb);
            for (int i = 0; i < 120; i++) {
                double a = i * Math.PI / 60;
                int px = (int) (tx + Math.cos(a) * br), py = (int) (tz + Math.sin(a) * br);
                g.fill(px, py, px + 1, py + 1, nuke ? 0xC0FFD020 : 0xC0FF3030);
            }
            g.fill(ix - 6, iz, ix + 7, iz + 1, 0xFFFF2020);
            g.fill(ix, iz - 6, ix + 1, iz + 7, 0xFFFF2020);
            // flight path
            int steps = 40;
            for (int i = 0; i <= steps; i++) {
                double t = i / (double) steps;
                g.fill((int) (lx + (tx - lx) * t), (int) (lz + (tz - lz) * t), (int) (lx + (tx - lx) * t) + 1, (int) (lz + (tz - lz) * t) + 1, 0x90FFFFFF);
            }
        }
        g.disableScissor();
        // hover readout
        if (mx >= ox && my >= oy && mx < ox + MAP && my < oy + MAP) {
            int[] w = mapToWorld(mx - ox, my - oy);
            g.fill(mx - 4, my, mx + 5, my + 1, 0x80FFFFFF);
            g.fill(mx, my - 4, mx + 1, my + 5, 0x80FFFFFF);
            g.drawString(font, w[0] + ", " + w[1], ox + 3, oy + MAP - 11, 0xFFFFFFFF, true);
        }
        g.drawString(font, "1 px = " + scale() + (scale() == 1 ? " block" : " blocks") + "  (scroll to zoom)", ox + 3, oy + 3, 0xFFE0E0E0, true);
    }

    private int[] mapToWorld(double px, double py) {
        double bpp = TEX * scale() / (double) MAP;
        return new int[]{Mth.floor(centerX() + (px - MAP / 2.0) * bpp), Mth.floor(centerZ() + (py - MAP / 2.0) * bpp)};
    }

    @Override
    protected void renderLabels(GuiGraphics g, int mx, int my) {
        int x = MissileLauncherMenu.INV_X;
        g.drawString(font, "MISSILE LAUNCHER", x + 24, 8, 0xFFFFD040, false);
        ItemStack st = menu.missile();
        String loaded = st.isEmpty() ? "No missile loaded" : st.getHoverName().getString();
        g.drawString(font, loaded, x + 24, 20, st.isEmpty() ? 0xFFB0B0B0 : 0xFFFFFFFF, false);
        String tgt = menu.hasTarget() ? "Target " + menu.targetX() + ", " + menu.targetZ() : "No target: click the map";
        g.drawString(font, tgt, x + 24, 32, menu.hasTarget() ? 0xFF80FF80 : 0xFFFF9070, false);
        if (menu.hasTarget()) {
            double dx = menu.targetX() + 0.5 - (menu.pos.getX() + 0.5), dz = menu.targetZ() + 0.5 - (menu.pos.getZ() + 0.5);
            int dist = (int) Math.sqrt(dx * dx + dz * dz);
            int flight = (int) Mth.clamp(70 + dist / 2.6, 90, 1400) + 44;
            g.drawString(font, dist + " blocks · ~" + flight / 20 + " s flight", x, 50, 0xFFD0D0D0, false);
        }
        boolean ready = menu.hasTarget() && !st.isEmpty();
        g.drawString(font, ready ? "READY: power with redstone to launch" : "Load a missile and set a target", x, 64,
                ready ? 0xFFFF5050 : 0xFF9AA0A6, false);
        g.drawString(font, "Coordinates", x, 72 + 0, 0xFF9AA0A6, false);
        g.drawString(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, 0xFFC8C8C8, false);
    }

    @Override
    public void render(GuiGraphics g, int mx, int my, float partial) {
        renderBackground(g);
        super.render(g, mx, my, partial);
        renderTooltip(g, mx, my);
    }

    private boolean overMap(double mx, double my) {
        return mx >= leftPos + MAP_X && my >= topPos + MAP_Y && mx < leftPos + MAP_X + MAP && my < topPos + MAP_Y + MAP;
    }

    @Override
    public boolean mouseClicked(double mx, double my, int button) {
        if (button == 0 && overMap(mx, my)) {
            int[] w = mapToWorld(mx - leftPos - MAP_X, my - topPos - MAP_Y);
            sendTarget(w[0], w[1]);
            return true;
        }
        return super.mouseClicked(mx, my, button);
    }

    @Override
    public boolean mouseDragged(double mx, double my, int button, double dx, double dy) {
        if (button == 1 && overMap(mx, my)) {
            double bpp = TEX * scale() / (double) MAP;
            panX -= dx * bpp;
            panZ -= dy * bpp;
            dirty = true;
            return true;
        }
        return super.mouseDragged(mx, my, button, dx, dy);
    }

    @Override
    public boolean mouseScrolled(double mx, double my, double delta) {
        if (overMap(mx, my)) {
            scaleIdx = Mth.clamp(scaleIdx - (int) Math.signum(delta), 0, SCALES.length - 1);
            dirty = true;
            return true;
        }
        return super.mouseScrolled(mx, my, delta);
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if ((boxX.isFocused() || boxZ.isFocused()) && key != 256) {
            if (key == 257 || key == 335) { // enter
                try {
                    sendTarget(Integer.parseInt(boxX.getValue()), Integer.parseInt(boxZ.getValue()));
                } catch (NumberFormatException ignored) {
                }
                return true;
            }
            return getFocused() != null && getFocused().keyPressed(key, scan, mods);
        }
        return super.keyPressed(key, scan, mods);
    }

    private void sendTarget(int x, int z) {
        CataclysmNetwork.CHANNEL.sendToServer(new MissileTargetPacket(menu.pos, x, z));
        boxX.setValue(String.valueOf(x));
        boxZ.setValue(String.valueOf(z));
    }

    static {
        CataclysmMod.LOGGER.debug("launcher screen loaded");
    }
}
