package com.d4v1dx.cataclysm.client.fps;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.renderer.BlockEntityWithoutLevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraftforge.client.extensions.common.IClientItemExtensions;

/**
 * Renders the real 3D pistol mesh everywhere except first person (inventory icon, third person, dropped, item frames)
 * and makes players hold it two-handed in an aiming pose.
 */
public final class GunClientExtensions implements IClientItemExtensions {
    public static final GunClientExtensions INSTANCE = new GunClientExtensions();
    private BlockEntityWithoutLevelRenderer renderer;

    @Override
    public BlockEntityWithoutLevelRenderer getCustomRenderer() {
        if (renderer == null) {
            Minecraft mc = Minecraft.getInstance();
            renderer = new Bewlr(mc);
        }
        return renderer;
    }

    @Override
    public HumanoidModel.ArmPose getArmPose(LivingEntity entity, InteractionHand hand, ItemStack stack) {
        return HumanoidModel.ArmPose.CROSSBOW_HOLD;
    }

    private static final class Bewlr extends BlockEntityWithoutLevelRenderer {
        private float[][] pos, nor;
        private int[] meshes;
        private boolean built;

        Bewlr(Minecraft mc) {
            super(mc.getBlockEntityRenderDispatcher(), mc.getEntityModels());
        }

        /** Gun meshes posed by the first idle frame, centred, turned barrel-right and scaled into a unit block. */
        private void build() {
            built = true;
            FpsRig rig = FpsRig.get(FpsRenderer.PISTOL_RIG);
            if (rig == null) return;
            FpsRig.Clip idle = rig.clip("Idle");
            float[] pose = new float[rig.joints * 12];
            rig.sample(idle, 0f, false, pose);
            rig.skin(pose);
            int count = 0;
            for (int m = 0; m < rig.meshes; m++) if (rig.texSlot[m] != 0) count++;
            meshes = new int[count];
            pos = new float[count][];
            nor = new float[count][];
            float minX = 1e9f, minY = 1e9f, minZ = 1e9f, maxX = -1e9f, maxY = -1e9f, maxZ = -1e9f;
            int k = 0;
            for (int m = 0; m < rig.meshes; m++) {
                if (rig.texSlot[m] == 0) continue;
                meshes[k] = m;
                pos[k] = rig.skinPos[m].clone();
                nor[k] = rig.skinNor[m].clone();
                float[] p = pos[k];
                for (int v = 0; v < p.length; v += 3) {
                    minX = Math.min(minX, p[v]); maxX = Math.max(maxX, p[v]);
                    minY = Math.min(minY, p[v + 1]); maxY = Math.max(maxY, p[v + 1]);
                    minZ = Math.min(minZ, p[v + 2]); maxZ = Math.max(maxZ, p[v + 2]);
                }
                k++;
            }
            float cx = (minX + maxX) / 2, cy = (minY + maxY) / 2, cz = (minZ + maxZ) / 2;
            float ext = Math.max(maxX - minX, Math.max(maxY - minY, maxZ - minZ));
            float s = 0.95f / ext;
            for (int i = 0; i < count; i++) {
                float[] p = pos[i], n = nor[i];
                for (int v = 0; v < p.length; v += 3) {
                    float x = p[v] - cx, y = p[v + 1] - cy, z = p[v + 2] - cz;
                    // barrel (+Z) -> +X, keep Y up
                    p[v] = z * s;
                    p[v + 1] = y * s;
                    p[v + 2] = -x * s;
                    float nx = n[v], nz = n[v + 2];
                    n[v] = nz;
                    n[v + 2] = -nx;
                }
            }
            this.pos = pos;
        }

        @Override
        public void renderByItem(ItemStack stack, ItemDisplayContext ctx, PoseStack ps, MultiBufferSource buffers, int light, int overlay) {
            if (!built) build();
            if (pos == null) return;
            FpsRig rig = FpsRig.get(FpsRenderer.PISTOL_RIG);
            ps.pushPose();
            ps.translate(0.5, 0.5, 0.5);
            PoseStack.Pose last = ps.last();
            for (int i = 0; i < meshes.length; i++) {
                int m = meshes[i];
                VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(FpsRenderer.PISTOL_TEX[1]));
                FpsRenderer.emit(vc, last.pose(), last.normal(), pos[i], nor[i], rig.uv[m], rig.idx[m], light);
            }
            ps.popPose();
        }
    }
}
