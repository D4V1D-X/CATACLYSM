package com.d4v1dx.cataclysm.client.fps;

import com.d4v1dx.cataclysm.client.BodyCam;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/**
 * Procedural layer on top of the baked clips, in the spirit of TaCZ / modern shooters: draw, aim down sights (the
 * sights are solved from the mesh so they line up with the screen centre), sprint pose, inspect with a press check,
 * pistol-whip melee, fire-selector flick, spring-driven recoil, inertia sway from mouse movement, walk / sprint bob,
 * jump and landing, crouch, strafe roll, breathing, wall collision (high ready) and slide lock on an empty magazine.
 * Everything is applied to the whole view model in view space, pivoting around the gun.
 */
public final class GunMotion {
    public static final GunMotion INSTANCE = new GunMotion();
    /** joint indices in pistol.fpsr (same order as the GLB skin) */
    static final int PBODY = 74, SLIDE = 75;
    static final float SLIDE_TRAVEL = 0.0567f;

    public static final float DRAW_TIME = 0.55f, INSPECT_TIME = 3.1f, MELEE_TIME = 0.55f, MODE_TIME = 0.42f;

    // ADS solution (view space)
    private boolean solved;
    private final Quaternionf adsRot = new Quaternionf();
    private final Vector3f adsMove = new Vector3f();
    private final Vector3f pivotHip = new Vector3f(), pivotAds = new Vector3f();

    private long lastNanos;
    private float time;
    public float aim, sprint, crouch, collide, strafe;
    private float drawT = 99f, inspectT = -1f, meleeT = -1f, modeT = -1f, dryT = -1f;
    private boolean meleeSent;
    private float lastYaw, lastPitch;
    private boolean wasOnGround = true;
    private double lastVy;
    private final Spring kick = new Spring(), rise = new Spring(), roll = new Spring(), yaw = new Spring();
    private final Spring swayYaw = new Spring(), swayPitch = new Spring(), land = new Spring(), sprintKick = new Spring();
    private boolean wasSprinting;
    private float swayTargetYaw, swayTargetPitch;
    private final java.util.Random rand = new java.util.Random();

    private GunMotion() {
    }

    private static final class Spring {
        float x, v;

        void step(float dt, float k, float c, float target) {
            int n = Math.max(1, (int) Math.ceil(dt / 0.004f));
            float h = dt / n;
            for (int i = 0; i < n; i++) {
                v += (k * (target - x) - c * v) * h;
                x += v * h;
            }
        }
    }

    // ---- triggers ----
    public void startDraw() {
        drawT = 0f;
        inspectT = meleeT = modeT = -1f;
    }

    public void startInspect() {
        if (busy() || aim > 0.2f) return;
        inspectT = 0f;
    }

    public boolean startMelee() {
        if (meleeT >= 0f || drawing()) return false;
        inspectT = -1f;
        meleeT = 0f;
        meleeSent = false;
        return true;
    }

    public void startModeSwitch() {
        inspectT = -1f;
        modeT = 0f;
    }

    public void cancelInspect() {
        inspectT = -1f;
    }

    public boolean drawing() {
        return drawT < DRAW_TIME;
    }

    public boolean inspecting() {
        return inspectT >= 0f;
    }

    /** an animation that stops firing / aiming */
    public boolean busy() {
        return drawing() || meleeT >= 0f || inspectT >= 0f;
    }

    public boolean blocksFire() {
        return drawT < DRAW_TIME * 0.75f || meleeT >= 0f || sprint > 0.35f;
    }

    public void onFire(boolean aiming) {
        inspectT = -1f;
        float m = aiming ? 0.55f : 1f;
        kick.v += 1.9f * m;
        rise.v += (300f + rand.nextFloat() * 90f) * m;
        roll.v += (rand.nextFloat() - 0.35f) * 260f * m;
        yaw.v += (rand.nextFloat() - 0.5f) * 120f * m;
    }

    public void onDry() {
        dryT = 0f;
    }

    /** True once per melee, at the moment of impact. */
    public boolean meleeImpact() {
        if (meleeT >= 0.18f && !meleeSent) {
            meleeSent = true;
            return true;
        }
        return false;
    }

    /** Slide pulled back by a press check during the inspect (0..1 of full travel). */
    public float pressCheck() {
        if (inspectT < 0f) return 0f;
        return 0.38f * bump(inspectT, 2.30f, 2.45f, 2.62f, 2.78f);
    }

