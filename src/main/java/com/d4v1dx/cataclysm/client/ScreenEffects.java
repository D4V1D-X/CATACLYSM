package com.d4v1dx.cataclysm.client;

import com.d4v1dx.cataclysm.util.Noise;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.FogRenderer;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.ViewportEvent;

/**
 * Camera-side effects: trauma-based screen shake (scaled by distance and power, triggered when the shock front
 * actually reaches you), FOV punch, a blinding flash that depends on whether you were looking at the blast,
 * and thick tinted fog while the camera is inside a smoke or dust cloud.
 */
public final class ScreenEffects {
    private static float trauma;
    private static float flash, flashWarm;
    /** nuclear white-out, driven by NukeGlare */
    private static float nukeWash;
    private static float fovKick;
    private static float smoke, smokeTarget;
    private static final float[] smokeColor = {0.3f, 0.3f, 0.3f};
    private static float time;

    private ScreenEffects() {
    }

    public static void reset() {
        trauma = flash = fovKick = smoke = smokeTarget = nukeWash = 0f;
    }

    public static void addTrauma(float t) {
        trauma = Math.min(1.5f, trauma + t);
    }

    public static void addFlash(float f, boolean warm) {
        if (f <= 0.01f) return;
        flash = Math.min(1.2f, flash + f);
        flashWarm = warm ? 1f : 0.4f;
    }

    public static void setNukeWash(float w) {
        nukeWash = w;
    }

    public static String debug() {
        return String.format("smoke %.2f (%.2f %.2f %.2f) flash %.2f wash %.2f trauma %.2f", smoke, smokeColor[0], smokeColor[1], smokeColor[2], flash, nukeWash, trauma);
    }

    public static float nukeWash() {
        return nukeWash;
    }

    public static void onShockArrival(float strength) {
        addTrauma(strength * 0.9f);
        fovKick = Math.min(1f, fovKick + strength * 0.6f);
    }

    public static void setSmoke(float density, float[] color) {
        smokeTarget = Math.min(1.5f, density * 0.6f);
        if (density > 0.01f) {
            smokeColor[0] = color[0];
            smokeColor[1] = color[1];
            smokeColor[2] = color[2];
        }
    }

    public static void tick() {
        time += 1f;
        trauma = Math.max(0f, trauma - 0.035f - trauma * 0.06f);
        flash *= 0.62f;
        if (flash < 0.004f) flash = 0f;
        fovKick *= 0.78f;
        smoke += (smokeTarget - smoke) * 0.15f;
    }

    public static void onCameraAngles(ViewportEvent.ComputeCameraAngles e) {
        if (trauma <= 0.001f || FxSettings.screenShake <= 0f) return;
        float t = time + (float) e.getPartialTick();
        float shake = trauma * trauma * FxSettings.screenShake;
        float f = 1.6f;
        e.setYaw(e.getYaw() + 6f * shake * (Noise.value2(t * f, 1.7f, 401) - 0.5f) * 2f);
        e.setPitch(e.getPitch() + 5f * shake * (Noise.value2(t * f, 5.3f, 402) - 0.5f) * 2f);
        e.setRoll(e.getRoll() + 4f * shake * (Noise.value2(t * f, 9.1f, 403) - 0.5f) * 2f);
    }

    public static void onFov(ViewportEvent.ComputeFov e) {
        if (!FxSettings.cameraEffects || fovKick < 0.01f) return;
        e.setFOV(e.getFOV() * (1.0 + fovKick * 0.09));
    }

    public static void onFog(ViewportEvent.RenderFog e) {
        if (!FxSettings.cameraEffects || smoke < 0.03f || e.getMode() != FogRenderer.FogMode.FOG_TERRAIN) return;
        float k = Math.min(1f, smoke);
        float far = e.getFarPlaneDistance();
        e.setFarPlaneDistance(far + (4f - far) * k * 0.9f);
        e.setNearPlaneDistance(e.getNearPlaneDistance() * (1f - k));
        e.setCanceled(true);
    }

    public static void onFogColor(ViewportEvent.ComputeFogColor e) {
        if (!FxSettings.cameraEffects || smoke < 0.03f) return;
        float k = Math.min(1f, smoke) * 0.85f;
        e.setRed(e.getRed() + (smokeColor[0] - e.getRed()) * k);
        e.setGreen(e.getGreen() + (smokeColor[1] - e.getGreen()) * k);
        e.setBlue(e.getBlue() + (smokeColor[2] - e.getBlue()) * k);
    }

    public static void onGui(RenderGuiEvent.Post e) {
        if ((flash <= 0.004f && nukeWash <= 0.004f) || !FxSettings.cameraEffects) return;
        GuiGraphics g = e.getGuiGraphics();
        int w = g.guiWidth(), h = g.guiHeight();
        if (nukeWash > 0.004f) {
            // the nuclear white-out covers everything, the HUD too
            int wa = (int) (Math.min(1f, nukeWash) * 255);
            g.fill(0, 0, w, h, (wa << 24) | 0xFFFDF6);
        }
        if (flash <= 0.004f) return;
        float a = Math.min(0.92f, flash);
        int r = 255, gr = (int) (255 - 40 * flashWarm), b = (int) (255 - 110 * flashWarm);
        g.fill(0, 0, w, h, ((int) (a * 255) << 24) | (r << 16) | (gr << 8) | b);
    }
}
