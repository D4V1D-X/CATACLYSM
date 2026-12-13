package com.d4v1dx.cataclysm.client.bunker;

import com.d4v1dx.cataclysm.block.SiloBlastDoorBlock;
import com.d4v1dx.cataclysm.block.SiloBlastDoorBlockEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * Draws the two leaves of a silo blast door. Each leaf (3.5 x 7 blocks, one block thick) is hinged along the bottom
 * of its outer edge and swings up to stand on end beside the opening.
 */
public class SiloBlastDoorRenderer implements BlockEntityRenderer<SiloBlastDoorBlockEntity> {
    private static final ResourceLocation LEAF = new ResourceLocation("cataclysmx", "block/silo_blast_door_leaf");
    private static final ResourceLocation EDGE = new ResourceLocation("cataclysmx", "block/silo_blast_door_edge");
    private static final ResourceLocation UNDER = new ResourceLocation("cataclysmx", "block/silo_blast_door_under");
    private static final ResourceLocation RAM = new ResourceLocation("cataclysmx", "block/door_ram");
    private static final ResourceLocation ROD = new ResourceLocation("cataclysmx", "block/door_rod");

    public SiloBlastDoorRenderer(BlockEntityRendererProvider.Context ctx) {
    }

    @Override
    public boolean shouldRenderOffScreen(SiloBlastDoorBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 160;
    }