    private static float bump(float t, float a, float b, float c, float d) {
        if (t <= a || t >= d) return 0f;
        if (t < b) return smooth((t - a) / (b - a));
        if (t <= c) return 1f;
        return 1f - smooth((t - c) / (d - c));
    }

    private static float smooth(float x) {
        x = Mth.clamp(x, 0f, 1f);
        return x * x * (3f - 2f * x);
    }

    // ---- ADS solve ----
    private void solve(FpsRig rig) {
        solved = true;
        FpsRig.Clip idle = rig.clip("Idle");
        if (idle == null || rig.joints <= SLIDE) return;
        float[] pose = new float[rig.joints * 12];
        rig.sample(idle, 0f, false, pose);
        int o = PBODY * 12;
        Matrix3f rb = new Matrix3f(
                pose[o], pose[o + 4], pose[o + 8],
                pose[o + 1], pose[o + 5], pose[o + 9],
                pose[o + 2], pose[o + 6], pose[o + 10]); // column-major constructor
        Vector3f tb = new Vector3f(pose[o + 3], pose[o + 7], pose[o + 11]);
        // rear sight: top of the slide, rearmost point (bind space: barrel +Z, up +Y)
        float top = -1e9f;
        for (int m = 0; m < rig.meshes; m++) {
            if (rig.texSlot[m] == 0) continue;
            float[] p = rig.pos[m];
            for (int v = 0; v < p.length / 3; v++) if (dominant(rig, m, v) == SLIDE) top = Math.max(top, p[v * 3 + 1]);
        }
        float rearZ = 1e9f, sx = 0f;
        int cnt = 0;
        for (int m = 0; m < rig.meshes; m++) {
            if (rig.texSlot[m] == 0) continue;
            float[] p = rig.pos[m];
            for (int v = 0; v < p.length / 3; v++) {
                if (dominant(rig, m, v) != SLIDE || p[v * 3 + 1] < top - 0.004f) continue;
                rearZ = Math.min(rearZ, p[v * 3 + 2]);
                sx += p[v * 3];
                cnt++;
            }
        }
        if (cnt == 0) return;
        Vector3f s = new Vector3f(sx / cnt, top, rearZ);
        Matrix3f ry = new Matrix3f().rotationY((float) Math.PI);
        Vector3f off = new Vector3f(FpsRenderer.OFFSET_X, FpsRenderer.OFFSET_Y, FpsRenderer.OFFSET_Z);
        // current bind->view rotation and the correction that makes it upright and pointing straight ahead
        Matrix3f cur = new Matrix3f(ry).mul(rb);
        Matrix3f corr = new Matrix3f(ry).mul(new Matrix3f(cur).transpose());
        corr.getNormalizedRotation(adsRot);
        Vector3f gunCenter = new Vector3f(tb);
        ry.transform(gunCenter).add(off);
        pivotHip.set(gunCenter);
        Vector3f sv = rb.transform(new Vector3f(s)).add(tb);
        ry.transform(sv).add(off);
        adsRot.transform(sv);
        Vector3f target = new Vector3f(0f, -0.0045f, -0.30f);
        adsMove.set(target).sub(sv);
        Vector3f c2 = adsRot.transform(new Vector3f(gunCenter)).add(adsMove);
        pivotAds.set(c2);
    }

    private static int dominant(FpsRig rig, int m, int v) {
        float[] w = rig.wts[m];
        byte[] j = rig.jnt[m];
        int best = 0;
        for (int k = 1; k < 4; k++) if (w[v * 4 + k] > w[v * 4 + best]) best = k;
        return j[v * 4 + best] & 0xFF;
    }

