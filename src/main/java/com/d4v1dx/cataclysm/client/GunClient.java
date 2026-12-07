package com.d4v1dx.cataclysm.client;

import com.d4v1dx.cataclysm.client.fps.FpsAnimator;
import com.d4v1dx.cataclysm.client.fps.FpsRenderer;
import com.d4v1dx.cataclysm.client.fps.FpsRig;
import com.d4v1dx.cataclysm.client.fx.FastRand;
import com.d4v1dx.cataclysm.client.fx.FxEngine;
import com.d4v1dx.cataclysm.client.fx.Particles;
import com.d4v1dx.cataclysm.client.render.FxAtlas;
import com.d4v1dx.cataclysm.item.PistolItem;
import com.d4v1dx.cataclysm.material.MaterialRegistry;
import com.d4v1dx.cataclysm.network.CataclysmNetwork;
import com.d4v1dx.cataclysm.network.ReloadPacket;
import com.d4v1dx.cataclysm.network.ShotFxPacket;
import com.d4v1dx.cataclysm.registry.ModItems;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderGuiEvent;
import org.lwjgl.glfw.GLFW;

/** Client side of the guns: recoil, local animation, reload key, shot effects and the ammo counter. */
public final class GunClient {
    public static final KeyMapping RELOAD = new KeyMapping("key.cataclysmx.reload", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, "key.categories.cataclysmx");
    private static final FastRand RAND = new FastRand(0x6A11);

    private GunClient() {
    }

    public static void onLocalFire(Player player) {
        FpsRig rig = FpsRig.get(FpsRenderer.PISTOL_RIG);
        if (rig != null) FpsAnimator.INSTANCE.fire(rig);
        // recoil: muzzle climb with a little random drift
        player.setXRot(player.getXRot() - (1.6f + RAND.f() * 0.8f));
        player.setYRot(player.getYRot() + RAND.s() * 0.5f);
        ScreenEffects.addTrauma(0.06f);
        BodyCam.onShot();
        Minecraft mc = Minecraft.getInstance();
        if (mc.options.getCameraType() == net.minecraft.client.CameraType.FIRST_PERSON && FpsRenderer.lastMuzzleWorld != null) {
            muzzleEffects(FpsRenderer.lastMuzzleWorld, player.getLookAngle());
        }
    }

    /** Bright flash, a hot glow that lights nearby smoke, and only a thin wisp of smoke so the view stays clear. */
    private static void muzzleEffects(Vec3 m, Vec3 dir) {
        Particles p = FxEngine.INSTANCE.particles;
        int g = p.spawn(Particles.GLOW, m.x, m.y, m.z, 0, 0, 0, 3, 0.35f, 0.9f, FxAtlas.GLOW_HOT, 1f);
        if (g >= 0) p.color(g, 1f, 0.82f, 0.5f, 1f);
        int g2 = p.spawn(Particles.GLOW, m.x + dir.x * 0.15, m.y + dir.y * 0.15, m.z + dir.z * 0.15, 0, 0, 0, 2, 0.6f, 1.6f, FxAtlas.GLOW, 1f);
        if (g2 >= 0) p.color(g2, 1f, 0.6f, 0.25f, 0.45f);
        int sm = p.spawn(Particles.SMOKE, m.x + dir.x * 0.2, m.y + dir.y * 0.2, m.z + dir.z * 0.2, (float) dir.x * 0.015f, 0.012f, (float) dir.z * 0.015f,
                22 + RAND.f() * 12, 0.08f, 0.45f, FxAtlas.SMOKE + RAND.nextInt(FxAtlas.SMOKE_COUNT), 0.3f);
        if (sm >= 0) p.color(sm, 0.75f, 0.74f, 0.72f, 0.1f);
        ScreenEffects.addFlash(0.05f, true);
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        while (RELOAD.consumeClick()) requestReload();
        Player p = mc.player;
        if (p == null) return;
        ItemStack s = p.getMainHandItem();
        // empty magazine: reload automatically when trying to fire
        if (s.getItem() instanceof PistolItem && PistolItem.ammo(s) == 0 && mc.options.keyUse.isDown() && !FpsAnimator.INSTANCE.busyReloading()) {
            requestReload();
        }
    }

    public static void requestReload() {
        Minecraft mc = Minecraft.getInstance();
        Player p = mc.player;
        if (p == null) return;
        ItemStack s = p.getMainHandItem();
        if (!(s.getItem() instanceof PistolItem)) return;
        int ammo = PistolItem.ammo(s);
        if (ammo >= PistolItem.MAG || FpsAnimator.INSTANCE.busyReloading()) return;
        boolean hasAmmo = p.getAbilities().instabuild || p.getInventory().contains(new ItemStack(ModItems.PISTOL_AMMO.get()));
        if (!hasAmmo) {
            CataclysmNetwork.CHANNEL.sendToServer(new ReloadPacket()); // server shows "No 9mm Rounds"
            return;
        }
        FpsRig rig = FpsRig.get(FpsRenderer.PISTOL_RIG);
        if (rig != null) FpsAnimator.INSTANCE.reload(rig, ammo == 0);
        com.d4v1dx.cataclysm.client.sound.FxSounds.playAt(com.d4v1dx.cataclysm.registry.ModSounds.GUN_RELOAD.get(), p.getX(), p.getEyeY(), p.getZ(), 1f, 1f);
        CataclysmNetwork.CHANNEL.sendToServer(new ReloadPacket());
    }

