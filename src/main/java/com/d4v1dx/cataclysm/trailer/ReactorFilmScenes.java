package com.d4v1dx.cataclysm.trailer;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.machine.FuelAssemblyBlock;
import com.d4v1dx.cataclysm.machine.MachineBlock;
import com.d4v1dx.cataclysm.machine.ReactorBlockEntity;
import com.d4v1dx.cataclysm.registry.NuclearRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.ArrayList;
import java.util.List;

/**
 * "How to build a Large Reactor" (-Ptrailer=true -Pproduction=reactorfilm): the reactor goes up block by block on a
 * cleared plot, one build step per shot, then is fuelled and started. The client's ReactorFilmDirector calls
 * {@link #step} on every recorded frame; each shot's placements follow a fixed schedule (also written to the log, so the
 * edit can put a sound on every block).
 */
public final class ReactorFilmScenes {
    /** the vessel's bottom-north-west corner */
    public static volatile int ox, oy, oz;
    public static volatile boolean built;

    /** frames between placements, per shot */
    public static final int[] EVERY = {0, 3, 2, 6, 3, 3, 0, 0, 0};
    /** frame of the first placement, per shot */
    public static final int[] START = {0, 12, 10, 12, 12, 12, 0, 0, 0};

    private static ServerLevel level;
    private static BlockPos nominal;
    private static List<Object[]>[] plan;

    private ReactorFilmScenes() {
    }

    private static void log(String msg, Object... args) {
        CataclysmMod.LOGGER.info("[cataclysmx reactorfilm] " + msg, args);
    }

