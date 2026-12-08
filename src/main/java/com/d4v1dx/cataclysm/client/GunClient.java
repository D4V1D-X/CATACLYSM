package com.d4v1dx.cataclysm.client;

import com.d4v1dx.cataclysm.client.fps.FpsAnimator;
import com.d4v1dx.cataclysm.client.fps.FpsRenderer;
import com.d4v1dx.cataclysm.client.fps.FpsRig;
import com.d4v1dx.cataclysm.client.fps.GunMotion;
import com.d4v1dx.cataclysm.client.fx.FastRand;
import com.d4v1dx.cataclysm.client.fx.FxEngine;
import com.d4v1dx.cataclysm.client.fx.Particles;
import com.d4v1dx.cataclysm.client.render.FxAtlas;
import com.d4v1dx.cataclysm.client.sound.FxSounds;
import com.d4v1dx.cataclysm.item.PistolItem;
import com.d4v1dx.cataclysm.material.MaterialRegistry;
import com.d4v1dx.cataclysm.network.CataclysmNetwork;
import com.d4v1dx.cataclysm.network.GunActionPacket;
import com.d4v1dx.cataclysm.network.ReloadPacket;
import com.d4v1dx.cataclysm.network.ShotFxPacket;
import com.d4v1dx.cataclysm.registry.ModItems;
import com.d4v1dx.cataclysm.registry.ModSounds;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.InputEvent;
import net.minecraftforge.client.event.MovementInputUpdateEvent;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.gui.overlay.VanillaGuiOverlay;
import org.lwjgl.glfw.GLFW;

/**
 * Client side of the guns with TaCZ-style controls: left click fires (semi or 3-round burst), right click aims down
 * sights (hold), R reloads, G switches fire mode, H inspects, V pistol-whips. Shots are predicted locally (recoil,
 * animation, flash) and validated by the server. Also the shot effects for everyone and the ammo HUD.
 */
public final class GunClient {
    public static final KeyMapping RELOAD = new KeyMapping("key.cataclysmx.reload", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_R, "key.categories.cataclysmx");
    public static final KeyMapping FIRE_MODE = new KeyMapping("key.cataclysmx.fire_mode", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_G, "key.categories.cataclysmx");
    public static final KeyMapping INSPECT = new KeyMapping("key.cataclysmx.inspect", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_H, "key.categories.cataclysmx");
    public static final KeyMapping MELEE = new KeyMapping("key.cataclysmx.melee", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V, "key.categories.cataclysmx");
    private static final FastRand RAND = new FastRand(0x6A11);

    /** self test: hold the aim / queue shots without real input */
    public static boolean forceAim, forceSprint, hideHud;
    private static boolean aiming;
    private static int clicks;
    private static long clickTime, lastShot, lastHeldSlot = -1;
    private static int burstLeft;
    private static boolean heldGun;
    private static long reloadStartedMs;

    private GunClient() {
    }

    public static boolean aiming() {
        return aiming;
    }

    private static boolean holdingGun(Player p) {
        return p != null && p.getMainHandItem().getItem() instanceof PistolItem;
    }

    /** Slide stays back after the last round until the empty reload releases it. */
    public static boolean slideLocked() {
        Player p = Minecraft.getInstance().player;
        if (!holdingGun(p)) return false;
        if (FpsAnimator.INSTANCE.playingFullReload()) return false;
        if (System.currentTimeMillis() - reloadStartedMs < 2500) return false;
        return PistolItem.ammo(p.getMainHandItem()) == 0;
    }

    private static void play(SoundEvent s, float vol) {
        Player p = Minecraft.getInstance().player;
        if (p != null) FxSounds.playAt(s, p.getX(), p.getEyeY(), p.getZ(), vol, 0.96f + RAND.f() * 0.08f);
    }

    // ---------------- input ----------------

    /** Client tick START, before vanilla handles key presses: take the clicks so vanilla never attacks or uses. */
    public static void preTick() {
        Minecraft mc = Minecraft.getInstance();
        if (!holdingGun(mc.player) || mc.screen != null) return;
        while (mc.options.keyAttack.consumeClick()) {
            clicks++;
            clickTime = System.currentTimeMillis();
        }
        while (mc.options.keyUse.consumeClick()) {
            // right click is aim (polled every frame)
        }
    }

