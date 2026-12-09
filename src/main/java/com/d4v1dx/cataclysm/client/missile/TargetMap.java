package com.d4v1dx.cataclysm.client.missile;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.MapColor;

/**
 * Live top-down terrain map for targeting (shaded like a Minecraft map, from the chunks your client has loaded).
 * Scroll to zoom out to a few kilometres, drag with the right mouse button to pan.
 */
public final class TargetMap {
    public static final int TEX = 128;
    private static final int[] SCALES = {1, 2, 4, 8, 16, 32};
    public final int size;
    private final BlockPos home;
    private final String id;
    private DynamicTexture texture;
    private ResourceLocation texId;
    private int scaleIdx = 2;
    private double panX, panZ;
    private boolean dirty = true;
    private int timer;

    public TargetMap(BlockPos home, int size, String id) {
        this.home = home;
        this.size = size;
        this.id = id;
    }

    public void init() {
        if (texture == null) {
            texture = new DynamicTexture(TEX, TEX, false);
            texId = Minecraft.getInstance().getTextureManager().register(id, texture);
        }
        dirty = true;
    }

    public void release() {
        if (texId != null) Minecraft.getInstance().getTextureManager().release(texId);
        texId = null;
        texture = null;
    }

    public void tick() {
        if (++timer % 40 == 0) dirty = true;
    }

    public int scale() {
        return SCALES[scaleIdx];
    }

    public double centerX() {
        return home.getX() + 0.5 + panX;
    }

    public double centerZ() {
        return home.getZ() + 0.5 + panZ;
    }

    /** Screen pixels per block. */
    public double ppb() {
        return size / (double) (TEX * scale());
    }

    public double screenX(int ox, double wx) {
        return ox + size / 2.0 + (wx - centerX()) * ppb();
    }

    public double screenZ(int oy, double wz) {
        return oy + size / 2.0 + (wz - centerZ()) * ppb();
    }

    public int[] toWorld(double px, double py) {
        double bpp = TEX * scale() / (double) size;
        return new int[]{Mth.floor(centerX() + (px - size / 2.0) * bpp), Mth.floor(centerZ() + (py - size / 2.0) * bpp)};
    }

    public void scroll(double delta) {
        scaleIdx = Mth.clamp(scaleIdx - (int) Math.signum(delta), 0, SCALES.length - 1);
        dirty = true;
    }

    public void drag(double dx, double dy) {
        double bpp = TEX * scale() / (double) size;
        panX -= dx * bpp;
        panZ -= dy * bpp;
        dirty = true;
    }

    public void draw(GuiGraphics g, int ox, int oy) {
        if (dirty) rebuild();
        g.fill(ox - 2, oy - 2, ox + size + 2, oy + size + 2, 0xFF111315);
        if (texId != null) g.blit(texId, ox, oy, size, size, 0f, 0f, TEX, TEX, TEX, TEX);
    }

    public static void ring(GuiGraphics g, double cx, double cy, double r, int color) {
        int n = (int) Mth.clamp(r * 2, 24, 240);
        for (int i = 0; i < n; i++) {
            double a = i * Math.PI * 2 / n;
            int px = (int) (cx + Math.cos(a) * r), py = (int) (cy + Math.sin(a) * r);
            g.fill(px, py, px + 1, py + 1, color);
        }
    }

    public static void line(GuiGraphics g, double x0, double y0, double x1, double y1, int color) {
        int steps = (int) Mth.clamp(Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0)) / 3, 2, 200);
        for (int i = 0; i <= steps; i++) {
            double t = i / (double) steps;
            int px = (int) (x0 + (x1 - x0) * t), py = (int) (y0 + (y1 - y0) * t);
            g.fill(px, py, px + 1, py + 1, color);
        }
    }

    private void rebuild() {
        dirty = false;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || texture == null) return;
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
                    int r = Math.min(255, (int) (((col >> 16) & 255) * shade)), gg = Math.min(255, (int) (((col >> 8) & 255) * shade)),
                            b = Math.min(255, (int) ((col & 255) * shade));
                    argb = 0xFF000000 | r << 16 | gg << 8 | b;
                }
                int abgr = (argb & 0xFF00FF00) | ((argb >> 16) & 0xFF) | ((argb & 0xFF) << 16); // NativeImage is ABGR
                img.setPixelRGBA(px, pz, abgr);
            }
        }
        texture.upload();
    }
}
