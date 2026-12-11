package com.d4v1dx.cataclysm.trailer;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.block.LaunchPadBlock;
import com.d4v1dx.cataclysm.block.MissileLauncherBlockEntity;
import com.d4v1dx.cataclysm.block.SiloBlastDoorBlock;
import com.d4v1dx.cataclysm.block.StrikeControlBlock;
import com.d4v1dx.cataclysm.block.StrikeControlBlockEntity;
import com.d4v1dx.cataclysm.entity.MissileEntity;
import com.d4v1dx.cataclysm.item.MissileItem;
import com.d4v1dx.cataclysm.missile.MissileManager;
import com.d4v1dx.cataclysm.missile.Warheads;
import com.d4v1dx.cataclysm.registry.BunkerBlocks;
import com.d4v1dx.cataclysm.registry.ModBlocks;
import com.d4v1dx.cataclysm.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Chicken;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.item.Item;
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

import java.util.ArrayList;
import java.util.List;

/**
 * "Village war" (warfilm branch, -Pproduction=nukefilm): a spruce village (A) and a desert village (B) 300 blocks
 * apart arm up, launch, trade conventional strikes, and finish each other off with a tactical and a strategic nuke.
 * Cues come from the client's NukeFilmDirector.
 */
public final class NukeFilmScenes {
    /** village origins (street start), A's silo, A's nuclear pad, B's tactical pad */
    public static volatile int ax, ay, az, bx, by, bz, sx, sy, sz, px, py, pz, qx, qy, qz;
    public static volatile boolean built;
    public static final int SEP = 300;

    private static ServerLevel level;
    private static BlockPos nominal, console;
    private static int ox, oy, oz;

    private NukeFilmScenes() {
    }

    private static void log(String msg, Object... args) {
        CataclysmMod.LOGGER.info("[cataclysmx warfilm] " + msg, args);
    }