    /** Vanilla still tries to break blocks / use items while the buttons are held: cancel that, no arm swing. */
    public static void onInteraction(InputEvent.InteractionKeyMappingTriggered e) {
        Minecraft mc = Minecraft.getInstance();
        if (e.getHand() == net.minecraft.world.InteractionHand.MAIN_HAND && holdingGun(mc.player) && (e.isAttack() || e.isUseItem())) {
            e.setCanceled(true);
            e.setSwingHand(false);
        }
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        Player p = mc.player;
        while (RELOAD.consumeClick()) requestReload();
        while (FIRE_MODE.consumeClick()) switchFireMode();
        while (INSPECT.consumeClick()) inspect();
        while (MELEE.consumeClick()) melee();
        if (p == null) return;
        frame(); // also once per tick, so bursts keep their rhythm at low frame rates
        if (holdingGun(p) && GunMotion.INSTANCE.meleeImpact()) CataclysmNetwork.CHANNEL.sendToServer(new GunActionPacket(GunActionPacket.MELEE));
    }

    /** Every rendered frame: draw detection, aiming and the trigger (frame timing gives exact fire rates). */
    public static void frame() {
        Minecraft mc = Minecraft.getInstance();
        Player p = mc.player;
        if (p == null || mc.level == null) return;
        boolean holding = holdingGun(p);
        int slot = p.getInventory().selected;
        if (holding && (!heldGun || slot != lastHeldSlot)) {
            GunMotion.INSTANCE.startDraw();
            FpsAnimator.INSTANCE.cancelReload();
            play(ModSounds.GUN_DRAW.get(), 0.7f);
            burstLeft = 0;
            clicks = 0;
        }
        heldGun = holding;
        lastHeldSlot = slot;
        if (!holding) {
            setAiming(false);
            clicks = 0;
            burstLeft = 0;
            return;
        }
        ItemStack stack = p.getMainHandItem();
        boolean reloading = FpsAnimator.INSTANCE.busyReloading();
        boolean free = mc.screen == null && !mc.isPaused();
        boolean wantAim = free && (mc.options.keyUse.isDown() || forceAim) && !reloading && !GunMotion.INSTANCE.busy();
        if (wantAim && p.isSprinting()) p.setSprinting(false);
        setAiming(wantAim);

        long now = System.currentTimeMillis();
        if (clicks > 0 && now - clickTime > 400) clicks = 0; // a click that could not fire in time is dropped
        if (!free || reloading) {
            burstLeft = 0;
            return;
        }
        if (clicks > 0 && p.isSprinting()) p.setSprinting(false); // firing breaks the sprint, the gun comes up first
        if (GunMotion.INSTANCE.blocksFire()) return;
        int mode = PistolItem.fireMode(stack);
        if (mode == PistolItem.BURST) {
            if (clicks > 0 && burstLeft == 0 && now - lastShot >= PistolItem.BURST_PAUSE_MS) {
                clicks = 0;
                burstLeft = 3;
            }
            if (burstLeft > 0 && now - lastShot >= PistolItem.BURST_INTERVAL_MS) {
                burstLeft--;
                if (!shoot(p, stack)) burstLeft = 0;
            }
        } else if (clicks > 0 && now - lastShot >= PistolItem.SEMI_INTERVAL_MS) {
            clicks = 0;
            shoot(p, stack);
        }
    }

    private static void setAiming(boolean on) {
        if (on == aiming) return;
        aiming = on;
        if (on) play(ModSounds.GUN_AIM.get(), 0.35f);
        if (Minecraft.getInstance().getConnection() != null) {
            CataclysmNetwork.CHANNEL.sendToServer(new GunActionPacket(on ? GunActionPacket.AIM_ON : GunActionPacket.AIM_OFF));
        }
    }

