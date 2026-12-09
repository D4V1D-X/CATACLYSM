package com.d4v1dx.cataclysm.client.smoke;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.client.FxSettings;
import com.d4v1dx.cataclysm.client.fx.FxLight;
import com.d4v1dx.cataclysm.client.fx.Wind;
import com.d4v1dx.cataclysm.client.render.FxShaders;
import com.d4v1dx.cataclysm.client.render.SoftDepth;
import com.d4v1dx.cataclysm.network.ExplosionFxPacket;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.lwjgl.BufferUtils;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL13;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * Owns the smoke volumes: creates them from explosions (or feeds an existing cloud when a blast goes off inside it),
 * steps the simulation on a worker thread once per tick, keeps the block masks up to date, and ray-marches the
 * volumes on the GPU (fx_smoke) against the scene depth, so smoke is lit by the sun, shadows itself, glows while hot
 * and is cut cleanly by every wall, floor and ceiling.
 */
public final class SmokeSystem {
    public static final SmokeSystem INSTANCE = new SmokeSystem();
    private static final int MAX_VOLUMES = 8;
    private static final int[] CELL_BUDGET = {40_000, 70_000, 120_000, 180_000};
    private static final int[] STEPS = {24, 36, 52, 72};

    private final List<SmokeVolume> volumes = new ArrayList<>();
    private final List<Runnable> pending = new ArrayList<>();
    private final Map<SmokeVolume, ByteBuffer> uploadBuffers = new IdentityHashMap<>();
    private final Map<SmokeVolume, Long> uploadTime = new IdentityHashMap<>();
    private CompletableFuture<Void> running;
    private final BufferBuilder buffer = new BufferBuilder(2048);
    private float time;

    private SmokeSystem() {
    }

    public int count() {
        return volumes.size();
    }

    public float totalMass() {
        float m = 0f;
        for (SmokeVolume v : volumes) m += v.totalMass * v.h * v.h * v.h;
        return m;
    }

    /** Smoke inside a world-space box, in block volumes of thick smoke (self test / debugging). */
    public double massIn(double x0, double y0, double z0, double x1, double y1, double z1) {
        finishStep();
        double m = 0;
        for (SmokeVolume v : volumes) {
            double c3 = v.h * v.h * v.h;
            for (int z = 0; z < v.nz; z++) {
                double wz = v.oz + (z + 0.5) * v.h;
                if (wz < z0 || wz > z1) continue;
                for (int y = 0; y < v.ny; y++) {
                    double wy = v.oy + (y + 0.5) * v.h;
                    if (wy < y0 || wy > y1) continue;
                    for (int x = 0; x < v.nx; x++) {
                        double wx = v.ox + (x + 0.5) * v.h;
                        if (wx < x0 || wx > x1) continue;
                        m += v.d[v.idx(x, y, z)] * c3;
                    }
                }
            }
        }
        return m;
    }

    public String stats() {
        StringBuilder sb = new StringBuilder();
        for (SmokeVolume v : volumes) {
            sb.append(String.format("[%dx%dx%d h=%.1f mass=%.0f age=%d] ", v.nx, v.ny, v.nz, v.h, v.totalMass * v.h * v.h * v.h, v.age));
        }
        return sb.toString();
    }

    // ------------------------------------------------------------------ events (main thread)

    public void onExplosion(ExplosionFxPacket pkt) {
        if (!FxSettings.volumetric) return;
        synchronized (pending) {
            pending.add(() -> spawn(pkt));
        }
    }

    /** A cloud from something other than an explosion (rocket exhaust, fires...): queued like explosion clouds. */
    public void emit(double x, double y, double z, float power, float blocksOfSmoke, float[] color, float heat, int ticks) {
        if (!FxSettings.volumetric) return;
        long seed = Double.doubleToLongBits(x * 13 + z * 7 + y);
        synchronized (pending) {
            // a smoke screen (lots of cold smoke) gets a wide, low volume and a broad source, so it spreads into a
            // bank across the ground instead of piling up into a column that fills (and shows) its box
            if (heat < 1f && blocksOfSmoke >= 1000f) pending.add(() -> spawnScreen(x, y, z, blocksOfSmoke * FxSettings.smokeDensity, color, heat, ticks, seed));
            else pending.add(() -> spawnCloud(x, y, z, power, blocksOfSmoke * FxSettings.smokeDensity, color, heat, ticks, seed, 1f));
        }
    }

