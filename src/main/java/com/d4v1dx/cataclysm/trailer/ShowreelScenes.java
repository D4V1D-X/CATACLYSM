package com.d4v1dx.cataclysm.trailer;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.block.LaunchPadBlock;
import com.d4v1dx.cataclysm.block.MissileLauncherBlockEntity;
import com.d4v1dx.cataclysm.machine.FuelAssemblyBlock;
import com.d4v1dx.cataclysm.machine.MachineBlock;
import com.d4v1dx.cataclysm.machine.ReactorBlockEntity;
import com.d4v1dx.cataclysm.missile.MissileManager;
import com.d4v1dx.cataclysm.registry.ModItems;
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

/**
 * The 0.3.0 trailer (-Ptrailer=true -Pproduction=showreel): a launch site with three pads and a running Large Reactor,
 * built into the world in the generation pass. The client's ShowreelDirector films it; missiles are launched for real
 * through the pads, the nuclear clouds are visual only (nothing out there is destroyed).
 */
public final class ShowreelScenes {
    /** centre of the launch site's middle pad, on the ground */
    public static volatile int bx, by, bz;
    public static volatile boolean ready;

    private static ServerLevel level;
    private static BlockPos nominal;
    private static boolean built;

    private ShowreelScenes() {
    }

    private static void log(String msg, Object... args) {
        CataclysmMod.LOGGER.info("[cataclysmx showreel] " + msg, args);
    }

