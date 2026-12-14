package com.d4v1dx.cataclysm.client.door;

import com.d4v1dx.cataclysm.door.AnimatedDoorBlock;
import com.d4v1dx.cataclysm.door.AnimatedDoorBlockEntity;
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

import java.util.function.Function;

/**
 * Draws the animated doors in the door's own frame of reference (x along the wall to the right, y up, z out of the
 * front), so one set of geometry serves every facing.
 * <ul>
 * <li>vault: a toothed cog in a round seat, held by clamping dogs. The dogs let go and the cog turns a little to
 * unlock, a telescoping ram on an overhead gantry pulls it straight out, then the gantry carriage runs along its track
 * and the cog rolls aside, turning as it goes. Amber beacons flash while it moves;</li>
 * <li>sliding blast door: two thick leaves with interlocking teeth, each driven by a hydraulic ram on the header;</li>
 * <li>floor hatch: a heavy lid on a raised collar; the handwheel spins to undog it, then the lid swings up on its
 * hinge, a gas strut following it.</li>
 * </ul>
 */
public class AnimatedDoorRenderer implements BlockEntityRenderer<AnimatedDoorBlockEntity> {
    private static ResourceLocation tex(String n) {
        return new ResourceLocation("cataclysmx", "block/" + n);
    }

    private static final ResourceLocation FRAME = tex("door_frame"), VAULT_FRAME = tex("vault_frame"), VAULT_FACE = tex("vault_door_face"),
            VAULT_RIM = tex("vault_door_rim"), LEAF = tex("blast_door_leaf"), LEAF_EDGE = tex("blast_door_edge"),
            HATCH_LID = tex("hatch_lid"), HATCH_FRAME = tex("hatch_frame"), DARK = tex("door_recess"), RAM = tex("door_ram"),
            ROD = tex("door_rod"), LAMP = tex("door_lamp"), TRACK = tex("door_track");
    private static final int FULL_BRIGHT = 0xF000F0;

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
        Function<ResourceLocation, TextureAtlasSprite> atlas = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS);
        Direction facing = be.getBlockState().getValue(AnimatedDoorBlock.FACING);
        float t = be.prevProgress + (be.progress - be.prevProgress) * partial;
        int lt = be.getLevel() == null ? light : LevelRenderer.getLightColor(be.getLevel(), be.getBlockPos().relative(facing).above());
        boolean moving = be.progress != be.prevProgress;
        long time = be.getLevel() == null ? 0 : be.getLevel().getGameTime();
        boolean blink = moving && (time / 4) % 2 == 0;
        VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(InventoryMenu.BLOCK_ATLAS));
        pose.pushPose();
        pose.translate(0.5, 0, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
        pose.translate(-0.5, 0, -0.5);
        Draw d = new Draw(pose, vc, lt, overlay, atlas);
        Draw lamp = new Draw(pose, vc, blink ? FULL_BRIGHT : lt, overlay, atlas);
        switch (block.type) {
            case VAULT -> vault(d, lamp, t);
            case SLIDING -> sliding(d, lamp, t);
            case HATCH -> hatch(d, lamp, t);
        }
        pose.popPose();
    }

    // ---------------------------------------------------------------- vault cog door

    private static final float VAULT_R = 2.05f, VAULT_TOOTH = 0.2f, VAULT_HOLE = 2.3f, VAULT_THICK = 0.85f;

    private void vault(Draw d, Draw lamp, float t) {
        TextureAtlasSprite frameFace = d.s(VAULT_FRAME), frame = d.s(FRAME), dark = d.s(DARK), rod = d.s(ROD), ram = d.s(RAM),
                track = d.s(TRACK);
        float cx = 0.5f, cy = 2.5f;
        // the 5x5 frame with a round seat: front and back faces, outer sides, the seat's bore
        d.annulusZ(-2, 0, 3, 5, cx, cy, VAULT_HOLE, 1f, true, frameFace);
        d.annulusZ(-2, 0, 3, 5, cx, cy, VAULT_HOLE, 0f, false, frameFace);
        d.tbox(-2, 0, 0, 3, 5, 1, frame, frame, null);
        d.bore(cx, cy, VAULT_HOLE, 0f, 1f, dark);
        // a recessed stop ring at the back of the seat that the door closes against: no daylight round the door
        d.pose.pushPose();
        d.pose.translate(cx, cy, 0f);
        ring(d, VAULT_R - 0.22f, VAULT_HOLE, 0.01f, 0.065f, frame);
        d.pose.popPose();

        // motion: unlock (0..0.12), pull out (0.12..0.35), roll aside (0.35..1)
        float unlock = ease(t / 0.12f), pull = ease((t - 0.12f) / 0.23f), roll = ease((t - 0.35f) / 0.65f);
        float zc = 0.5f + 1.15f * pull;
        float dist = 4.75f * roll;
        float x = cx - dist;
        float spin = -18f * unlock + (float) Math.toDegrees(dist / VAULT_R);

        // clamping dogs on the seat: slide back into the frame to let go
        for (int i = 0; i < 8; i++) {
            float a = (float) Math.toRadians(22.5 + 45 * i);
            float r0 = VAULT_HOLE - 0.42f + 0.4f * unlock, r1 = VAULT_HOLE + 0.18f;
            d.pose.pushPose();
            d.pose.translate(cx, cy, 0f);
            d.pose.mulPose(Axis.ZP.rotation(a));
            d.box(r0, -0.13f, 0.93f, r1, 0.13f, 1.1f, rod, rod, rod);
            d.pose.popPose();
        }

        // the cog
        d.pose.pushPose();
        d.pose.translate(x, cy, zc);
        d.pose.mulPose(Axis.ZP.rotationDegrees(spin));
        cog(d, VAULT_R, VAULT_TOOTH, VAULT_THICK, d.s(VAULT_FACE), d.s(VAULT_RIM), 10);
        // seal flange on the back of the door: fills the seat right out to its wall when closed
        ring(d, VAULT_R - 0.3f, VAULT_HOLE - 0.025f, -VAULT_THICK * 0.5f, -VAULT_THICK * 0.5f + 0.32f, d.s(VAULT_RIM));
        d.pose.popPose();

        // overhead gantry: a track along the wall, a carriage, a hanger and a telescoping ram to the hub
        float trackZ = 2.75f, hang = trackZ - 0.12f, body = hang - 0.4f;
        d.tbox(-5.1f, 5.25f, trackZ - 0.2f, 2.6f, 5.6f, trackZ + 0.2f, track, track, track);
        for (float bx : new float[]{-4.6f, -1.4f, 2.2f}) d.box(bx - 0.12f, 5.3f, 0.95f, bx + 0.12f, 5.5f, trackZ - 0.2f, ram, ram, ram);
        d.box(x - 0.45f, 5.0f, trackZ - 0.3f, x + 0.45f, 5.75f, trackZ + 0.3f, ram, ram, ram); // carriage
        d.box(x - 0.14f, cy - 0.2f, hang, x + 0.14f, 5.0f, trackZ + 0.12f, ram, ram, ram);     // hanger
        d.pose.pushPose();
        d.pose.translate(x, cy, body);
        d.cylinder(0.26f, hang - body, 14, ram, ram);  // ram cylinder on the hanger
        d.pose.popPose();
        float hubFront = zc + VAULT_THICK * 0.5f + 0.12f;
        if (body - hubFront > 0.01f) {
            d.pose.pushPose();
            d.pose.translate(x, cy, hubFront);
            d.cylinder(0.13f, body - hubFront, 12, rod, rod);  // chrome rod out to the hub
            d.pose.popPose();
        }

        // beacons on the frame's top corners
        for (float bx : new float[]{-1.75f, 2.45f}) {
            lamp.box(bx, 5f, 0.35f, bx + 0.3f, 5.35f, 0.65f, lamp.s(LAMP), lamp.s(LAMP), lamp.s(LAMP));
            d.box(bx - 0.04f, 5.35f, 0.31f, bx + 0.34f, 5.42f, 0.69f, ram, ram, ram);
        }
    }

    /** A flat ring round the origin facing +z/-z between radii r0..r1, from z0 to z1, with its inner and outer walls. */
    private static void ring(Draw d, float r0, float r1, float z0, float z1, TextureAtlasSprite s) {
        int n = 64;
        for (int i = 0; i < n; i++) {
            double a0 = i * Math.PI * 2 / n, a1 = (i + 1) * Math.PI * 2 / n;
            float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
            float cm = (float) Math.cos((a0 + a1) / 2), sm = (float) Math.sin((a0 + a1) / 2);
            float u0 = i / (float) n * 4f % 1f, u1 = u0 + 4f / n;
            d.quad(c0 * r0, s0 * r0, z1, c0 * r1, s0 * r1, z1, c1 * r1, s1 * r1, z1, c1 * r0, s1 * r0, z1, 0, 0, 1, s, u0, 0f, u1, 0.25f);
            d.quad(c1 * r0, s1 * r0, z0, c1 * r1, s1 * r1, z0, c0 * r1, s0 * r1, z0, c0 * r0, s0 * r0, z0, 0, 0, -1, s, u0, 0f, u1, 0.25f);
            d.quad(c0 * r1, s0 * r1, z0, c1 * r1, s1 * r1, z0, c1 * r1, s1 * r1, z1, c0 * r1, s0 * r1, z1, cm, sm, 0, s, u0, 0.3f, u1, 0.45f);
            d.quad(c1 * r0, s1 * r0, z0, c0 * r0, s0 * r0, z0, c0 * r0, s0 * r0, z1, c1 * r0, s1 * r0, z1, -cm, -sm, 0, s, u0, 0.3f, u1, 0.45f);
        }
    }

    /** A cog door centred on the origin facing +z: face discs, square teeth round the rim, a raised hub. */
    private static void cog(Draw d, float R, float tooth, float thick, TextureAtlasSprite face, TextureAtlasSprite rim, int teeth) {
        int n = Math.max(48, teeth * 8);
        float zf = thick * 0.5f, zb = -thick * 0.5f;
        float span = R / 0.465f; // the texture's disc has a radius of 0.465 of its width
        float[] xs = new float[n + 1], ys = new float[n + 1];
        for (int i = 0; i <= n; i++) {
            double a = i * Math.PI * 2 / n;
            xs[i] = (float) Math.cos(a) * R;
            ys[i] = (float) Math.sin(a) * R;
        }
        for (int i = 0; i < n; i++) {
            float u0 = 0.5f + xs[i] / span, v0 = 0.5f - ys[i] / span, u1 = 0.5f + xs[i + 1] / span, v1 = 0.5f - ys[i + 1] / span;
            d.quad(0, 0, zf, xs[i], ys[i], zf, xs[i + 1], ys[i + 1], zf, 0, 0, zf, 0, 0, 1, face, 0.5f, 0.5f, u0, v0, u1, v1, 0.5f, 0.5f);
            d.quad(0, 0, zb, xs[i + 1], ys[i + 1], zb, xs[i], ys[i], zb, 0, 0, zb, 0, 0, -1, face, 0.5f, 0.5f, u1, v1, u0, v0, 0.5f, 0.5f);
            float nx = (xs[i] + xs[i + 1]) * 0.5f, ny = (ys[i] + ys[i + 1]) * 0.5f, nl = (float) Math.sqrt(nx * nx + ny * ny);
            d.quad(xs[i], ys[i], zb, xs[i + 1], ys[i + 1], zb, xs[i + 1], ys[i + 1], zf, xs[i], ys[i], zf, nx / nl, ny / nl, 0, rim, 0, 0, 1, 1);
        }
        // teeth: blocks standing on the rim, a little thinner than the door
        for (int k = 0; k < teeth; k++) {
            d.pose.pushPose();
            d.pose.mulPose(Axis.ZP.rotation((float) (k * Math.PI * 2 / teeth)));
            float w = (float) (R * Math.PI / teeth) * 0.42f;
            d.box(R - 0.05f, -w, zb + 0.08f, R + tooth, w, zf - 0.08f, rim, rim, rim);
            d.pose.popPose();
        }
        // hub
        d.pose.pushPose();
        d.pose.translate(0, 0, zf);
        d.cylinder(0.62f, 0.12f, 20, rim, face, 0.5f, 0.5f, 0.62f / span);
        d.pose.popPose();
    }

    // ---------------------------------------------------------------- sliding blast door

    private void sliding(Draw d, Draw lamp, float t) {
        TextureAtlasSprite frame = d.s(FRAME), leaf = d.s(LEAF), edge = d.s(LEAF_EDGE), ram = d.s(RAM), rod = d.s(ROD), track = d.s(TRACK);
        float x0 = -2f, x1 = 3f, mid = 0.5f, h = 4f;
        // jambs, the header that houses the rams, and the floor track
        d.tbox(x0 - 0.4f, 0, -0.15f, x0, h, 1.15f, frame, frame, frame);
        d.tbox(x1, 0, -0.15f, x1 + 0.4f, h, 1.15f, frame, frame, frame);
        d.tbox(-4.9f, h, -0.2f, 5.9f, h + 0.8f, 1.2f, frame, frame, edge);
        d.tbox(-4.9f, 0, 0.1f, 5.9f, 0.05f, 0.9f, track, track, track);
        float s = ease(t) * 2.5f;
        // leaves with interlocking teeth where they meet
        float zl0 = 0.15f, zl1 = 0.85f, tw = 0.16f;
        d.leaf(x0 - s, 0, zl0, mid - tw - s, h, zl1, leaf, edge, false);
        d.leaf(mid + tw + s, 0, zl0, x1 + s, h, zl1, leaf, edge, true);
        for (int k = 0; k < 8; k++) {
            float y0 = k * 0.5f, y1 = y0 + 0.5f;
            if (k % 2 == 1) d.box(mid - tw - s, y0, zl0, mid + tw - s, y1, zl1, edge, edge, edge);
            else d.box(mid - tw + s, y0, zl0, mid + tw + s, y1, zl1, edge, edge, edge);
        }
        // hydraulic rams on the header's face, pushing each leaf by a bracket on its top
        float ry = h + 0.38f, rz = 1.45f;
        for (int side = -1; side <= 1; side += 2) {
            float cylA = side < 0 ? -4.7f : 3.4f, cylB = side < 0 ? -2.4f : 5.7f; // the fixed cylinder
            float bracket = side < 0 ? mid - 0.45f - s : mid + 0.45f + s;
            d.pose.pushPose();
            d.pose.translate(cylA, ry, rz);
            d.pose.mulPose(Axis.YP.rotationDegrees(90));
            d.cylinder(0.22f, cylB - cylA, 14, ram, ram);
            d.pose.popPose();
            float ra = side < 0 ? cylB : bracket, rb = side < 0 ? bracket : cylA;
            if (rb - ra > 0.02f) {
                d.pose.pushPose();
                d.pose.translate(ra, ry, rz);
                d.pose.mulPose(Axis.YP.rotationDegrees(90));
                d.cylinder(0.1f, rb - ra, 10, rod, rod);
                d.pose.popPose();
            }
            // L-shaped bracket from the leaf's top round the header to the rod
            d.box(bracket - 0.14f, h - 0.3f, zl1, bracket + 0.14f, h - 0.05f, rz + 0.12f, ram, ram, ram);
            d.box(bracket - 0.14f, h - 0.3f, rz - 0.12f, bracket + 0.14f, ry + 0.12f, rz + 0.12f, ram, ram, ram);
        }
        // warning lamps on the jambs
        for (float bx : new float[]{x0 - 0.35f, x1 + 0.05f}) lamp.box(bx, h - 0.55f, 1.15f, bx + 0.3f, h - 0.2f, 1.35f, lamp.s(LAMP), lamp.s(LAMP), lamp.s(LAMP));
    }

    // ---------------------------------------------------------------- floor hatch

    private void hatch(Draw d, Draw lamp, float t) {
        TextureAtlasSprite top = d.s(HATCH_FRAME), frame = d.s(FRAME), dark = d.s(DARK), rim = d.s(VAULT_RIM), rod = d.s(ROD), ram = d.s(RAM);
        float cx = 0.5f, cz = 0.5f, hole = 1.2f;
        // 3x3 collar: top face round the bore, the outer sides, the bore down into the shaft
        d.annulusY(-1, -1, 2, 2, cx, cz, hole, 1f, top);
        d.tbox(-1, 0, -1, 2, 1, 2, frame, null, frame);
        d.boreY(cx, cz, hole, 0f, 1f, dark);
        // raised lip round the bore
        d.ringY(cx, cz, hole, hole + 0.16f, 1f, 1.12f, rim);
        // ladder rungs down the shaft wall
        for (float ry : new float[]{0.15f, 0.55f}) d.box(cx - 0.4f, ry, cz - hole + 0.02f, cx + 0.4f, ry + 0.06f, cz - hole + 0.14f, rod, rod, rod);

        // motion: the handwheel spins two turns to undog the lid (0..0.3), then the lid swings up (0.3..1)
        float wheel = 720f * ease(t / 0.3f), ang = 110f * ease((t - 0.3f) / 0.7f);
        float hingeY = 1.12f, hingeZ = cz - 1.45f, lidR = 1.32f, lidT = 0.22f;
        // hinge block and pin
        d.box(cx - 0.75f, 1f, hingeZ - 0.18f, cx + 0.75f, hingeY + 0.12f, hingeZ + 0.14f, frame, frame, frame);
        d.pose.pushPose();
        d.pose.translate(cx - 0.85f, hingeY, hingeZ);
        d.pose.mulPose(Axis.YP.rotationDegrees(90));
        d.cylinder(0.09f, 1.7f, 10, rod, rod);
        d.pose.popPose();

        d.pose.pushPose();
        d.pose.translate(cx, hingeY, hingeZ);
        d.pose.mulPose(Axis.XN.rotationDegrees(ang));
        d.pose.translate(0f, 0f, 1.45f);
        // the lid: a thick disc lying flat, its top face up
        d.pose.pushPose();
        d.pose.mulPose(Axis.XP.rotationDegrees(-90));
        d.pose.translate(0f, 0f, lidT * 0.5f);
        cog(d, lidR, 0f, lidT, d.s(HATCH_LID), rim, 0);
        d.pose.popPose();
        // bracket for the strut on the lid's side
        d.box(lidR - 0.32f, 0.05f, -0.82f, lidR + 0.12f, 0.17f, -0.62f, ram, ram, ram);
        // handwheel on the lid
        d.pose.pushPose();
        d.pose.translate(0f, lidT + 0.03f, 0f);
        d.pose.mulPose(Axis.YP.rotationDegrees(wheel));
        d.box(-0.09f, 0f, -0.09f, 0.09f, 0.2f, 0.09f, rod, rod, rod);  // shaft
        for (int i = 0; i < 16; i++) {
            d.pose.pushPose();
            d.pose.mulPose(Axis.YP.rotation((float) (i * Math.PI / 8)));
            d.box(-0.09f, 0.16f, 0.4f, 0.09f, 0.24f, 0.48f, ram, ram, ram);
            d.pose.popPose();
        }
        for (int i = 0; i < 3; i++) {
            d.pose.pushPose();
            d.pose.mulPose(Axis.YP.rotation((float) (i * Math.PI * 2 / 3)));
            d.box(-0.03f, 0.17f, 0f, 0.03f, 0.22f, 0.42f, ram, ram, ram);
            d.pose.popPose();
        }
        d.pose.popPose();
        d.pose.popPose();

        // gas strut from the collar to the lid's bracket, outside the lid's edge
        double th = Math.toRadians(ang);
        float sx = cx + lidR - 0.1f;
        float ay = 1.08f, az = hingeZ + 0.05f;
        float by = (float) (hingeY + 0.11 * Math.cos(th) + 0.73 * Math.sin(th)), bz = (float) (hingeZ - 0.11 * Math.sin(th) + 0.73 * Math.cos(th));
        float dy = by - ay, dz = bz - az, len = (float) Math.sqrt(dy * dy + dz * dz);
        d.pose.pushPose();
        d.pose.translate(sx, ay, az);
        d.pose.mulPose(Axis.XP.rotation((float) -Math.atan2(dy, dz)));
        d.cylinder(0.065f, Math.min(len, 0.42f), 10, ram, ram);
        d.cylinder(0.035f, len, 8, rod, rod);
        d.pose.popPose();
        d.box(sx - 0.1f, 1f, az - 0.1f, sx + 0.1f, ay + 0.05f, az + 0.1f, ram, ram, ram);

        // warning lamp on the collar's corner
        lamp.box(1.6f, 1f, 1.6f, 1.9f, 1.3f, 1.9f, lamp.s(LAMP), lamp.s(LAMP), lamp.s(LAMP));
    }

    // ---------------------------------------------------------------- drawing

    static final class Draw {
        final PoseStack pose;
        final VertexConsumer vc;
        final int light, overlay;
        final Function<ResourceLocation, TextureAtlasSprite> atlas;

        Draw(PoseStack pose, VertexConsumer vc, int light, int overlay, Function<ResourceLocation, TextureAtlasSprite> atlas) {
            this.pose = pose;
            this.vc = vc;
            this.light = light;
            this.overlay = overlay;
            this.atlas = atlas;
        }

        TextureAtlasSprite s(ResourceLocation r) {
            return atlas.apply(r);
        }

        /** A box with one sprite stretched over each face (small parts). Null sprites skip those faces. */
        void box(float x0, float y0, float z0, float x1, float y1, float z1, TextureAtlasSprite side, TextureAtlasSprite top, TextureAtlasSprite front) {
            if (top != null) {
                quad(x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, 0, 1, 0, top, 0, 0, 1, 1);
                quad(x0, y0, z1, x0, y0, z0, x1, y0, z0, x1, y0, z1, 0, -1, 0, top, 0, 0, 1, 1);
            }
            if (front != null) {
                quad(x1, y0, z0, x0, y0, z0, x0, y1, z0, x1, y1, z0, 0, 0, -1, front, 0, 0, 1, 1);
                quad(x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1, 0, 0, 1, front, 0, 0, 1, 1);
            }
            if (side != null) {
                quad(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, -1, 0, 0, side, 0, 0, 1, 1);
                quad(x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, 1, 0, 0, side, 0, 0, 1, 1);
            }
        }

        /** A box whose faces are tiled one sprite per block (long beams, frames). */
        void tbox(float x0, float y0, float z0, float x1, float y1, float z1, TextureAtlasSprite side, TextureAtlasSprite top, TextureAtlasSprite front) {
            if (top != null) {
                tile(x0, z0, x1, z1, (a, b, c, e, u0, v0, u1, v1) -> {
                    quad(a, y1, b, a, y1, e, c, y1, e, c, y1, b, 0, 1, 0, top, u0, v0, u1, v1);
                    quad(a, y0, e, a, y0, b, c, y0, b, c, y0, e, 0, -1, 0, top, u0, v0, u1, v1);
                });
            }
            if (front != null) {
                tile(x0, y0, x1, y1, (a, b, c, e, u0, v0, u1, v1) -> {
                    quad(a, b, z1, c, b, z1, c, e, z1, a, e, z1, 0, 0, 1, front, u0, v0, u1, v1);
                    quad(c, b, z0, a, b, z0, a, e, z0, c, e, z0, 0, 0, -1, front, u0, v0, u1, v1);
                });
            }
            if (side != null) {
                tile(z0, y0, z1, y1, (a, b, c, e, u0, v0, u1, v1) -> {
                    quad(x0, b, a, x0, b, c, x0, e, c, x0, e, a, -1, 0, 0, side, u0, v0, u1, v1);
                    quad(x1, b, c, x1, b, a, x1, e, a, x1, e, c, 1, 0, 0, side, u0, v0, u1, v1);
                });
            }
        }

        interface Tile {
            void at(float a0, float b0, float a1, float b1, float u0, float v0, float u1, float v1);
        }

        /** Split a rectangle into pieces no bigger than a block, each with the matching part of the sprite. */
        static void tile(float a0, float b0, float a1, float b1, Tile f) {
            for (float a = a0; a < a1 - 1e-3f; ) {
                float an = Math.min(a1, (float) Math.floor(a + 1e-3f) + 1f);
                for (float b = b0; b < b1 - 1e-3f; ) {
                    float bn = Math.min(b1, (float) Math.floor(b + 1e-3f) + 1f);
                    float fa = a - (float) Math.floor(a + 1e-3f), fb = b - (float) Math.floor(b + 1e-3f);
                    f.at(a, b, an, bn, fa, 1 - (fb + bn - b), fa + an - a, 1 - fb);
                    b = bn;
                }
                a = an;
            }
        }

        /** A door leaf: front and back tiled one texture per block, plain edges. */
        void leaf(float x0, float y0, float z0, float x1, float y1, float z1, TextureAtlasSprite face, TextureAtlasSprite edge, boolean mirror) {
            for (float x = x0; x < x1 - 1e-3f; x += 1f) for (float y = y0; y < y1 - 1e-3f; y += 1f) {
                float xe = Math.min(x1, x + 1f), ye = Math.min(y1, y + 1f);
                float uw = xe - x, vh = ye - y;
                float ua = mirror ? 1 : 0, ub = mirror ? 1 - uw : uw;
                quad(x, y, z1, xe, y, z1, xe, ye, z1, x, ye, z1, 0, 0, 1, face, ua, vh, ub, 0);
                quad(xe, y, z0, x, y, z0, x, ye, z0, xe, ye, z0, 0, 0, -1, face, ub, vh, ua, 0);
            }
            quad(x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0, 0, 1, 0, edge, 0, 0, 1, 1);
            quad(x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0, -1, 0, 0, edge, 0, 0, 1, 1);
            quad(x1, y0, z1, x1, y0, z0, x1, y1, z0, x1, y1, z1, 1, 0, 0, edge, 0, 0, 1, 1);
        }

        private static final int SEG = 64; // multiple of 8: rays hit the square's corners exactly

        /** Square [x0,x1]x[y0,y1] at depth z with a round hole: one sprite over the whole square. */
        void annulusZ(float x0, float y0, float x1, float y1, float cx, float cy, float r, float z, boolean front, TextureAtlasSprite s) {
            for (int i = 0; i < SEG; i++) {
                double a0 = i * Math.PI * 2 / SEG, a1 = (i + 1) * Math.PI * 2 / SEG;
                float[] p0 = edge(x0, y0, x1, y1, cx, cy, a0), p1 = edge(x0, y0, x1, y1, cx, cy, a1);
                float ix0 = cx + (float) Math.cos(a0) * r, iy0 = cy + (float) Math.sin(a0) * r;
                float ix1 = cx + (float) Math.cos(a1) * r, iy1 = cy + (float) Math.sin(a1) * r;
                float w = x1 - x0, h = y1 - y0;
                float[] q = {ix0, iy0, p0[0], p0[1], p1[0], p1[1], ix1, iy1};
                float[] uv = new float[8];
                for (int k = 0; k < 4; k++) {
                    uv[k * 2] = front ? (q[k * 2] - x0) / w : 1 - (q[k * 2] - x0) / w;
                    uv[k * 2 + 1] = 1 - (q[k * 2 + 1] - y0) / h;
                }
                if (front)
                    quad(q[0], q[1], z, q[2], q[3], z, q[4], q[5], z, q[6], q[7], z, 0, 0, 1, s, uv[0], uv[1], uv[2], uv[3], uv[4], uv[5], uv[6], uv[7]);
                else
                    quad(q[6], q[7], z, q[4], q[5], z, q[2], q[3], z, q[0], q[1], z, 0, 0, -1, s, uv[6], uv[7], uv[4], uv[5], uv[2], uv[3], uv[0], uv[1]);
            }
        }

        /** Square [x0,x1]x[z0,z1] at height y facing up, with a round hole. */
        void annulusY(float x0, float z0, float x1, float z1, float cx, float cz, float r, float y, TextureAtlasSprite s) {
            for (int i = 0; i < SEG; i++) {
                double a0 = i * Math.PI * 2 / SEG, a1 = (i + 1) * Math.PI * 2 / SEG;
                float[] p0 = edge(x0, z0, x1, z1, cx, cz, a0), p1 = edge(x0, z0, x1, z1, cx, cz, a1);
                float ix0 = cx + (float) Math.cos(a0) * r, iz0 = cz + (float) Math.sin(a0) * r;
                float ix1 = cx + (float) Math.cos(a1) * r, iz1 = cz + (float) Math.sin(a1) * r;
                float w = x1 - x0, h = z1 - z0;
                quad(ix1, y, iz1, p1[0], y, p1[1], p0[0], y, p0[1], ix0, y, iz0, 0, 1, 0, s,
                        (ix1 - x0) / w, (iz1 - z0) / h, (p1[0] - x0) / w, (p1[1] - z0) / h, (p0[0] - x0) / w, (p0[1] - z0) / h, (ix0 - x0) / w, (iz0 - z0) / h);
            }
        }

        /** Where a ray from the centre at angle a leaves the square. */
        private static float[] edge(float x0, float y0, float x1, float y1, float cx, float cy, double a) {
            double dx = Math.cos(a), dy = Math.sin(a);
            double t = Double.MAX_VALUE;
            if (dx > 1e-9) t = Math.min(t, (x1 - cx) / dx);
            if (dx < -1e-9) t = Math.min(t, (x0 - cx) / dx);
            if (dy > 1e-9) t = Math.min(t, (y1 - cy) / dy);
            if (dy < -1e-9) t = Math.min(t, (y0 - cy) / dy);
            return new float[]{(float) (cx + dx * t), (float) (cy + dy * t)};
        }

        /** Inside wall of a round hole along z (normals pointing in), tiled round the circumference. */
        void bore(float cx, float cy, float r, float z0, float z1, TextureAtlasSprite s) {
            int n = 40;
            for (int i = 0; i < n; i++) {
                double a0 = i * Math.PI * 2 / n, a1 = (i + 1) * Math.PI * 2 / n;
                float xa = cx + (float) Math.cos(a0) * r, ya = cy + (float) Math.sin(a0) * r, xb = cx + (float) Math.cos(a1) * r, yb = cy + (float) Math.sin(a1) * r;
                float nx = -(float) Math.cos((a0 + a1) / 2), ny = -(float) Math.sin((a0 + a1) / 2);
                float u0 = (i % 4) / 4f, u1 = u0 + 0.25f;
                quad(xb, yb, z0, xa, ya, z0, xa, ya, z1, xb, yb, z1, nx, ny, 0, s, u0, 0, u1, 1);
            }
        }

        /** Inside wall of a round hole along y. */
        void boreY(float cx, float cz, float r, float y0, float y1, TextureAtlasSprite s) {
            int n = 32;
            for (int i = 0; i < n; i++) {
                double a0 = i * Math.PI * 2 / n, a1 = (i + 1) * Math.PI * 2 / n;
                float xa = cx + (float) Math.cos(a0) * r, za = cz + (float) Math.sin(a0) * r, xb = cx + (float) Math.cos(a1) * r, zb = cz + (float) Math.sin(a1) * r;
                float nx = -(float) Math.cos((a0 + a1) / 2), nz = -(float) Math.sin((a0 + a1) / 2);
                float u0 = (i % 4) / 4f, u1 = u0 + 0.25f;
                quad(xa, y0, za, xb, y0, zb, xb, y1, zb, xa, y1, za, nx, 0, nz, s, u0, 0, u1, 1);
            }
        }

        /** A flat ring (r0..r1) standing from y0 to y1: top, outer and inner walls. */
        void ringY(float cx, float cz, float r0, float r1, float y0, float y1, TextureAtlasSprite s) {
            int n = 32;
            for (int i = 0; i < n; i++) {
                double a0 = i * Math.PI * 2 / n, a1 = (i + 1) * Math.PI * 2 / n;
                float c0 = (float) Math.cos(a0), s0 = (float) Math.sin(a0), c1 = (float) Math.cos(a1), s1 = (float) Math.sin(a1);
                float u0 = (i % 4) / 4f, u1 = u0 + 0.25f;
                quad(cx + c1 * r0, y1, cz + s1 * r0, cx + c1 * r1, y1, cz + s1 * r1, cx + c0 * r1, y1, cz + s0 * r1, cx + c0 * r0, y1, cz + s0 * r0,
                        0, 1, 0, s, u0, 0, u1, 0.25f);
                quad(cx + c0 * r1, y0, cz + s0 * r1, cx + c1 * r1, y0, cz + s1 * r1, cx + c1 * r1, y1, cz + s1 * r1, cx + c0 * r1, y1, cz + s0 * r1,
                        (c0 + c1) / 2, 0, (s0 + s1) / 2, s, u0, 0.4f, u1, 0.6f);
            }
        }

        /** A cylinder along +z from 0 to len, centred on the axis; caps map the middle of the cap sprite. */
        void cylinder(float r, float len, int n, TextureAtlasSprite side, TextureAtlasSprite cap) {
            cylinder(r, len, n, side, cap, 0.5f, 0.5f, 0.5f);
        }

        /** As above; the far cap maps a circle of radius cr round (cu, cv) of its sprite. */
        void cylinder(float r, float len, int n, TextureAtlasSprite side, TextureAtlasSprite cap, float cu, float cv, float cr) {
            if (len <= 0.001f) return;
            for (int i = 0; i < n; i++) {
                double a0 = i * Math.PI * 2 / n, a1 = (i + 1) * Math.PI * 2 / n;
                float x0 = (float) Math.cos(a0) * r, y0 = (float) Math.sin(a0) * r, x1 = (float) Math.cos(a1) * r, y1 = (float) Math.sin(a1) * r;
                float nx = (float) Math.cos((a0 + a1) / 2), ny = (float) Math.sin((a0 + a1) / 2);
                float u0 = (float) i / n, u1 = (float) (i + 1) / n;
                quad(x0, y0, 0, x1, y1, 0, x1, y1, len, x0, y0, len, nx, ny, 0, side, u0, 0, u1, Math.min(1f, len));
                float ca0 = cu + (float) Math.cos(a0) * cr, cb0 = cv - (float) Math.sin(a0) * cr, ca1 = cu + (float) Math.cos(a1) * cr, cb1 = cv - (float) Math.sin(a1) * cr;
                quad(0, 0, len, x0, y0, len, x1, y1, len, 0, 0, len, 0, 0, 1, cap, cu, cv, ca0, cb0, ca1, cb1, cu, cv);
                quad(0, 0, 0, x1, y1, 0, x0, y0, 0, 0, 0, 0, 0, 0, -1, cap, cu, cv, ca1, cb1, ca0, cb0, cu, cv);
            }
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
            v(m, n, ax, ay, az, s.getU(clamp(au) * 16), s.getV(clamp(av) * 16), nx, ny, nz);
            v(m, n, bx, by, bz, s.getU(clamp(bu) * 16), s.getV(clamp(bv) * 16), nx, ny, nz);
            v(m, n, cx, cy, cz, s.getU(clamp(cu) * 16), s.getV(clamp(cv) * 16), nx, ny, nz);
            v(m, n, dx, dy, dz, s.getU(clamp(du) * 16), s.getV(clamp(dv) * 16), nx, ny, nz);
        }

        private static float clamp(float v) {
            return Math.max(0f, Math.min(1f, v));
        }

        private void v(Matrix4f m, Matrix3f n, float x, float y, float z, float u, float vv, float nx, float ny, float nz) {
            vc.vertex(m, x, y, z).color(255, 255, 255, 255).uv(u, vv).overlayCoords(overlay).uv2(light).normal(n, nx, ny, nz).endVertex();
        }
    }
}