    // ---- per frame ----
    public void update(Player p, float pt, boolean aiming, boolean reloading) {
        long now = System.nanoTime();
        float dt = lastNanos == 0 ? 0f : Math.min(0.05f, (now - lastNanos) / 1e9f);
        lastNanos = now;
        Minecraft mc = Minecraft.getInstance();
        if (mc.isPaused()) dt = 0f;
        time += dt;
        drawT += dt;
        if (inspectT >= 0f && (inspectT += dt) > INSPECT_TIME) inspectT = -1f;
        if (meleeT >= 0f && (meleeT += dt) > MELEE_TIME) meleeT = -1f;
        if (modeT >= 0f && (modeT += dt) > MODE_TIME) modeT = -1f;
        if (dryT >= 0f && (dryT += dt) > 0.2f) dryT = -1f;

        boolean bc = BodyCam.active();
        aim = approach(aim, aiming ? 1f : 0f, dt / 0.19f);
        boolean sprinting = (p.isSprinting() || com.d4v1dx.cataclysm.client.GunClient.forceSprint) && !aiming;
        sprint = approach(sprint, sprinting ? 1f : 0f, dt / (sprinting ? 0.22f : 0.14f));
        if (sprinting != wasSprinting) sprintKick.v += sprinting ? -2.2f : 2.6f;
        wasSprinting = sprinting;
        sprintKick.step(dt, 140f, 11f, 0f);
        crouch = approach(crouch, p.isCrouching() ? 1f : 0f, dt / 0.15f);
        strafe = approach(strafe, Mth.clamp(p.xxa, -1f, 1f), dt / 0.2f);

        // weapon collision: something solid right in front pushes the gun into high ready
        float want = 0f;
        Vec3 eye = p.getEyePosition(pt);
        Vec3 end = eye.add(p.getViewVector(pt).scale(0.95));
        HitResult hr = p.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        if (hr.getType() != HitResult.Type.MISS) want = Mth.clamp((float) (1.0 - hr.getLocation().distanceTo(eye) / 0.95) * 1.6f, 0f, 1f);
        collide = approach(collide, want, dt / 0.15f);

        // inertia sway: the gun lags behind the view while turning
        float yawNow = p.getViewYRot(pt), pitchNow = p.getViewXRot(pt);
        float dYaw = Mth.wrapDegrees(yawNow - lastYaw), dPitch = pitchNow - lastPitch;
        lastYaw = yawNow;
        lastPitch = pitchNow;
        if (dt > 0f) {
            float lag = (bc ? 0.05f : 0.032f) * (1f - aim * 0.6f);
            swayTargetYaw = Mth.clamp(-dYaw / dt * lag, -9f, 9f);
            swayTargetPitch = Mth.clamp(-dPitch / dt * lag, -7f, 7f);
        }
        swayYaw.step(dt, 90f, 13f, swayTargetYaw);
        swayPitch.step(dt, 90f, 13f, swayTargetPitch);

        // jump and landing
        boolean ground = p.onGround();
        double vy = p.getDeltaMovement().y;
        if (ground && !wasOnGround && lastVy < -0.1) land.v -= (float) Math.min(1.6, -lastVy * 2.6);
        if (!ground && wasOnGround && vy > 0.1) land.v -= 0.45f;
        wasOnGround = ground;
        lastVy = vy;
        land.step(dt, 160f, 14f, 0f);

        kick.step(dt, 420f, 28f, 0f);
        rise.step(dt, 230f, 21f, 0f);
        roll.step(dt, 200f, 20f, 0f);
        yaw.step(dt, 220f, 22f, 0f);
    }

    private static float approach(float v, float target, float step) {
        return v < target ? Math.min(target, v + step) : Math.max(target, v - step);
    }

