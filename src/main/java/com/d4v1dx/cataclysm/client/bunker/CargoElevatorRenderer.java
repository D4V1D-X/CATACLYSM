package com.d4v1dx.cataclysm.client.bunker;

import com.d4v1dx.cataclysm.entity.CargoElevatorEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/** The elevator car: a 3x3 tread-plate deck with hazard-striped edges and four guide posts. */
public class CargoElevatorRenderer extends EntityRenderer<CargoElevatorEntity> {
    private static final ResourceLocation DECK = new ResourceLocation("cataclysmx", "block/tread_plate");
    private static final ResourceLocation EDGE = new ResourceLocation("cataclysmx", "block/hazard_block");
    private static final ResourceLocation POST = new ResourceLocation("cataclysmx", "block/elevator_rail_side");

    public CargoElevatorRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 0f;
    }

    @Override
    public void render(CargoElevatorEntity e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        var atlas = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS);
        TextureAtlasSprite deck = atlas.apply(DECK), edge = atlas.apply(EDGE), post = atlas.apply(POST);
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS));
        // light from just above the deck (the car itself sits inside the floor line)
        int lt = LevelRenderer.getLightColor(e.level(), BlockPos.containing(e.getX(), e.getY() + 1, e.getZ()));
        Matrix4f m = pose.last().pose();
        Matrix3f n = pose.last().normal();
        float h = CargoElevatorEntity.HEIGHT;
        // deck top: one tread-plate tile per block
        for (int i = -1; i <= 1; i++) for (int j = -1; j <= 1; j++) {
            float x0 = i - 0.5f, z0 = j - 0.5f;
            quad(vc, m, n, 0, 1, 0, lt, x0, h, z0, deck.getU0(), deck.getV0(), x0, h, z0 + 1, deck.getU0(), deck.getV1(),
                    x0 + 1, h, z0 + 1, deck.getU1(), deck.getV1(), x0 + 1, h, z0, deck.getU1(), deck.getV0());
            quad(vc, m, n, 0, -1, 0, lt, x0, 0, z0 + 1, deck.getU0(), deck.getV0(), x0, 0, z0, deck.getU0(), deck.getV1(),
                    x0 + 1, 0, z0, deck.getU1(), deck.getV1(), x0 + 1, 0, z0 + 1, deck.getU1(), deck.getV0());
        }
        // hazard-striped edges
        float vh = edge.getV0() + (edge.getV1() - edge.getV0()) * h;
        for (int i = -1; i <= 1; i++) {
            float a = i - 0.5f, b = a + 1;
            quad(vc, m, n, 0, 0, -1, lt, b, 0, -1.5f, edge.getU0(), vh, a, 0, -1.5f, edge.getU1(), vh, a, h, -1.5f, edge.getU1(), edge.getV0(), b, h, -1.5f, edge.getU0(), edge.getV0());
            quad(vc, m, n, 0, 0, 1, lt, a, 0, 1.5f, edge.getU0(), vh, b, 0, 1.5f, edge.getU1(), vh, b, h, 1.5f, edge.getU1(), edge.getV0(), a, h, 1.5f, edge.getU0(), edge.getV0());
            quad(vc, m, n, -1, 0, 0, lt, -1.5f, 0, a, edge.getU0(), vh, -1.5f, 0, b, edge.getU1(), vh, -1.5f, h, b, edge.getU1(), edge.getV0(), -1.5f, h, a, edge.getU0(), edge.getV0());
            quad(vc, m, n, 1, 0, 0, lt, 1.5f, 0, b, edge.getU0(), vh, 1.5f, 0, a, edge.getU1(), vh, 1.5f, h, a, edge.getU1(), edge.getV0(), 1.5f, h, b, edge.getU0(), edge.getV0());
        }
        // four corner guide posts
        for (int cx = -1; cx <= 1; cx += 2) for (int cz = -1; cz <= 1; cz += 2) {
            float px = cx * 1.38f, pz = cz * 1.38f, r = 0.12f, top = h + 1.1f;
            postBox(vc, m, n, lt, px - r, h, pz - r, px + r, top, pz + r, post);
        }
        super.render(e, yaw, partial, pose, buffers, light);
    }

    private static void postBox(VertexConsumer vc, Matrix4f m, Matrix3f n, int lt, float x0, float y0, float z0, float x1, float y1, float z1, TextureAtlasSprite s) {
        float u0 = s.getU0(), u1 = s.getU0() + (s.getU1() - s.getU0()) * 0.25f, v0 = s.getV0(), v1 = s.getV1();
        quad(vc, m, n, 0, 0, -1, lt, x1, y0, z0, u0, v1, x0, y0, z0, u1, v1, x0, y1, z0, u1, v0, x1, y1, z0, u0, v0);
        quad(vc, m, n, 0, 0, 1, lt, x0, y0, z1, u0, v1, x1, y0, z1, u1, v1, x1, y1, z1, u1, v0, x0, y1, z1, u0, v0);
        quad(vc, m, n, -1, 0, 0, lt, x0, y0, z0, u0, v1, x0, y0, z1, u1, v1, x0, y1, z1, u1, v0, x0, y1, z0, u0, v0);
        quad(vc, m, n, 1, 0, 0, lt, x1, y0, z1, u0, v1, x1, y0, z0, u1, v1, x1, y1, z0, u1, v0, x1, y1, z1, u0, v0);
        quad(vc, m, n, 0, 1, 0, lt, x0, y1, z0, u0, v0, x0, y1, z1, u0, v1, x1, y1, z1, u1, v1, x1, y1, z0, u1, v0);
    }

    private static void quad(VertexConsumer vc, Matrix4f m, Matrix3f n, float nx, float ny, float nz, int light,
                             float ax, float ay, float az, float au, float av, float bx, float by, float bz, float bu, float bv,
                             float cx, float cy, float cz, float cu, float cv, float dx, float dy, float dz, float du, float dv) {
        v(vc, m, n, ax, ay, az, au, av, nx, ny, nz, light);
        v(vc, m, n, bx, by, bz, bu, bv, nx, ny, nz, light);
        v(vc, m, n, cx, cy, cz, cu, cv, nx, ny, nz, light);
        v(vc, m, n, dx, dy, dz, du, dv, nx, ny, nz, light);
    }

    private static void v(VertexConsumer vc, Matrix4f m, Matrix3f n, float x, float y, float z, float u, float vv, float nx, float ny, float nz, int light) {
        vc.vertex(m, x, y, z).color(255, 255, 255, 255).uv(u, vv).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(n, nx, ny, nz).endVertex();
    }

    @Override
    public ResourceLocation getTextureLocation(CargoElevatorEntity e) {
        return InventoryMenu.BLOCK_ATLAS;
    }
}