    @Override
    public void render(SiloBlastDoorBlockEntity be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        var atlas = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS);
        TextureAtlasSprite leaf = atlas.apply(LEAF), edge = atlas.apply(EDGE), under = atlas.apply(UNDER);
        float t = be.prevProgress + (be.progress - be.prevProgress) * partial;
        float e = t * t * t * (t * (t * 6f - 15f) + 10f); // smootherstep: the leaves ease off their seals and settle
        float angle = 92f * e;
        int lt = be.getLevel() == null ? light : LevelRenderer.getLightColor(be.getLevel(), be.getBlockPos().above());
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS));
        int H = SiloBlastDoorBlock.HALF;
        float w = H + 0.5f, len = 2 * H + 1;

        // west leaf: hinge on the bottom of its outer (-x) edge, swings up and over to the west
        pose.pushPose();
        pose.translate(-H, 0, -H);
        pose.mulPose(Axis.ZP.rotationDegrees(angle));
        box(pose, vc, 0, 0, 0, w, 1, len, leaf, edge, under, false, lt, overlay);
        pose.popPose();
        // east leaf, mirrored
        pose.pushPose();
        pose.translate(H + 1, 0, -H);
        pose.mulPose(Axis.ZN.rotationDegrees(angle));
        box(pose, vc, -w, 0, 0, 0, 1, len, leaf, edge, under, true, lt, overlay);
        pose.popPose();
        // hydraulic rams: two under each leaf, pushing it up from below the hinge
        TextureAtlasSprite ram = atlas.apply(RAM), rod = atlas.apply(ROD);
        double a = Math.toRadians(angle);
        for (int side = -1; side <= 1; side += 2) {
            float hx = side < 0 ? -H : H + 1;                       // hinge line
            float bx = hx + side * 0.55f, by = -0.9f;               // ram base, down in the frame beside the hinge
            float L = 1.9f;                                          // where it meets the leaf
            float ex = hx - side * (float) (L * Math.cos(a)), ey = (float) (L * Math.sin(a)) - 0.05f;
            for (float z : new float[]{-H + 1.5f, H - 0.5f}) ram(pose, vc, bx, by, ex, ey, z, ram, rod, lt, overlay);
        }
    }

    /** A two-stage ram from (bx,by) to (ex,ey) in the door's cross-section, at depth z. */
    private static void ram(PoseStack pose, VertexConsumer vc, float bx, float by, float ex, float ey, float z,
                            TextureAtlasSprite cyl, TextureAtlasSprite rod, int light, int overlay) {
        float dx = ex - bx, dy = ey - by, len = (float) Math.sqrt(dx * dx + dy * dy);
        pose.pushPose();
        pose.translate(bx, by, z);
        pose.mulPose(Axis.ZP.rotation((float) Math.atan2(dy, dx)));
        float c = Math.min(len, 1.1f);
        box(pose, vc, 0, -0.16f, -0.16f, c, 0.16f, 0.16f, cyl, cyl, cyl, false, light, overlay);
        box(pose, vc, c - 0.05f, -0.08f, -0.08f, len, 0.08f, 0.08f, rod, rod, rod, false, light, overlay);
        pose.popPose();
    }

    private static void box(PoseStack pose, VertexConsumer vc, float x0, float y0, float z0, float x1, float y1, float z1,
                            TextureAtlasSprite top, TextureAtlasSprite side, TextureAtlasSprite bot, boolean mirror, int light, int overlay) {
        Matrix4f m = pose.last().pose();
        Matrix3f n = pose.last().normal();
        float u0 = top.getU0(), u1 = top.getU1(), v0 = top.getV0(), v1 = top.getV1();
        float ua = mirror ? u1 : u0, ub = mirror ? u0 : u1;
        // top: the painted face (hazard stripes on the meeting edge)
        quad(vc, m, n, 0, 1, 0, light, overlay,
                x0, y1, z0, ua, v0,
                x0, y1, z1, ua, v1,
                x1, y1, z1, ub, v1,
                x1, y1, z0, ub, v0);
        float su0 = side.getU0(), su1 = side.getU1(), sv0 = side.getV0(), sv1 = side.getV1();
        float svh = sv0 + (sv1 - sv0) * 0.5f; // a slab of steel: half the texture height for a 1-block side
        // bottom
        float bu0 = mirror ? bot.getU1() : bot.getU0(), bu1 = mirror ? bot.getU0() : bot.getU1();
        quad(vc, m, n, 0, -1, 0, light, overlay,
                x0, y0, z1, bu0, bot.getV1(), x0, y0, z0, bu0, bot.getV0(), x1, y0, z0, bu1, bot.getV0(), x1, y0, z1, bu1, bot.getV1());
        // north / south ends
        quad(vc, m, n, 0, 0, -1, light, overlay,
                x1, y0, z0, su0, sv1, x0, y0, z0, su1, sv1, x0, y1, z0, su1, svh, x1, y1, z0, su0, svh);
        quad(vc, m, n, 0, 0, 1, light, overlay,
                x0, y0, z1, su0, sv1, x1, y0, z1, su1, sv1, x1, y1, z1, su1, svh, x0, y1, z1, su0, svh);
        // west / east edges
        quad(vc, m, n, -1, 0, 0, light, overlay,
                x0, y0, z0, su0, sv1, x0, y0, z1, su1, sv1, x0, y1, z1, su1, svh, x0, y1, z0, su0, svh);
        quad(vc, m, n, 1, 0, 0, light, overlay,
                x1, y0, z1, su0, sv1, x1, y0, z0, su1, sv1, x1, y1, z0, su1, svh, x1, y1, z1, su0, svh);
    }

    private static void quad(VertexConsumer vc, Matrix4f m, Matrix3f n, float nx, float ny, float nz, int light, int overlay,
                             float ax, float ay, float az, float au, float av, float bx, float by, float bz, float bu, float bv,
                             float cx, float cy, float cz, float cu, float cv, float dx, float dy, float dz, float du, float dv) {
        v(vc, m, n, ax, ay, az, au, av, nx, ny, nz, light, overlay);
        v(vc, m, n, bx, by, bz, bu, bv, nx, ny, nz, light, overlay);
        v(vc, m, n, cx, cy, cz, cu, cv, nx, ny, nz, light, overlay);
        v(vc, m, n, dx, dy, dz, du, dv, nx, ny, nz, light, overlay);
    }

    private static void v(VertexConsumer vc, Matrix4f m, Matrix3f n, float x, float y, float z, float u, float vv,
                          float nx, float ny, float nz, int light, int overlay) {
        vc.vertex(m, x, y, z).color(255, 255, 255, 255).uv(u, vv).overlayCoords(overlay).uv2(light).normal(n, nx, ny, nz).endVertex();
    }
}