    /** Pushes the procedural transforms; call right before the base framing (offset + 180 degree turn). */
    public void apply(PoseStack ps, FpsRig rig, Player p, float pt) {
        if (!solved) solve(rig);
        boolean bc = BodyCam.active();
        float a = easeInOut(aim);
        float hip = 1f - a * 0.75f;
        float sp = easeInOut(sprint);
        Vector3f pv = new Vector3f(pivotHip).lerp(pivotAds, a);

        float tx = 0f, ty = 0f, tz = 0f, rx = 0f, ry = 0f, rz = 0f;

        // walk / sprint bob (figure eight)
        float walk = Mth.lerp(pt, p.walkDistO, p.walkDist);
        float bob = Mth.clamp(Mth.lerp(pt, p.oBob, p.bob) * 9f, 0f, 1.4f);
        float ph = walk * (float) Math.PI;
        float bobAmp = bob * hip * (1f - sp * 0.65f); // the run cycle below takes over while sprinting
        tx += Mth.sin(ph) * 0.011f * bobAmp;
        ty += -Math.abs(Mth.cos(ph)) * 0.013f * bobAmp;
        rz += Mth.sin(ph) * 2.0f * bobAmp;
        ry += Mth.sin(ph) * 1.1f * bobAmp;
        rx += -Math.abs(Mth.cos(ph)) * 1.2f * bobAmp;

        // breathing
        float br = 1f - sp;
        ty += Mth.sin(time * 1.7f) * 0.0022f * br * (1f - a * 0.4f);
        rx += Mth.sin(time * 1.7f + 1.1f) * 0.35f * br;
        ry += Mth.sin(time * 0.9f) * 0.25f * br;

        // inertia sway
        ry += swayYaw.x;
        rx += swayPitch.x;
        rz += swayYaw.x * 0.6f;
        tx += -swayYaw.x * 0.0016f;
        ty += swayPitch.x * 0.0012f;

        // strafe roll, crouch, landing
        rz += strafe * 4.5f * hip;
        tx += strafe * -0.006f * hip;
        ty += crouch * 0.006f;
        tz += crouch * 0.008f;
        rz += -crouch * 5f * hip;
        ty += land.x * 0.03f;
        rx += land.x * 6f;

        // sprint: pistol carried low and canted in, arms pumping with the stride
        tx += -0.02f * sp;
        ty += -0.055f * sp;
        tz += 0.03f * sp;
        rx += -30f * sp;
        ry += 28f * sp;
        rz += 18f * sp;
        if (sp > 0.01f) {
            float stride = Mth.sin(ph);                                   // left / right
            float lift = Math.abs(Mth.sin(ph));                           // between footfalls
            float plant = (float) Math.pow(Math.abs(Mth.cos(ph)), 6.0);   // the moment a foot lands
            float pump = Mth.cos(ph * 2f);                                // forward / back, twice a cycle
            float run = sp * Mth.clamp(bob * 1.2f + 0.25f, 0f, 1.2f);
            tx += stride * 0.034f * run;
            ty += (lift * 0.026f - plant * 0.03f) * run;
            tz += pump * 0.014f * run;
            rz += stride * 11f * run;
            ry += stride * 7f * run;
            rx += (-lift * 5f + plant * 7f) * run;
            // breathing hard: a faster, deeper heave on top
            ty += Mth.sin(time * 5.2f) * 0.004f * sp;
            rx += Mth.sin(time * 5.2f + 0.8f) * 0.9f * sp;
        }
        // entering / leaving the sprint: the gun swings down or comes back up with a little overshoot
        rx += sprintKick.x * 9f;
        ty += sprintKick.x * 0.02f;

        // wall collision: high ready
        float c = easeInOut(collide) * (1f - sp);
        ty += 0.02f * c;
        tz += 0.09f * c;
        rx += 38f * c;

        // draw from the holster
        if (drawT < DRAW_TIME) {
            float e = 1f - backOut(Mth.clamp(drawT / DRAW_TIME, 0f, 1f));
            tx += 0.03f * e;
            ty += -0.3f * e;
            tz += 0.06f * e;
            rx += -60f * e;
            rz += 25f * e;
        }

        // inspect: show the left side, flip to the right side, press check, back
        if (inspectT >= 0f) {
            float[] k = keyframes(inspectT, INSPECT_KEYS);
            tx += k[0]; ty += k[1]; tz += k[2]; rx += k[3]; ry += k[4]; rz += k[5];
        }
        // melee: wind up, strike forward
        if (meleeT >= 0f) {
            float[] k = keyframes(meleeT, MELEE_KEYS);
            tx += k[0]; ty += k[1]; tz += k[2]; rx += k[3]; ry += k[4]; rz += k[5];
        }
        // fire selector: thumb flick
        if (modeT >= 0f) {
            float[] k = keyframes(modeT, MODE_KEYS);
            tx += k[0]; ty += k[1]; tz += k[2]; rx += k[3]; ry += k[4]; rz += k[5];
        }
        // dry fire: trigger pull nudge
        if (dryT >= 0f) rx += Mth.sin(Mth.clamp(dryT / 0.2f, 0f, 1f) * (float) Math.PI) * 0.8f;

        // bodycam: arms pushed out towards the middle of the frame (the wide lens makes them reach far)
        if (bc) {
            float na = 1f - a;
            tx += -0.05f * na;
            ty += 0.014f * na;
            tz += -0.05f * na;
        }

        // recoil springs
        tz += kick.x * 0.022f;
        rx += rise.x * 0.045f;
        rz += roll.x * 0.03f;
        ry += yaw.x * 0.03f;

        ps.translate(tx, ty, tz);
        ps.translate(pv.x, pv.y, pv.z);
        ps.mulPose(Axis.YP.rotationDegrees(ry));
        ps.mulPose(Axis.XP.rotationDegrees(rx));
        ps.mulPose(Axis.ZP.rotationDegrees(rz));
        ps.translate(-pv.x, -pv.y, -pv.z);
        // aim down sights
        if (a > 0f) {
            ps.translate(adsMove.x * a, adsMove.y * a, adsMove.z * a);
            ps.mulPose(new Quaternionf().slerp(adsRot, a));
        }
    }

