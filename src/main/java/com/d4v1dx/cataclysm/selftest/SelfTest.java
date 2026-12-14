package com.d4v1dx.cataclysm.selftest;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.api.CataclysmAPI;
import com.d4v1dx.cataclysm.destruction.BlockDamageManager;
import com.d4v1dx.cataclysm.destruction.CraterSolver;
import com.d4v1dx.cataclysm.destruction.DestructionScheduler;
import com.d4v1dx.cataclysm.destruction.StructuralAnalyzer;
import com.d4v1dx.cataclysm.fire.FireManager;
import com.d4v1dx.cataclysm.material.MaterialRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/**
 * Automated end-to-end test, enabled with {@code -Dcataclysmx.selftest=true} (CI does this).
 * Builds a test site (house, tower, bridge, trees, pond, glass wall...), detonates a sequence of explosions, and checks
 * that craters, cracks, environmental damage and collapses actually happened in the world. On a dedicated server the
 * server shuts down afterwards; in single player the client films the sequence (see ClientSelfTest).
 */
public final class SelfTest {
    public static final boolean ENABLED = Boolean.getBoolean("cataclysmx.selftest");

    /** kind 0 = direct explosion, 1 = TNT cluster (27 TNT + one primed), 2 = Strike Designator strike */
    private record Shot(int at, int dx, int dy, int dz, float power, boolean fire, int kind) {
        Shot(int at, int dx, int dy, int dz, float power, boolean fire) {
            this(at, dx, dy, dz, power, fire, 0);
        }
    }

    private static final Shot[] SHOTS = {
            new Shot(0, 0, 1, 0, 4f, false),      // TNT inside the house
            new Shot(170, 16, 1, 0, 6f, false),   // charged-creeper sized blast at the tower base
            new Shot(340, -14, 1, -12, 3f, true), // fiery blast in the trees
            new Shot(480, 10, 0, -14, 4f, false), // in the pond
            new Shot(640, -11, 4, 8, 9f, false),  // big blast under the bridge
            new Shot(860, -22, 1, 24, 16f, false, 1), // 27 grouped TNT merge into one blast
            new Shot(1080, 22, 0, 22, 16f, false, 2), // designated strike
            new Shot(1300, 25, 1, -25, 2f, false),  // small charge in a sealed obsidian bunker with one doorway (smoke test)
            new Shot(1520, -14, 0, -27, 10f, false, 3), // cluster missile out of a silo (hatch must open), fired with redstone
            new Shot(1760, -460, 0, 40, 48f, false, 4), // strategic nuclear missile, far from the test site
    };
    private static boolean prepared5, prepared6;

    private static MinecraftServer server;
    private static ServerLevel level;
    private static BlockPos origin;
    /** set when the server checks are done: the client self-test moves on to its final phase */
    public static volatile boolean serverVerified;
    private static long startTick = -1;
    private static boolean built;
    private static boolean dedicated;
    private static int nextShot;
    private static int explosions;
    private static int destroyed;
    private static int envBlocks;
    private static int cracked;
    private static int maxCollapse;
    private static boolean finished;

    private SelfTest() {
    }

    private static Vec3 closeGz;
    /** the camera is on the large reactor: the client takes its picture */
    public static volatile boolean reactorShown;

