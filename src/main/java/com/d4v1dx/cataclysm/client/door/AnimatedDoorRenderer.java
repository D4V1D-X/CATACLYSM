package com.d4v1dx.cataclysm.client.door;

import com.d4v1dx.cataclysm.door.AnimatedDoorBlock;
import com.d4v1dx.cataclysm.door.AnimatedDoorBlockEntity;
import com.d4v1dx.cataclysm.door.DoorType;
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
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * Draws an animated door's frame and its moving parts in the door's own frame of reference (x along the wall to the
 * right, y up, z out of the front), so one set of geometry serves every facing:
 * <ul>
 * <li>vault: a round cog pulls straight out of its frame, then rolls aside along the wall, turning as it goes;</li>
 * <li>sliding blast door: two leaves part and slide into the wall;</li>
 * <li>hatch: a round lid swings up on its hinge.</li>
 * </ul>
 */
public class AnimatedDoorRenderer implements BlockEntityRenderer<AnimatedDoorBlockEntity> {
    private static ResourceLocation tex(String n) {
        return new ResourceLocation("cataclysmx", "block/" + n);
    }

    private static final ResourceLocation FRAME = tex("door_frame"), VAULT_FACE = tex("vault_door_face"), VAULT_RIM = tex("vault_door_rim"),
            LEAF = tex("blast_door_leaf"), LEAF_EDGE = tex("blast_door_edge"), HATCH_LID = tex("hatch_lid"), HATCH_FRAME = tex("hatch_frame"),
            DARK = tex("door_recess");

    public AnimatedDoorRenderer(BlockEntityRendererProvider.Context ctx) {
    }

    @Override
    public boolean shouldRenderOffScreen(AnimatedDoorBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 128;
    }

    private static float ease(float t) {
        t = Math.max(0, Math.min(1, t));
        return t * t * (3f - 2f * t);
    }

