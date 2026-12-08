package com.d4v1dx.cataclysm.client.fps;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.player.Player;

/**
 * Drives the first-person rig: idle and walk loops blended by movement speed, one-shot fire and reload actions
 * cross-faded over them, and reload foley timed to the animation (magazine out 0.30 s, in 1.05 s, slide 1.40 s).
 */
public final class FpsAnimator {
    public static final FpsAnimator INSTANCE = new FpsAnimator();

    private float baseTime, walkWeight;
    private FpsRig.Clip action;
    private float actionTime;
    private long lastNanos;
    private int cuesPlayed;
    private float[] a, b, c;

    private FpsAnimator() {
    }

    public void fire(FpsRig rig) {
        start(rig.clip("Fire"));
        Minecraft mc = Minecraft.getInstance();
        flashFrames = 3;
        flashNanos = System.nanoTime();
    }

    private int flashFrames;
    private long flashNanos;

    public void reload(FpsRig rig, boolean empty) {
        start(rig.clip(empty ? "Reload_full" : "Reload_easy"));
    }

    public boolean playingFullReload() {
        syncActionTime();
        return action != null && action.name().endsWith("Reload_full") && actionTime < action.duration();
    }

    public void cancelReload() {
        if (action != null && action.name().contains("Reload")) action = null;
    }

    public boolean busyReloading() {
        syncActionTime();
        return action != null && action.name().contains("Reload") && actionTime < action.duration();
    }

    private long actionStart;

    private void start(FpsRig.Clip clip) {
        if (clip == null) return;
        action = clip;
        actionTime = 0f;
        actionStart = System.nanoTime();
        cuesPlayed = 0;
    }

    private void syncActionTime() {
        if (action != null) actionTime = (System.nanoTime() - actionStart) / 1e9f;
    }

    /**
     * Muzzle flash strength for this frame (call once per rendered frame): shown for at least three frames and 40 ms,
     * so it reads at any frame rate, full on the first frame and fading after.
     */
    public float flash() {
        long age = System.nanoTime() - flashNanos;
        if (flashFrames <= 0 && age > 40_000_000L) return 0f;
        float v = flashFrames == 3 ? 1f : flashFrames == 2 ? 0.75f : 0.45f;
        if (flashFrames > 0) flashFrames--;
        return v;
    }

    /** Advances time from the real clock and returns the blended pose (joints*12). */
    public float[] update(FpsRig rig, Player player) {
        long now = System.nanoTime();
        float dt = lastNanos == 0 ? 0f : Math.min(0.1f, (now - lastNanos) / 1e9f);
        lastNanos = now;
        if (Minecraft.getInstance().isPaused()) dt = 0f;
        int n = rig.joints * 12;
        if (a == null || a.length != n) {
            a = new float[n];
            b = new float[n];
            c = new float[n];
        }
        float speed = (float) player.getDeltaMovement().horizontalDistance();
        float targetWalk = player.onGround() && speed > 0.03f ? Math.min(1f, speed / 0.12f) : 0f;
        targetWalk *= 1f - 0.75f * GunMotion.INSTANCE.aim - 0.6f * GunMotion.INSTANCE.sprint; // aiming steadies, sprint uses its own pose
        walkWeight += (targetWalk - walkWeight) * Math.min(1f, dt * 6f);
        baseTime += dt * (0.8f + 0.6f * walkWeight);

        FpsRig.Clip idle = rig.clip("Idle"), walk = rig.clip("Walk");
        rig.sample(idle, baseTime, true, a);
        if (walk != null && walkWeight > 0.01f) {
            rig.sample(walk, baseTime * 1.1f, true, b);
            lerp(a, b, walkWeight);
        }
        if (action != null) {
            syncActionTime();
            float dur = action.duration();
            if (actionTime >= dur + 0.12f) {
                action = null;
            } else {
                rig.sample(action, actionTime, false, c);
                float fadeIn = Math.min(1f, actionTime / 0.04f);
                float fadeOut = Math.min(1f, (dur + 0.12f - actionTime) / 0.12f);
                lerp(a, c, Math.min(fadeIn, fadeOut));
            }
        }
        return a;
    }

    private static void lerp(float[] dst, float[] src, float t) {
        for (int i = 0; i < dst.length; i++) dst[i] += (src[i] - dst[i]) * t;
    }
}
