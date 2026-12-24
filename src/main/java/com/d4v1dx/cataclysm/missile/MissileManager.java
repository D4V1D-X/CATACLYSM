package com.d4v1dx.cataclysm.missile;

import com.d4v1dx.cataclysm.config.CataclysmConfig;
import com.d4v1dx.cataclysm.entity.MissileEntity;
import com.d4v1dx.cataclysm.item.MissileItem;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/**
 * Runs missile flights on the server independently of whether the chunk under the missile happens to be loaded: keeps
 * the chunks along the path loaded so the missile can be seen, checks for terrain in the way, loads the target area
 * before arrival, finds the ground there and detonates.
 */
public final class MissileManager {
    private static final List<Flight> FLIGHTS = new ArrayList<>();

    private MissileManager() {
    }

    private static final class Flight {
        final UUID id;
        final ResourceKey<Level> dim;
        final MissileEntity entity;
        final int kind;
        boolean resolved;

        Flight(MissileEntity e) {
            this.id = e.getUUID();
            this.dim = e.level().dimension();
            this.entity = e;
            this.kind = e.kind();
        }
    }

    /** Film use: every missile in the air removed, nothing detonates. */
    public static void cancelAll(ServerLevel level) {
        for (Flight f : FLIGHTS) {
            net.minecraft.world.entity.Entity e = level.getEntity(f.id);
            if (e != null) e.discard();
        }
        FLIGHTS.clear();
    }

    public static void launch(ServerLevel level, MissileEntity e) {
        FLIGHTS.add(new Flight(e));
        level.addFreshEntity(e);
        if (com.d4v1dx.cataclysm.selftest.SelfTest.ENABLED) {
            int ft = e.flightTicks();
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i <= 12; i++) {
                float age = MissileEntity.IGNITION + ft * i / 12f;
                Vec3 p = e.posAt(age), d = e.dirAt(age);
                double h = Math.sqrt((p.x - e.start().x) * (p.x - e.start().x) + (p.z - e.start().z) * (p.z - e.start().z));
                sb.append(String.format(" [t%d out %.0f up %.0f pitch %.0f]", (int) age, h, p.y, Math.toDegrees(Math.asin(Math.max(-1, Math.min(1, d.y))))));
            }
            com.d4v1dx.cataclysm.CataclysmMod.LOGGER.info("[cataclysmx selftest] flight kind {} cruise {} ticks {}:{}", e.kind(),
                    String.format("%.0f", e.cruiseAltitude()), ft, sb);
        }
    }

    public static boolean isTracked(UUID id) {
        for (Flight f : FLIGHTS) if (f.id.equals(id)) return true;
        return false;
    }

    public static int active() {
        return FLIGHTS.size();
    }

    public static void clear() {
        FLIGHTS.clear();
    }

    public static void tick(ServerLevel level) {
        if (FLIGHTS.isEmpty()) return;
        Iterator<Flight> it = FLIGHTS.iterator();
        List<Runnable> detonations = new ArrayList<>();
        while (it.hasNext()) {
            Flight f = it.next();
            if (f.dim != level.dimension()) continue;
            MissileEntity m = f.entity;
            float age = m.age(0f);
            int flight = m.flightTicks();
            Vec3 p = m.posAt(age);
            if ((int) age % 5 == 0) {
                ticket(level, p, 3);
                ticket(level, m.posAt(age + 15), 3);
            }
            // load the target area well before arrival and find the ground there
            if (age > MissileEntity.IGNITION + flight - 100) {
                Vec3 t = m.target();
                ticket(level, t, 3);
                if (!f.resolved) {
                    BlockPos tp = BlockPos.containing(t);
                    level.getChunk(tp.getX() >> 4, tp.getZ() >> 4); // generates/loads it if needed
                    int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, tp.getX(), tp.getZ());
                    m.setTarget(new Vec3(t.x, y, t.z));
                    f.resolved = true;
                }
            }
            boolean hit = false;
            if (age > MissileEntity.IGNITION + 6 && p.distanceToSqr(m.start()) > 64) {
                BlockPos bp = BlockPos.containing(p);
                if (level.isLoaded(bp)) {
                    net.minecraft.world.phys.shapes.VoxelShape sh = level.getBlockState(bp).getCollisionShape(level, bp);
                    // only what is actually in the way: an open hatch beside the path does not count
                    hit = !sh.isEmpty() && sh.toAabbs().stream().anyMatch(bb -> bb.move(bp).inflate(0.1).contains(p));
                }
            }
            // the cluster warhead opens in the air above the target
            if (!hit && f.kind == MissileItem.CLUSTER && age >= MissileEntity.IGNITION + flight - 16) {
                it.remove();
                detonations.add(() -> {
                    Entity e = level.getEntity(f.id);
                    if (e != null) e.discard();
                    m.discard();
                    Warheads.clusterBurst(level, p, m.target());
                });
                continue;
            }
            if (hit || age >= MissileEntity.IGNITION + flight) {
                it.remove();
                Vec3 at = hit ? p : m.target();
                int kind = f.kind;
                detonations.add(() -> {
                    Entity e = level.getEntity(f.id);
                    if (e != null) e.discard();
                    m.discard();
                    detonate(level, at, kind);
                });
            }
        }
        for (Runnable r : detonations) r.run();
    }

    private static void ticket(ServerLevel level, Vec3 p, int dist) {
        ChunkPos c = new ChunkPos(BlockPos.containing(p));
        level.getChunkSource().addRegionTicket(MissileEntity.TICKET, c, dist, c);
    }

    private static void detonate(ServerLevel level, Vec3 at, int kind) {
        Warheads.detonate(level, at, kind);
    }
}