    @Override
    public void render(AnimatedDoorBlockEntity be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (!(be.getBlockState().getBlock() instanceof AnimatedDoorBlock block)) return;
        var atlas = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS);
        Direction facing = be.getBlockState().getValue(AnimatedDoorBlock.FACING);
        float t = be.prevProgress + (be.progress - be.prevProgress) * partial;
        int lt = be.getLevel() == null ? light : LevelRenderer.getLightColor(be.getLevel(), be.getBlockPos().relative(facing).above());
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS));
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
        pose.translate(-0.5, 0, -0.5);
        Draw d = new Draw(pose, vc, lt, overlay);
        switch (block.type) {
            case VAULT -> vault(d, atlas, t);
            case SLIDING -> sliding(d, atlas, t);
            case HATCH -> hatch(d, atlas, t);
        }
        pose.popPose();
    }

    // ---------------------------------------------------------------- vault cog door

    private void vault(Draw d, java.util.function.Function<ResourceLocation, TextureAtlasSprite> atlas, float t) {
        TextureAtlasSprite frame = atlas.apply(FRAME), face = atlas.apply(VAULT_FACE), rim = atlas.apply(VAULT_RIM);
        DoorType ty = DoorType.VAULT;
        // the square frame round a 3x3 opening, cell by cell
        for (int a = ty.aMin; a <= ty.aMax; a++) for (int b = ty.bMin; b <= ty.bMax; b++)
            if (!ty.inOpening(a, b)) d.box(a, b, 0, a + 1, b + 1, 1, frame, frame, frame);
        // motion: out of the frame (0..0.3), then rolling aside to the left (0.3..1)
        float pull = ease(t / 0.3f), roll = ease((t - 0.3f) / 0.7f);
        float R = 2.15f;
        float dist = 4.6f * roll;
        d.pose.pushPose();
        d.pose.translate(0.5f - dist, 2.5f, 0.5f + 0.95f * pull);
        d.pose.mulPose(Axis.ZP.rotation(dist / R)); // rolls along the wall like a wheel
        cog(d, R, 0.62f, face, rim);
        d.pose.popPose();
    }

    /** A round cog door: two faces and a toothed rim, centred on the origin, facing +z. */
    private static void cog(Draw d, float R, float thick, TextureAtlasSprite face, TextureAtlasSprite rim) {
        int n = 72;
        float[] xs = new float[n + 1], ys = new float[n + 1];
        for (int i = 0; i <= n; i++) {
            double a = i * Math.PI * 2 / n;
            float r = R + ((i / 3) % 2 == 0 ? 0.16f : 0f); // teeth
            xs[i] = (float) Math.cos(a) * r;
            ys[i] = (float) Math.sin(a) * r;
        }
        float zf = thick * 0.5f, zb = -thick * 0.5f;
        float span = 2 * (R + 0.16f);
        for (int i = 0; i < n; i++) {
            float u0 = 0.5f + xs[i] / span, v0 = 0.5f - ys[i] / span, u1 = 0.5f + xs[i + 1] / span, v1 = 0.5f - ys[i + 1] / span;
            // front and back fans (as degenerate quads)
            d.quad(0, 0, zf, xs[i], ys[i], zf, xs[i + 1], ys[i + 1], zf, 0, 0, zf, 0, 0, 1, face, 0.5f, 0.5f, u0, v0, u1, v1, 0.5f, 0.5f);
            d.quad(0, 0, zb, xs[i + 1], ys[i + 1], zb, xs[i], ys[i], zb, 0, 0, zb, 0, 0, -1, face, 0.5f, 0.5f, u1, v1, u0, v0, 0.5f, 0.5f);
            // rim
            float nx = (xs[i] + xs[i + 1]) * 0.5f, ny = (ys[i] + ys[i + 1]) * 0.5f, nl = (float) Math.sqrt(nx * nx + ny * ny);
            d.quad(xs[i], ys[i], zb, xs[i + 1], ys[i + 1], zb, xs[i + 1], ys[i + 1], zf, xs[i], ys[i], zf, nx / nl, ny / nl, 0, rim,
                    0, 0, 1, 1);
        }
    }

    // ---------------------------------------------------------------- sliding blast door

    private void sliding(Draw d, java.util.function.Function<ResourceLocation, TextureAtlasSprite> atlas, float t) {
        TextureAtlasSprite frame = atlas.apply(FRAME), leaf = atlas.apply(LEAF), edge = atlas.apply(LEAF_EDGE);
        DoorType ty = DoorType.SLIDING;
        float w = (ty.aMax - ty.aMin + 1) * 0.5f, h = ty.bMax - ty.bMin + 1;
        float x0 = ty.aMin, mid = x0 + w;
        // lintel and jambs just outside the doorway
        for (int b = 0; b <= ty.bMax; b++) {
            d.box(x0 - 0.25f, b, -0.1f, x0, b + 1, 1.1f, frame, frame, frame);
            d.box(ty.aMax + 1, b, -0.1f, ty.aMax + 1.25f, b + 1, 1.1f, frame, frame, frame);
        }
        for (int a = ty.aMin; a <= ty.aMax; a++) d.box(a, h, -0.1f, a + 1, h + 0.25f, 1.1f, frame, frame, frame);
        float s = ease(t) * w;
        d.leaf(x0 - s, 0, 0.2f, mid - s, h, 0.8f, leaf, edge, false);
        d.leaf(mid + s, 0, 0.2f, mid + w + s, h, 0.8f, leaf, edge, true);
    }

    // ---------------------------------------------------------------- floor hatch

    private void hatch(Draw d, java.util.function.Function<ResourceLocation, TextureAtlasSprite> atlas, float t) {
        TextureAtlasSprite frame = atlas.apply(HATCH_FRAME), lid = atlas.apply(HATCH_LID), rim = atlas.apply(VAULT_RIM), dark = atlas.apply(DARK);
        // a 3x3 steel collar with a round shaft down the middle
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
            if (a == 0 && b == 0) continue;
            d.box(a, 0, b, a + 1, 1, b + 1, frame, frame, frame);
        }
        for (float[] w : new float[][]{{0, 0, 1, 0.02f}, {0, 0.98f, 1, 1}, {0, 0, 0.02f, 1}, {0.98f, 0, 1, 1}})
            d.box(w[0], 0.02f, w[1], w[2], 0.98f, w[3], dark, dark, dark);
        // the lid: hinged along the back edge of the collar (z = -0.9), swinging up and over
        float ang = 112f * ease(t);
        d.pose.pushPose();
        d.pose.translate(0.5f, 1.0f, -0.9f);
        d.pose.mulPose(Axis.XN.rotationDegrees(ang));
        d.pose.translate(0f, 0f, 1.4f);
        d.pose.mulPose(Axis.XN.rotationDegrees(90));
        cog(d, 1.3f, 0.22f, lid, rim);
        d.pose.popPose();
    }

    // ---------------------------------------------------------------- drawing

    static final class Draw {
        final PoseStack pose;
        final VertexConsumer vc;
        final int light, overlay;

        Draw(PoseStack pose, VertexConsumer vc, int light, int overlay) {
            this.pose = pose;
            this.vc = vc;
            this.light = light;
            this.overlay = overlay;
        }

        /** A box with one sprite stretched over each face (keep boxes about one block). */
        void box(float x0, float y0, float z0, float x1, float y1, float z1, TextureAtlasSprite side, TextureAtlasSprite top, TextureAtlasSprite front) {
            quad(x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, 0, 1, 0, top, 0, 0, 1, 1);
            quad(x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1, 0, -1, 0, top, 0, 0, 1, 1);
            quad(x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, 0, 0, -1, front, 0, 0, 1, 1);
            quad(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, 0, 0, 1, front, 0, 0, 1, 1);
            quad(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, -1, 0, 0, side, 0, 0, 1, 1);
            quad(x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, 1, 0, 0, side, 0, 0, 1, 1);
        }

        /** A door leaf: front and back tiled one texture per block, plain edges. */
        void leaf(float x0, float y0, float z0, float x1, float y1, float z1, TextureAtlasSprite face, TextureAtlasSprite edge, boolean mirror) {
            for (float x = x0; x < x1 - 1e-3f; x += 1f) for (float y = y0; y < y1 - 1e-3f; y += 1f) {
                float xe = Math.min(x1, x + 1f), ye = Math.min(y1, y + 1f);
                float uw = xe - x, vh = ye - y;
                float ua = mirror ? 1 - 0 : 0, ub = mirror ? 1 - uw : uw;
                quad(x, y, z1, xe, y, z1, xe, ye, z1, x, ye, z1, 0, 0, 1, face, ua, vh, ub, 0);
                quad(xe, y, z0, x, y, z0, x, ye, z0, xe, ye, z0, 0, 0, -1, face, ub, vh, ua, 0);
            }
            quad(x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, 0, 1, 0, edge, 0, 0, 1, 1);
            quad(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, -1, 0, 0, edge, 0, 0, 1, 1);
            quad(x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, 1, 0, 0, edge, 0, 0, 1, 1);
        }

        /** Quad with uv given as a rectangle (u0,v0)-(u1,v1) in 0..1 sprite space. */
        void quad(float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz, float dx, float dy, float dz,
                  float nx, float ny, float nz, TextureAtlasSprite s, float u0, float v0, float u1, float v1) {
            quad(ax, ay, az, bx, by, bz, cx, cy, cz, dx, dy, dz, nx, ny, nz, s, u0, v1, u1, v1, u1, v0, u0, v0);
        }

        void quad(float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz, float dx, float dy, float dz,
                  float nx, float ny, float nz, TextureAtlasSprite s, float au, float av, float bu, float bv, float cu, float cv, float du, float dv) {
            Matrix4f m = pose.last().pose();
            Matrix3f n = pose.last().normal();
            v(m, n, ax, ay, az, s.getU(au * 16), s.getV(av * 16), nx, ny, nz);
            v(m, n, bx, by, bz, s.getU(bu * 16), s.getV(bv * 16), nx, ny, nz);
            v(m, n, cx, cy, cz, s.getU(cu * 16), s.getV(cv * 16), nx, ny, nz);
            v(m, n, dx, dy, dz, s.getU(du * 16), s.getV(dv * 16), nx, ny, nz);
        }

        private void v(Matrix4f m, Matrix3f n, float x, float y, float z, float u, float vv, float nx, float ny, float nz) {
            vc.vertex(m, x, y, z).color(255, 255, 255, 255).uv(u, vv).overlayCoords(overlay).uv2(light).normal(n, nx, ny, nz).endVertex();
        }
    }
}
