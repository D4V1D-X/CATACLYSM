package com.d4v1dx.cataclysm.client.missile;

import com.d4v1dx.cataclysm.block.MissileLauncherBlockEntity;
import com.d4v1dx.cataclysm.item.MissileItem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.world.item.ItemStack;

/** The loaded missile standing on the launcher or on the launch pad's deflector. */
public class LauncherRenderer<T extends MissileLauncherBlockEntity> implements BlockEntityRenderer<T> {
    public LauncherRenderer(BlockEntityRendererProvider.Context ctx) {
    }

    @Override
    public void render(T be, float partial, PoseStack ps, MultiBufferSource buffers, int light, int overlay) {
        ItemStack st = be.missile();
        if (st.isEmpty() || !(st.getItem() instanceof MissileItem mi)) return;
        ps.pushPose();
        ps.translate(0.5, be.padTop(), 0.5);
        MissileModel.draw(ps, buffers, light, mi.kind);
        ps.popPose();
    }

    @Override
    public boolean shouldRenderOffScreen(T be) {
        return true;
    }

    @Override
    public int getViewDistance() {
        return 192;
    }
}