    private static void farNukes(ServerLevel l, int k) {
        Vec3 o = Vec3.atCenterOf(origin);
        int gy = l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, origin.getX(), origin.getZ());
        Vec3 eye = new Vec3(o.x, gy + 28, o.z);
        Vec3 far = new Vec3(o.x - 4500, 64, o.z + 300), tac = new Vec3(o.x + 150, 64, o.z - 1200);
        if (k == 0) for (ServerPlayer p : l.players()) {
            p.getAbilities().invulnerable = true;
            p.onUpdateAbilities();
            look(p, eye, far.add(0, 400, 0));
        }
        if (k == 10) {
            log("far nuke {} blocks away", (int) eye.distanceTo(far));
            for (ServerPlayer p : l.players())
                com.d4v1dx.cataclysm.network.CataclysmNetwork.CHANNEL.send(net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> p),
                        new com.d4v1dx.cataclysm.network.NukeFxPacket(far.x, far.y, far.z, 60f, 260, false, 12345));
        }
        if (k == 150) {
            for (ServerPlayer p : l.players()) look(p, eye, new Vec3(tac.x, gy, tac.z));
            log("tactical shock test {} blocks away", (int) eye.distanceTo(tac));
            for (ServerPlayer p : l.players())
                com.d4v1dx.cataclysm.network.CataclysmNetwork.CHANNEL.send(net.minecraftforge.network.PacketDistributor.PLAYER.with(() -> p),
                        new com.d4v1dx.cataclysm.network.NukeFxPacket(tac.x, tac.y, tac.z, 24f, 104, true, 777));
        }
    }

    private static void closeNuke(ServerLevel l, int k) {
        if (k == 0) {
            int x = origin.getX() + 700, z = origin.getZ();
            l.getChunk(x >> 4, z >> 4);
            int gy = l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            closeGz = new Vec3(x + 0.5, gy, z + 0.5);
            for (ServerPlayer p : l.players()) {
                p.getAbilities().invulnerable = true;
                p.onUpdateAbilities();
                p.teleportTo(l, closeGz.x - 70, gy + 3, closeGz.z, -90f, -12f);
            }
        }
        if (closeGz == null) return;
        if (k == 10) {
            log("close nuke at {}", closeGz);
            com.d4v1dx.cataclysm.missile.Warheads.detonate(l, closeGz, com.d4v1dx.cataclysm.item.MissileItem.NUCLEAR);
        }
        if (k == 140) for (ServerPlayer p : l.players()) p.teleportTo(l, closeGz.x + 4, closeGz.y + 14, closeGz.z + 6, 180f, -25f);
        if (k == 175) for (ServerPlayer p : l.players()) p.teleportTo(l, closeGz.x - 30, closeGz.y + 4, closeGz.z, -90f, -55f);
    }

    private static void log(String msg, Object... args) {
        CataclysmMod.LOGGER.info("[cataclysmx selftest] " + msg, args);
    }

    public static void onServerStarted(MinecraftServer s) {
        if (!ENABLED) return;
        server = s;
        level = s.overworld();
        dedicated = s.isDedicatedServer();
        log("enabled (dedicated={})", dedicated);
        prepareWorld();
        if (dedicated) startTick = level.getGameTime() + 60;
    }

    public static void onPlayerJoin(Player player) {
        if (!ENABLED || dedicated || level == null || !(player instanceof ServerPlayer sp)) return;
        sp.setGameMode(GameType.CREATIVE);
        sp.getAbilities().flying = true;
        sp.onUpdateAbilities();
        if (startTick < 0) startTick = level.getGameTime() + 160;
        lookAt(sp, SHOTS[0]);
    }

    private static void prepareWorld() {
        BlockPos spawn = level.getSharedSpawnPos();
        int gx = spawn.getX() + 8, gz = spawn.getZ() + 8;
        for (int cx = (gx - 48) >> 4; cx <= (gx + 48) >> 4; cx++)
            for (int cz = (gz - 48) >> 4; cz <= (gz + 48) >> 4; cz++)
                level.setChunkForced(cx, cz, true);
        int gy = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, gx, gz);
        origin = new BlockPos(gx, gy + 6, gz);
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
        level.setDayTime(5000);
        level.setWeatherParameters(12000, 0, false, false);
        log("test site origin {}", origin);
    }

    private static void set(int x, int y, int z, BlockState s) {
        level.setBlock(origin.offset(x, y, z), s, Block.UPDATE_ALL);
    }

    private static void fill(int x0, int y0, int z0, int x1, int y1, int z1, BlockState s, int flags) {
        for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++)
            for (int y = Math.min(y0, y1); y <= Math.max(y0, y1); y++)
                for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++)
                    level.setBlock(origin.offset(x, y, z), s, flags);
    }

    private static void build() {
        long t0 = System.nanoTime();
        BlockState air = Blocks.AIR.defaultBlockState();
        // clear and lay a thick ground so craters have room
        fill(-32, 0, -32, 32, 24, 32, air, Block.UPDATE_CLIENTS);
        fill(-32, -6, -32, 32, -4, 32, Blocks.STONE.defaultBlockState(), Block.UPDATE_CLIENTS);
        fill(-32, -3, -32, 32, -2, 32, Blocks.DIRT.defaultBlockState(), Block.UPDATE_CLIENTS);
        fill(-32, -1, -32, 32, -1, 32, Blocks.GRASS_BLOCK.defaultBlockState(), Block.UPDATE_CLIENTS);
        // vegetation
        for (int i = 0; i < 500; i++) {
            int x = level.random.nextInt(63) - 31, z = level.random.nextInt(63) - 31;
            BlockState plant = switch (i % 4) {
                case 0 -> Blocks.POPPY.defaultBlockState();
                case 1 -> Blocks.DANDELION.defaultBlockState();
                default -> Blocks.GRASS.defaultBlockState();
            };
            set(x, 0, z, plant);
        }

        // house: plank walls, log pillars, stone brick base, glass windows, plank roof, chest inside
        fill(-4, 0, -4, 4, 0, 4, Blocks.STONE_BRICKS.defaultBlockState(), Block.UPDATE_ALL);
        fill(-4, 1, -4, 4, 4, 4, Blocks.OAK_PLANKS.defaultBlockState(), Block.UPDATE_ALL);
        fill(-3, 1, -3, 3, 4, 3, air, Block.UPDATE_ALL);
        for (int[] c : new int[][]{{-4, -4}, {4, -4}, {-4, 4}, {4, 4}}) fill(c[0], 1, c[1], c[0], 5, c[1], Blocks.OAK_LOG.defaultBlockState(), Block.UPDATE_ALL);
        fill(-5, 5, -5, 5, 5, 5, Blocks.SPRUCE_PLANKS.defaultBlockState(), Block.UPDATE_ALL);
        fill(-2, 2, -4, 2, 3, -4, Blocks.GLASS.defaultBlockState(), Block.UPDATE_ALL);
        fill(-2, 2, 4, 2, 3, 4, Blocks.GLASS.defaultBlockState(), Block.UPDATE_ALL);
        fill(-4, 2, -1, -4, 3, 1, Blocks.GLASS_PANE.defaultBlockState(), Block.UPDATE_ALL);
        set(3, 1, 3, Blocks.CHEST.defaultBlockState());
        fill(-3, 1, 3, -2, 1, 3, Blocks.WHITE_WOOL.defaultBlockState(), Block.UPDATE_ALL);

        // tower with floors (collapse test)
        fill(13, 0, -3, 19, 15, 3, Blocks.STONE_BRICKS.defaultBlockState(), Block.UPDATE_ALL);
        fill(14, 1, -2, 18, 15, 2, air, Block.UPDATE_ALL);
        for (int y = 5; y <= 15; y += 5) fill(14, y, -2, 18, y, 2, Blocks.SMOOTH_STONE.defaultBlockState(), Block.UPDATE_ALL);
        fill(13, 16, -3, 19, 16, 3, Blocks.DEEPSLATE_TILES.defaultBlockState(), Block.UPDATE_ALL);

        // bridge between two pillars (span test)
        fill(-18, 0, 7, -16, 6, 9, Blocks.COBBLESTONE.defaultBlockState(), Block.UPDATE_ALL);
        fill(-6, 0, 7, -4, 6, 9, Blocks.COBBLESTONE.defaultBlockState(), Block.UPDATE_ALL);
        fill(-15, 6, 7, -7, 7, 9, Blocks.STONE_BRICKS.defaultBlockState(), Block.UPDATE_ALL);
        fill(-15, 8, 7, -7, 8, 7, Blocks.STONE_BRICK_WALL.defaultBlockState(), Block.UPDATE_ALL);

        // grove of trees
        for (int[] t : new int[][]{{-14, -12}, {-18, -9}, {-10, -15}, {-17, -16}}) {
            fill(t[0], 0, t[1], t[0], 5, t[1], Blocks.OAK_LOG.defaultBlockState(), Block.UPDATE_ALL);
            fill(t[0] - 2, 4, t[1] - 2, t[0] + 2, 7, t[1] + 2, Blocks.OAK_LEAVES.defaultBlockState(), Block.UPDATE_ALL);
            fill(t[0], 4, t[1], t[0], 6, t[1], Blocks.OAK_LOG.defaultBlockState(), Block.UPDATE_ALL);
        }

        // pond
        fill(7, -3, -17, 13, -1, -11, Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL);
        // sand dune
        fill(-6, 0, -20, -1, 1, -17, Blocks.SAND.defaultBlockState(), Block.UPDATE_ALL);
        // glass curtain wall facing the house (overpressure test)
        fill(-5, 0, 16, 5, 3, 16, Blocks.GLASS.defaultBlockState(), Block.UPDATE_ALL);
        fill(-5, 0, 17, 5, 0, 17, Blocks.STONE_BRICKS.defaultBlockState(), Block.UPDATE_ALL);
        // metal & wool props
        fill(22, 0, 10, 24, 2, 12, Blocks.IRON_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
        // obsidian bunker: 7x4x7 room, a 2x2 doorway in the +Z wall only (volumetric smoke containment test)
        fill(21, 0, -29, 29, 5, -21, Blocks.OBSIDIAN.defaultBlockState(), Block.UPDATE_ALL);
        fill(22, 1, -28, 28, 4, -22, air, Block.UPDATE_ALL);
        fill(24, 1, -21, 25, 2, -21, air, Block.UPDATE_ALL);
        log("test site built in {} ms", (System.nanoTime() - t0) / 1_000_000);
    }

    private static Vec3 shotPos(Shot s) {
        return Vec3.atCenterOf(origin.offset(s.dx, s.dy, s.dz));
    }

    /** A small silo around the cluster-missile launcher: concrete walls, a closed hatch on top, caution tape. */
    /** A 7x7 silo capped by a Silo Blast Door, which must swing open for the nuclear launch. */
    private static void buildBigSilo(ServerLevel l, BlockPos lp) {
        net.minecraft.world.level.block.state.BlockState wall = com.d4v1dx.cataclysm.registry.ModBlocks.REINFORCED_CONCRETE.get().defaultBlockState();
        for (int y = 0; y <= 10; y++) for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) {
            if (Math.abs(dx) == 4 || Math.abs(dz) == 4) l.setBlock(lp.offset(dx, y, dz), wall, Block.UPDATE_ALL);
            else if (y > 0) l.setBlock(lp.offset(dx, y, dz), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        com.d4v1dx.cataclysm.block.SiloBlastDoorBlock.build(l, lp.above(10), true);
        log("big silo with blast door built over {}", lp);
    }

    private static BlockPos showDoor, showShaft, showTopPanel;
    private static com.d4v1dx.cataclysm.entity.CargoElevatorEntity showCar;
    private static net.minecraft.world.entity.decoration.ArmorStand showRider;
    private static int showTop;
    static boolean doorOk = true, elevatorOk = true;

    /** Blast door on the surface over a shaft, and a cargo elevator shaft beside it carrying an armour stand up. */
    private static void showcase(ServerLevel l, int phase) {
        net.minecraft.world.level.block.state.BlockState concrete = com.d4v1dx.cataclysm.registry.BunkerBlocks.BUNKER_CONCRETE.get().defaultBlockState();
        if (phase == 0) {
            BlockPos base = origin.offset(dedicated ? -70 : -100, 0, 70); // the client run reuses the dedicated run's world
            int gy = l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, base.getX(), base.getZ());
            // blast door flush with the ground over an open shaft
            showDoor = new BlockPos(base.getX(), gy - 1, base.getZ());
            int depth = Math.min(10, gy - 1 - l.getMinBuildHeight() - 1);
            for (int y = -depth; y <= 0; y++) for (int dx = -4; dx <= 4; dx++) for (int dz = -4; dz <= 4; dz++) {
                BlockPos p = showDoor.offset(dx, y, dz);
                if (Math.abs(dx) == 4 || Math.abs(dz) == 4) l.setBlock(p, concrete, Block.UPDATE_ALL);
                else if (y < 0) l.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            }
            com.d4v1dx.cataclysm.block.SiloBlastDoorBlock.build(l, showDoor, true);
            // elevator tower: a walled 3x3 shaft rising 12 blocks from the ground (the test world is superflat)
            showShaft = new BlockPos(base.getX() + 12, gy, base.getZ());
            int top = gy + 12;
            showTop = top;
            for (int y = gy; y < top; y++) for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
                if (Math.abs(dx) == 2 || Math.abs(dz) == 2) l.setBlock(new BlockPos(showShaft.getX() + dx, y, showShaft.getZ() + dz), concrete, Block.UPDATE_ALL);
            }
            net.minecraft.world.level.block.state.BlockState panel = com.d4v1dx.cataclysm.registry.ModBlocks.ELEVATOR_CALL_PANEL.get().defaultBlockState()
                    .setValue(com.d4v1dx.cataclysm.block.bunker.FacingBlock.FACING, net.minecraft.core.Direction.WEST);
            for (int fy : new int[]{gy, top}) {
                l.setBlock(new BlockPos(showShaft.getX() + 4, fy, showShaft.getZ()), concrete, Block.UPDATE_ALL);
                l.setBlock(new BlockPos(showShaft.getX() + 3, fy, showShaft.getZ()), panel, Block.UPDATE_ALL);
            }
            showTopPanel = new BlockPos(showShaft.getX() + 3, top, showShaft.getZ());
            showCar = new com.d4v1dx.cataclysm.entity.CargoElevatorEntity(l, showShaft.getX() + 0.5,
                    gy - com.d4v1dx.cataclysm.entity.CargoElevatorEntity.HEIGHT + 0.02, showShaft.getZ() + 0.5);
            l.addFreshEntity(showCar);
            showRider = new net.minecraft.world.entity.decoration.ArmorStand(l, showShaft.getX() + 0.5, gy + 0.05, showShaft.getZ() + 0.5);
            l.addFreshEntity(showRider);
            if (!dedicated) for (ServerPlayer p : l.players())
                look(p, new Vec3(base.getX() + 6, gy + 11, base.getZ() + 24), new Vec3(base.getX() + 6, gy + 3, base.getZ()));
            log("showcase: blast door at {}, elevator shaft at {} floors {}", showDoor, showShaft, showCar.floors());
        } else if (phase == 1) {
            if (l.getBlockEntity(showDoor) instanceof com.d4v1dx.cataclysm.block.SiloBlastDoorBlockEntity be) be.setOpen(true);
            boolean called = com.d4v1dx.cataclysm.block.ElevatorCallPanelBlock.call(l, showTopPanel);
            log("showcase: door opening, elevator called {}", called);
        } else if (phase == 2) {
            float prog = l.getBlockEntity(showDoor) instanceof com.d4v1dx.cataclysm.block.SiloBlastDoorBlockEntity be ? be.progress : -1;
            boolean passable = l.getBlockState(showDoor.offset(1, 0, 1)).getCollisionShape(l, showDoor.offset(1, 0, 1)).isEmpty();
            double carTop = showCar.getY() + com.d4v1dx.cataclysm.entity.CargoElevatorEntity.HEIGHT;
            doorOk = prog >= 1f && passable;
            elevatorOk = Math.abs(carTop - showTop) < 0.1 && showRider.getY() > showTop - 0.3;
            log("showcase: door progress {} passable {}; elevator top {} (floor {}), rider y {} -> door {} elevator {}",
                    prog, passable, String.format("%.2f", carTop), showTop, String.format("%.2f", showRider.getY()), doorOk ? "OK" : "FAIL", elevatorOk ? "OK" : "FAIL");
        }
    }

    private static void buildSilo(ServerLevel l, BlockPos lp) {
        net.minecraft.world.level.block.state.BlockState wall = com.d4v1dx.cataclysm.registry.ModBlocks.REINFORCED_CONCRETE.get().defaultBlockState();
        for (int y = 0; y <= 6; y++) for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++) {
            if (Math.abs(dx) == 2 || Math.abs(dz) == 2) l.setBlock(lp.offset(dx, y, dz), wall, Block.UPDATE_ALL);
            else if (y > 0) l.setBlock(lp.offset(dx, y, dz), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        }
        l.setBlock(lp.east(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        net.minecraft.world.level.block.state.BlockState hatch = com.d4v1dx.cataclysm.registry.ModBlocks.SILO_HATCH.get().defaultBlockState()
                .setValue(net.minecraft.world.level.block.TrapDoorBlock.HALF, net.minecraft.world.level.block.state.properties.Half.TOP);
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) l.setBlock(lp.offset(dx, 6, dz), hatch, Block.UPDATE_ALL);
        net.minecraft.world.level.block.state.BlockState tape = com.d4v1dx.cataclysm.registry.ModBlocks.CAUTION_TAPE.get().defaultBlockState();
        for (int i = -3; i <= 3; i++) {
            l.setBlock(lp.offset(i, 7, -3), tape, Block.UPDATE_ALL);
            l.setBlock(lp.offset(i, 7, 3), tape, Block.UPDATE_ALL);
            l.setBlock(lp.offset(-3, 7, i), tape, Block.UPDATE_ALL);
            l.setBlock(lp.offset(3, 7, i), tape, Block.UPDATE_ALL);
        }
        for (int dx = -2; dx <= 2; dx++) for (int dz = -2; dz <= 2; dz++)
            if (Math.abs(dx) == 2 || Math.abs(dz) == 2) l.setBlock(lp.offset(dx, 7, dz), com.d4v1dx.cataclysm.registry.ModBlocks.HAZARD_BLOCK.get().defaultBlockState(), Block.UPDATE_ALL);
        log("silo built over {}", lp);
    }

    private static BlockPos launcherPos(Shot s) {
        return origin.offset(s.kind == 4 ? 12 : 9, 0, s.kind == 4 ? -31 : -26);
    }

    /** Places a Missile Launcher, loads it and sets its target through the same code the GUI uses. */
    private static void prepareLauncher(ServerLevel l, Shot s) {
        BlockPos lp = launcherPos(s);
        if (s.kind == 3) buildSilo(l, lp);
        if (s.kind == 4) buildBigSilo(l, lp);
        l.setBlock(lp.east(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        if (s.kind == 4) com.d4v1dx.cataclysm.block.LaunchPadBlock.build(l, lp, true); // the nuclear missile needs a Launch Pad
        else l.setBlock(lp, com.d4v1dx.cataclysm.registry.ModBlocks.MISSILE_LAUNCHER.get().defaultBlockState(), Block.UPDATE_ALL);
        if (l.getBlockEntity(lp) instanceof com.d4v1dx.cataclysm.block.MissileLauncherBlockEntity be) {
            be.items.setItem(0, new net.minecraft.world.item.ItemStack(s.kind == 4
                    ? com.d4v1dx.cataclysm.registry.ModItems.NUCLEAR_MISSILE.get() : com.d4v1dx.cataclysm.registry.ModItems.CLUSTER_MISSILE.get()));
            BlockPos tp = origin.offset(s.dx, s.dy, s.dz);
            net.minecraft.network.chat.Component err = be.setTarget(tp.getX(), tp.getZ());
            log("launcher {} loaded, target {} {}", lp, tp, err == null ? "accepted" : err.getString());
        }
    }

    private static void lookAt(ServerPlayer sp, Shot s) {
        if (s.kind == 3) {
            BlockPos lp = launcherPos(s);
            look(sp, Vec3.atCenterOf(lp).add(-12, 12, 16), Vec3.atCenterOf(lp).add(-6, 8, 0));
            return;
        }
        if (s.kind == 4) {
            look(sp, Vec3.atCenterOf(origin).add(-30, 40, 60), shotPos(s).add(0, 50, 0));
            return;
        }
        Vec3 target = shotPos(s);
        Vec3 eye = target.add(-4, 4 + s.power * 0.65, 10 + s.power * 1.9);
        double dx = target.x - eye.x, dy = target.y - eye.y, dz = target.z - eye.z;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90f;
        float pitch = (float) (-(Mth.atan2(dy, horiz) * (180.0 / Math.PI)));
        sp.teleportTo(level, eye.x, eye.y - sp.getEyeHeight(), eye.z, yaw, pitch);
    }

    private static void look(ServerPlayer sp, Vec3 eye, Vec3 target) {
        double dx = target.x - eye.x, dy = target.y - eye.y, dz = target.z - eye.z;
        double horiz = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) (Mth.atan2(dz, dx) * (180.0 / Math.PI)) - 90f;
        float pitch = (float) (-(Mth.atan2(dy, horiz) * (180.0 / Math.PI)));
        sp.teleportTo(level, eye.x, eye.y - sp.getEyeHeight(), eye.z, yaw, pitch);
    }

    public static void tick(ServerLevel l) {
        if (!ENABLED || l != level || startTick < 0 || finished) return;
        long now = l.getGameTime();
        if (!built && now >= startTick - 40) {
            build();
            built = true;
        }
        if (now < startTick) return;
        int t = (int) (now - startTick);
        if (nextShot < SHOTS.length) {
            Shot s = SHOTS[nextShot];
            if (!dedicated && t == s.at - 30) {
                for (ServerPlayer p : l.players()) lookAt(p, s);
            }
            if (s.kind == 1 && !prepared5 && t >= s.at - 60) {
                prepared5 = true;
                BlockPos c = origin.offset(s.dx, s.dy, s.dz);
                for (int x = -1; x <= 1; x++)
                    for (int y = 0; y <= 2; y++)
                        for (int z = -1; z <= 1; z++)
                            l.setBlock(c.offset(x, y, z), Blocks.TNT.defaultBlockState(), Block.UPDATE_ALL);
                net.minecraft.world.entity.item.PrimedTnt lit = new net.minecraft.world.entity.item.PrimedTnt(l, c.getX() + 2.5, c.getY(), c.getZ() + 0.5, null);
                lit.setFuse(60);
                l.addFreshEntity(lit);
                log("placed 27 TNT + 1 primed TNT for the cluster test");
            }
            if (s.kind == 2 && !prepared6 && t >= s.at - 100) {
                prepared6 = true;
                ServerPlayer owner = l.players().isEmpty() ? null : l.players().get(0);
                com.d4v1dx.cataclysm.strike.StrikeManager.scheduleInternal(l, origin.offset(s.dx, s.dy - 1, s.dz), s.power, 100, owner);
                log("strike scheduled");
            }
            if ((s.kind == 3 || s.kind == 4) && t == s.at - 6) prepareLauncher(l, s);
            if (t >= s.at) {
                if (s.kind == 3 || s.kind == 4) {
                    BlockPos lp = launcherPos(s);
                    l.setBlock(lp.below(), Blocks.REDSTONE_BLOCK.defaultBlockState(), Block.UPDATE_ALL);
                    log("redstone applied to launcher at {} (kind {})", lp, s.kind);
                }
                if (s.kind == 0) {
                    Vec3 p = shotPos(s);
                    log("detonating shot {} power {} at {}", nextShot, s.power, p);
                    l.explode(null, p.x, p.y, p.z, s.power, s.fire, Level.ExplosionInteraction.TNT);
                }
                nextShot++;
            }
        }
        // bunker smoke test views: from inside the room, then outside in front of the doorway
        int bunker = SHOTS[SHOTS.length - 3].at;
        if (!dedicated && t == bunker + 55) for (ServerPlayer p : l.players()) {
            BlockPos o = origin;
            p.teleportTo(level, o.getX() + 22.6, o.getY() + 1.0, o.getZ() - 27.4, -32f, -12f);
        }
        if (!dedicated && t == bunker + 100) for (ServerPlayer p : l.players()) {
            BlockPos o = origin;
            p.teleportTo(level, o.getX() + 26.5, o.getY() + 1.5, o.getZ() - 12.0, 165f, -4f);
        }
        // smoke-screen warhead: it should spread into a low bank, not a column
        if (t == SHOTS[SHOTS.length - 1].at + 830) {
            BlockPos o = origin;
            int gy = l.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, o.getX() - 40, o.getZ() + 40);
            if (!dedicated) for (ServerPlayer p : l.players()) p.teleportTo(level, o.getX() - 39.5, gy + 7.0, o.getZ() + 85.5, 180f, 8f);
            com.d4v1dx.cataclysm.missile.Warheads.detonate(l, new Vec3(o.getX() - 39.5, gy, o.getZ() + 40.5), com.d4v1dx.cataclysm.item.MissileItem.SMOKE);
            log("smoke screen warhead at ground {}", gy);
        }
        if (t == SHOTS[SHOTS.length - 1].at + 1000) showcase(l, 0);
        if (t == SHOTS[SHOTS.length - 1].at + 1040) showcase(l, 1);
        if (t == SHOTS[SHOTS.length - 1].at + 1200) showcase(l, 2);
        int last = SHOTS[SHOTS.length - 1].at;
        if (t == last + 1000) strikeTest(l, 0);
        if (t == last + 1210) strikeTest(l, 1);
        if (t == last + 1225) strikeTest(l, 2);
        if (t == last + 1262) strikeTest(l, 3);
        if (t == last + 1270) strikeTest(l, 4);
        if (t == last + 1375) strikeTest(l, 5);
        if (t == last + 200) NuclearSelfTest.build(l, origin);
        // a strategic nuke seen from close up, from inside the stem and dust, and from under the cap: none of it may
        // turn the picture black
        if (!dedicated && t >= last + 1690 && t <= last + 1900) closeNuke(l, t - (last + 1690));
        // a strategic nuke 4500 blocks away (far past the render distance) and a tactical one whose shock front sweeps
        // toward the camera: visual only, nothing is destroyed out there
        if (!dedicated && t >= last + 1920 && t <= last + 2160) farNukes(l, t - (last + 1920));
        for (int i = 0; i < 3; i++) {
            int at = last + new int[]{2510, 2650, 2720}[i];
            if (t == at - 6 && !dedicated) {
                net.minecraft.world.phys.Vec3[] v = NuclearSelfTest.view(i);
                for (ServerPlayer p : l.players()) look(p, v[0], v[1]);
            }
            if (t == at) NuclearSelfTest.open(l, i);
        }
        if (t == last + 2750 && !dedicated) {
            net.minecraft.world.phys.Vec3[] v = NuclearSelfTest.reactorView();
            for (ServerPlayer p : l.players()) look(p, v[0], v[1]);
            reactorShown = true;
        }
        if (t == last + 2780) NuclearSelfTest.verify(l);
        if (t == last + 2785) verify(l);
    }

    private static BlockPos site, console, salvoTarget;
    static boolean strikeOk = true;

    /**
     * Strike Control end to end: two Launch Pads (tactical and strategic nukes) and two Missile Launchers linked to a
     * console the way the Link does it; the console's screen is opened for the camera; then a salvo of the tactical nuke
     * and the two conventional missiles is fired at a spot 230 blocks away (the strategic one stays on its pad).
     */
    private static void strikeTest(ServerLevel l, int phase) {
        if (phase == 0) {
            BlockPos base = origin.offset(dedicated ? -70 : -100, 0, 30);
            int gy = l.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, base.getX(), base.getZ());
            site = new BlockPos(base.getX(), gy, base.getZ());
            for (int dx = -14; dx <= 14; dx++) for (int dz = -16; dz <= 6; dz++) for (int dy = 0; dy <= 10; dy++)
                l.setBlock(site.offset(dx, dy, dz), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            BlockPos tac = site.offset(-7, 0, -10), nuc = site.offset(0, 0, -10), he = site.offset(6, 0, -10), cl = site.offset(9, 0, -10);
            com.d4v1dx.cataclysm.block.LaunchPadBlock.build(l, tac, true);
            com.d4v1dx.cataclysm.block.LaunchPadBlock.build(l, nuc, true);
            l.setBlock(he, com.d4v1dx.cataclysm.registry.ModBlocks.MISSILE_LAUNCHER.get().defaultBlockState(), Block.UPDATE_ALL);
            l.setBlock(cl, com.d4v1dx.cataclysm.registry.ModBlocks.MISSILE_LAUNCHER.get().defaultBlockState(), Block.UPDATE_ALL);
            console = site.offset(0, 0, 2);
            com.d4v1dx.cataclysm.block.StrikeControlBlock.build(l, console, net.minecraft.core.Direction.SOUTH, true);
            Object[][] load = {{tac, com.d4v1dx.cataclysm.registry.ModItems.TACTICAL_NUKE.get()}, {nuc, com.d4v1dx.cataclysm.registry.ModItems.NUCLEAR_MISSILE.get()},
                    {he, com.d4v1dx.cataclysm.registry.ModItems.MISSILE.get()}, {cl, com.d4v1dx.cataclysm.registry.ModItems.CLUSTER_MISSILE.get()}};
            if (!(l.getBlockEntity(console) instanceof com.d4v1dx.cataclysm.block.StrikeControlBlockEntity ctl)) {
                strikeOk = false;
                log("strike: no console block entity at {}", console);
                return;
            }
            for (Object[] o : load) {
                BlockPos p = (BlockPos) o[0];
                net.minecraft.world.item.ItemStack st = new net.minecraft.world.item.ItemStack((net.minecraft.world.item.Item) o[1]);
                if (l.getBlockEntity(p) instanceof com.d4v1dx.cataclysm.block.MissileLauncherBlockEntity be) {
                    boolean ok = be.accepts(st);
                    if (ok) be.items.setItem(0, st);
                    // the Link resolves any pad part to its core
                    BlockPos found = com.d4v1dx.cataclysm.block.MissileLauncherBlockEntity.find(l, be.isPad() ? p.offset(2, 0, -1) : p);
                    log("strike: {} at {} accepts {} -> {}, link via part -> {}, {}", be.displayName(), p, st.getHoverName().getString(), ok,
                            found, ctl.link(found == null ? p : found));
                    if (!ok || found == null || !found.equals(p)) strikeOk = false;
                } else {
                    strikeOk = false;
                    log("strike: no launcher at {}", p);
                }
            }
            boolean smallRefusesNuke = l.getBlockEntity(he) instanceof com.d4v1dx.cataclysm.block.MissileLauncherBlockEntity be
                    && !be.accepts(new net.minecraft.world.item.ItemStack(com.d4v1dx.cataclysm.registry.ModItems.NUCLEAR_MISSILE.get()));
            if (!smallRefusesNuke) strikeOk = false;
            salvoTarget = site.offset(0, 0, -230);
            ctl.setTarget(salvoTarget.getX(), salvoTarget.getZ());
            ctl.setSalvo(true);
            log("strike: console {} has {} links, small launcher refuses a nuke: {}", console, ctl.links().size(), smallRefusesNuke);
        } else if (phase == 1) {
            if (!dedicated) for (ServerPlayer p : l.players()) look(p, Vec3.atCenterOf(site).add(3.5, 3.2, 6.5), Vec3.atCenterOf(site).add(-1, 1.5, -6));
        } else if (phase == 2) {
            if (!dedicated && l.getBlockEntity(console) instanceof com.d4v1dx.cataclysm.block.StrikeControlBlockEntity ctl)
                for (ServerPlayer p : l.players()) ctl.open(p);
        } else if (phase == 3) {
            for (ServerPlayer p : l.players()) p.closeContainer();
        } else if (phase == 4) {
            if (l.getBlockEntity(console) instanceof com.d4v1dx.cataclysm.block.StrikeControlBlockEntity ctl) {
                net.minecraft.network.chat.Component msg = ctl.fire(null, new int[]{0, 2, 3});
                log("strike: salvo -> {}", msg.getString());
                if (!msg.getString().startsWith("Salvo away: 3")) strikeOk = false;
            }
            if (!dedicated) for (ServerPlayer p : l.players()) look(p, Vec3.atCenterOf(site).add(14, 6, 10), Vec3.atCenterOf(site).add(-2, 6, -10));
        } else if (phase == 5) {
            if (!dedicated) for (ServerPlayer p : l.players())
                look(p, Vec3.atCenterOf(salvoTarget).add(85, 12, 115), Vec3.atCenterOf(salvoTarget).add(0, 52, 0));
        }
    }

    public static void onExplosion(ServerLevel l, Vec3 c, float power, int destroyedCount, CraterSolver.Result r) {
        if (!ENABLED || l != level) return;
        explosions++;
        destroyed += destroyedCount;
        if (r != null) {
            envBlocks += r.environment.size();
            cracked += r.crack.size();
            log("explosion power {}: {} rays, {} destroyed, {} cracked, {} environment, radius {}", power, r.rays,
                    r.destroy.size(), r.crack.size(), r.environment.size(), String.format("%.1f", r.maxDestroyDistance));
        }
    }

    private static void verify(ServerLevel l) {
        finished = true;
        maxCollapse = Math.max(maxCollapse, StructuralAnalyzer.lastCollapseCount);
        int damagedNow = BlockDamageManager.get(l).size();
        int queued = DestructionScheduler.pending(l);
        int fires = FireManager.tracked(l);
        boolean materialsOk = CataclysmAPI.getMaterial(Blocks.GLASS.defaultBlockState()) == MaterialRegistry.GLASS
                && CataclysmAPI.getMaterial(Blocks.OAK_PLANKS.defaultBlockState()) == MaterialRegistry.WOOD
                && CataclysmAPI.getMaterial(Blocks.STONE.defaultBlockState()) == MaterialRegistry.STONE
                && CataclysmAPI.getMaterial(Blocks.OAK_LEAVES.defaultBlockState()) == MaterialRegistry.LEAVES
                && CataclysmAPI.getMaterial(Blocks.SAND.defaultBlockState()) == MaterialRegistry.SAND;
        // house interior should be gone, chest (block entity) should survive or have dropped, ground must be cratered
        int houseAir = 0;
        for (int x = -3; x <= 3; x++) for (int z = -3; z <= 3; z++) if (l.getBlockState(origin.offset(x, 0, z)).isAir()) houseAir++;
        log("stats: explosions={} destroyed={} cracked={} environment={} damagedTracked={} queued={} fires={} houseFloorHoles={} materials={}",
                explosions, destroyed, cracked, envBlocks, damagedNow, queued, fires, houseAir, materialsOk);
        log("crater ejecta blocks placed: {}", com.d4v1dx.cataclysm.destruction.CraterShaper.totalPlaced);
        log("cluster: merged {} TNT into power {}; strikes pending {}", com.d4v1dx.cataclysm.destruction.TntClustering.lastMerge,
                com.d4v1dx.cataclysm.destruction.TntClustering.lastPower, com.d4v1dx.cataclysm.strike.StrikeManager.active());
        boolean clusterOk = com.d4v1dx.cataclysm.destruction.TntClustering.lastMerge >= 25 && com.d4v1dx.cataclysm.destruction.TntClustering.lastPower > 12f;
        boolean pass = explosions >= SHOTS.length && destroyed > 150 && cracked > 20 && envBlocks > 5
                && houseAir > 8 && materialsOk && queued == 0 && clusterOk && com.d4v1dx.cataclysm.strike.StrikeManager.active() == 0
                && com.d4v1dx.cataclysm.destruction.CraterShaper.totalPlaced > 20 && doorOk && elevatorOk && strikeOk && NuclearSelfTest.ok;
        log("strike control test {}", strikeOk ? "OK" : "FAIL");
        log("nuclear test {}", NuclearSelfTest.ok ? "OK" : "FAIL");
        if (pass) {
            log("CATACLYSM SELFTEST PASS");
            CataclysmMod.LOGGER.info("CATACLYSM SELFTEST PASS");
        } else {
            CataclysmMod.LOGGER.error("CATACLYSM SELFTEST FAIL");
        }
        // the client's final phase (first and third person, creative tab) starts now
        serverVerified = true;
        for (ServerPlayer pl : l.players()) {
            pl.setGameMode(GameType.SURVIVAL);
            pl.getAbilities().invulnerable = true;
            pl.getAbilities().mayfly = true;
            pl.getAbilities().flying = true;
            pl.onUpdateAbilities();
            Vec3 t = shotPos(SHOTS[1]);
            pl.teleportTo(level, t.x - 9, t.y + 1.5, t.z + 3, -110f, 8f);
        }
        if (dedicated && server != null) {
            server.execute(() -> server.halt(false));
        }
    }
}