    /** Fires one round (predicted locally); returns false on an empty gun. */
    private static boolean shoot(Player p, ItemStack stack) {
        lastShot = System.currentTimeMillis();
        int ammo = PistolItem.ammo(stack);
        if (ammo <= 0) {
            GunMotion.INSTANCE.onDry();
            play(ModSounds.GUN_DRY.get(), 0.8f);
            CataclysmNetwork.CHANNEL.sendToServer(new GunActionPacket(GunActionPacket.DRY));
            return false;
        }
        PistolItem.setAmmo(stack, ammo - 1); // the server's copy follows
        CataclysmNetwork.CHANNEL.sendToServer(new GunActionPacket(GunActionPacket.FIRE));
        onLocalFire(p);
        return true;
    }

    /** Self test hook: one trigger pull. */
    public static void pullTrigger() {
        clicks++;
        clickTime = System.currentTimeMillis();
    }

    public static void switchFireMode() {
        Player p = Minecraft.getInstance().player;
        if (!holdingGun(p) || FpsAnimator.INSTANCE.busyReloading()) return;
        ItemStack s = p.getMainHandItem();
        int m = (PistolItem.fireMode(s) + 1) % PistolItem.MODE_NAMES.length;
        PistolItem.setFireMode(s, m);
        GunMotion.INSTANCE.startModeSwitch();
        play(ModSounds.GUN_SELECT.get(), 0.6f);
        p.displayClientMessage(net.minecraft.network.chat.Component.literal(PistolItem.MODE_NAMES[m]).withStyle(net.minecraft.ChatFormatting.GOLD), true);
        burstLeft = 0;
        CataclysmNetwork.CHANNEL.sendToServer(new GunActionPacket(GunActionPacket.FIRE_MODE));
    }

    public static void inspect() {
        Player p = Minecraft.getInstance().player;
        if (!holdingGun(p) || FpsAnimator.INSTANCE.busyReloading() || aiming || GunMotion.INSTANCE.busy()) return;
        GunMotion.INSTANCE.startInspect();
        play(ModSounds.GUN_INSPECT.get(), 0.6f);
    }

    public static void melee() {
        Player p = Minecraft.getInstance().player;
        if (!holdingGun(p) || FpsAnimator.INSTANCE.busyReloading()) return;
        if (GunMotion.INSTANCE.startMelee()) play(ModSounds.GUN_MELEE.get(), 0.7f);
    }