    private void spawn(ExplosionFxPacket pkt) {
        float p = Math.max(0.5f, pkt.power);
        boolean water = (pkt.flags & ExplosionFxPacket.FLAG_WATER) != 0;
        boolean burning = (pkt.flags & ExplosionFxPacket.FLAG_BURNING) != 0;
        float blocksOfSmoke = 50f * (float) Math.pow(p, 1.45) * FxSettings.smokeDensity * (water ? 0.6f : 1f);
        spawnCloud(pkt.x, pkt.y, pkt.z, p, blocksOfSmoke, smokeColor(pkt.dustColor, water, burning), water ? 0.6f : 2.0f,
                Math.min(30, 8 + (int) p), pkt.seed * 0x9E3779B97F4A7C15L, 1f);
    }

    private void spawnScreen(double px, double py, double pz, float blocksOfSmoke, float[] col, float heat, int ticks, long seed) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        float ext = clamp((float) Math.sqrt(blocksOfSmoke) * 0.9f, 20f, 48f);
        float down = 4f, up = clamp(blocksOfSmoke / (ext * ext) * 6f + 10f, 14f, 26f);
        int budget = CELL_BUDGET[Math.max(0, Math.min(3, FxSettings.quality))];
        float h = 0.5f;
        while (cells(ext, down + up, h) > budget && h < 2f) h *= 2f;
        int nx = Math.max(8, (int) Math.ceil(2f * ext / h)), nz = nx, ny = Math.max(8, (int) Math.ceil((down + up) / h));
        if ((long) nx * ny * nz > budget * 2L) return;
        double ox = Math.floor((px - ext) / h) * h, oy = Math.floor((py - down) / h) * h, oz = Math.floor((pz - ext) / h) * h;
        SmokeVolume v = new SmokeVolume(ox, oy, oz, nx, ny, nz, h, col[0], col[1], col[2]);
        v.scanAll(level);
        // several canisters scattered around the impact, each pouring out a share of the cloud
        java.util.Random rnd = new java.util.Random(seed);
        int sources = 7;
        for (int i = 0; i < sources; i++) {
            double a = rnd.nextDouble() * Math.PI * 2, d = i == 0 ? 0 : ext * (0.2 + 0.35 * rnd.nextDouble());
            v.inject(px + Math.cos(a) * d, py, pz + Math.sin(a) * d, 3.5f, blocksOfSmoke / sources, ticks + rnd.nextInt(20), heat, seed + i);
        }
        evictFor(v);
        volumes.add(v);
        com.d4v1dx.cataclysm.client.ClientSelfTest.onSmokeScreen();
    }

    private void spawnCloud(double px, double py, double pz, float p, float blocksOfSmoke, float[] col, float heat, int ticks, long seed, float pushMul) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        float srcRadius = Math.max(1.2f, p * 0.45f);

        // the pressure wave also shoves smoke that is already hanging around
        for (SmokeVolume v : volumes) {
            if (px > v.ox - p * 3 && px < v.maxX() + p * 3 && py > v.oy - p * 3 && py < v.maxY() + p * 3
                    && pz > v.oz - p * 3 && pz < v.maxZ() + p * 3) v.blastPush(px, py, pz, p * 2.6f, (5f + p * 0.8f) * pushMul);
        }
        // a blast inside an existing cloud feeds that cloud (chain reactions share one smoke)
        for (SmokeVolume v : volumes) {
            if (v.contains(px, py, pz, Math.max(4.0, p * 2.0))) {
                v.inject(px, py, pz, srcRadius, blocksOfSmoke, ticks, heat, seed);
                return;
            }
        }
        // new volume sized to the blast, with more room above than below
        float ext = clamp(7f + 2.1f * p, 9f, 48f);
        float down = clamp(3f + 0.4f * p, 3f, 12f);
        float up = clamp(9f + 2.5f * p, 10f, 64f);
        int budget = CELL_BUDGET[Math.max(0, Math.min(3, FxSettings.quality))];
        float h = 0.5f;
        while (cells(ext, down + up, h) > budget && h < 2f) h *= 2f;
        int nx = Math.max(8, (int) Math.ceil(2f * ext / h)), nz = nx, ny = Math.max(8, (int) Math.ceil((down + up) / h));
        if ((long) nx * ny * nz > budget * 2L) return;
        double ox = Math.floor((px - ext) / h) * h, oy = Math.floor((py - down) / h) * h, oz = Math.floor((pz - ext) / h) * h;
        SmokeVolume v = new SmokeVolume(ox, oy, oz, nx, ny, nz, h, col[0], col[1], col[2]);
        long t0 = System.nanoTime();
        v.scanAll(level);
        v.inject(px, py, pz, srcRadius, blocksOfSmoke, ticks, heat, seed);
        v.blastPush(px, py, pz, p * 2.2f, (6f + p) * pushMul);
        evictFor(v);
        volumes.add(v);
        if (com.d4v1dx.cataclysm.selftest.SelfTest.ENABLED) {
            CataclysmMod.LOGGER.info("[cataclysmx selftest] smoke volume {}x{}x{} cell {} at power {} ({} blocks of smoke), scan {} ms",
                    nx, ny, nz, h, p, (int) blocksOfSmoke, (System.nanoTime() - t0) / 1_000_000);
        }
    }

    public boolean has(SmokeVolume v) {
        return volumes.contains(v);
    }

    /** Adds a procedural volume (filled by its owner, never simulated). */
    public void addProcedural(SmokeVolume v) {
        if (!FxSettings.volumetric) return;
        evictFor(v);
        volumes.add(v);
    }

    /** Make room, dropping ordinary smoke before any procedural cloud. */
    private void evictFor(SmokeVolume v) {
        while (volumes.size() >= MAX_VOLUMES) {
            SmokeVolume drop = null;
            for (SmokeVolume o : volumes) {
                if (o.generator == null) {
                    drop = o;
                    break;
                }
            }
            remove(drop != null ? drop : volumes.get(0));
        }
    }

    private static long cells(float ext, float height, float h) {
        long w = (long) Math.ceil(2 * ext / h);
        return w * w * (long) Math.ceil(height / h);
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /** Grey-brown combustion smoke tinted by the pulverised material; darker when things burn, white steam over water. */
    private static float[] smokeColor(int dust, boolean water, boolean burning) {
        if (water) return new float[]{0.86f, 0.87f, 0.88f};
        float dr = ((dust >> 16) & 255) / 255f, dg = ((dust >> 8) & 255) / 255f, db = (dust & 255) / 255f;
        float k = burning ? 0.6f : 1f;
        return new float[]{(0.44f * 0.7f + dr * 0.3f * 0.75f) * k, (0.42f * 0.7f + dg * 0.3f * 0.75f) * k, (0.40f * 0.7f + db * 0.3f * 0.75f) * k};
    }

    // ------------------------------------------------------------------ tick

    public void tick(ClientLevel level) {
        finishStep();
        if (!FxSettings.volumetric || level == null) {
            if (!volumes.isEmpty()) clear();
            synchronized (pending) {
                pending.clear();
            }
            return;
        }
        time += 1f;
        List<Runnable> todo;
        synchronized (pending) {
            todo = new ArrayList<>(pending);
            pending.clear();
        }
        for (Runnable r : todo) {
            try {
                r.run();
            } catch (Throwable t) {
                CataclysmMod.LOGGER.error("CATACLYSM smoke volume failed", t);
            }
        }
        for (int i = volumes.size() - 1; i >= 0; i--) {
            SmokeVolume v = volumes.get(i);
            if (v.finished()) {
                remove(v);
                continue;
            }
            if (v.generator == null) v.scanSome(level, Math.max(1, v.ny / 10));
            v.windX = Wind.x * 120f;
            v.windZ = Wind.z * 120f;
        }
        if (volumes.isEmpty()) return;
        List<SmokeVolume> work = new ArrayList<>(volumes);
        Runnable job = () -> {
            for (SmokeVolume v : work) v.step();
        };
        if (FxSettings.multithreading) running = CompletableFuture.runAsync(job);
        else job.run();
    }

    private void finishStep() {
        if (running != null) {
            try {
                running.join();
            } catch (Throwable t) {
                CataclysmMod.LOGGER.error("CATACLYSM smoke step failed", t);
            }
            running = null;
        }
    }

    private void remove(SmokeVolume v) {
        finishStep();
        volumes.remove(v);
        if (v.texA > 0) GL11.glDeleteTextures(v.texA);
        if (v.texB > 0) GL11.glDeleteTextures(v.texB);
        v.texA = v.texB = -1;
        uploadBuffers.remove(v);
        uploadTime.remove(v);
    }

    public void clear() {
        finishStep();
        for (SmokeVolume v : new ArrayList<>(volumes)) remove(v);
    }

    // ------------------------------------------------------------------ rendering

    private void upload(SmokeVolume v) {
        if (v.texA < 0) {
            v.texA = createTexture(v);
            v.texB = createTexture(v);
        }
        ByteBuffer buf = uploadBuffers.computeIfAbsent(v, k -> BufferUtils.createByteBuffer(k.n * 4));
        synchronized (v) {
            if (!v.frontReady) return;
            buf.clear();
            buf.put(v.front);
            buf.flip();
            v.frontReady = false;
        }
        int target = v.aNewest ? v.texB : v.texA;
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, target);
        pixelStoreDefaults();
        GL12.glTexSubImage3D(GL12.GL_TEXTURE_3D, 0, 0, 0, 0, v.nx, v.ny, v.nz, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buf);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);
        v.aNewest = !v.aNewest;
        v.uploads++;
        uploadTime.put(v, System.nanoTime());
    }

    private static void pixelStoreDefaults() {
        GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
        GL11.glPixelStorei(GL11.GL_UNPACK_ROW_LENGTH, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
        GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
        GL11.glPixelStorei(GL12.GL_UNPACK_IMAGE_HEIGHT, 0);
        GL11.glPixelStorei(GL12.GL_UNPACK_SKIP_IMAGES, 0);
    }

    private static int createTexture(SmokeVolume v) {
        int id = GL11.glGenTextures();
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, id);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_MIN_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_MAG_FILTER, GL11.GL_LINEAR);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_WRAP_S, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL11.GL_TEXTURE_WRAP_T, GL12.GL_CLAMP_TO_EDGE);
        GL11.glTexParameteri(GL12.GL_TEXTURE_3D, GL12.GL_TEXTURE_WRAP_R, GL12.GL_CLAMP_TO_EDGE);
        pixelStoreDefaults();
        GL12.glTexImage3D(GL12.GL_TEXTURE_3D, 0, GL11.GL_RGBA8, v.nx, v.ny, v.nz, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, (ByteBuffer) null);
        GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);
        return id;
    }

    /** Ray-march every volume; called in the particle stage before the sprite particles (fire stays on top). */
    /** selftest only: draw with the old camera-origin rays */
    public static boolean legacyRay;

    public void render(RenderLevelStageEvent event) {
        if (volumes.isEmpty() || !FxSettings.volumetric) return;
        ShaderInstance sh = FxShaders.smoke;
        if (sh == null) return;
        for (SmokeVolume v : volumes) upload(v);
        int depth;
        try {
            depth = SoftDepth.capture();
        } catch (Throwable t) {
            depth = -1;
        }
        if (depth <= 0) return;
        Camera camera = event.getCamera();
        Vec3 cp = camera.getPosition();
        float partial = event.getPartialTick();
        FxLight.update(Minecraft.getInstance().level, cp, partial);

        List<SmokeVolume> order = new ArrayList<>();
        for (SmokeVolume v : volumes) if (v.uploads > 0) order.add(v);
        if (order.isEmpty()) return;
        order.sort((a, b) -> Double.compare(dist2(b, cp), dist2(a, cp))); // far to near

        Matrix4f invProj = new Matrix4f(RenderSystem.getProjectionMatrix()).invert();
        sh.safeGetUniform("InvProj").set(invProj);
        sh.safeGetUniform("ScreenSize").set((float) SoftDepth.width(), (float) SoftDepth.height());
        sh.safeGetUniform("SunDir").set(FxLight.sunX, FxLight.sunY, FxLight.sunZ);
        sh.safeGetUniform("SunColor").set(FxLight.sunR * FxLight.day, FxLight.sunG * FxLight.day, FxLight.sunB * FxLight.day);
        sh.safeGetUniform("Ambient").set(FxLight.ambR, FxLight.ambG, FxLight.ambB);
        sh.safeGetUniform("Time").set((time + partial) * 0.05f);
        sh.safeGetUniform("Steps").set((float) STEPS[Math.max(0, Math.min(3, FxSettings.quality))]);
        sh.safeGetUniform("Ext").set(3.2f);
        sh.safeGetUniform("DensityA").set(3);
        sh.safeGetUniform("DensityB").set(4);

        PoseStack mv = RenderSystem.getModelViewStack();
        mv.pushPose();
        mv.mulPoseMatrix(event.getPoseStack().last().pose());
        RenderSystem.applyModelViewMatrix();
        // the exact matrices the world is drawn with (projection carries view bobbing / hurt shake)
        sh.safeGetUniform("LegacyRay").set(legacyRay ? 1f : 0f);
        sh.safeGetUniform("InvViewProj").set(new Matrix4f(RenderSystem.getProjectionMatrix()).mul(RenderSystem.getModelViewMatrix()).invert());
        RenderSystem.setShader(() -> sh);
        RenderSystem.setShaderTexture(0, depth);
        RenderSystem.enableBlend();
        RenderSystem.disableDepthTest();
        RenderSystem.depthMask(false);
        RenderSystem.disableCull();
        try {
            for (SmokeVolume v : order) {
                float bx = (float) (v.ox - cp.x), by = (float) (v.oy - cp.y), bz = (float) (v.oz - cp.z);
                float sx = v.nx * v.h, sy = v.ny * v.h, sz = v.nz * v.h;
                sh.safeGetUniform("BoxMin").set(bx, by, bz);
                sh.safeGetUniform("BoxSize").set(sx, sy, sz);
                boolean inside = bx < 1f && by < 1f && bz < 1f && bx + sx > -1f && by + sy > -1f && bz + sz > -1f;
                sh.safeGetUniform("Inside").set(inside ? 1f : 0f);
                sh.safeGetUniform("CellSize").set(v.h);
                sh.safeGetUniform("NoiseOrigin").set((float) (v.ox % 512.0), (float) (v.oy % 512.0), (float) (v.oz % 512.0));
                sh.safeGetUniform("SmokeColor").set(v.r, v.g, v.b);
                sh.safeGetUniform("Fade").set(v.fade);
                sh.safeGetUniform("Procedural").set(v.generator != null ? 1f : 0f);
                // the big authored cloud fills much of the screen: march it finer so it doesn't look dithered
                sh.safeGetUniform("Steps").set((float) (v.generator != null ? Math.min(140, STEPS[Math.max(0, Math.min(3, FxSettings.quality))] * 2)
                        : STEPS[Math.max(0, Math.min(3, FxSettings.quality))]));
                sh.safeGetUniform("NoiseScale").set(v.noiseScale);
                sh.safeGetUniform("MinDensity").set(v.minDensity);
                Long up = uploadTime.get(v);
                float blend = up == null ? 1f : Math.min(1f, (System.nanoTime() - up) / 50_000_000f);
                sh.safeGetUniform("Blend").set(v.uploads > 1 ? blend : 1f);
                int newest = v.aNewest ? v.texA : v.texB, older = v.aNewest ? v.texB : v.texA;
                GlStateManager._activeTexture(GL13.GL_TEXTURE3);
                GL11.glBindTexture(GL12.GL_TEXTURE_3D, newest);
                GlStateManager._activeTexture(GL13.GL_TEXTURE4);
                GL11.glBindTexture(GL12.GL_TEXTURE_3D, older);
                GlStateManager._activeTexture(GL13.GL_TEXTURE0);

                buffer.begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION);
                if (inside) {
                    // from inside, the far faces of a big volume can lie past the far plane: march from a screen quad
                    org.joml.Vector3f f = camera.getLookVector(), rt = new org.joml.Vector3f(1f, 0f, 0f).rotate(camera.rotation()),
                            u = new org.joml.Vector3f(0f, 1f, 0f).rotate(camera.rotation());
                    float e = 6f;
                    quad(buffer, f.x() - rt.x() * e - u.x() * e, f.y() - rt.y() * e - u.y() * e, f.z() - rt.z() * e - u.z() * e,
                            f.x() + rt.x() * e - u.x() * e, f.y() + rt.y() * e - u.y() * e, f.z() + rt.z() * e - u.z() * e,
                            f.x() + rt.x() * e + u.x() * e, f.y() + rt.y() * e + u.y() * e, f.z() + rt.z() * e + u.z() * e,
                            f.x() - rt.x() * e + u.x() * e, f.y() - rt.y() * e + u.y() * e, f.z() - rt.z() * e + u.z() * e);
                } else {
                    box(buffer, bx, by, bz, bx + sx, by + sy, bz + sz);
                }
                BufferUploader.drawWithShader(buffer.end());
            }
        } finally {
            GlStateManager._activeTexture(GL13.GL_TEXTURE3);
            GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);
            GlStateManager._activeTexture(GL13.GL_TEXTURE4);
            GL11.glBindTexture(GL12.GL_TEXTURE_3D, 0);
            GlStateManager._activeTexture(GL13.GL_TEXTURE0);
            RenderSystem.setShaderTexture(0, 0);
            RenderSystem.enableDepthTest();
            RenderSystem.depthMask(true);
            RenderSystem.defaultBlendFunc();
            RenderSystem.disableBlend();
            RenderSystem.enableCull();
            mv.popPose();
            RenderSystem.applyModelViewMatrix();
        }
    }

    private static double dist2(SmokeVolume v, Vec3 c) {
        double x = v.ox + v.nx * v.h * 0.5 - c.x, y = v.oy + v.ny * v.h * 0.5 - c.y, z = v.oz + v.nz * v.h * 0.5 - c.z;
        return x * x + y * y + z * z;
    }

    private static void box(BufferBuilder b, float x0, float y0, float z0, float x1, float y1, float z1) {
        // six faces; the shader keeps only the far side of the box, so winding does not matter
        quad(b, x0, y0, z0, x1, y0, z0, x1, y0, z1, x0, y0, z1);
        quad(b, x0, y1, z0, x0, y1, z1, x1, y1, z1, x1, y1, z0);
        quad(b, x0, y0, z0, x0, y1, z0, x1, y1, z0, x1, y0, z0);
        quad(b, x0, y0, z1, x1, y0, z1, x1, y1, z1, x0, y1, z1);
        quad(b, x0, y0, z0, x0, y0, z1, x0, y1, z1, x0, y1, z0);
        quad(b, x1, y0, z0, x1, y1, z0, x1, y1, z1, x1, y0, z1);
    }

    private static void quad(BufferBuilder b, float ax, float ay, float az, float bx, float by, float bz,
                             float cx, float cy, float cz, float dx, float dy, float dz) {
        b.vertex(ax, ay, az).endVertex();
        b.vertex(bx, by, bz).endVertex();
        b.vertex(cx, cy, cz).endVertex();
        b.vertex(dx, dy, dz).endVertex();
    }
}