    public static void onShot(ShotFxPacket pkt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) return;
        Particles p = FxEngine.INSTANCE.particles;
        Entity shooter = mc.level.getEntity(pkt.shooter);
        Vec3 dir = pkt.dir;
        // approximate muzzle: in front of the shooter, a little right and down
        Vec3 right = new Vec3(-dir.z, 0, dir.x).normalize();
        Vec3 muzzle = pkt.from.add(dir.scale(0.75)).add(right.scale(0.22)).add(0, -0.18, 0);
        boolean local = shooter == mc.player;

        // tracer
        Vec3 seg = pkt.to.subtract(muzzle);
        double len = seg.length();
        if (len > 1.5) {
            Vec3 d = seg.scale(1.0 / len);
            Vec3 mid = muzzle.add(seg.scale(0.5));
            int k = p.spawn(Particles.TRAIL, mid.x, mid.y, mid.z, (float) d.x * 0.001f, (float) d.y * 0.001f, (float) d.z * 0.001f,
                    3, 0.06f, (float) len, FxAtlas.SOFT, 1f);
            if (k >= 0) {
                p.heat[k] = 0.95f;
                p.drag[k] = 0f;
                p.buoy[k] = 0f;
                p.flags[k] = 0;
            }
        }
        // muzzle flash and a wisp of smoke for everyone else (the shooter's own flash is spawned at the view-model muzzle)
        if (!local || mc.options.getCameraType() != net.minecraft.client.CameraType.FIRST_PERSON) {
            muzzleEffects(muzzle, dir);
        }

        if (pkt.kind == ShotFxPacket.BLOCK) {
            BlockState st = Block.stateById(pkt.state);
            Direction face = Direction.values()[Math.max(0, Math.min(5, pkt.face))];
            Vec3 h = pkt.to;
            float nx = face.getStepX(), ny = face.getStepY(), nz = face.getStepZ();
            for (int i = 0; i < 5; i++) {
                int k = p.spawn(Particles.SPARK, h.x + nx * 0.05, h.y + ny * 0.05, h.z + nz * 0.05,
                        nx * 0.2f + RAND.s() * 0.18f, ny * 0.2f + RAND.s() * 0.18f + 0.05f, nz * 0.2f + RAND.s() * 0.18f, 4 + RAND.f() * 6, 0.05f, 0f, FxAtlas.SPARK, 0.4f);
                if (k >= 0) p.heat[k] = 0.9f;
            }
            BlockPos bp = BlockPos.containing(h.x - nx * 0.01, h.y - ny * 0.01, h.z - nz * 0.01);
            int col = st.getMapColor(mc.level, bp).col;
            float r = ((col >> 16) & 0xFF) / 255f, gg = ((col >> 8) & 0xFF) / 255f, b = (col & 0xFF) / 255f;
            int dust = p.spawn(Particles.DUST, h.x + nx * 0.1, h.y + ny * 0.1, h.z + nz * 0.1, nx * 0.04f, ny * 0.04f + 0.01f, nz * 0.04f,
                    25 + RAND.f() * 20, 0.15f, 0.8f, FxAtlas.DUST + RAND.nextInt(FxAtlas.DUST_COUNT), 0.4f);
            if (dust >= 0) p.color(dust, r * 0.7f + 0.25f, gg * 0.7f + 0.23f, b * 0.7f + 0.2f, 0.55f);
            if (!MaterialRegistry.get(st).brittle) {
                FxEngine.INSTANCE.debris.spawnBlock(mc.level, st, bp, h.x + dir.x * 2, h.y + dir.y * 2, h.z + dir.z * 2, 1f, 0.15f, false, 2);
                FxEngine.INSTANCE.decals.bulletHole(bp, face.ordinal(), h);
            }
        } else if (pkt.kind == ShotFxPacket.ENTITY || pkt.kind == ShotFxPacket.HEADSHOT) {
            int k = p.spawn(Particles.DUST, pkt.to.x, pkt.to.y, pkt.to.z, (float) dir.x * 0.03f, 0.02f, (float) dir.z * 0.03f, 12, 0.15f, 0.6f,
                    FxAtlas.DUST, 0.4f);
            if (k >= 0) p.color(k, 0.55f, 0.12f, 0.1f, 0.6f);
            if (local && pkt.kind == ShotFxPacket.HEADSHOT) mc.player.playSound(net.minecraft.sounds.SoundEvents.ARROW_HIT_PLAYER, 0.4f, 1.6f);
        }
    }

    /** Ammo counter, bottom right, while holding a gun. */
    public static void renderHud(RenderGuiEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui) return;
        ItemStack s = mc.player.getMainHandItem();
        if (!(s.getItem() instanceof PistolItem)) return;
        GuiGraphics g = e.getGuiGraphics();
        int ammo = PistolItem.ammo(s);
        int reserve = 0;
        for (ItemStack st : mc.player.getInventory().items) if (st.is(ModItems.PISTOL_AMMO.get())) reserve += st.getCount();
        String mag = String.valueOf(ammo);
        String res = mc.player.getAbilities().instabuild ? "∞" : String.valueOf(reserve);
        int w = g.guiWidth(), h = g.guiHeight();
        int x = w - 92, y = h - 40;
        g.fill(x - 4, y - 4, w - 6, h - 10, 0x90101010);
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(2f, 2f, 1f);
        g.drawString(mc.font, mag, 0, 0, ammo == 0 ? 0xFFFF4040 : 0xFFFFFFFF, true);
        g.pose().popPose();
        g.drawString(mc.font, "/ " + res, x + 6 + mc.font.width(mag) * 2, y + 7, 0xFFB0B0B0, true);
        String label = FpsAnimator.INSTANCE.busyReloading() ? "RELOADING" : ammo == 0 ? "RELOAD [R]" : "M9";
        g.drawString(mc.font, label, x, y + 19, ammo == 0 ? 0xFFFF6040 : 0xFFE0B040, true);
    }
}