    public static void onLocalFire(Player player) {
        FpsRig rig = FpsRig.get(FpsRenderer.PISTOL_RIG);
        if (rig != null) FpsAnimator.INSTANCE.fire(rig);
        GunMotion.INSTANCE.onFire(aiming);
        // camera recoil: muzzle climb with a little random drift (less when aiming)
        float k = aiming ? 0.7f : 1f;
        player.setXRot(player.getXRot() - (1.6f + RAND.f() * 0.8f) * k);
        player.setYRot(player.getYRot() + RAND.s() * 0.5f * k);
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

    public static void requestReload() {
        Minecraft mc = Minecraft.getInstance();
        Player p = mc.player;
        if (!holdingGun(p)) return;
        ItemStack s = p.getMainHandItem();
        int ammo = PistolItem.ammo(s);
        if (ammo >= PistolItem.MAG + 1 || FpsAnimator.INSTANCE.busyReloading() || GunMotion.INSTANCE.drawing()) return;
        boolean hasAmmo = p.getAbilities().instabuild || p.getInventory().contains(new ItemStack(ModItems.PISTOL_AMMO.get()));
        if (!hasAmmo) {
            CataclysmNetwork.CHANNEL.sendToServer(new ReloadPacket()); // server shows "No 9mm Rounds"
            return;
        }
        GunMotion.INSTANCE.cancelInspect();
        burstLeft = 0;
        FpsRig rig = FpsRig.get(FpsRenderer.PISTOL_RIG);
        if (rig != null) FpsAnimator.INSTANCE.reload(rig, ammo == 0);
        reloadStartedMs = System.currentTimeMillis();
        FxSounds.playAt(ModSounds.GUN_RELOAD.get(), p.getX(), p.getEyeY(), p.getZ(), 1f, 1f);
        CataclysmNetwork.CHANNEL.sendToServer(new ReloadPacket());
    }

    /** Aiming slows you down and nobody sprints straight out of a shot. */
    public static void onMovementInput(MovementInputUpdateEvent e) {
        if (!holdingGun(e.getEntity())) return;
        var in = e.getInput();
        if (aiming) {
            in.forwardImpulse *= 0.55f;
            in.leftImpulse *= 0.55f;
        } else if (System.currentTimeMillis() - lastShot < 300) {
            in.forwardImpulse = Math.min(in.forwardImpulse, 0.79f); // below the sprint threshold
        }
    }

    /** Zoom while aiming down sights (world only; the gun keeps its own field of view). */
    public static void onFov(net.minecraftforge.client.event.ViewportEvent.ComputeFov e) {
        if (!e.usedConfiguredFov()) return;
        float a = GunMotion.INSTANCE.aim;
        if (a > 0f && holdingGun(Minecraft.getInstance().player)) e.setFOV(e.getFOV() * (1.0 - 0.18 * a * a * (3 - 2 * a)));
    }

    /** No crosshair while aiming or on the bodycam: you aim with the sights (or by feel), like TaCZ / Bodycam. */
    public static void onOverlay(RenderGuiOverlayEvent.Pre e) {
        Minecraft mc = Minecraft.getInstance();
        // the bodycam lens has its own vignette
        if (e.getOverlay().id().equals(VanillaGuiOverlay.VIGNETTE.id()) && com.d4v1dx.cataclysm.client.render.BodyCamPost.active()) {
            e.setCanceled(true);
            return;
        }
        if (!e.getOverlay().id().equals(VanillaGuiOverlay.CROSSHAIR.id())) return;
        if (holdingGun(mc.player) && (GunMotion.INSTANCE.aim > 0.05f || BodyCam.active() || GunMotion.INSTANCE.sprint > 0.3f)) e.setCanceled(true);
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

    /** Ammo counter, bottom right, while holding a gun: magazine, reserve, fire mode. */
    public static void renderHud(RenderGuiEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || hideHud) return;
        ItemStack s = mc.player.getMainHandItem();
        if (!(s.getItem() instanceof PistolItem)) return;
        GuiGraphics g = e.getGuiGraphics();
        int ammo = PistolItem.ammo(s);
        int reserve = 0;
        for (ItemStack st : mc.player.getInventory().items) if (st.is(ModItems.PISTOL_AMMO.get())) reserve += st.getCount();
        String mag = String.valueOf(ammo);
        String res = mc.player.getAbilities().instabuild ? "∞" : String.valueOf(reserve);
        int w = g.guiWidth(), h = g.guiHeight();
        int x = w - 96, y = h - 42;
        g.fillGradient(x - 8, y - 6, w - 4, h - 8, 0x00101010, 0x90101010);
        g.pose().pushPose();
        g.pose().translate(x, y, 0);
        g.pose().scale(2f, 2f, 1f);
        g.drawString(mc.font, mag, 0, 0, ammo == 0 ? 0xFFFF4040 : ammo <= 3 ? 0xFFFFB040 : 0xFFFFFFFF, true);
        g.pose().popPose();
        g.drawString(mc.font, "/ " + res, x + 6 + mc.font.width(mag) * 2, y + 7, 0xFFB0B0B0, true);
        String mode = PistolItem.MODE_NAMES[PistolItem.fireMode(s)];
        g.drawString(mc.font, mode, w - 10 - mc.font.width(mode), y + 7, 0xFFE0B040, true);
        String label = FpsAnimator.INSTANCE.busyReloading() ? "RELOADING" : ammo == 0 ? "RELOAD [R]" : "M9";
        g.drawString(mc.font, label, x, y + 19, ammo == 0 ? 0xFFFF6040 : 0xFFD0D0D0, true);
        // rounds as pips
        int px = x + mc.font.width(label) + 6;
        for (int i = 0; i < Math.min(13, ammo); i++) g.fill(px + i * 3, y + 20, px + i * 3 + 2, y + 26, i == 12 ? 0xFFE0B040 : 0xFFE8E8E8);
    }
}
