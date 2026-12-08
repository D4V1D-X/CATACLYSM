package com.d4v1dx.cataclysm.client.swat;

import com.d4v1dx.cataclysm.entity.SwatEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.HumanoidMobRenderer;
import net.minecraft.resources.ResourceLocation;

/** SWAT officer: player-shaped, in black tactical kit, the pistol held low or raised two-handed when aiming. */
public class SwatRenderer extends HumanoidMobRenderer<SwatEntity, HumanoidModel<SwatEntity>> {
    private static final ResourceLocation SKIN = new ResourceLocation("cataclysmx", "textures/entity/swat.png");

    public SwatRenderer(EntityRendererProvider.Context ctx) {
        super(ctx, new HumanoidModel<>(ctx.bakeLayer(ModelLayers.PLAYER)), 0.5f);
    }

    @Override
    public void render(SwatEntity e, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
        HumanoidModel<SwatEntity> m = getModel();
        m.rightArmPose = e.aiming() ? HumanoidModel.ArmPose.BOW_AND_ARROW : HumanoidModel.ArmPose.ITEM;
        m.leftArmPose = HumanoidModel.ArmPose.EMPTY;
        super.render(e, yaw, partial, pose, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(SwatEntity e) {
        return SKIN;
    }
}
