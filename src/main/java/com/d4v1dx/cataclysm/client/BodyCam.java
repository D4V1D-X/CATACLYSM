package com.d4v1dx.cataclysm.client;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.config.CataclysmConfig;
import com.d4v1dx.cataclysm.registry.ModSounds;
import com.d4v1dx.cataclysm.util.Noise;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.systems.RenderSystem;
import net.minecraft.ChatFormatting;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.ViewportEvent;
import org.lwjgl.glfw.GLFW;

import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Bodycam mode: a chest-mounted camera that sways with the body, bounces and rolls with every step, lags and rolls
 * into turns and jolts with each shot; wide-angle fisheye lens, vignette and sensor grain; a REC overlay with the
 * real date and time; and the recording beep when it starts and every two minutes, like real bodycams.
 */
public final class BodyCam {
    public static final KeyMapping TOGGLE = new KeyMapping("key.cataclysmx.bodycam", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_B, "key.categories.cataclysmx");
    private static final ResourceLocation VIGNETTE = CataclysmMod.id("textures/gui/bodycam_vignette.png");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("yyyy-MM-dd 'T'HH:mm:ss'Z'");
    private static final RandomSource RANDOM = RandomSource.create();

    /** set by the self test to keep explosion screenshots clean */
    public static boolean forceOff;
    public static String debugCam = "";
    public static final float FISHEYE = 0.34f;
    private static float stepJolt, landJolt, lastStepPhase, blur, exposure = 1f, lastCamYaw, lastCamPitch;
    private static long lastFrameNanos;
    private static boolean wasGround = true;
    private static double fallSpeed;
    private static boolean wasActive;
    private static int recTicks;
    private static float time, turnRoll, lastYaw, jolt, joltDir;

    private BodyCam() {
    }

    public static boolean active() {
        Minecraft mc = Minecraft.getInstance();
        return !forceOff && CataclysmConfig.getB(CataclysmConfig.CLIENT.bodycam) && mc.player != null
                && mc.options.getCameraType() == CameraType.FIRST_PERSON;
    }

