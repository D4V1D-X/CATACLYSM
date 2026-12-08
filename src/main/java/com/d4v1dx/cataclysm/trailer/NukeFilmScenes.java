package com.d4v1dx.cataclysm.trailer;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.block.MissileLauncherBlockEntity;
import com.d4v1dx.cataclysm.block.SiloBlastDoorBlock;
import com.d4v1dx.cataclysm.block.SiloBlastDoorBlockEntity;
import com.d4v1dx.cataclysm.missile.NukeManager;
import com.d4v1dx.cataclysm.registry.BunkerBlocks;
import com.d4v1dx.cataclysm.registry.ModBlocks;
import com.d4v1dx.cataclysm.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.LanternBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * "The village" (-Ptrailer=true -Pproduction=nukefilm): a sunny village with villagers going about their day, a
 * missile silo in the hills, and the nuke that levels the village. Cues come from the client's NukeFilmDirector.
 */
public final class NukeFilmScenes {
    public static volatile int vx, vy, vz, sx, sy, sz;
    public static volatile boolean built;

    private static ServerLevel level;
    private static BlockPos nominal;

    private NukeFilmScenes() {
    }

    private static void log(String msg, Object... args) {
        CataclysmMod.LOGGER.info("[cataclysmx nukefilm] " + msg, args);
    }

