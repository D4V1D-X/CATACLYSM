package com.d4v1dx.cataclysm.trailer;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.block.MissileLauncherBlockEntity;
import com.d4v1dx.cataclysm.block.SiloBlastDoorBlock;
import com.d4v1dx.cataclysm.block.SiloBlastDoorBlockEntity;
import com.d4v1dx.cataclysm.block.ElevatorCallPanelBlock;
import com.d4v1dx.cataclysm.block.bunker.FacingBlock;
import com.d4v1dx.cataclysm.entity.CargoElevatorEntity;
import com.d4v1dx.cataclysm.item.MissileItem;
import com.d4v1dx.cataclysm.missile.NukeManager;
import com.d4v1dx.cataclysm.missile.Warheads;
import com.d4v1dx.cataclysm.registry.BunkerBlocks;
import com.d4v1dx.cataclysm.registry.ModBlocks;
import com.d4v1dx.cataclysm.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/**
 * Trailer mode (-Ptrailer=true): builds the sets for the mod's cinematic trailer and fires the action on cue, while
 * the client's {@code TrailerDirector} flies the camera and records every frame. The game runs in slow motion while a
 * shot is recorded (the client advances exactly 2/3 of a tick per frame and the server is held to the same pace), so
 * the footage plays back smoothly at 30 fps however slowly the headless renderer works.
 */
@Mod.EventBusSubscriber(modid = CataclysmMod.MODID)
public final class TrailerScenes {
    public static final boolean ENABLED = Boolean.getBoolean("cataclysmx.trailer");
    /** which film: "trailer" (the mod trailer) or "nukefilm" (the village film) */
    public static final String PRODUCTION = System.getProperty("cataclysmx.production", "trailer");
    public static final boolean NUKE_FILM = ENABLED && "nukefilm".equals(PRODUCTION);
    public static final boolean REACTOR_FILM = ENABLED && "reactorfilm".equals(PRODUCTION);
    /** real milliseconds one game tick should take while recording (0 = normal speed) */
    public static volatile float slowTickMs;
    /** id of the last scene whose set is built */
    public static volatile int ready = -1;
    /** per scene: world x, ground y, z of the set's anchor */
    public static final int[][] ANCHOR = new int[8][3];

    private static MinecraftServer server;
    private static ServerLevel level;
    private static BlockPos spawn;
    private static long tickStart;
    private static int pregenWait = -1;

    public static final int OVERTURE = 0, BUNKER = 1, SILO = 2, DESTRUCTION = 3, SMOKE = 4, ELEVATOR = 5, NUKE = 6;
    /** set anchors relative to spawn */
    private static final int[][] OFFSET = {{0, 0}, {110, 0}, {0, 110}, {-110, 0}, {70, -90}, {-70, -90}, {0, -650}};

    private TrailerScenes() {
    }

    private static void log(String msg, Object... args) {
        CataclysmMod.LOGGER.info("[cataclysmx trailer] " + msg, args);
    }

    // ------------------------------------------------------------------ lifecycle

    /** Dedicated pregen run: stop once every forced chunk exists. */
    public static void beginPregen(MinecraftServer s) {
        server = s;
        level = s.overworld();
        pregenWait = 300; // a little longer: lighting for anything built into the world settles before it is saved
    }

