package com.d4v1dx.cataclysm.client.fps;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.item.PistolItem;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraftforge.client.event.RenderHandEvent;
import org.joml.Matrix3f;
import org.joml.Matrix4f;

/**
 * Replaces the vanilla first-person hand with the animated rig while a pistol is held in the main hand.
 * Rig space is metres with the weapon pointing along +Z; it is turned 180 degrees to face Minecraft's -Z view axis.
 */
public final class FpsRenderer {
    public static final ResourceLocation PISTOL_RIG = CataclysmMod.id("fps/pistol.fpsr");
    public static final ResourceLocation[] PISTOL_TEX = {CataclysmMod.id("textures/fps/pistol_arms.png"), CataclysmMod.id("textures/fps/pistol_gun.png")};
    private static final ResourceLocation FLASH = CataclysmMod.id("textures/fps/muzzle_flash.png");
    // framing of the rig in front of the camera (view space, blocks)
    public static float OFFSET_X = 0.05f, OFFSET_Y = -0.145f, OFFSET_Z = 0.07f;
    /** world-space muzzle position of the view model, updated every rendered frame */
    public static net.minecraft.world.phys.Vec3 lastMuzzleWorld;

    private FpsRenderer() {
    }

    public static void onRenderHand(RenderHandEvent event) {
        if (event.getHand() != InteractionHand.MAIN_HAND || !(event.getItemStack().getItem() instanceof PistolItem)) return;
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return;
        FpsRig rig = FpsRig.get(PISTOL_RIG);
        if (rig == null) return; // fall back to vanilla rendering
        event.setCanceled(true);

        float pt = event.getPartialTick();
        float[] pose = FpsAnimator.INSTANCE.update(rig, mc.player);
        GunMotion.INSTANCE.update(mc.player, pt, com.d4v1dx.cataclysm.client.GunClient.aiming(), FpsAnimator.INSTANCE.busyReloading());
        GunMotion.INSTANCE.modifyPose(pose, rig, com.d4v1dx.cataclysm.client.GunClient.slideLocked());
        rig.skin(pose);

        PoseStack ps = event.getPoseStack();
        ps.pushPose();
        GunMotion.INSTANCE.apply(ps, rig, mc.player, pt);
        ps.translate(OFFSET_X, OFFSET_Y, OFFSET_Z);
        ps.mulPose(Axis.YP.rotationDegrees(180f));
        PoseStack.Pose last = ps.last();
        Matrix4f m = last.pose();
        Matrix3f nm = last.normal();
        MultiBufferSource buffers = event.getMultiBufferSource();
        int light = event.getPackedLight();
        for (int mesh = 0; mesh < rig.meshes; mesh++) {
            VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(PISTOL_TEX[Math.min(rig.texSlot[mesh], PISTOL_TEX.length - 1)]));
            emit(vc, m, nm, rig.skinPos[mesh], rig.skinNor[mesh], rig.uv[mesh], rig.idx[mesh], light);
        }
        if (rig.muzzleMesh >= 0) {
            float[] sp0 = rig.skinPos[rig.muzzleMesh];
            int mv = rig.muzzleVert;
            org.joml.Vector4f vp = new org.joml.Vector4f(sp0[mv * 3], sp0[mv * 3 + 1], sp0[mv * 3 + 2] + 0.04f, 1f);
            m.transform(vp);
            // the hand is drawn with its own field of view: move the point so it lands on the same screen spot in the world
            double fs = Math.tan(Math.toRadians(com.d4v1dx.cataclysm.client.ClientEvents.worldFov) * 0.5)
                    / Math.tan(Math.toRadians(com.d4v1dx.cataclysm.client.ClientEvents.handFov) * 0.5);
            vp.x *= (float) fs;
            vp.y *= (float) fs;
            net.minecraft.client.Camera cam = mc.gameRenderer.getMainCamera();
            org.joml.Vector3f look = cam.getLookVector(), up = cam.getUpVector(), left = cam.getLeftVector();
            // view space: +x right, +y up, -z forward
            lastMuzzleWorld = cam.getPosition()
                    .add(-left.x() * vp.x(), -left.y() * vp.x(), -left.z() * vp.x())
                    .add(up.x() * vp.y(), up.y() * vp.y(), up.z() * vp.y())
                    .add(-look.x() * vp.z(), -look.y() * vp.z(), -look.z() * vp.z());
        }
        float flash = FpsAnimator.INSTANCE.flash();
        if (flash > 0.02f && rig.muzzleMesh >= 0) {
            float[] sp = rig.skinPos[rig.muzzleMesh];
            int v = rig.muzzleVert;
            float x = sp[v * 3], y = sp[v * 3 + 1], z = sp[v * 3 + 2] + 0.07f;
            float s = 0.085f * (0.75f + flash * 0.5f);
            VertexConsumer vc = buffers.getBuffer(RenderType.eyes(FLASH));
            float a = Math.min(1f, flash * 1.4f);
            // two crossed quads around the muzzle so the flash reads from the camera's angle
            flashQuad(vc, m, nm, x, y, z, s, a, true);
            flashQuad(vc, m, nm, x, y, z + s * 0.8f, s * 1.5f, a * 0.8f, false);
        }
        ps.popPose();
    }

    private static void flashQuad(VertexConsumer vc, Matrix4f m, Matrix3f nm, float x, float y, float z, float s, float a, boolean facing) {
        if (facing) {
            v(vc, m, nm, x - s, y - s, z, 0, 1, a);
            v(vc, m, nm, x - s, y + s, z, 0, 0, a);
            v(vc, m, nm, x + s, y + s, z, 1, 0, a);
            v(vc, m, nm, x + s, y - s, z, 1, 1, a);
        } else {
            v(vc, m, nm, x, y - s, z - s, 0, 1, a);
            v(vc, m, nm, x, y + s, z - s, 0, 0, a);
            v(vc, m, nm, x, y + s, z + s, 1, 0, a);
            v(vc, m, nm, x, y - s, z + s, 1, 1, a);
        }
    }

    private static void v(VertexConsumer vc, Matrix4f m, Matrix3f nm, float x, float y, float z, float u, float vv, float a) {
        vc.vertex(m, x, y, z).color(a, a, a, a).uv(u, vv).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(0xF000F0).normal(nm, 0, 0, 1).endVertex();
    }

    /** Triangles are written as degenerate quads (the entity render types draw quads). */
    static void emit(VertexConsumer vc, Matrix4f m, Matrix3f nm, float[] p, float[] n, float[] uv, int[] idx, int light) {
        for (int i = 0; i + 2 < idx.length; i += 3) {
            int a = idx[i], b = idx[i + 1], c = idx[i + 2];
            vert(vc, m, nm, p, n, uv, a, light);
            vert(vc, m, nm, p, n, uv, b, light);
            vert(vc, m, nm, p, n, uv, c, light);
            vert(vc, m, nm, p, n, uv, c, light);
        }
    }

    private static void vert(VertexConsumer vc, Matrix4f m, Matrix3f nm, float[] p, float[] n, float[] uv, int i, int light) {
        vc.vertex(m, p[i * 3], p[i * 3 + 1], p[i * 3 + 2]).color(1f, 1f, 1f, 1f).uv(uv[i * 2], uv[i * 2 + 1])
                .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(nm, n[i * 3], n[i * 3 + 1], n[i * 3 + 2]).endVertex();
    }
}