    // tx ty tz rx ry rz at time t
    private static final float[][] INSPECT_KEYS = {
            {0.00f, 0, 0, 0, 0, 0, 0},
            {0.50f, -0.05f, 0.035f, 0.035f, 10f, 38f, 55f},
            {1.20f, -0.045f, 0.04f, 0.03f, 5f, 33f, 48f},
            {1.70f, -0.025f, 0.02f, 0.03f, -8f, -34f, -62f},
            {2.20f, -0.028f, 0.025f, 0.028f, -4f, -28f, -55f},
            {2.40f, -0.02f, 0.03f, 0.03f, 4f, -8f, -14f},
            {2.75f, -0.02f, 0.03f, 0.03f, 4f, -6f, -12f},
            {3.10f, 0, 0, 0, 0, 0, 0},
    };
    private static final float[][] MELEE_KEYS = {
            {0.00f, 0, 0, 0, 0, 0, 0},
            {0.12f, 0.02f, 0.01f, 0.05f, 18f, -8f, -12f},
            {0.22f, -0.06f, 0.01f, -0.13f, -30f, 25f, 32f},
            {0.32f, -0.05f, 0f, -0.1f, -24f, 20f, 26f},
            {0.55f, 0, 0, 0, 0, 0, 0},
    };
    private static final float[][] MODE_KEYS = {
            {0.00f, 0, 0, 0, 0, 0, 0},
            {0.12f, 0.012f, 0.008f, 0.01f, 4f, -10f, -20f},
            {0.26f, 0.012f, 0.008f, 0.01f, 3f, -9f, -18f},
            {0.42f, 0, 0, 0, 0, 0, 0},
    };

    private static float[] keyframes(float t, float[][] keys) {
        float[] out = new float[6];
        for (int i = 0; i < keys.length - 1; i++) {
            float[] k0 = keys[i], k1 = keys[i + 1];
            if (t >= k0[0] && t <= k1[0]) {
                float f = easeInOut((t - k0[0]) / (k1[0] - k0[0]));
                for (int c = 0; c < 6; c++) out[c] = k0[c + 1] + (k1[c + 1] - k0[c + 1]) * f;
                break;
            }
        }
        return out;
    }

    private static float easeInOut(float x) {
        x = Mth.clamp(x, 0f, 1f);
        return x * x * (3f - 2f * x);
    }

    private static float backOut(float x) {
        float c1 = 1.4f, c3 = c1 + 1f;
        float y = x - 1f;
        return 1f + c3 * y * y * y + c1 * y * y;
    }

    /** Holds the slide back (empty magazine or press check) on top of whatever the clip is doing. */
    public void modifyPose(float[] pose, FpsRig rig, boolean slideLocked) {
        if (rig.joints <= SLIDE) return;
        float back = Math.max(slideLocked ? 1f : 0f, pressCheck()) * SLIDE_TRAVEL;
        if (back <= 0f) return;
        int b = PBODY * 12, s = SLIDE * 12;
        // current slide displacement along the barrel, in bind space
        float dx = pose[s + 3] - pose[b + 3], dy = pose[s + 7] - pose[b + 7], dz = pose[s + 11] - pose[b + 11];
        float along = pose[b + 2] * dx + pose[b + 6] * dy + pose[b + 10] * dz; // column 2 of the body rotation (bind +Z)
        float sc = pose[b + 2] * pose[b + 2] + pose[b + 6] * pose[b + 6] + pose[b + 10] * pose[b + 10];
        if (-along / Math.max(1e-6f, sc) >= back) return;
        for (int r = 0; r < 3; r++) {
            for (int c = 0; c < 3; c++) pose[s + r * 4 + c] = pose[b + r * 4 + c];
            pose[s + r * 4 + 3] = pose[b + r * 4 + 3] - pose[b + r * 4 + 2] * back;
        }
    }
}