    static void onServerStarted(MinecraftServer s) {
        level = s.overworld();
        BlockPos sp = level.getSharedSpawnPos();
        nominal = new BlockPos(sp.getX() + 40, 0, sp.getZ() + 40);
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, s);
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, s);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, s);
        level.getGameRules().getRule(GameRules.RULE_DOFIRETICK).set(false, s);
        level.setDayTime(4000);
        level.setWeatherParameters(12000, 0, false, false);
        for (int cx = (nominal.getX() - 48) >> 4; cx <= (nominal.getX() + 48) >> 4; cx++)
            for (int cz = (nominal.getZ() - 48) >> 4; cz <= (nominal.getZ() + 48) >> 4; cz++) level.setChunkForced(cx, cz, true);
        log("started, plot near {}", nominal);
        if (s.isDedicatedServer()) TrailerScenes.beginPregen(s);
    }

    static void onPlayerJoin(ServerPlayer p) {
        p.setGameMode(GameType.SPECTATOR);
        p.setInvulnerable(true);
        p.teleportTo(level, nominal.getX() + 0.5, level.getHeight(Heightmap.Types.WORLD_SURFACE, nominal.getX(), nominal.getZ()) + 20, nominal.getZ() + 0.5, 0, 30);
    }

    private static void set(BlockPos p, BlockState s) {
        level.setBlock(p, s, Block.UPDATE_ALL);
    }

    private static boolean cleared;

    /**
     * Clears and levels the grass plot. Run once in the world-generation pass, so the saved world already has the
     * plot with its lighting worked out (clearing it at filming time left big unlit patches).
     */
    public static void clearPlot() {
        if (cleared) return;
        cleared = true;
        int gy = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, nominal.getX(), nominal.getZ());
        // a level grass plot 41x41 with a little gravel path, open sky above
        for (int x = -20; x <= 20; x++) for (int z = -20; z <= 20; z++) {
            BlockPos c = new BlockPos(nominal.getX() + x, gy, nominal.getZ() + z);
            for (int y = 0; y <= 40; y++) set(c.above(y), Blocks.AIR.defaultBlockState());
            for (int y = 1; y <= 4; y++) set(c.below(y), Blocks.DIRT.defaultBlockState());
            boolean path = Math.abs(z) <= 1 && x < -3 || Math.abs(x) <= 1 && z > 3;
            set(c.below(), path ? Blocks.GRAVEL.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState());
            // soften the plot's edge into the surrounding terrain
            if ((Math.abs(x) == 20 || Math.abs(z) == 20) && (x * 7 + z * 13) % 3 == 0) set(c, Blocks.GRASS.defaultBlockState());
        }
        log("plot cleared at ground {}", gy);
    }

    /** Works out where the vessel goes on the (already cleared) plot and every shot's placements. */
    public static void build() {
        if (!level.getBlockState(new BlockPos(nominal.getX(), level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, nominal.getX(), nominal.getZ()) - 1, nominal.getZ())).is(Blocks.GRASS_BLOCK))
            clearPlot(); // the plot was not made in the world-generation pass
        int gy = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, nominal.getX(), nominal.getZ());
        ox = nominal.getX() - 2;
        oy = gy;
        oz = nominal.getZ() - 2;
        makePlan();
        built = true;
        log("plot built, vessel corner {} {} {}", ox, oy, oz);
    }

    private static BlockPos at(int x, int y, int z) {
        return new BlockPos(ox + x, oy + y, oz + z);
    }

    @SuppressWarnings("unchecked")
    private static void makePlan() {
        plan = new List[9];
        for (int i = 0; i < plan.length; i++) plan[i] = new ArrayList<>();
        BlockState casing = NuclearRegistry.REACTOR_CASING.get().defaultBlockState();
        BlockState glass = NuclearRegistry.REACTOR_GLASS.get().defaultBlockState();
        // 1 floor: row by row
        for (int z = 0; z < 5; z++) for (int x = 0; x < 5; x++) plan[1].add(new Object[]{at(x, 0, z), casing, "casing"});
        // 2 walls: three rings, walked round; edges and corners casing, the north wall's middle glass, the controller
        // in the middle of the west wall
        int[][] ring = new int[16][];
        int k = 0;
        for (int x = 0; x < 4; x++) ring[k++] = new int[]{x, 0};
        for (int z = 0; z < 4; z++) ring[k++] = new int[]{4, z};
        for (int x = 4; x > 0; x--) ring[k++] = new int[]{x, 4};
        for (int z = 4; z > 0; z--) ring[k++] = new int[]{0, z};
        for (int y = 1; y <= 3; y++) {
            for (int[] r : ring) {
                int x = r[0], z = r[1];
                boolean edge = (x == 0 || x == 4) && (z == 0 || z == 4);
                boolean faceNorth = z == 0 && x > 0 && x < 4;
                boolean ctrl = x == 0 && z == 2 && y == 2;
                if (ctrl) {
                    plan[2].add(new Object[]{at(x, y, z), NuclearRegistry.LARGE_REACTOR.get().defaultBlockState()
                            .setValue(MachineBlock.FACING, Direction.WEST), "controller"});
                } else if (!edge && faceNorth) {
                    plan[2].add(new Object[]{at(x, y, z), glass, "glass"});
                } else {
                    plan[2].add(new Object[]{at(x, y, z), casing, "casing"});
                }
            }
        }
        // 3 fuel assemblies across the middle of the core
        for (int z = 1; z <= 3; z++) for (int x = 1; x <= 3; x++)
            plan[3].add(new Object[]{at(x, 2, z), NuclearRegistry.FUEL_ASSEMBLY.get().defaultBlockState(), "assembly"});
        // 4 water: the bottom layer, round the assemblies, the top layer
        for (int z = 1; z <= 3; z++) for (int x = 1; x <= 3; x++) plan[4].add(new Object[]{at(x, 1, z), Blocks.WATER.defaultBlockState(), "water"});
        for (int z = 1; z <= 3; z++) for (int x = 1; x <= 3; x++)
            plan[4].add(new Object[]{at(x, 2, z), NuclearRegistry.FUEL_ASSEMBLY.get().defaultBlockState().setValue(FuelAssemblyBlock.WATERLOGGED, true), "water"});
        for (int z = 1; z <= 3; z++) for (int x = 1; x <= 3; x++) plan[4].add(new Object[]{at(x, 3, z), Blocks.WATER.defaultBlockState(), "water"});
        // 5 roof: edges casing, middle glass
        for (int z = 0; z < 5; z++) for (int x = 0; x < 5; x++) {
            boolean mid = x > 0 && x < 4 && z > 0 && z < 4;
            plan[5].add(new Object[]{at(x, 4, z), mid ? glass : casing, mid ? "glass" : "casing"});
        }
        for (int i = 0; i < plan.length; i++) log("plan shot {}: {} placements", i, plan[i].size());
    }

    public static BlockPos controller() {
        return at(0, 2, 2);
    }

    /** Called by the director on every recorded frame of a shot. */
    public static void step(int shot, int frame) {
        try {
            if (shot >= 1 && shot <= 5) {
                int i = frame - START[shot];
                if (i < 0 || i % EVERY[shot] != 0) return;
                int n = i / EVERY[shot];
                if (n >= plan[shot].size()) return;
                Object[] p = plan[shot].get(n);
                BlockPos pos = (BlockPos) p[0];
                BlockState s = (BlockState) p[1];
                set(pos, s);
                // the dust of a block being set down
                level.levelEvent(2001, pos, Block.getId(s.getFluidState().isEmpty() ? s : Blocks.BLUE_ICE.defaultBlockState()));
                log("place shot {} frame {} {}", shot, frame, p[2]);
            } else if (shot == 6 && frame >= 30 && frame < 30 + 9 * 8 && (frame - 30) % 8 == 0) {
                int slot = (frame - 30) / 8;
                if (level.getBlockEntity(controller()) instanceof ReactorBlockEntity r) {
                    if (slot == 0) r.moveRods(99); // all rods in while it is loaded
                    r.items.setItem(slot, new ItemStack(NuclearRegistry.URANIUM_FUEL_ROD.get()));
                    log("place shot {} frame {} rod", shot, frame);
                }
            } else if (shot == 7 && frame >= 40 && frame <= 40 + 3 * 20 && (frame - 40) % 20 == 0) {
                if (level.getBlockEntity(controller()) instanceof ReactorBlockEntity r) {
                    r.moveRods(-1); // control rods drawn out a notch at a time, to 6 of 10 in: a steady quarter heat
                    log("place shot {} frame {} rods {}", shot, frame, r.rods());
                }
            }
        } catch (Throwable t) {
            CataclysmMod.LOGGER.error("[cataclysmx reactorfilm] step", t);
        }
    }

    /** Lighting per shot: daytime for the build, a warm evening for the start-up so the glow shows. */
    public static void light(int shot) {
        level.setDayTime(shot >= 7 ? 12600 : 4000 + shot * 300L);
    }
}