    public static void onServerStarted(MinecraftServer s) {
        if (!ENABLED) return;
        if (NUKE_FILM) {
            server = s;
            level = s.overworld();
            NukeFilmScenes.onServerStarted(s);
            return;
        }
        if (REACTOR_FILM) {
            server = s;
            level = s.overworld();
            ReactorFilmScenes.onServerStarted(s);
            return;
        }
        server = s;
        level = s.overworld();
        spawn = level.getSharedSpawnPos();
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, s);
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, s);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, s);
        level.setDayTime(10000);
        level.setWeatherParameters(12000, 0, false, false);
        for (int i = 0; i < OFFSET.length; i++) {
            int x = spawn.getX() + OFFSET[i][0], z = spawn.getZ() + OFFSET[i][1];
            int r = i == NUKE ? 2 : i == OVERTURE ? 5 : 3;
            for (int cx = (x >> 4) - r; cx <= (x >> 4) + r; cx++)
                for (int cz = (z >> 4) - r; cz <= (z >> 4) + r; cz++) level.setChunkForced(cx, cz, true);
        }
        log("started (dedicated={}), spawn {}", s.isDedicatedServer(), spawn);
        if (s.isDedicatedServer()) pregenWait = 100; // generate the sets' terrain, then stop
    }

    public static void onPlayerJoin(Player p) {
        if (!ENABLED || !(p instanceof ServerPlayer sp)) return;
        if (NUKE_FILM) {
            NukeFilmScenes.onPlayerJoin(sp);
            return;
        }
        if (REACTOR_FILM) {
            ReactorFilmScenes.onPlayerJoin(sp);
            return;
        }
        sp.setGameMode(GameType.SPECTATOR);
        sp.teleportTo(level, spawn.getX() + 0.5, level.getHeight(Heightmap.Types.WORLD_SURFACE, spawn.getX(), spawn.getZ()) + 30, spawn.getZ() + 0.5, 0, 20);
    }

    @SubscribeEvent
    public static void onServerTick(TickEvent.ServerTickEvent e) {
        if (!ENABLED || server == null) return;
        if (e.phase == TickEvent.Phase.START) {
            tickStart = System.nanoTime();
            return;
        }
        if (pregenWait > 0 && server.getTickCount() % 20 == 0) {
            int missing = 0;
            for (long c : level.getForcedChunks()) if (!level.hasChunk(net.minecraft.world.level.ChunkPos.getX(c), net.minecraft.world.level.ChunkPos.getZ(c))) missing++;
            if (missing == 0 && REACTOR_FILM) ReactorFilmScenes.clearPlot(); // baked into the saved world, lit
            if (missing == 0) pregenWait -= 20;
            if (server.getTickCount() % 200 == 0) log("pregen: {} chunks still generating", missing);
            if (pregenWait <= 0) {
                log("pregen done");
                server.halt(false);
            }
        }
        float target = slowTickMs;
        if (target > 50f) {
            long left = (long) (target * 1_000_000L) - (System.nanoTime() - tickStart);
            if (left > 0) {
                try {
                    Thread.sleep(left / 1_000_000L, (int) (left % 1_000_000L));
                } catch (InterruptedException ignored) {
                }
            }
        }
    }

    // ------------------------------------------------------------------ set building

    /** Builds a scene's set (server thread); the client polls {@link #ready}. */
    public static void setup(int scene) {
        try {
            int x = spawn.getX() + OFFSET[scene][0], z = spawn.getZ() + OFFSET[scene][1];
            if (scene != OVERTURE && scene != NUKE) {
                int[] land = findLand(x, z);
                x = land[0];
                z = land[1];
            }
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            ANCHOR[scene][0] = x;
            ANCHOR[scene][1] = y;
            ANCHOR[scene][2] = z;
            level.setDayTime(scene == NUKE ? 11200 : 10000);
            switch (scene) {
                case BUNKER -> bunker(x, y, z);
                case SILO -> silo(x, y, z);
                case DESTRUCTION -> destruction(x, y, z);
                case SMOKE -> pad(x - 12, z - 12, x + 12, z + 12, y, 6);
                case ELEVATOR -> elevator(x, y, z);
                case NUKE -> ANCHOR[scene][1] = Math.max(y, level.getSeaLevel());
                default -> {
                }
            }
            log("scene {} set at {} {} {}", scene, x, y, z);
        } catch (Throwable t) {
            CataclysmMod.LOGGER.error("[cataclysmx trailer] scene setup failed", t);
        }
        ready = scene;
    }

    /** Nearest dry, fairly level spot (no water, no tree canopy) within the forced chunks around (x, z). */
    private static int[] findLand(int x, int z) {
        int[] best = {x, z};
        double bestScore = Double.MAX_VALUE;
        for (int dx = -32; dx <= 32; dx += 4) for (int dz = -32; dz <= 32; dz += 4) {
            int px = x + dx, pz = z + dz;
            double score = Math.sqrt(dx * dx + dz * dz) * 0.1;
            int h0 = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, px, pz);
            int lo = h0, hi = h0;
            boolean wet = false;
            for (int ox = -8; ox <= 8; ox += 4) for (int oz = -8; oz <= 8; oz += 4) {
                int h = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, px + ox, pz + oz);
                int f = level.getHeight(Heightmap.Types.OCEAN_FLOOR, px + ox, pz + oz);
                if (h != f) wet = true;
                lo = Math.min(lo, h);
                hi = Math.max(hi, h);
            }
            if (wet) continue;
            score += (hi - lo) * 2.0;
            if (score < bestScore) {
                bestScore = score;
                best = new int[]{px, pz};
            }
        }
        return best;
    }

    /** Clears tree trunks and canopies in a box (keeps the ground). */
    private static void clearTrees(int x0, int z0, int x1, int z1, int y0, int y1) {
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) for (int y = y0; y <= y1; y++) {
            BlockPos p = new BlockPos(x, y, z);
            BlockState st = level.getBlockState(p);
            if (st.is(net.minecraft.tags.BlockTags.LEAVES) || st.is(net.minecraft.tags.BlockTags.LOGS)) set(x, y, z, Blocks.AIR.defaultBlockState());
        }
    }

    /** A cue during recording. */
    public static void cue(int scene, int n) {
        try {
            int[] a = ANCHOR[scene];
            int x = a[0], y = a[1], z = a[2];
            switch (scene) {
                case SILO -> {
                    if (n == 0 && level.getBlockEntity(new BlockPos(x, y - 1, z)) instanceof SiloBlastDoorBlockEntity be) be.setOpen(true);
                    if (n == 1 && level.getBlockEntity(new BlockPos(x, y - 11, z)) instanceof MissileLauncherBlockEntity be) {
                        boolean ok = be.launch(null);
                        log("launch {}", ok);
                    }
                }
                case DESTRUCTION -> {
                    if (n == 0) level.explode(null, x - 8 + 0.5, y + 1, z + 0.5, 7f, false, Level.ExplosionInteraction.TNT);
                    if (n == 1) level.explode(null, x + 9 + 0.5, y + 1, z + 2.5, 9f, true, Level.ExplosionInteraction.TNT);
                    if (n == 2) Warheads.detonate(level, new Vec3(x + 1.5, y, z - 9.5), MissileItem.THERMOBARIC);
                }
                case SMOKE -> Warheads.detonate(level, new Vec3(x + 0.5, y, z + 0.5), MissileItem.SMOKE);
                case ELEVATOR -> ElevatorCallPanelBlock.call(level, new BlockPos(x + 3, y + 24, z));
                case NUKE -> NukeManager.detonate(level, new Vec3(x + 0.5, y, z + 0.5));
                default -> {
                }
            }
            log("scene {} cue {}", scene, n);
        } catch (Throwable t) {
            CataclysmMod.LOGGER.error("[cataclysmx trailer] cue failed", t);
        }
    }

    private static BlockState b(net.minecraftforge.registries.RegistryObject<Block> r) {
        return r.get().defaultBlockState();
    }

    private static void set(int x, int y, int z, BlockState s) {
        level.setBlock(new BlockPos(x, y, z), s, Block.UPDATE_CLIENTS);
    }

    private static void fill(int x0, int y0, int z0, int x1, int y1, int z1, BlockState s) {
        for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++)
            for (int y = Math.min(y0, y1); y <= Math.max(y0, y1); y++)
                for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++) set(x, y, z, s);
    }

    /** Levels the ground: solid below y, clear above (up to `clear` blocks). */
    private static void pad(int x0, int z0, int x1, int z1, int y, int clear) {
        for (int x = x0; x <= x1; x++) for (int z = z0; z <= z1; z++) {
            for (int dy = 1; dy <= 24; dy++) {
                BlockPos p = new BlockPos(x, y - dy, z);
                if (level.getBlockState(p).isSolidRender(level, p) && dy > 2) break;
                set(x, y - dy, z, dy == 1 ? Blocks.GRASS_BLOCK.defaultBlockState() : Blocks.DIRT.defaultBlockState());
            }
            set(x, y - 1, z, Blocks.GRASS_BLOCK.defaultBlockState());
            for (int dy = 0; dy < clear; dy++) set(x, y + dy, z, Blocks.AIR.defaultBlockState());
        }
    }

    // a bunker corridor, 7 wide, 5 high, 26 long, running +z
    private static void bunker(int x, int y, int z) {
        pad(x - 7, z - 6, x + 7, z + 30, y, 9);
        BlockState bricks = b(BunkerBlocks.BUNKER_CONCRETE_BRICKS), green = b(BunkerBlocks.MILITARY_GREEN_CONCRETE),
                conc = b(BunkerBlocks.BUNKER_CONCRETE), tread = b(BunkerBlocks.TREAD_PLATE), grate = b(BunkerBlocks.STEEL_GRATE);
        fill(x - 5, y - 2, z - 1, x + 5, y + 6, z + 28, conc);
        fill(x - 3, y, z, x + 3, y + 4, z + 27, Blocks.AIR.defaultBlockState());
        fill(x - 3, y - 1, z, x + 3, y - 1, z + 27, tread);
        fill(x, y - 1, z, x, y - 1, z + 27, grate);
        fill(x, y - 2, z, x, y - 2, z + 27, b(BunkerBlocks.STEEL_PIPES).setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z));
        for (int zz = z; zz <= z + 27; zz++) {
            for (int side : new int[]{-4, 4}) {
                set(x + side, y, zz, green);
                set(x + side, y + 1, zz, green);
                for (int yy = 2; yy <= 4; yy++) set(x + side, y + yy, zz, bricks);
            }
            if ((zz - z) % 6 == 0) {
                for (int side : new int[]{-3, 3}) fill(x + side, y, zz, x + side, y + 4, zz, b(BunkerBlocks.BUNKER_CONCRETE_PILLAR));
                fill(x - 3, y + 4, zz, x + 3, y + 4, zz, b(BunkerBlocks.STEEL_BEAM).setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
            }
            if ((zz - z) % 4 == 2) set(x, y + 5, zz, b(BunkerBlocks.FLUORESCENT_LIGHT));
        }
        fill(x - 2, y + 5, z, x + 2, y + 5, z + 27, b(BunkerBlocks.BUNKER_CONCRETE_TILES));
        for (int zz = z + 2; zz <= z + 26; zz += 4) set(x, y + 5, zz, b(BunkerBlocks.FLUORESCENT_LIGHT));
        // furniture
        BlockState rack = b(BunkerBlocks.SERVER_RACK).setValue(FacingBlock.FACING, Direction.EAST);
        for (int zz = z + 7; zz <= z + 10; zz++) {
            set(x - 3, y, zz, rack);
            set(x - 3, y + 1, zz, rack);
        }
        BlockState panel = b(BunkerBlocks.CONTROL_PANEL).setValue(FacingBlock.FACING, Direction.WEST);
        for (int zz = z + 8; zz <= z + 10; zz++) set(x + 3, y, zz, panel);
        set(x + 4, y + 2, z + 5, b(BunkerBlocks.VENTILATION_GRILLE));
        set(x - 4, y + 2, z + 14, b(BunkerBlocks.VENTILATION_GRILLE));
        set(x + 3, y + 2, z + 13, b(BunkerBlocks.RADIATION_SIGN).setValue(FacingBlock.FACING, Direction.WEST));
        set(x - 3, y + 2, z + 4, b(BunkerBlocks.DANGER_SIGN).setValue(FacingBlock.FACING, Direction.EAST));
        set(x + 3, y, z + 15, b(BunkerBlocks.STEEL_CRATE));
        set(x + 3, y + 1, z + 15, b(BunkerBlocks.STEEL_CRATE));
        set(x + 2, y, z + 15, b(BunkerBlocks.AMMO_CRATE).setValue(FacingBlock.FACING, Direction.WEST));
        set(x + 3, y, z + 16, b(BunkerBlocks.AMMO_CRATE).setValue(FacingBlock.FACING, Direction.WEST));
        fill(x - 3, y, z + 18, x - 2, y, z + 19, b(BunkerBlocks.SANDBAGS));
        set(x - 3, y + 1, z + 18, b(BunkerBlocks.SANDBAGS_SLAB));
        fill(x - 3, y - 1, z + 21, x + 3, y - 1, z + 21, b(ModBlocks.HAZARD_BLOCK));
        fill(x - 3, y + 4, z + 21, x + 3, y + 4, z + 21, b(BunkerBlocks.LEAD_PLATING));
        set(x, y + 5, z + 22, b(BunkerBlocks.EMERGENCY_LIGHT));
        set(x - 2, y + 5, z + 22, b(BunkerBlocks.EMERGENCY_LIGHT));
        set(x + 2, y + 5, z + 22, b(BunkerBlocks.EMERGENCY_LIGHT));
        // the blast door at the end, with an exit sign above
        BlockState door = b(BunkerBlocks.BUNKER_DOOR).setValue(DoorBlock.FACING, Direction.NORTH);
        set(x, y, z + 27, door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        set(x, y + 1, z + 27, door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        set(x, y + 3, z + 26, b(BunkerBlocks.EXIT_SIGN).setValue(FacingBlock.FACING, Direction.NORTH));
        for (int xx : new int[]{-2, -1, 1, 2}) fill(x + xx, y, z + 27, x + xx, y + 4, z + 27, b(BunkerBlocks.RIVETED_STEEL));
    }

    // a silo: 7x7 blast door flush with the ground over a shaft with a launcher and a missile
    private static void silo(int x, int y, int z) {
        pad(x - 12, z - 12, x + 12, z + 12, y, 12);
        BlockState rc = b(ModBlocks.REINFORCED_CONCRETE);
        fill(x - 4, y - 13, z - 4, x + 4, y - 1, z + 4, rc);
        fill(x - 3, y - 12, z - 3, x + 3, y - 2, z + 3, Blocks.AIR.defaultBlockState());
        for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++)
            if (Math.max(Math.abs(dx), Math.abs(dz)) >= 4) set(x + dx, y - 1, z + dz, Math.max(Math.abs(dx), Math.abs(dz)) == 4 ? b(ModBlocks.HAZARD_BLOCK) : b(BunkerBlocks.WARNING_LINE_CONCRETE));
        fill(x - 8, y - 1, z - 8, x + 8, y - 1, z - 6, b(BunkerBlocks.BUNKER_CONCRETE));
        SiloBlastDoorBlock.build(level, new BlockPos(x, y - 1, z), true);
        for (int i = -6; i <= 6; i += 3) {
            set(x + i, y, z + 7, b(BunkerBlocks.CONCRETE_BARRIER).setValue(FacingBlock.FACING, Direction.NORTH));
            set(x + 7, y, z + i, b(BunkerBlocks.CONCRETE_BARRIER).setValue(FacingBlock.FACING, Direction.EAST));
        }
        set(x - 7, y, z - 7, b(BunkerBlocks.BUNKER_LAMP));
        set(x + 7, y, z - 7, b(BunkerBlocks.BUNKER_LAMP));
        BlockPos lp = new BlockPos(x, y - 11, z);
        level.setBlock(lp, b(ModBlocks.MISSILE_LAUNCHER), Block.UPDATE_ALL);
        if (level.getBlockEntity(lp) instanceof MissileLauncherBlockEntity be) {
            be.items.setItem(0, new ItemStack(ModItems.MISSILE.get()));
            be.setTarget(x + 420, z + 380);
        }
    }

    // three buildings to blow up
    private static void destruction(int x, int y, int z) {
        pad(x - 18, z - 18, x + 18, z + 18, y, 14);
        clearTrees(x - 44, z + 10, x + 24, z + 48, y - 4, y + 30);
        // stone house
        BlockState sb = Blocks.STONE_BRICKS.defaultBlockState(), planks = Blocks.SPRUCE_PLANKS.defaultBlockState();
        house(x - 11, y, z - 3, 7, 7, 4, sb, planks);
        // wooden barn
        house(x + 6, y, z - 1, 7, 9, 5, Blocks.OAK_PLANKS.defaultBlockState(), Blocks.DARK_OAK_PLANKS.defaultBlockState());
        for (int yy = 0; yy < 5; yy++) {
            set(x + 6, y + yy, z - 1, Blocks.OAK_LOG.defaultBlockState());
            set(x + 12, y + yy, z - 1, Blocks.OAK_LOG.defaultBlockState());
            set(x + 6, y + yy, z + 7, Blocks.OAK_LOG.defaultBlockState());
            set(x + 12, y + yy, z + 7, Blocks.OAK_LOG.defaultBlockState());
        }
        // watchtower
        fill(x, y, z - 11, x + 2, y + 9, z - 9, Blocks.COBBLESTONE.defaultBlockState());
        fill(x + 1, y, z - 10, x + 1, y + 9, z - 10, Blocks.AIR.defaultBlockState());
        fill(x - 1, y + 10, z - 12, x + 3, y + 10, z - 8, Blocks.SPRUCE_PLANKS.defaultBlockState());
        for (int dx : new int[]{-1, 3}) for (int dz : new int[]{-12, -8}) set(x + dx, y + 11, z + dz, Blocks.SPRUCE_FENCE.defaultBlockState());
        // a few trees and sandbag lines
        for (int[] t : new int[][]{{-15, 10}, {-4, 13}, {14, -12}, {15, 12}, {-14, -13}}) tree(x + t[0], y, z + t[1]);
        fill(x - 4, y, z + 9, x + 3, y, z + 9, b(BunkerBlocks.SANDBAGS));
        fill(x - 4, y + 1, z + 9, x + 3, y + 1, z + 9, b(BunkerBlocks.SANDBAGS_SLAB));
        for (int i = -6; i <= 6; i += 4) set(x + i, y, z + 12, b(BunkerBlocks.TANK_TRAP));
        fill(x - 8, y, z + 14, x + 8, y, z + 14, b(BunkerBlocks.BARBED_WIRE));
    }

    private static void house(int x0, int y, int z0, int w, int d, int h, BlockState wall, BlockState roof) {
        fill(x0, y - 1, z0, x0 + w - 1, y - 1, z0 + d - 1, Blocks.COBBLESTONE.defaultBlockState());
        fill(x0, y, z0, x0 + w - 1, y + h - 1, z0 + d - 1, wall);
        fill(x0 + 1, y, z0 + 1, x0 + w - 2, y + h - 1, z0 + d - 2, Blocks.AIR.defaultBlockState());
        for (int i = 0; i <= (w + 1) / 2; i++)
            fill(x0 - 1 + i, y + h + i, z0 - 1, x0 + w - i, y + h + i, z0 + d, roof);
        set(x0 + w / 2, y, z0, Blocks.AIR.defaultBlockState());
        set(x0 + w / 2, y + 1, z0, Blocks.AIR.defaultBlockState());
        for (int zz = z0 + 2; zz < z0 + d - 1; zz += 3) {
            set(x0, y + 2, zz, Blocks.GLASS_PANE.defaultBlockState());
            set(x0 + w - 1, y + 2, zz, Blocks.GLASS_PANE.defaultBlockState());
        }
        set(x0 + 1, y, z0 + 1, Blocks.CRAFTING_TABLE.defaultBlockState());
        set(x0 + 2, y, z0 + d - 2, Blocks.BOOKSHELF.defaultBlockState());
    }

    private static void tree(int x, int y, int z) {
        for (int i = 0; i < 6; i++) set(x, y + i, z, Blocks.OAK_LOG.defaultBlockState());
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) for (int dy = 3; dy <= 6; dy++) {
            if (Math.abs(dx) + Math.abs(dz) + Math.max(0, dy - 5) * 2 <= 3 && !(dx == 0 && dz == 0 && dy < 6))
                set(x + dx, y + dy, z + dz, Blocks.OAK_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true));
        }
    }

    // a glass-walled elevator tower 24 blocks tall with a lookout deck
    private static void elevator(int x, int y, int z) {
        pad(x - 7, z - 7, x + 7, z + 7, y, 30);
        int top = y + 24;
        for (int yy = y; yy < top; yy++) for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            boolean corner = Math.abs(dx) == 2 && Math.abs(dz) == 2;
            if (Math.abs(dx) == 2 || Math.abs(dz) == 2)
                set(x + dx, yy, z + dz, corner ? b(BunkerBlocks.STEEL_BEAM) : (yy - y) % 8 == 7 ? b(BunkerBlocks.STEEL_PLATE) : b(BunkerBlocks.BLAST_GLASS));
        }
        // deck around the top
        fill(x - 5, top - 1, z - 5, x + 5, top - 1, z + 5, b(BunkerBlocks.STEEL_CATWALK).setValue(net.minecraft.world.level.block.SlabBlock.TYPE,
                net.minecraft.world.level.block.state.properties.SlabType.TOP));
        fill(x - 1, top - 1, z - 1, x + 1, top - 1, z + 1, Blocks.AIR.defaultBlockState());
        for (int i = -5; i <= 5; i++) {
            set(x + i, top, z - 5, b(BunkerBlocks.STEEL_BARS));
            set(x + i, top, z + 5, b(BunkerBlocks.STEEL_BARS));
            set(x - 5, top, z + i, b(BunkerBlocks.STEEL_BARS));
            set(x + 5, top, z + i, b(BunkerBlocks.STEEL_BARS));
        }
        // the outer guide column with call panels at the bottom and the top
        fill(x + 4, y, z, x + 4, top, z, b(BunkerBlocks.ELEVATOR_RAIL));
        BlockState panel = b(ModBlocks.ELEVATOR_CALL_PANEL).setValue(FacingBlock.FACING, Direction.WEST);
        set(x + 3, y, z, panel);
        set(x + 3, top, z, panel);
        set(x + 3, y - 1, z, b(BunkerBlocks.TREAD_PLATE));
        fill(x - 1, y - 1, z - 1, x + 1, y - 1, z + 1, b(BunkerBlocks.TREAD_PLATE));
        // the car and a passenger
        for (CargoElevatorEntity old : level.getEntitiesOfClass(CargoElevatorEntity.class, new net.minecraft.world.phys.AABB(x - 4, y - 4, z - 4, x + 5, top + 4, z + 5))) old.discard();
        CargoElevatorEntity car = new CargoElevatorEntity(level, x + 0.5, y - CargoElevatorEntity.HEIGHT + 0.02, z + 0.5);
        level.addFreshEntity(car);
        // a passenger in iron armour
        for (net.minecraft.world.entity.decoration.ArmorStand old : level.getEntitiesOfClass(net.minecraft.world.entity.decoration.ArmorStand.class,
                new net.minecraft.world.phys.AABB(x - 4, y - 4, z - 4, x + 5, top + 4, z + 5))) old.discard();
        net.minecraft.world.entity.decoration.ArmorStand soldier = new net.minecraft.world.entity.decoration.ArmorStand(level, x + 0.5, y + 0.05, z + 0.5);
        soldier.setItemSlot(net.minecraft.world.entity.EquipmentSlot.HEAD, new ItemStack(net.minecraft.world.item.Items.IRON_HELMET));
        soldier.setItemSlot(net.minecraft.world.entity.EquipmentSlot.CHEST, new ItemStack(net.minecraft.world.item.Items.IRON_CHESTPLATE));
        soldier.setItemSlot(net.minecraft.world.entity.EquipmentSlot.LEGS, new ItemStack(net.minecraft.world.item.Items.IRON_LEGGINGS));
        soldier.setItemSlot(net.minecraft.world.entity.EquipmentSlot.FEET, new ItemStack(net.minecraft.world.item.Items.IRON_BOOTS));
        soldier.setYRot(200f);
        level.addFreshEntity(soldier);
    }
}