    public static void onShot() {
        jolt = Math.min(1.5f, jolt + 1f);
        joltDir = RANDOM.nextFloat() * 2f - 1f;
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        while (TOGGLE.consumeClick()) {
            boolean on = !CataclysmConfig.getB(CataclysmConfig.CLIENT.bodycam);
            CataclysmConfig.CLIENT.bodycam.set(on);
            if (mc.player != null) mc.player.displayClientMessage(Component.literal(on ? "Bodycam ON" : "Bodycam OFF").withStyle(ChatFormatting.RED), true);
        }
        Player p = mc.player;
        if (p == null) return;
        boolean act = active();
        if (act && (!wasActive || ++recTicks % 2400 == 0)) {
            if (!wasActive) recTicks = 0;
            mc.getSoundManager().play(new SimpleSoundInstance(ModSounds.BODYCAM_BEEP.get().getLocation(), SoundSource.MASTER, 0.6f, 1f,
                    RANDOM, false, 0, SoundInstance.Attenuation.NONE, 0, 0, 0, true));
        }
        wasActive = act;
        if (mc.isPaused()) return;
        time += 1f;
        float yawVel = Mth.wrapDegrees(p.getYRot() - lastYaw);
        lastYaw = p.getYRot();
        turnRoll += (Mth.clamp(-yawVel * 0.22f, -5f, 5f) - turnRoll) * 0.16f;
        jolt *= 0.72f;
        // hard landings slam the camera down
        boolean g = p.onGround();
        if (g && !wasGround && fallSpeed < -0.25) landJolt = Math.min(7f, (float) -fallSpeed * 9f);
        wasGround = g;
        fallSpeed = p.getDeltaMovement().y;
        landJolt *= 0.8f;
        // small-sensor auto exposure: gain up in the dark, down in bright light
        int light = mc.level.getMaxLocalRawBrightness(p.blockPosition());
        float target = 1.28f - 0.3f * (light / 15f);
        exposure += (target - exposure) * 0.05f;
    }

    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles e) {
        if (!active()) return;
        Minecraft mc = Minecraft.getInstance();
        Player p = mc.player;
        float pt = (float) e.getPartialTick();
        float t = time + pt;
        float walk = Mth.lerp(pt, p.walkDistO, p.walkDist);
        float bob = Mth.clamp(Mth.lerp(pt, p.oBob, p.bob) * 9f, 0f, 1.3f);
        double phase = walk * Math.PI;
        float sway = 1f + bob * 0.5f;
        // heel strike: a sharp dip each time a foot lands
        float strike = (float) Math.pow(1.0 - Math.abs(Math.sin(phase)), 8.0) * bob * (p.isSprinting() ? 1.6f : 1f);
        float pitch = (float) (Math.abs(Math.sin(phase)) * 1.6 * bob) + strike * 1.1f + landJolt
                + (Noise.value2(t * 0.045f, 1.3f, 801) - 0.5f) * 1.8f * sway
                + (Noise.value2(t * 0.6f, 4.1f, 805) - 0.5f) * 0.18f
                - jolt * 1.6f;
        float yaw = (float) (Math.sin(phase) * 0.7 * bob)
                + (Noise.value2(t * 0.04f, 7.7f, 802) - 0.5f) * 2.2f * sway
                + jolt * joltDir * 0.8f;
        float roll = (float) (Math.sin(phase) * 2.3 * bob) + turnRoll + p.xxa * -1.2f
                + (Noise.value2(t * 0.05f, 2.9f, 803) - 0.5f) * 2.0f * sway
                + jolt * joltDir * 1.4f;
        debugCam = String.format("%.1f/%.1f/%.1f", e.getYaw() + yaw, e.getPitch() + pitch, e.getRoll() + roll);
        e.setPitch(e.getPitch() + pitch);
        e.setYaw(e.getYaw() + yaw);
        e.setRoll(e.getRoll() + roll);
        // angular speed of the camera drives the motion blur
        long now = System.nanoTime();
        float dt = lastFrameNanos == 0 ? 0.016f : Math.max(0.001f, (now - lastFrameNanos) / 1e9f);
        lastFrameNanos = now;
        float dy = Mth.wrapDegrees(e.getYaw() - lastCamYaw), dp = e.getPitch() - lastCamPitch;
        lastCamYaw = e.getYaw();
        lastCamPitch = e.getPitch();
        float speed = (float) Math.sqrt(dy * dy + dp * dp) / dt;
        float want = Mth.clamp((speed - 50f) / 500f, 0f, 0.6f);
        blur += (want - blur) * 0.35f;
    }

    public static void onFov(ViewportEvent.ComputeFov e) {
        if (active() && e.usedConfiguredFov()) e.setFOV(Math.min(130.0, e.getFOV() * 1.22));
    }

    public static void render(RenderGuiEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (!active() || mc.options.hideGui) return;
        GuiGraphics g = e.getGuiGraphics();
        int w = g.guiWidth(), h = g.guiHeight();
        RenderSystem.enableBlend();
        if (!com.d4v1dx.cataclysm.client.render.BodyCamPost.active()) {
            // fallback when the lens pass is unavailable (shader packs): vignette and grain on the HUD
            g.blit(VIGNETTE, 0, 0, w, h, 0f, 0f, 256, 256, 256, 256);
            for (int i = 0; i < 260; i++) {
                int x = RANDOM.nextInt(w), y = RANDOM.nextInt(h);
                g.fill(x, y, x + 1, y + 1, RANDOM.nextBoolean() ? 0x16FFFFFF : 0x1A000000);
            }
        }
        // evidence-camera style stamp, top right
        String stamp = ZonedDateTime.now(java.time.ZoneOffset.UTC).format(TIME);
        int x = w - 8 - mc.font.width(stamp);
        g.drawString(mc.font, stamp, x, 8, 0xFFF4F4F4, false);
        String id = "BODY CAM  BC" + String.format("%05d", Math.abs(mc.player.getUUID().hashCode()) % 100000);
        g.drawString(mc.font, id, w - 8 - mc.font.width(id), 18, 0xFFE6E6E6, false);
        RenderSystem.disableBlend();
    }

    /** Fisheye for the world-only distortion pass: used only when the HUD (and with it the lens pass) is hidden. */
    public static float fisheye() {
        return active() && Minecraft.getInstance().options.hideGui ? FISHEYE * 0.7f : 0f;
    }

    public static float motionBlur() {
        return blur;
    }

    public static float exposure() {
        return exposure;
    }
}
