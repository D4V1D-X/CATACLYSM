package com.d4v1dx.cataclysm.client.missile;

import com.d4v1dx.cataclysm.entity.MissileEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;

/** Draws the missile exactly on its computed flight path, nose along the direction of travel. */
public class MissileRenderer extends EntityRenderer<MissileEntity> {
    public MissileRenderer(EntityRendererProvider.Context ctx) {
        super(ctx);
        shadowRadius = 0f;
    }

    @Override
    public void render(MissileEntity e, float yaw, float partial, PoseStack ps, MultiBufferSource buffers, int light) {
        float age = e.age(partial);
        Vec3 p = e.posAt(age);
        double ex = Mth.lerp(partial, e.xo, e.getX()), ey = Mth.lerp(partial, e.yo, e.getY()), ez = Mth.lerp(partial, e.zo, e.getZ());
        ps.pushPose();
        ps.translate(p.x - ex, p.y - ey, p.z - ez);
        if (age < MissileEntity.IGNITION) {
            // the whole stack shudders as the engine lights
            float k = age / MissileEntity.IGNITION;
            ps.translate(Mth.sin(age * 7.3f) * 0.012f * k, 0, Mth.cos(age * 6.1f) * 0.012f * k);
        }
        Vec3 d = e.dirAt(age);
        ps.mulPose(new Quaternionf().rotationTo(0f, 1f, 0f, (float) d.x, (float) d.y, (float) d.z));
        ps.mulPose(new Quaternionf().rotationY(e.rollAt(age))); // the roll program after lift-off
        int lit = age > MissileEntity.IGNITION - 10 ? Math.max(light, LightTexture.pack(13, 15)) : light;
        MissileModel.draw(ps, buffers, lit, e.kind());
        ps.popPose();
        super.render(e, yaw, partial, ps, buffers, light);
    }

    @Override
    public ResourceLocation getTextureLocation(MissileEntity e) {
        return MissileModel.TEXTURE;
    }
}