    static void onServerStarted(MinecraftServer s) {
        level = s.overworld();
        BlockPos sp = level.getSharedSpawnPos();
        nominal = new BlockPos(sp.getX() + 160, 0, sp.getZ() + 140);
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, s);
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, s);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, s);
        level.getGameRules().getRule(GameRules.RULE_DOFIRETICK).set(false, s);
        level.setDayTime(9000);
        level.setWeatherParameters(12000, 0, false, false);
        // the village, the silo to the west and the far camera hill to the south-west
        for (int cx = (nominal.getX() - 200) >> 4; cx <= (nominal.getX() + 40) >> 4; cx++)
            for (int cz = (nominal.getZ() - 190) >> 4; cz <= (nominal.getZ() + 80) >> 4; cz++) level.setChunkForced(cx, cz, true);
        log("started, village near {}", nominal);
        if (s.isDedicatedServer()) TrailerScenes.beginPregen(s);
    }

    static void onPlayerJoin(ServerPlayer p) {
        p.setGameMode(GameType.SPECTATOR);
        p.setInvulnerable(true);
        p.teleportTo(level, nominal.getX() + 0.5, level.getHeight(Heightmap.Types.WORLD_SURFACE, nominal.getX(), nominal.getZ()) + 30, nominal.getZ() + 0.5, 0, 30);
    }

    public static void cue(int shot, int n) {
        try {
            if (shot == 1 && n == 0 && level.getBlockEntity(new BlockPos(sx, sy - 1, sz)) instanceof SiloBlastDoorBlockEntity be) be.setOpen(true);
            if (shot == 1 && n == 1 && level.getBlockEntity(new BlockPos(sx, sy - 12, sz)) instanceof MissileLauncherBlockEntity be)
                log("launch {}", be.launch(null));
            if (shot == 2 && level.getBlockEntity(new BlockPos(sx, sy - 12, sz)) instanceof MissileLauncherBlockEntity be) {
                // second take from outside: the door stays open, a fresh missile on the pad
                if (level.getBlockEntity(new BlockPos(sx, sy - 1, sz)) instanceof SiloBlastDoorBlockEntity door) door.setOpen(true);
                be.items.setItem(0, new ItemStack(ModItems.MISSILE.get()));
                be.setTarget(sx - 500, sz - 420);
                log("relaunch {}", be.launch(null));
            }
            if (shot == 4) {
                NukeManager.detonate(level, new Vec3(vx + 0.5, vy, vz + 30.5));
                log("nuke");
            }
        } catch (Throwable t) {
            CataclysmMod.LOGGER.error("[cataclysmx nukefilm] cue failed", t);
        }
    }

    // ------------------------------------------------------------------ the set

    public static void build() {
        try {
            int x = nominal.getX(), z = nominal.getZ();
            int y = Math.max(level.getSeaLevel() + 1, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z + 20));
            vx = x;
            vy = y;
            vz = z;
            level.setDayTime(9000);
            ground(-24, -10, 24, 74);
            for (int dx = -1; dx <= 1; dx++) for (int dz = -10; dz <= 74; dz++) set(dx, -1, dz, Blocks.DIRT_PATH.defaultBlockState());
            for (int dx = -16; dx <= 16; dx++) for (int dz = 27; dz <= 33; dz++)
                if (Math.abs(dx) > 1) set(dx, -1, dz, Blocks.DIRT_PATH.defaultBlockState());
            int[][] houses = {{-9, 4}, {3, 6}, {-9, 14}, {3, 16}, {-9, 36}, {3, 38}, {-9, 48}, {3, 50}, {-9, 60}, {3, 62}, {-20, 26}, {14, 26}};
            for (int i = 0; i < houses.length; i++) house(houses[i][0], houses[i][1], houses[i][0] < 0, i);
            well(0, 30);
            // gardens, hay, flowers
            for (int dx = -22; dx <= -16; dx++) for (int dz = 8; dz <= 16; dz++) {
                set(dx, -1, dz, dx == -19 ? Blocks.WATER.defaultBlockState() : Blocks.FARMLAND.defaultBlockState());
                if (dx != -19) set(dx, 0, dz, (dz % 3 == 0 ? Blocks.CARROTS : Blocks.WHEAT).defaultBlockState().setValue(CropBlock.AGE, 7));
            }
            for (int dx = 16; dx <= 22; dx++) for (int dz = 44; dz <= 52; dz++) {
                set(dx, -1, dz, dx == 19 ? Blocks.WATER.defaultBlockState() : Blocks.FARMLAND.defaultBlockState());
                if (dx != 19) set(dx, 0, dz, Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, 7));
            }
            for (int[] h : new int[][]{{12, 12}, {12, 13}, {-13, 44}, {-13, 45}, {11, 34}}) set(h[0], 0, h[1], Blocks.HAY_BLOCK.defaultBlockState());
            java.util.Random r = new java.util.Random(4);
            for (int i = 0; i < 40; i++) {
                int dx = r.nextInt(48) - 24, dz = r.nextInt(84) - 10;
                if (Math.abs(dx) > 11 && level.getBlockState(new BlockPos(vx + dx, vy, vz + dz)).isAir())
                    set(dx, 0, dz, (r.nextBoolean() ? Blocks.POPPY : Blocks.DANDELION).defaultBlockState());
            }
            for (int dz = 0; dz <= 70; dz += 14) for (int side : new int[]{-2, 2}) {
                set(side, 0, dz + (side > 0 ? 7 : 0), Blocks.OAK_FENCE.defaultBlockState());
                set(side, 1, dz + (side > 0 ? 7 : 0), Blocks.LANTERN.defaultBlockState());
            }
            silo();
            cast();
            built = true;
            log("village at {} {} {}, silo at {} {} {}", vx, vy, vz, sx, sy, sz);
        } catch (Throwable t) {
            CataclysmMod.LOGGER.error("[cataclysmx nukefilm] build failed", t);
            built = true;
        }
    }

    private static void set(int dx, int dy, int dz, BlockState s) {
        level.setBlock(new BlockPos(vx + dx, vy + dy, vz + dz), s, Block.UPDATE_CLIENTS);
    }

    private static void ground(int x0, int z0, int x1, int z1) {
        for (int dx = x0; dx <= x1; dx++) for (int dz = z0; dz <= z1; dz++) {
            for (int dy = 2; dy <= 24; dy++) {
                BlockPos q = new BlockPos(vx + dx, vy - dy, vz + dz);
                if (level.getBlockState(q).isSolidRender(level, q) && dy > 3) break;
                set(dx, -dy, dz, Blocks.DIRT.defaultBlockState());
            }
            set(dx, -1, dz, Blocks.GRASS_BLOCK.defaultBlockState());
            for (int dy = 0; dy < 16; dy++) set(dx, dy, dz, Blocks.AIR.defaultBlockState());
        }
    }

    private static void house(int x0, int z0, boolean east, int i) {
        BlockState[] walls = {Blocks.OAK_PLANKS.defaultBlockState(), Blocks.COBBLESTONE.defaultBlockState(), Blocks.SPRUCE_PLANKS.defaultBlockState(),
                Blocks.BIRCH_PLANKS.defaultBlockState()};
        BlockState planks = walls[i % walls.length], log = Blocks.OAK_LOG.defaultBlockState(), cobble = Blocks.COBBLESTONE.defaultBlockState(),
                roof = (i % 2 == 0 ? Blocks.SPRUCE_PLANKS : Blocks.DARK_OAK_PLANKS).defaultBlockState();
        int w = 7, d = i % 3 == 0 ? 9 : 7;
        for (int dx = 0; dx < w; dx++) for (int dz = 0; dz < d; dz++) {
            set(x0 + dx, -1, z0 + dz, cobble);
            boolean wall = dx == 0 || dx == w - 1 || dz == 0 || dz == d - 1;
            boolean corner = (dx == 0 || dx == w - 1) && (dz == 0 || dz == d - 1);
            for (int dy = 0; dy < 4; dy++) set(x0 + dx, dy, z0 + dz, wall ? (corner ? log : planks) : Blocks.AIR.defaultBlockState());
        }
        for (int k = 0; k <= 3; k++)
            for (int dx = -1 + k; dx <= w - k; dx++) for (int dz = -1; dz <= d; dz++) set(x0 + dx, 4 + k, z0 + dz, roof);
        for (int dz = 2; dz < d - 1; dz += 2) {
            set(x0, 1, z0 + dz, Blocks.GLASS_PANE.defaultBlockState());
            set(x0 + w - 1, 1, z0 + dz, Blocks.GLASS_PANE.defaultBlockState());
        }
        int dxDoor = east ? w - 1 : 0;
        BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, east ? Direction.WEST : Direction.EAST);
        set(x0 + dxDoor, 0, z0 + d / 2, door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        set(x0 + dxDoor, 1, z0 + d / 2, door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        set(x0 + 3, 3, z0 + d / 2, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        Block[] stations = {Blocks.COMPOSTER, Blocks.LECTERN, Blocks.BARREL, Blocks.SMOKER, Blocks.CARTOGRAPHY_TABLE, Blocks.FLETCHING_TABLE};
        set(x0 + (east ? 1 : w - 2), 0, z0 + 1, stations[i % stations.length].defaultBlockState());
        set(x0 + (east ? 1 : w - 2), 0, z0 + d - 2, Blocks.RED_BED.defaultBlockState());
    }

    private static void well(int cx, int cz) {
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            set(cx + dx, -1, cz + dz, (dx == 0 && dz == 0) ? Blocks.WATER.defaultBlockState() : Blocks.COBBLESTONE.defaultBlockState());
            if (!(dx == 0 && dz == 0)) set(cx + dx, 0, cz + dz, Blocks.COBBLESTONE_WALL.defaultBlockState());
        }
        for (int dx : new int[]{-1, 1}) for (int dz : new int[]{-1, 1}) {
            set(cx + dx, 1, cz + dz, Blocks.OAK_FENCE.defaultBlockState());
            set(cx + dx, 2, cz + dz, Blocks.OAK_FENCE.defaultBlockState());
        }
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) set(cx + dx, 3, cz + dz, Blocks.COBBLESTONE_SLAB.defaultBlockState());
    }

    private static void cast() {
        AABB area = new AABB(vx - 40, vy - 5, vz - 20, vx + 40, vy + 20, vz + 90);
        for (Mob m : level.getEntitiesOfClass(Mob.class, area)) m.discard();
        java.util.Random r = new java.util.Random(9);
        double[][] spots = {{0, 6}, {-0.5, 12}, {1, 20}, {-2, 26}, {3, 28}, {6, 31}, {-7, 30}, {0.5, 40}, {-1, 50}, {1, 58}, {9, 29}, {-11, 28}, {2, 34}, {-3, 18}};
        for (double[] s : spots) {
            Villager v = EntityType.VILLAGER.create(level);
            v.moveTo(vx + s[0] + 0.5, vy, vz + s[1] + 0.5, r.nextFloat() * 360, 0);
            v.setPersistenceRequired();
            level.addFreshEntity(v);
        }
        for (int i = 0; i < 6; i++) {
            Chicken c = EntityType.CHICKEN.create(level);
            c.moveTo(vx - 14 + r.nextInt(6), vy, vz + 20 + r.nextInt(6), r.nextFloat() * 360, 0);
            level.addFreshEntity(c);
        }
        Cat cat = EntityType.CAT.create(level);
        cat.moveTo(vx + 2.5, vy, vz + 24.5, 0, 0);
        level.addFreshEntity(cat);
    }

    private static void silo() {
        int x = vx - 120, z = vz - 30;
        int y = Math.max(level.getSeaLevel() + 1, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z));
        sx = x;
        sy = y;
        sz = z;
        BlockState rc = ModBlocks.REINFORCED_CONCRETE.get().defaultBlockState();
        for (int dx = -10; dx <= 10; dx++) for (int dz = -10; dz <= 10; dz++) {
            for (int dy = 0; dy < 14; dy++) level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
            for (int dy = 1; dy <= 16; dy++) {
                BlockPos q = new BlockPos(x + dx, y - dy, z + dz);
                if (level.getBlockState(q).isSolidRender(level, q) && dy > 2) break;
                level.setBlock(q, Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
            }
            level.setBlock(new BlockPos(x + dx, y - 1, z + dz), Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) for (int dy = -13; dy <= -1; dy++)
            level.setBlock(new BlockPos(x + dx, y + dy, z + dz), rc, Block.UPDATE_CLIENTS);
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) for (int dy = -12; dy <= -2; dy++)
            level.setBlock(new BlockPos(x + dx, y + dy, z + dz), Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);
        // shaft dressing: hazard bands and lights in the walls
        for (int dy : new int[]{-12, -6}) for (int i = -3; i <= 3; i++) {
            for (int[] w : new int[][]{{i, -4}, {i, 4}, {-4, i}, {4, i}})
                level.setBlock(new BlockPos(x + w[0], y + dy, z + w[1]), ModBlocks.HAZARD_BLOCK.get().defaultBlockState(), Block.UPDATE_CLIENTS);
        }
        for (int dy : new int[]{-10, -4}) for (int[] w : new int[][]{{0, -4}, {0, 4}, {-4, 0}, {4, 0}, {-2, -4}, {2, 4}})
            level.setBlock(new BlockPos(x + w[0], y + dy, z + w[1]), BunkerBlocks.FLUORESCENT_LIGHT.get().defaultBlockState(), Block.UPDATE_CLIENTS);
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++)
            level.setBlock(new BlockPos(x + dx, y - 13, z + dz), BunkerBlocks.TREAD_PLATE.get().defaultBlockState(), Block.UPDATE_CLIENTS);
        SiloBlastDoorBlock.build(level, new BlockPos(x, y - 1, z), true);
        BlockPos lp = new BlockPos(x, y - 12, z);
        level.setBlock(lp, ModBlocks.MISSILE_LAUNCHER.get().defaultBlockState(), Block.UPDATE_ALL);
        if (level.getBlockEntity(lp) instanceof MissileLauncherBlockEntity be) {
            be.items.setItem(0, new ItemStack(ModItems.MISSILE.get()));
            be.setTarget(x - 500, z - 420);
        }
        // fix the door cue/launch coordinates used by cue()
        sy = y;
        sz = z;
    }
}
