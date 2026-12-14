package com.d4v1dx.cataclysm.client.machine;

import com.d4v1dx.cataclysm.machine.FuelAssemblyBlock;
import com.d4v1dx.cataclysm.machine.LargeReactorBlockEntity;
import com.d4v1dx.cataclysm.machine.MachineBlock;
import com.d4v1dx.cataclysm.registry.NuclearRegistry;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.joml.Matrix4f;

/**
 * Cherenkov glow of the large reactor's pool: nested shells of additive blue light filling the flooded core, brighter
 * columns round every glowing fuel assembly, breathing slowly. Seen through Reactor Glass it lights the whole vessel.
 */
public class LargeReactorRenderer implements BlockEntityRenderer<LargeReactorBlockEntity> {
    public LargeReactorRenderer(BlockEntityRendererProvider.Context ctx) {
    }

    @Override
    public boolean shouldRenderOffScreen(LargeReactorBlockEntity be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 96;
    }

    @Override
    public void render(LargeReactorBlockEntity be, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        Level level = be.getLevel();
        BlockState st = be.getBlockState();
        if (level == null || !st.hasProperty(MachineBlock.ACTIVE) || !st.getValue(MachineBlock.ACTIVE)) return;
        Direction facing = st.getValue(MachineBlock.FACING);
        BlockPos c = LargeReactorBlockEntity.centre(be.getBlockPos(), facing);
        // how hard it runs: the number of glowing assemblies
        int lit = 0;
        boolean[] asm = new boolean[27];
        for (int i = 0; i < 27; i++) {
            BlockState s = level.getBlockState(c.offset(i % 3 - 1, i / 9 - 1, (i / 3) % 3 - 1));
            if (s.is(NuclearRegistry.FUEL_ASSEMBLY.get()) && s.getValue(FuelAssemblyBlock.ACTIVE)) {
                asm[i] = true;
                lit++;
            }
        }
        if (lit == 0) return;
        float t = (level.getGameTime() + partial) * 0.05f;
        float breathe = 0.85f + 0.15f * (float) Math.sin(t * 1.7) * (float) Math.sin(t * 0.63 + 1.1);
        float k = Math.min(1f, 0.35f + lit * 0.08f) * breathe;

        VertexConsumer vc = buffers.getBuffer(RenderType.lightning());
        pose.pushPose();
        BlockPos o = be.getBlockPos();
        pose.translate(c.getX() - o.getX(), c.getY() - o.getY(), c.getZ() - o.getZ());
        Matrix4f m = pose.last().pose();
        // the pool: shells from the walls inward, each faint, adding up to a soft volume that is brightest inside
        float[] inset = {0.02f, 0.3f, 0.6f, 0.9f};
        for (int i = 0; i < inset.length; i++) {
            float h = 1.5f - inset[i];
            box(vc, m, -h, -h, -h, h, h, h, 0.10f, 0.45f, 1.0f, 0.10f * k);
        }
        // round each glowing assembly: a tight bright column
        for (int i = 0; i < 27; i++) {
            if (!asm[i]) continue;
            float x = i % 3 - 1, y = i / 9 - 1, z = (i / 3) % 3 - 1;
            for (float r : new float[]{0.62f, 0.45f}) box(vc, m, x - r, y - 0.5f, z - r, x + r, y + 0.5f, z + r, 0.35f, 0.75f, 1.0f, 0.14f * k);
        }
        pose.popPose();
    }

    private static void box(VertexConsumer vc, Matrix4f m, float x0, float y0, float z0, float x1, float y1, float z1, float r, float g, float b, float a) {
        // all six faces, both windings (the lightning render type has no culling to rely on)
        quad(vc, m, x0, y0, z0, x1, y0, z0, x1, y1, z0, x0, y1, z0, r, g, b, a);
        quad(vc, m, x0, y0, z1, x0, y1, z1, x1, y1, z1, x1, y0, z1, r, g, b, a);
        quad(vc, m, x0, y0, z0, x0, y1, z0, x0, y1, z1, x0, y0, z1, r, g, b, a);
        quad(vc, m, x1, y0, z0, x1, y0, z1, x1, y1, z1, x1, y1, z0, r, g, b, a);
        quad(vc, m, x0, y1, z0, x1, y1, z0, x1, y1, z1, x0, y1, z1, r, g, b, a);
        quad(vc, m, x0, y0, z0, x0, y0, z1, x1, y0, z1, x1, y0, z0, r, g, b, a);
    }

    private static void quad(VertexConsumer vc, Matrix4f m, float ax, float ay, float az, float bx, float by, float bz, float cx, float cy, float cz,
                             float dx, float dy, float dz, float r, float g, float b, float a) {
        vc.vertex(m, ax, ay, az).color(r, g, b, a).endVertex();
        vc.vertex(m, bx, by, bz).color(r, g, b, a).endVertex();
        vc.vertex(m, cx, cy, cz).color(r, g, b, a).endVertex();
        vc.vertex(m, dx, dy, dz).color(r, g, b, a).endVertex();
        vc.vertex(m, dx, dy, dz).color(r, g, b, a).endVertex();
        vc.vertex(m, cx, cy, cz).color(r, g, b, a).endVertex();
        vc.vertex(m, bx, by, bz).color(r, g, b, a).endVertex();
        vc.vertex(m, ax, ay, az).color(r, g, b, a).endVertex();
    }
}