    static void onServerStarted(MinecraftServer s) {
        level = s.overworld();
        BlockPos sp = level.getSharedSpawnPos();
        nominal = new BlockPos(sp.getX() + 60, 0, sp.getZ() + 60);
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, s);
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, s);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, s);
        level.getGameRules().getRule(GameRules.RULE_DOFIRETICK).set(false, s);
        level.setDayTime(6000);
        level.setWeatherParameters(12000, 0, false, false);
        for (int cx = (nominal.getX() - 64) >> 4; cx <= (nominal.getX() + 64) >> 4; cx++)
            for (int cz = (nominal.getZ() - 64) >> 4; cz <= (nominal.getZ() + 64) >> 4; cz++) level.setChunkForced(cx, cz, true);
        int gy = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, nominal.getX(), nominal.getZ());
        bx = nominal.getX();
        by = gy;
        bz = nominal.getZ();
        log("started, site near {}", nominal);
        if (s.isDedicatedServer()) TrailerScenes.beginPregen(s);
        else {
            // the client run: the site was built and saved by the generation pass
            if (!locate()) buildSet();
            ready = true;
        }
    }

    /** Finds the apron built in the generation pass (a smooth stone floor beside the middle pad). */
    private static boolean locate() {
        int y = level.getHeight(Heightmap.Types.WORLD_SURFACE, bx + 4, bz + 5);
        if (!level.getBlockState(new BlockPos(bx + 4, y - 1, bz + 5)).is(Blocks.SMOOTH_STONE)) return false;
        by = y;
        built = true;
        log("site found, ground {}", by);
        return true;
    }

    static void onPlayerJoin(ServerPlayer p) {
        p.setGameMode(GameType.SPECTATOR);
        p.setInvulnerable(true);
        p.teleportTo(level, bx + 0.5, by + 20, bz + 0.5, 0, 30);
    }

    private static void set(BlockPos p, BlockState s) {
        level.setBlock(p, s, Block.UPDATE_ALL);
    }

    /** The launch site: a level apron in a grass clearing, three pads, a running Large Reactor beside them. */
    public static void buildSet() {
        if (built) return;
        built = true;
        int gy = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, nominal.getX(), nominal.getZ());
        for (int x = -34; x <= 34; x++) for (int z = -34; z <= 34; z++) {
            BlockPos c = new BlockPos(nominal.getX() + x, gy, nominal.getZ() + z);
            for (int y = 0; y <= 45; y++) set(c.above(y), Blocks.AIR.defaultBlockState());
            for (int y = 1; y <= 5; y++) set(c.below(y), Blocks.DIRT.defaultBlockState());
            boolean apron = Math.abs(x) <= 16 && Math.abs(z) <= 6;
            boolean road = Math.abs(x - 1) <= 1 && z > 6;
            set(c.below(), apron ? Blocks.SMOOTH_STONE.defaultBlockState() : road ? Blocks.GRAVEL.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState());
            // a soft edge of grass and a few flowers out in the field
            int h = (x * 73856093) ^ (z * 19349663);
            if (!apron && !road && (h & 15) == 0) set(c, (h & 64) != 0 ? Blocks.GRASS.defaultBlockState() : Blocks.CORNFLOWER.defaultBlockState());
            // hazard lines round the apron
            if (Math.abs(z) == 6 && Math.abs(x) <= 16 && ((x + 40) / 2) % 2 == 0) set(c.below(), Blocks.YELLOW_CONCRETE.defaultBlockState());
        }
        bx = nominal.getX();
        by = gy;
        bz = nominal.getZ();
        for (int i = -1; i <= 1; i++) {
            BlockPos pad = new BlockPos(bx + i * 9, by, bz);
            LaunchPadBlock.build(level, pad, true);
        }
        buildReactor(new BlockPos(bx + 22, by, bz - 2));
        log("site built at ground {}", by);
        ready = true;
    }

    private static void buildReactor(BlockPos o) {
        BlockState casing = NuclearRegistry.REACTOR_CASING.get().defaultBlockState(), glass = NuclearRegistry.REACTOR_GLASS.get().defaultBlockState();
        for (int x = 0; x < 5; x++) for (int y = 0; y < 5; y++) for (int z = 0; z < 5; z++) {
            int edge = (x == 0 || x == 4 ? 1 : 0) + (y == 0 || y == 4 ? 1 : 0) + (z == 0 || z == 4 ? 1 : 0);
            BlockPos p = o.offset(x, y, z);
            if (edge >= 2) set(p, casing);
            else if (edge == 1) set(p, y == 0 || x == 0 ? casing : glass); // glass on the north, south, east walls and the roof
            else if (y == 2) set(p, NuclearRegistry.FUEL_ASSEMBLY.get().defaultBlockState().setValue(FuelAssemblyBlock.WATERLOGGED, true));
            else set(p, Blocks.WATER.defaultBlockState());
        }
        BlockPos ctrl = o.offset(0, 2, 2);
        set(ctrl, NuclearRegistry.LARGE_REACTOR.get().defaultBlockState().setValue(MachineBlock.FACING, Direction.WEST));
        if (level.getBlockEntity(ctrl) instanceof ReactorBlockEntity r) {
            for (int i = 0; i < 9; i++) r.items.setItem(i, new ItemStack(NuclearRegistry.URANIUM_FUEL_ROD.get()));
            r.moveRods(-4); // 6 of 10 in: steady, glowing
        }
    }

    public static BlockPos pad(int i) {
        return new BlockPos(bx + i * 9, by, bz);
    }

    /** Loads every pad with a missile aimed far to the north, and clears any missile still in the air. */
    public static void setup(int shot) {
        try {
            MissileManager.cancelAll(level);
            for (int i = -1; i <= 1; i++) {
                if (level.getBlockEntity(pad(i)) instanceof MissileLauncherBlockEntity be) {
                    be.items.setItem(0, new ItemStack(i == 0 ? ModItems.NUCLEAR_MISSILE.get() : ModItems.TACTICAL_NUKE.get()));
                    be.setTarget(bx + i * 40, bz - 480);
                }
            }
        } catch (Throwable t) {
            CataclysmMod.LOGGER.error("[cataclysmx showreel] setup", t);
        }
    }

    public static void launch(int i) {
        if (level.getBlockEntity(pad(i)) instanceof MissileLauncherBlockEntity be) log("launch pad {}: {}", i, be.launch(null));
    }

    public static void time(long t) {
        level.setDayTime(t);
    }
}
