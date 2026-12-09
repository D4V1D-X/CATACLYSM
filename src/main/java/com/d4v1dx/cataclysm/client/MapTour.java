package com.d4v1dx.cataclysm.client;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.entity.CargoElevatorEntity;
import com.d4v1dx.cataclysm.entity.SwatEntity;
import com.d4v1dx.cataclysm.trailer.TrailerScenes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.LeverBlock;
import net.minecraft.world.phys.AABB;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** CI check of the missile-base map: flies a spectator through the base and screenshots each room. */
@Mod.EventBusSubscriber(modid = CataclysmMod.MODID, value = Dist.CLIENT)
public final class MapTour {
    private static int ticks = -1, shot;
    private static int X, Y, Z, L;

    private MapTour() {
    }

    /** dx, dy (relative to surface Y unless marked), dz, yaw, pitch, base (0 surface, 1 floor L, 2 silo floor) */
    private static final float[][] SHOTS = {
            {6, 45, -45, 0, 38, 0},
            {-14, 6, 14, -130, 14, 0},
            {0, 3, 12, 180, 10, 0},
            {3, 0.2f, -1, 135, 12, 0},
            {0, 0.2f, 0, 0, 2, 1},
            {-6, 0.2f, 17, 90, 5, 1},
            {-6, 0.2f, 39, 90, 5, 1},
            {6, 0.2f, 34, -90, 4, 1},
            {16, 2, 32, -30, -55, 2},
            {7, 0.5f, 34, -90, 0, 2},
            {6, 1.5f, 50, -90, 8, 1},
            {18, 14, 18, 0, 40, 0},
            {12, 14, 34, 0, 52, 0}, // silo B launch
    };

    @SubscribeEvent
    public static void onTick(TickEvent.ClientTickEvent e) {
        if (!TrailerScenes.MAP || e.phase != TickEvent.Phase.END) return;
        Minecraft mc = Minecraft.getInstance();
        var srv = mc.getSingleplayerServer();
        if (mc.player == null || mc.level == null || srv == null) return;
        if (ticks < 0) {
            BlockPos sp = mc.level.getSharedSpawnPos();
            X = sp.getX() - 2;
            Y = sp.getY();
            Z = sp.getZ() + 2;
            L = Y - 24;
            CataclysmMod.LOGGER.info("[cataclysmx map] tour: spawn {}, player at {}", sp, mc.player.blockPosition());
            ticks = 0;
        }
        ticks++;
        if (ticks == 100) srv.execute(() -> {
            ServerLevel l = srv.overworld();
            AABB box = new AABB(X - 40, L - 20, Z - 30, X + 50, Y + 40, Z + 80);
            CataclysmMod.LOGGER.info("[cataclysmx map] tour: {} elevator(s), {} guard(s), spawn block {}",
                    l.getEntitiesOfClass(CargoElevatorEntity.class, box).size(), l.getEntitiesOfClass(SwatEntity.class, box).size(),
                    l.getBlockState(new BlockPos(X + 2, Y - 1, Z - 2)));
        });
        BodyCam.forceOff = true;
        int i = (ticks - 140) / 200, phase = (ticks - 140) % 200;
        if (ticks < 140 || i > SHOTS.length) return;
        if (i == SHOTS.length) {
            if (phase == 0) {
                CataclysmMod.LOGGER.info("[cataclysmx map] CATACLYSM MAP TOUR DONE");
                mc.stop();
            }
            return;
        }
        float[] s = SHOTS[i];
        if (phase == 0) {
            final int idx = i;
            srv.execute(() -> {
                ServerPlayer p = srv.getPlayerList().getPlayers().get(0);
                p.setGameMode(GameType.SPECTATOR);
                double y = (s[5] == 0 ? Y : s[5] == 1 ? L : L - 11) + s[1];
                p.teleportTo(srv.overworld(), X + s[0] + 0.5, y, Z + s[2] + 0.5, s[3], s[4]);
                if (idx == SHOTS.length - 1) { // throw silo B's lever
                    ServerLevel l = srv.overworld();
                    BlockPos lever = new BlockPos(X + 11, L, Z + 50);
                    var st = l.getBlockState(lever);
                    if (st.getBlock() instanceof LeverBlock lb) lb.pull(st, l, lever);
                    CataclysmMod.LOGGER.info("[cataclysmx map] tour: lever {}, launcher {}", l.getBlockState(lever), l.getBlockState(lever.east()));
                    if (l.getBlockEntity(lever.east()) instanceof com.d4v1dx.cataclysm.block.MissileLauncherBlockEntity be)
                        CataclysmMod.LOGGER.info("[cataclysmx map] tour: launcher target {} {} {}, missile {}", be.hasTarget, be.targetX, be.targetZ, be.missile());
                    BlockPos big = new BlockPos(X + 18, L - 11, Z + 34);
                    if (l.getBlockEntity(big) instanceof com.d4v1dx.cataclysm.block.MissileLauncherBlockEntity be)
                        CataclysmMod.LOGGER.info("[cataclysmx map] tour: silo A launcher target {}, missile {}, lever {}", be.hasTarget, be.missile(), l.getBlockState(big.west()));
                }
            });
        }
        int at = i == SHOTS.length - 1 ? 70 : 180;
        if (i == SHOTS.length - 1 && phase == 40) srv.execute(() -> {
            ServerLevel l = srv.overworld();
            CataclysmMod.LOGGER.info("[cataclysmx map] tour: after launch hatch {}, missiles {}", l.getBlockState(new BlockPos(X + 12, Y - 1, Z + 50)),
                    l.getEntitiesOfClass(com.d4v1dx.cataclysm.entity.MissileEntity.class, new AABB(X - 100, L - 20, Z - 100, X + 100, Y + 300, Z + 200)).size());
        });
        if (phase == at) {
            try {
                Screenshot.grab(mc.gameDirectory, String.format("map_%02d.png", i), mc.getMainRenderTarget(), msg -> {
                });
                CataclysmMod.LOGGER.info("[cataclysmx map] tour shot {}", i);
            } catch (Throwable t) {
                CataclysmMod.LOGGER.error("[cataclysmx map] shot failed", t);
            }
        }
    }
}