    static void onServerStarted(MinecraftServer s) {
        level = s.overworld();
        BlockPos sp = level.getSharedSpawnPos();
        nominal = new BlockPos(sp.getX() + 160, 0, sp.getZ() + 140);
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, s);
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, s);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, s);
        level.getGameRules().getRule(GameRules.RULE_DOFIRETICK).set(false, s);
        level.setDayTime(8000);
        level.setWeatherParameters(12000, 0, false, false);
        // both villages, A's tactical-nuke camera to the south-east and B's far camera to the north-west
        for (int cx = (nominal.getX() - 150) >> 4; cx <= (nominal.getX() + 140) >> 4; cx++)
            for (int cz = (nominal.getZ() - SEP - 170) >> 4; cz <= (nominal.getZ() + 130) >> 4; cz++) level.setChunkForced(cx, cz, true);
        log("started, village A near {}", nominal);
        if (s.isDedicatedServer()) TrailerScenes.beginPregen(s);
    }

    static void onPlayerJoin(ServerPlayer p) {
        p.setGameMode(GameType.SPECTATOR);
        p.setInvulnerable(true);
        p.teleportTo(level, nominal.getX() + 0.5, level.getHeight(Heightmap.Types.WORLD_SURFACE, nominal.getX(), nominal.getZ()) + 30, nominal.getZ() + 0.5, 0, 30);
    }

    // ------------------------------------------------------------------ cues

    public static void cue(int shot, int n) {
        try {
            switch (shot) {
                case 2 -> {
                    if (n == 0 && level.getBlockEntity(new BlockPos(sx, sy - 12, sz)) instanceof MissileLauncherBlockEntity be) {
                        be.setTarget(sx - 700, sz - 600);
                        log("A silo launch {}", be.launch(null));
                    } else if (n == 1) cleanup();
                }
                case 3 -> {
                    if (n == 0 && level.getBlockEntity(console) instanceof StrikeControlBlockEntity ctl) {
                        ctl.setTarget(bx + 700, bz - 700);
                        ctl.setSalvo(true);
                        log("B salvo: {}", ctl.fire(null, new int[]{0, 1, 2, 3, 4}).getString());
                    } else if (n == 1) cleanup();
                }
                case 4 -> {
                    if (n == 0 && level.getBlockEntity(new BlockPos(px, py, pz)) instanceof MissileLauncherBlockEntity be) {
                        be.setTarget(px - 300, pz - 1300);
                        log("A ICBM launch {}", be.launch(null));
                    } else if (n == 1) cleanup();
                }
                case 5 -> {
                    int[][] spots = {{-7, 3}, {6, 15}, {0, 28}, {-7, 41}, {5, 38}};
                    int[] kinds = {MissileItem.HE, MissileItem.HE, MissileItem.CLUSTER, MissileItem.INCENDIARY, MissileItem.THERMOBARIC};
                    if (n < spots.length) {
                        int x = bx + spots[n][0], z = bz + spots[n][1];
                        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                        Warheads.detonate(level, new Vec3(x + 0.5, y, z + 0.5), kinds[n]);
                        log("strike {} on B kind {}", n, kinds[n]);
                    }
                }
                case 6 -> {
                    Warheads.detonate(level, new Vec3(ax + 0.5, ay, az + 24.5), MissileItem.TACTICAL_NUKE);
                    log("tactical nuke on A");
                }
                case 7 -> {
                    Warheads.detonate(level, new Vec3(bx + 0.5, by, bz + 24.5), MissileItem.NUCLEAR);
                    log("strategic nuke on B");
                }
                default -> {
                }
            }
        } catch (Throwable t) {
            CataclysmMod.LOGGER.error("[cataclysmx warfilm] cue failed", t);
        }
    }

    /** Missiles that were only launched for the camera never arrive anywhere. */
    private static void cleanup() {
        MissileManager.clear();
        List<Entity> gone = new ArrayList<>();
        for (Entity e : level.getAllEntities()) if (e instanceof MissileEntity) gone.add(e);
        for (Entity e : gone) e.discard();
        log("cleared {} missiles", gone.size());
    }

    // ------------------------------------------------------------------ the sets

    public static void build() {
        try {
            int x = nominal.getX(), z = nominal.getZ();
            ax = x;
            az = z;
            ay = groundY(x, z + 24);
            bx = x;
            bz = z - SEP;
            by = groundY(bx, bz + 24);
            level.setDayTime(8000);
            origin(ax, ay, az);
            village(false);
            silo(ax - 36, az + 6);
            padA(ax + 36, az + 40);
            origin(bx, by, bz);
            village(true);
            baseB();
            built = true;
            log("A at {} {} {}, B at {} {} {}, silo {} {} {}, pad {} {} {}", ax, ay, az, bx, by, bz, sx, sy, sz, px, py, pz);
        } catch (Throwable t) {
            CataclysmMod.LOGGER.error("[cataclysmx warfilm] build failed", t);
            built = true;
        }
    }

    private static int groundY(int x, int z) {
        return Math.max(level.getSeaLevel() + 1, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z));
    }

    private static void origin(int x, int y, int z) {
        ox = x;
        oy = y;
        oz = z;
    }

    private static void set(int dx, int dy, int dz, BlockState s) {
        level.setBlock(new BlockPos(ox + dx, oy + dy, oz + dz), s, Block.UPDATE_CLIENTS);
    }

    private static BlockState b(Block k) {
        return k.defaultBlockState();
    }

    /** Levels a patch to the village's ground height: fill below, top layer, clear above. */
    private static void ground(int x0, int z0, int x1, int z1, BlockState top) {
        for (int dx = x0; dx <= x1; dx++) for (int dz = z0; dz <= z1; dz++) {
            for (int dy = 2; dy <= 24; dy++) {
                BlockPos q = new BlockPos(ox + dx, oy - dy, oz + dz);
                if (level.getBlockState(q).isSolidRender(level, q) && dy > 3) break;
                set(dx, -dy, dz, b(Blocks.DIRT));
            }
            set(dx, -1, dz, top);
            for (int dy = 0; dy < 18; dy++) set(dx, dy, dz, b(Blocks.AIR));
        }
    }

    private static void village(boolean desert) {
        BlockState top = b(desert ? Blocks.SAND : Blocks.GRASS_BLOCK), path = b(desert ? Blocks.SMOOTH_SANDSTONE : Blocks.DIRT_PATH);
        ground(-28, -14, 28, 62, top);
        if (desert) // sand sits on sandstone so nothing slumps
            for (int dx = -28; dx <= 28; dx++) for (int dz = -14; dz <= 62; dz++) set(dx, -2, dz, b(Blocks.SANDSTONE));
        for (int dx = -1; dx <= 1; dx++) for (int dz = -14; dz <= 62; dz++) set(dx, -1, dz, path);
        for (int dx = -15; dx <= 15; dx++) for (int dz = 22; dz <= 26; dz++) if (Math.abs(dx) > 1) set(dx, -1, dz, path);
        int[][] houses = {{-10, 0}, {3, 0}, {-10, 11}, {3, 11}, {-10, 30}, {3, 30}, {-10, 41}, {3, 41}, {-24, 20}, {17, 20}};
        for (int i = 0; i < houses.length; i++) {
            boolean east = houses[i][0] < 0;
            if (desert) desertHouse(houses[i][0], houses[i][1], east, i);
            else taigaHouse(houses[i][0], houses[i][1], east, i);
        }
        well(0, 24, desert);
        java.util.Random r = new java.util.Random(desert ? 21 : 12);
        if (desert) {
            for (int i = 0; i < 14; i++) {
                int dx = r.nextInt(52) - 26, dz = r.nextInt(70) - 12;
                if (Math.abs(dx) > 12 && level.getBlockState(new BlockPos(ox + dx, oy, oz + dz)).isAir()) {
                    int h = 1 + r.nextInt(3);
                    for (int k = 0; k < h; k++) set(dx, k, dz, b(Blocks.CACTUS));
                }
            }
            for (int[] h : new int[][]{{11, 9}, {11, 10}, {-13, 28}, {12, 38}}) set(h[0], 0, h[1], b(Blocks.HAY_BLOCK));
            for (int[] h : new int[][]{{-3, 6}, {2, 18}, {-3, 34}, {2, 46}}) set(h[0], 0, h[1], b(Blocks.DECORATED_POT));
        } else {
            for (int dx = -24; dx <= -18; dx++) for (int dz = 4; dz <= 12; dz++) {
                set(dx, -1, dz, dx == -21 ? b(Blocks.WATER) : b(Blocks.FARMLAND));
                if (dx != -21) set(dx, 0, dz, (dz % 3 == 0 ? Blocks.POTATOES : Blocks.WHEAT).defaultBlockState().setValue(CropBlock.AGE, 7));
            }
            for (int i = 0; i < 30; i++) {
                int dx = r.nextInt(52) - 26, dz = r.nextInt(70) - 12;
                if (Math.abs(dx) > 12 && level.getBlockState(new BlockPos(ox + dx, oy, oz + dz)).isAir())
                    set(dx, 0, dz, b(r.nextBoolean() ? Blocks.FERN : Blocks.SWEET_BERRY_BUSH));
            }
            for (int[] h : new int[][]{{12, 9}, {12, 10}, {-13, 33}, {11, 46}}) set(h[0], 0, h[1], b(Blocks.HAY_BLOCK));
        }
        for (int dz = -8; dz <= 56; dz += 12) for (int side : new int[]{-2, 2}) {
            set(side, 0, dz + (side > 0 ? 6 : 0), b(desert ? Blocks.SANDSTONE_WALL : Blocks.SPRUCE_FENCE));
            set(side, 1, dz + (side > 0 ? 6 : 0), b(Blocks.LANTERN));
        }
        cast(desert);
    }

    private static void door(int x, int z, boolean east, Block kind) {
        BlockState d = kind.defaultBlockState().setValue(DoorBlock.FACING, east ? Direction.WEST : Direction.EAST);
        set(x, 0, z, d.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        set(x, 1, z, d.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
    }

    private static void taigaHouse(int x0, int z0, boolean east, int i) {
        BlockState planks = b(i % 3 == 1 ? Blocks.COBBLESTONE : Blocks.SPRUCE_PLANKS), log = b(Blocks.SPRUCE_LOG), base = b(Blocks.COBBLESTONE),
                roof = b(i % 2 == 0 ? Blocks.DARK_OAK_PLANKS : Blocks.SPRUCE_PLANKS);
        int w = 7, d = i % 3 == 0 ? 9 : 7;
        for (int dx = 0; dx < w; dx++) for (int dz = 0; dz < d; dz++) {
            set(x0 + dx, -1, z0 + dz, base);
            boolean wall = dx == 0 || dx == w - 1 || dz == 0 || dz == d - 1;
            boolean corner = (dx == 0 || dx == w - 1) && (dz == 0 || dz == d - 1);
            for (int dy = 0; dy < 4; dy++) set(x0 + dx, dy, z0 + dz, wall ? (corner ? log : dy == 0 ? base : planks) : b(Blocks.AIR));
        }
        for (int k = 0; k <= 3; k++) for (int dx = -1 + k; dx <= w - k; dx++) for (int dz = -1; dz <= d; dz++) set(x0 + dx, 4 + k, z0 + dz, roof);
        for (int dz = 2; dz < d - 1; dz += 2) {
            set(x0, 1, z0 + dz, b(Blocks.GLASS_PANE));
            set(x0 + w - 1, 1, z0 + dz, b(Blocks.GLASS_PANE));
        }
        door(x0 + (east ? w - 1 : 0), z0 + d / 2, east, Blocks.SPRUCE_DOOR);
        set(x0 + 3, 3, z0 + d / 2, b(Blocks.LANTERN).setValue(LanternBlock.HANGING, true));
        set(x0 + 3, 8, z0 + 2, b(Blocks.COBBLESTONE)); // chimney
        set(x0 + 3, 9, z0 + 2, b(Blocks.COBBLESTONE));
    }

    private static void desertHouse(int x0, int z0, boolean east, int i) {
        BlockState wallB = b(i % 2 == 0 ? Blocks.SANDSTONE : Blocks.SMOOTH_SANDSTONE), corner = b(Blocks.CUT_SANDSTONE), roof = b(Blocks.SMOOTH_SANDSTONE),
                trim = b(i % 3 == 0 ? Blocks.ORANGE_TERRACOTTA : Blocks.CUT_SANDSTONE);
        int w = 7, d = i % 3 == 0 ? 9 : 7, hgt = i % 4 == 1 ? 5 : 4;
        for (int dx = 0; dx < w; dx++) for (int dz = 0; dz < d; dz++) {
            set(x0 + dx, -1, z0 + dz, b(Blocks.SANDSTONE));
            boolean wall = dx == 0 || dx == w - 1 || dz == 0 || dz == d - 1;
            boolean cor = (dx == 0 || dx == w - 1) && (dz == 0 || dz == d - 1);
            for (int dy = 0; dy < hgt; dy++) set(x0 + dx, dy, z0 + dz, wall ? (cor ? corner : dy == hgt - 1 ? trim : wallB) : b(Blocks.AIR));
            set(x0 + dx, hgt, z0 + dz, roof);
            if (wall) set(x0 + dx, hgt + 1, z0 + dz, b(Blocks.SMOOTH_SANDSTONE_SLAB));
        }
        for (int dz = 2; dz < d - 1; dz += 3) {
            set(x0, 1, z0 + dz, b(Blocks.AIR));
            set(x0 + w - 1, 1, z0 + dz, b(Blocks.AIR));
        }
        door(x0 + (east ? w - 1 : 0), z0 + d / 2, east, Blocks.JUNGLE_DOOR);
        set(x0 + 3, hgt - 1, z0 + d / 2, b(Blocks.LANTERN).setValue(LanternBlock.HANGING, true));
    }

    private static void well(int cx, int cz, boolean desert) {
        BlockState rim = b(desert ? Blocks.SANDSTONE : Blocks.COBBLESTONE), wall = b(desert ? Blocks.SANDSTONE_WALL : Blocks.COBBLESTONE_WALL),
                post = b(desert ? Blocks.SANDSTONE_WALL : Blocks.SPRUCE_FENCE), cap = b(desert ? Blocks.SANDSTONE_SLAB : Blocks.COBBLESTONE_SLAB);
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) {
            set(cx + dx, -1, cz + dz, (dx == 0 && dz == 0) ? b(Blocks.WATER) : rim);
            if (!(dx == 0 && dz == 0)) set(cx + dx, 0, cz + dz, wall);
        }
        for (int dx : new int[]{-1, 1}) for (int dz : new int[]{-1, 1}) {
            set(cx + dx, 1, cz + dz, post);
            set(cx + dx, 2, cz + dz, post);
        }
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) set(cx + dx, 3, cz + dz, cap);
    }

    private static void cast(boolean desert) {
        AABB area = new AABB(ox - 40, oy - 5, oz - 20, ox + 40, oy + 20, oz + 70);
        for (Mob m : level.getEntitiesOfClass(Mob.class, area)) m.discard();
        java.util.Random r = new java.util.Random(desert ? 5 : 7);
        double[][] spots = {{0, 2}, {-0.5, 8}, {1, 14}, {-2, 22}, {3, 25}, {6, 24}, {-7, 23}, {0.5, 32}, {-1, 40}, {1, 47}, {10, 24}, {-12, 25}, {0, 19}};
        VillagerType type = desert ? VillagerType.DESERT : VillagerType.TAIGA;
        for (double[] s : spots) {
            Villager v = EntityType.VILLAGER.create(level);
            v.moveTo(ox + s[0] + 0.5, oy, oz + s[1] + 0.5, r.nextFloat() * 360, 0);
            v.setVillagerData(v.getVillagerData().setType(type));
            v.setPersistenceRequired();
            level.addFreshEntity(v);
        }
        if (!desert) for (int i = 0; i < 5; i++) {
            Chicken c = EntityType.CHICKEN.create(level);
            c.moveTo(ox - 14 + r.nextInt(5), oy, oz + 16 + r.nextInt(5), r.nextFloat() * 360, 0);
            level.addFreshEntity(c);
        }
    }

    /** A flat clearing of the given top block around (x, z) at the current origin's height. */
    private static void clearing(int x, int z, int r, BlockState top) {
        int sx0 = ox, sz0 = oz;
        origin(x, oy, z);
        ground(-r, -r, r, r, top);
        origin(sx0, oy, sz0);
    }

    private static void silo(int x, int z) {
        clearing(x, z, 10, b(Blocks.GRASS_BLOCK));
        int y = oy;
        sx = x;
        sy = y;
        sz = z;
        BlockState rc = ModBlocks.REINFORCED_CONCRETE.get().defaultBlockState();
        for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) for (int dy = -13; dy <= -1; dy++)
            level.setBlock(new BlockPos(x + dx, y + dy, z + dz), rc, Block.UPDATE_CLIENTS);
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) for (int dy = -12; dy <= -2; dy++)
            level.setBlock(new BlockPos(x + dx, y + dy, z + dz), b(Blocks.AIR), Block.UPDATE_CLIENTS);
        for (int dy : new int[]{-12, -6}) for (int i = -3; i <= 3; i++)
            for (int[] w : new int[][]{{i, -4}, {i, 4}, {-4, i}, {4, i}})
                level.setBlock(new BlockPos(x + w[0], y + dy, z + w[1]), ModBlocks.HAZARD_BLOCK.get().defaultBlockState(), Block.UPDATE_CLIENTS);
        for (int dy : new int[]{-10, -4}) for (int[] w : new int[][]{{0, -4}, {0, 4}, {-4, 0}, {4, 0}})
            level.setBlock(new BlockPos(x + w[0], y + dy, z + w[1]), BunkerBlocks.FLUORESCENT_LIGHT.get().defaultBlockState(), Block.UPDATE_CLIENTS);
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++)
            level.setBlock(new BlockPos(x + dx, y - 13, z + dz), BunkerBlocks.TREAD_PLATE.get().defaultBlockState(), Block.UPDATE_CLIENTS);
        // a concrete apron with hazard edging around the doors
        for (int dx = -7; dx <= 7; dx++) for (int dz = -7; dz <= 7; dz++) if (Math.max(Math.abs(dx), Math.abs(dz)) > 4)
            level.setBlock(new BlockPos(x + dx, y - 1, z + dz), Math.max(Math.abs(dx), Math.abs(dz)) == 7 ? ModBlocks.HAZARD_BLOCK.get().defaultBlockState() : rc, Block.UPDATE_CLIENTS);
        SiloBlastDoorBlock.build(level, new BlockPos(x, y - 1, z), true);
        BlockPos lp = new BlockPos(x, y - 12, z);
        level.setBlock(lp, ModBlocks.MISSILE_LAUNCHER.get().defaultBlockState(), Block.UPDATE_ALL);
        load(lp, ModItems.MISSILE.get());
    }

    private static void load(BlockPos p, Item missile) {
        if (level.getBlockEntity(p) instanceof MissileLauncherBlockEntity be) be.items.setItem(0, new ItemStack(missile));
    }

    private static void apron(int x, int z, int r) {
        BlockState rc = ModBlocks.REINFORCED_CONCRETE.get().defaultBlockState();
        for (int dx = -r; dx <= r; dx++) for (int dz = -r; dz <= r; dz++)
            level.setBlock(new BlockPos(x + dx, oy - 1, z + dz), Math.max(Math.abs(dx), Math.abs(dz)) == r ? ModBlocks.HAZARD_BLOCK.get().defaultBlockState() : rc, Block.UPDATE_CLIENTS);
    }

    private static void padA(int x, int z) {
        clearing(x, z, 9, b(Blocks.GRASS_BLOCK));
        apron(x, z, 4);
        px = x;
        py = oy;
        pz = z;
        BlockPos core = new BlockPos(x, oy, z);
        LaunchPadBlock.build(level, core, true);
        load(core, ModItems.NUCLEAR_MISSILE.get());
    }

    /** B's launch site east of the village: tactical pad, four launchers in a row, and the Strike Control behind them. */
    private static void baseB() {
        int x = bx + 40, z = bz + 20;
        int s0x = ox, s0z = oz;
        origin(x, by, z);
        ground(-11, -16, 11, 18, b(Blocks.SAND));
        for (int dx = -11; dx <= 11; dx++) for (int dz = -16; dz <= 18; dz++) set(dx, -2, dz, b(Blocks.SANDSTONE));
        origin(s0x, by, s0z);
        BlockState rc = ModBlocks.REINFORCED_CONCRETE.get().defaultBlockState();
        for (int dx = -8; dx <= 8; dx++) for (int dz = -14; dz <= 6; dz++)
            level.setBlock(new BlockPos(x + dx, by - 1, z + dz), (Math.abs(dx) == 8 || dz == -14 || dz == 6) ? ModBlocks.HAZARD_BLOCK.get().defaultBlockState() : rc, Block.UPDATE_CLIENTS);
        qx = x;
        qy = by;
        qz = z - 9;
        BlockPos pad = new BlockPos(qx, qy, qz);
        LaunchPadBlock.build(level, pad, true);
        load(pad, ModItems.TACTICAL_NUKE.get());
        List<BlockPos> launchers = new ArrayList<>();
        launchers.add(pad);
        Item[] kinds = {ModItems.MISSILE.get(), ModItems.CLUSTER_MISSILE.get(), ModItems.THERMOBARIC_MISSILE.get(), ModItems.INCENDIARY_MISSILE.get()};
        for (int i = 0; i < 4; i++) {
            BlockPos lp = new BlockPos(x - 6 + i * 4, by, z);
            level.setBlock(lp, ModBlocks.MISSILE_LAUNCHER.get().defaultBlockState(), Block.UPDATE_ALL);
            load(lp, kinds[i]);
            launchers.add(lp);
        }
        console = new BlockPos(x, by, z + 5);
        StrikeControlBlock.build(level, console, Direction.NORTH, true);
        if (level.getBlockEntity(console) instanceof StrikeControlBlockEntity ctl) for (BlockPos p : launchers) ctl.link(p);
        else log("no strike control at {}", console);
    }
}
