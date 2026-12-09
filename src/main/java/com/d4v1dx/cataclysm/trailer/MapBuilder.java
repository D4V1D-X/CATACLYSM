package com.d4v1dx.cataclysm.trailer;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.block.MissileLauncherBlockEntity;
import com.d4v1dx.cataclysm.block.SiloBlastDoorBlock;
import com.d4v1dx.cataclysm.block.bunker.FacingBlock;
import com.d4v1dx.cataclysm.entity.CargoElevatorEntity;
import com.d4v1dx.cataclysm.entity.SwatEntity;
import com.d4v1dx.cataclysm.item.PistolItem;
import com.d4v1dx.cataclysm.registry.BunkerBlocks;
import com.d4v1dx.cataclysm.registry.ModBlocks;
import com.d4v1dx.cataclysm.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.entity.decoration.ItemFrame;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.function.Supplier;

/**
 * Builds the downloadable "CATACLYSM Missile Base" map (-Ptrailer=true -Pproduction=map on the dedicated server):
 * a fenced compound with an entrance bunker, a radio mast and two silo caps (a 7x7 blast door and a 3x3 hatch),
 * a cargo elevator and an emergency ladder down to a 24-block-deep complex: main corridor, control room looking into
 * the big silo through blast glass, launch bay, barracks, armory, storage, generator room and the small silo's
 * launch hall. Both launchers are loaded (nuclear and conventional) and fire from a lever beside them.
 */
@Mod.EventBusSubscriber(modid = CataclysmMod.MODID)
public final class MapBuilder {
    public static final boolean ENABLED = TrailerScenes.ENABLED && "map".equals(TrailerScenes.PRODUCTION);
    private static MinecraftServer server;
    private static ServerLevel level;
    private static BlockPos spawn;
    private static int state, wait;
    private static int X, Y, Z, L; // compound origin (surface y = Y), underground floor level L

    private MapBuilder() {
    }

    private static void log(String msg, Object... args) {
        CataclysmMod.LOGGER.info("[cataclysmx map] " + msg, args);
    }

    static void onServerStarted(MinecraftServer s) {
        if (!s.isDedicatedServer()) return; // the client tour only looks at the finished map
        server = s;
        level = s.overworld();
        spawn = level.getSharedSpawnPos();
        for (int cx = (spawn.getX() - 40) >> 4; cx <= (spawn.getX() + 50) >> 4; cx++)
            for (int cz = (spawn.getZ() - 40) >> 4; cz <= (spawn.getZ() + 90) >> 4; cz++) level.setChunkForced(cx, cz, true);
        level.setDayTime(1000);
        log("started, spawn {}", spawn);
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent e) {
        if (!ENABLED || server == null || e.phase != TickEvent.Phase.END) return;
        if (state == 0 && server.getTickCount() > 100 && server.getTickCount() % 20 == 0) {
            int missing = 0;
            for (long c : level.getForcedChunks()) if (!level.hasChunk(ChunkPos.getX(c), ChunkPos.getZ(c))) missing++;
            if (missing == 0) {
                try {
                    build();
                } catch (Throwable t) {
                    CataclysmMod.LOGGER.error("[cataclysmx map] build failed", t);
                }
                state = 1;
                wait = 60;
            }
        } else if (state == 1 && --wait <= 0) {
            for (long c : level.getForcedChunks().toLongArray()) level.setChunkForced(ChunkPos.getX(c), ChunkPos.getZ(c), false);
            state = 2;
            wait = 40;
        } else if (state == 2 && --wait <= 0) {
            state = 3;
            log("map done, saving");
            server.saveEverything(false, true, true);
            server.halt(false);
        }
    }

    // ------------------------------------------------------------------ helpers

    private static BlockState b(Supplier<? extends Block> r) {
        return r.get().defaultBlockState();
    }

    private static void set(int dx, int y, int dz, BlockState s) {
        level.setBlock(new BlockPos(X + dx, y, Z + dz), s, Block.UPDATE_CLIENTS);
    }

    private static BlockState get(int dx, int y, int dz) {
        return level.getBlockState(new BlockPos(X + dx, y, Z + dz));
    }

    private static void fill(int x0, int y0, int z0, int x1, int y1, int z1, BlockState s) {
        for (int x = Math.min(x0, x1); x <= Math.max(x0, x1); x++)
            for (int y = Math.min(y0, y1); y <= Math.max(y0, y1); y++)
                for (int z = Math.min(z0, z1); z <= Math.max(z0, z1); z++) set(x, y, z, s);
    }

    /** A room: walls/floor/ceiling of `wall`, air inside, ceiling lights. Interior x0..x1, y y0..y1, z z0..z1. */
    private static void room(int x0, int y0, int z0, int x1, int y1, int z1, BlockState wall, BlockState floor, BlockState ceil) {
        fill(x0 - 1, y0 - 1, z0 - 1, x1 + 1, y1 + 1, z1 + 1, wall);
        fill(x0, y0, z0, x1, y1, z1, Blocks.AIR.defaultBlockState());
        fill(x0, y0 - 1, z0, x1, y0 - 1, z1, floor);
        fill(x0, y1 + 1, z0, x1, y1 + 1, z1, ceil);
        for (int x = x0 + 1; x <= x1 - 1; x += 3) for (int z = z0 + 1; z <= z1 - 1; z += 3) set(x, y1 + 1, z, b(BunkerBlocks.FLUORESCENT_LIGHT));
    }

    private static void sign(int dx, int y, int dz, Direction facing, String l1, String l2) {
        set(dx, y, dz, Blocks.SPRUCE_WALL_SIGN.defaultBlockState().setValue(WallSignBlock.FACING, facing));
        if (level.getBlockEntity(new BlockPos(X + dx, y, Z + dz)) instanceof SignBlockEntity s) {
            SignText t = new SignText().setMessage(1, Component.literal(l1)).setMessage(2, Component.literal(l2)).setHasGlowingText(true)
                    .setColor(net.minecraft.world.item.DyeColor.YELLOW);
            s.setText(t, true);
            s.setChanged();
        }
    }

    private static void chest(int dx, int y, int dz, Direction facing, ItemStack... items) {
        set(dx, y, dz, Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, facing));
        if (level.getBlockEntity(new BlockPos(X + dx, y, Z + dz)) instanceof Container c)
            for (int i = 0; i < items.length && i < c.getContainerSize(); i++) c.setItem(i, items[i]);
    }

    private static ItemStack it(Supplier<? extends Item> i, int n) {
        return new ItemStack(i.get(), n);
    }

    private static ItemStack pistol() {
        ItemStack g = new ItemStack(ModItems.PISTOL.get());
        PistolItem.setAmmo(g, PistolItem.MAG);
        return g;
    }

    private static void frame(int dx, int y, int dz, Direction facing, ItemStack item) {
        ItemFrame f = new ItemFrame(level, new BlockPos(X + dx, y, Z + dz), facing);
        f.setItem(item, false);
        if (f.survives()) level.addFreshEntity(f);
    }

    private static void lever(int dx, int y, int dz) {
        set(dx, y, dz, Blocks.LEVER.defaultBlockState().setValue(LeverBlock.FACE, AttachFace.FLOOR).setValue(LeverBlock.FACING, Direction.NORTH));
    }

    private static void launcher(int dx, int y, int dz, Supplier<? extends Item> missile, int tx, int tz) {
        BlockPos p = new BlockPos(X + dx, y, Z + dz);
        level.setBlock(p, b(ModBlocks.MISSILE_LAUNCHER), Block.UPDATE_ALL);
        if (level.getBlockEntity(p) instanceof MissileLauncherBlockEntity be) {
            be.items.setItem(0, new ItemStack(missile.get()));
            be.setTarget(tx, tz);
        }
    }

    private static BlockState ew(BlockState s) {
        return s.setValue(CrossCollisionBlock.EAST, true).setValue(CrossCollisionBlock.WEST, true);
    }

    private static BlockState ns(BlockState s) {
        return s.setValue(CrossCollisionBlock.NORTH, true).setValue(CrossCollisionBlock.SOUTH, true);
    }

    private static void bed(int dx, int y, int dz, Direction head) {
        BlockState bed = Blocks.GRAY_BED.defaultBlockState().setValue(BedBlock.FACING, head);
        set(dx, y, dz, bed.setValue(BedBlock.PART, BedPart.FOOT));
        set(dx + head.getStepX(), y, dz + head.getStepZ(), bed.setValue(BedBlock.PART, BedPart.HEAD));
    }

    private static void guard(int dx, int y, int dz, float yaw) {
        SwatEntity s = ModBlocks.SWAT.get().create(level);
        s.moveTo(X + dx + 0.5, y, Z + dz + 0.5, yaw, 0);
        s.setPersistenceRequired();
        level.addFreshEntity(s);
    }

    /** Height of the real ground (top solid non-tree block + 1) at a world column. */
    private static int ground(int x, int z) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z) - 1, z);
        while (p.getY() > level.getMinBuildHeight()) {
            BlockState st = level.getBlockState(p);
            if (st.isSolidRender(level, p) && !st.is(net.minecraft.tags.BlockTags.LOGS) && !st.is(net.minecraft.tags.BlockTags.LEAVES)) break;
            p.move(Direction.DOWN);
        }
        return p.getY() + 1;
    }

    // ------------------------------------------------------------------ the base

    private static void build() {
        X = spawn.getX();
        Z = spawn.getZ();
        // the compound sits at the median ground height of its footprint
        java.util.List<Integer> hs = new java.util.ArrayList<>();
        for (int dx = -20; dx <= 32; dx += 4) for (int dz = -16; dz <= 64; dz += 4)
            hs.add(ground(X + dx, Z + dz));
        java.util.Collections.sort(hs);
        Y = Math.max(level.getSeaLevel() + 2, hs.get(hs.size() / 2));
        L = Y - 24;
        BlockState conc = b(BunkerBlocks.BUNKER_CONCRETE), bricks = b(BunkerBlocks.BUNKER_CONCRETE_BRICKS), rc = b(ModBlocks.REINFORCED_CONCRETE),
                tread = b(BunkerBlocks.TREAD_PLATE), tiles = b(BunkerBlocks.BUNKER_CONCRETE_TILES), green = b(BunkerBlocks.MILITARY_GREEN_CONCRETE),
                air = Blocks.AIR.defaultBlockState(), rubber = b(BunkerBlocks.RUBBER_FLOOR), steel = b(BunkerBlocks.STEEL_PLATE);
        log("building at {} {} {} (floor {})", X, Y, Z, L);

        // ---- blend the hills around the compound down/up to its level over a 16-block apron
        int M = 16;
        for (int dx = -22 - M; dx <= 34 + M; dx++) for (int dz = -18 - M; dz <= 66 + M; dz++) {
            int ox = Math.max(Math.max(-22 - dx, dx - 34), 0), oz = Math.max(Math.max(-18 - dz, dz - 66), 0);
            int d = Math.max(ox, oz);
            if (d == 0 || d > M) continue;
            int nat = ground(X + dx, Z + dz);
            double t = d / (double) M;
            t = t * t * (3 - 2 * t);
            int h = (int) Math.round(Y + (nat - Y) * t);
            if (Math.abs(nat - h) < 1) continue;
            for (int y = h; y <= Math.max(nat, h) + 24; y++) set(dx, y, dz, air);
            for (int y = h - 1; y >= h - 40; y--) {
                if (y < h - 3 && y < nat - 3 && get(dx, y, dz).isSolidRender(level, new BlockPos(X + dx, y, Z + dz))) break;
                set(dx, y, dz, y == h - 1 ? Blocks.GRASS_BLOCK.defaultBlockState() : y > h - 4 ? Blocks.DIRT.defaultBlockState() : Blocks.STONE.defaultBlockState());
            }
        }

        // ---- the compound: flattened ground
        for (int dx = -22; dx <= 34; dx++) for (int dz = -18; dz <= 66; dz++) {
            for (int y = Y + 1; y <= Y + 30; y++) set(dx, y - 1, dz, air);
            for (int y = Y - 1; y >= Y - 60; y--) {
                BlockState s = get(dx, y, dz);
                if (s.isSolidRender(level, new BlockPos(X + dx, y, Z + dz)) && y < Y - 3) break;
                set(dx, y, dz, y == Y - 1 ? Blocks.GRASS_BLOCK.defaultBlockState() : y > Y - 5 ? Blocks.DIRT.defaultBlockState() : Blocks.STONE.defaultBlockState());
            }
        }
        // gravel roads to the silos and the entrance
        for (int dz = -16; dz <= 60; dz++) for (int dx = -1; dx <= 1; dx++) set(dx + 6, Y - 1, dz, Blocks.GRAVEL.defaultBlockState());
        for (int dx = 6; dx <= 26; dx++) for (int dz = 27; dz <= 29; dz++) set(dx, Y - 1, dz, Blocks.GRAVEL.defaultBlockState());

        // ---- underground: the main corridor, 5 wide, z -2..58
        room(-2, L, -2, 2, L + 3, 58, bricks, tread, tiles);
        for (int dz = -2; dz <= 58; dz++) {
            set(-3, L, dz, green);
            set(3, L, dz, green);
            set(-3, L + 1, dz, green);
            set(3, L + 1, dz, green);
            set(0, L - 1, dz, b(BunkerBlocks.STEEL_GRATE));
            set(0, L - 2, dz, b(BunkerBlocks.STEEL_PIPES).setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z));
            if (dz % 6 == 0) fill(-2, L + 3, dz, 2, L + 3, dz, b(BunkerBlocks.STEEL_BEAM).setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
            if (dz % 12 == 6) set(0, L + 4, dz, b(BunkerBlocks.EMERGENCY_LIGHT));
        }
        for (int dz = 0; dz <= 58; dz += 12) {
            set(-3, L + 2, dz + 7, b(BunkerBlocks.VENTILATION_GRILLE));
            set(3, L + 2, dz + 9, b(BunkerBlocks.VENTILATION_GRILLE));
        }
        fill(-2, L - 1, 42, 2, L - 1, 42, b(ModBlocks.HAZARD_BLOCK));
        fill(-2, L - 1, 43, 2, L - 1, 43, b(ModBlocks.HAZARD_BLOCK));

        // ---- west rooms (interior x -11..-5), doors through the double wall at x -3/-4
        int[][] west = {{2, 0}, {13, 1}, {24, 2}, {35, 3}, {46, 4}};
        String[][] names = {{"BARRACKS", ""}, {"ARMORY", "AUTHORIZED ONLY"}, {"STORAGE", ""}, {"GENERATOR", "HIGH VOLTAGE"}, {"MED BAY", ""}};
        for (int[] w : west) {
            int z0 = w[0], kind = w[1];
            room(-11, L, z0, -5, L + 3, z0 + 8, bricks, kind == 3 ? steel : rubber, tiles);
            fill(-4, L, z0 + 4, -3, L + 1, z0 + 4, air);
            sign(-2, L + 2, z0 + 3, Direction.EAST, names[kind][0], names[kind][1]);
        }
        // barracks
        for (int i = 0; i < 4; i++) {
            bed(-10, L, 3 + i * 2, Direction.WEST);
            set(-5, L, 3 + i * 2, Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.WEST));
        }
        chest(-6, L, 10, Direction.WEST, new ItemStack(Items.BREAD, 32), new ItemStack(Items.COOKED_BEEF, 32), new ItemStack(Items.TORCH, 64));
        // armory: weapon racks and ammo
        for (int dz = 14; dz <= 20; dz += 2) frame(-11, L + 1, dz, Direction.EAST, pistol());
        chest(-11, L, 14, Direction.EAST, pistol(), pistol(), pistol(), pistol(), it(ModItems.PISTOL_AMMO, 64), it(ModItems.PISTOL_AMMO, 64),
                it(ModItems.PISTOL_AMMO, 64), it(ModItems.PISTOL_AMMO, 64), it(ModItems.STRIKE_DESIGNATOR, 1), it(ModItems.SWAT_SPAWN_EGG, 4));
        chest(-11, L, 20, Direction.EAST, it(ModItems.PISTOL_AMMO, 64), it(ModItems.PISTOL_AMMO, 64), new ItemStack(Items.IRON_HELMET),
                new ItemStack(Items.IRON_CHESTPLATE), new ItemStack(Items.IRON_LEGGINGS), new ItemStack(Items.IRON_BOOTS), new ItemStack(Items.TNT, 32));
        for (int dz = 15; dz <= 19; dz += 2) set(-5, L, dz, b(BunkerBlocks.AMMO_CRATE).setValue(FacingBlock.FACING, Direction.WEST));
        // storage: missiles of every kind, and building stock
        chest(-11, L, 25, Direction.EAST, it(ModItems.MISSILE, 8), it(ModItems.INCENDIARY_MISSILE, 4), it(ModItems.CLUSTER_MISSILE, 4),
                it(ModItems.BUNKER_BUSTER, 4), it(ModItems.THERMOBARIC_MISSILE, 4), it(ModItems.SMOKE_MISSILE, 4), it(ModItems.TACTICAL_NUKE, 2),
                it(ModItems.NUCLEAR_MISSILE, 2), it(ModItems.MISSILE_LAUNCHER, 2));
        chest(-11, L, 27, Direction.EAST, it(ModItems.SILO_BLAST_DOOR, 2), it(ModItems.SILO_HATCH, 18), it(ModItems.CARGO_ELEVATOR, 2),
                it(ModItems.ELEVATOR_CALL_PANEL, 8), it(ModItems.REINFORCED_CONCRETE, 64), it(ModItems.HAZARD_BLOCK, 32), it(ModItems.CAUTION_TAPE, 32));
        for (int dz = 29; dz <= 32; dz++) {
            set(-11, L, dz, b(BunkerBlocks.STEEL_CRATE));
            set(-11, L + 1, dz, b(BunkerBlocks.STEEL_CRATE));
            set(-10, L, dz, b(BunkerBlocks.STEEL_CRATE));
        }
        fill(-6, L, 25, -5, L, 27, b(BunkerBlocks.SANDBAGS));
        // generator room
        for (int dz = 36; dz <= 42; dz++) {
            set(-11, L, dz, b(BunkerBlocks.SERVER_RACK).setValue(FacingBlock.FACING, Direction.EAST));
            set(-11, L + 1, dz, b(BunkerBlocks.SERVER_RACK).setValue(FacingBlock.FACING, Direction.EAST));
            set(-11, L + 3, dz, b(BunkerBlocks.STEEL_PIPES).setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z));
        }
        for (int dz = 36; dz <= 42; dz += 3) {
            set(-8, L, dz, Blocks.BLAST_FURNACE.defaultBlockState());
            set(-8, L + 1, dz, Blocks.REDSTONE_LAMP.defaultBlockState().setValue(RedstoneLampBlock.LIT, true));
        }
        set(-5, L + 1, 37, b(BunkerBlocks.RADIATION_SIGN).setValue(FacingBlock.FACING, Direction.WEST));
        fill(-6, L - 1, 36, -5, L - 1, 44, b(BunkerBlocks.LEAD_PLATING));
        // med bay
        for (int dz = 47; dz <= 53; dz += 3) bed(-10, L, dz, Direction.WEST);
        chest(-5, L, 50, Direction.WEST, new ItemStack(Items.GOLDEN_APPLE, 8), new ItemStack(Items.HONEY_BOTTLE, 8), new ItemStack(Items.MILK_BUCKET, 2));
        fill(-11, L, 53, -11, L + 2, 54, b(BunkerBlocks.INSULATION_PANEL));

        // ---- big silo (A): 7x7 shaft centred at (18, 34), floor at L-12, blast door at the surface
        int ax = 18, az = 34, floorA = L - 12;
        fill(ax - 4, floorA, az - 4, ax + 4, Y - 1, az + 4, rc);
        fill(ax - 3, floorA + 1, az - 3, ax + 3, Y - 2, az + 3, air);
        fill(ax - 3, floorA, az - 3, ax + 3, floorA, az + 3, tread);
        for (int y = floorA + 1; y <= Y - 3; y += 6) for (int i = -3; i <= 3; i++) {
            set(ax + i, y, az - 4, b(ModBlocks.HAZARD_BLOCK));
            set(ax + i, y, az + 4, b(ModBlocks.HAZARD_BLOCK));
            set(ax - 4, y, az + i, b(ModBlocks.HAZARD_BLOCK));
            set(ax + 4, y, az + i, b(ModBlocks.HAZARD_BLOCK));
        }
        for (int y = floorA + 3; y <= Y - 4; y += 6) for (int[] w : new int[][]{{0, -4}, {0, 4}, {-4, 0}, {4, 0}})
            set(ax + w[0], y, az + w[1], b(BunkerBlocks.FLUORESCENT_LIGHT));
        SiloBlastDoorBlock.build(level, new BlockPos(X + ax, Y - 1, Z + az), true);
        launcher(ax, floorA + 1, az, ModItems.NUCLEAR_MISSILE, X + 700, Z - 600);
        lever(ax - 1, floorA + 1, az);
        // control room (interior x 4..12, z 28..40) with blast glass into the silo
        room(4, L, 28, 12, L + 3, 40, bricks, tiles, tiles);
        fill(3, L, 33, 3, L + 1, 35, air);
        sign(2, L + 2, 32, Direction.WEST, "MISSILE", "CONTROL");
        fill(13, L + 1, 31, 14, L + 2, 37, b(BunkerBlocks.BLAST_GLASS));
        for (int dz = 30; dz <= 38; dz++) set(12, L, dz, b(BunkerBlocks.CONTROL_PANEL).setValue(FacingBlock.FACING, Direction.WEST));
        for (int dz = 29; dz <= 39; dz += 2) set(11, L, dz, Blocks.SPRUCE_STAIRS.defaultBlockState().setValue(StairBlock.FACING, Direction.WEST));
        for (int dz = 28; dz <= 31; dz++) {
            set(4, L, dz, b(BunkerBlocks.SERVER_RACK).setValue(FacingBlock.FACING, Direction.EAST));
            set(4, L + 1, dz, b(BunkerBlocks.SERVER_RACK).setValue(FacingBlock.FACING, Direction.EAST));
        }
        chest(4, L, 39, Direction.EAST, it(ModItems.NUCLEAR_MISSILE, 4), it(ModItems.TACTICAL_NUKE, 4), it(ModItems.MISSILE, 16),
                it(ModItems.STRIKE_DESIGNATOR, 1));
        set(12, L + 3, 34, b(BunkerBlocks.EMERGENCY_LIGHT));
        set(4, L + 2, 35, b(BunkerBlocks.RADIATION_SIGN).setValue(FacingBlock.FACING, Direction.EAST));
        // the launch bay at the bottom of the silo, reached by ladder from the control room
        room(5, floorA + 1, 31, 12, floorA + 4, 37, conc, tread, conc);
        fill(13, floorA + 1, 34, 14, floorA + 2, 34, air);
        for (int y = floorA + 1; y <= L; y++) {
            set(3, y, 37, conc);
            if (y > floorA + 5 && y < L - 1) {
                set(5, y, 37, conc);
                set(4, y, 36, conc);
                set(4, y, 38, conc);
            }
            set(4, y, 37, b(BunkerBlocks.STEEL_LADDER).setValue(LadderBlock.FACING, Direction.EAST));
        }
        set(3, L, 37, bricks);
        sign(6, floorA + 3, 37, Direction.NORTH, "LAUNCH BAY", "LEVER FIRES");
        set(11, floorA + 2, 31, b(BunkerBlocks.DANGER_SIGN).setValue(FacingBlock.FACING, Direction.SOUTH));

        // ---- small silo (B): 3x3 hatch over a launch hall (interior x 5..19, z 45..55)
        int bx = 12, bz = 50;
        room(5, L, 45, 19, L + 4, 55, rc, b(ModBlocks.HAZARD_BLOCK), rc);
        fill(5, L - 1, 46, 19, L - 1, 54, tread);
        fill(3, L, 49, 4, L + 2, 51, air);
        sign(2, L + 2, 48, Direction.WEST, "SILO B", "LAUNCH HALL");
        fill(bx - 2, L + 5, bz - 2, bx + 2, Y - 2, bz + 2, rc);
        fill(bx - 1, L + 5, bz - 1, bx + 1, Y - 2, bz + 1, air);
        BlockState hatch = b(ModBlocks.SILO_HATCH).setValue(TrapDoorBlock.HALF, Half.TOP);
        for (int dx = -1; dx <= 1; dx++) for (int dz = -1; dz <= 1; dz++) set(bx + dx, Y - 1, bz + dz, hatch);
        launcher(bx, L, bz, ModItems.MISSILE, X - 600, Z + 500);
        lever(bx - 1, L, bz);
        for (int dz = 46; dz <= 54; dz += 4) {
            set(18, L, dz, b(BunkerBlocks.STEEL_CRATE));
            set(18, L + 1, dz, b(BunkerBlocks.STEEL_CRATE));
        }
        chest(6, L, 46, Direction.SOUTH, it(ModItems.MISSILE, 16), it(ModItems.CLUSTER_MISSILE, 8), it(ModItems.THERMOBARIC_MISSILE, 8),
                it(ModItems.INCENDIARY_MISSILE, 8), it(ModItems.BUNKER_BUSTER, 8), it(ModItems.SMOKE_MISSILE, 8));
        fill(8, L, 45, 16, L, 45, b(BunkerBlocks.CONCRETE_BARRIER).setValue(FacingBlock.FACING, Direction.NORTH));

        // ---- entrance bunker on the surface (interior x -4..4, z -10..-1) over the elevator and ladder
        room(-4, Y, -10, 4, Y + 3, -1, bricks, conc, conc);
        // elevator shaft: 3x3 at x -1..1, z -7..-5, from the corridor up into the bunker floor
        fill(-2, L, -8, 2, Y - 1, -4, rc);
        fill(-1, L, -7, 1, Y - 1, -5, air);
        fill(-1, L, -4, 1, L + 2, -3, air); // opening into the corridor's north end
        fill(-1, L - 1, -7, 1, L - 1, -5, tread);
        BlockState panelW = b(ModBlocks.ELEVATOR_CALL_PANEL).setValue(FacingBlock.FACING, Direction.WEST);
        set(2, L, -3, panelW);   // attached to the shaft wall block at (3,L,-3)
        set(3, L, -3, rc);
        set(3, Y, -5, rc);
        set(2, Y, -5, panelW);
        set(2, Y, -4, air);
        fill(-1, Y + 4, -7, 1, Y + 4, -5, b(BunkerBlocks.FLUORESCENT_LIGHT));
        CargoElevatorEntity car = new CargoElevatorEntity(level, X + 0.5, Y - CargoElevatorEntity.HEIGHT + 0.02, Z - 5.5);
        level.addFreshEntity(car);
        // emergency ladder: x -3, z -2, from the corridor up into the bunker
        for (int y = L; y <= Y; y++) {
            set(-3, y, -2, air);
            set(-4, y, -2, rc);
            set(-3, y, -3, rc);
            set(-3, y, -1, y > L + 2 ? rc : get(-3, y, -1));
            set(-2, y, -2, y > L + 3 && y < Y - 1 ? rc : get(-2, y, -2));
            set(-3, y, -2, b(BunkerBlocks.STEEL_LADDER).setValue(LadderBlock.FACING, Direction.EAST));
        }
        set(-2, L, -2, air);
        set(-2, L + 1, -2, air);
        // the entrance door, a window and the guard post
        BlockState door = b(BunkerBlocks.BUNKER_DOOR).setValue(DoorBlock.FACING, Direction.SOUTH);
        set(0, Y, 0, door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        set(0, Y + 1, 0, door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        set(0, Y + 3, 1, b(BunkerBlocks.EXIT_SIGN).setValue(FacingBlock.FACING, Direction.SOUTH));
        fill(-3, Y + 1, 0, -2, Y + 2, 0, ew(b(BunkerBlocks.BLAST_GLASS_PANE)));
        fill(2, Y + 1, 0, 3, Y + 2, 0, ew(b(BunkerBlocks.BLAST_GLASS_PANE)));
        sign(-4, Y + 1, -8 + 0, Direction.EAST, "ELEVATOR", "LEVEL -1");
        set(4, Y + 1, -9, b(BunkerBlocks.DANGER_SIGN).setValue(FacingBlock.FACING, Direction.WEST));
        set(-1, Y, -2, b(BunkerBlocks.CONTROL_PANEL).setValue(FacingBlock.FACING, Direction.SOUTH));
        // sandbag nest out front
        for (int dx = -4; dx <= 4; dx++) if (Math.abs(dx) > 1) set(dx, Y, 3, b(BunkerBlocks.SANDBAGS));
        set(-4, Y, 2, b(BunkerBlocks.SANDBAGS));
        set(4, Y, 2, b(BunkerBlocks.SANDBAGS));
        for (int dx = -4; dx <= 4; dx++) if (Math.abs(dx) > 1) set(dx, Y + 1, 3, b(BunkerBlocks.SANDBAGS_SLAB));

        // ---- surface dressing: silo caps, mast, floodlights, the fence
        for (int dx = -6; dx <= 6; dx++) for (int dz = -6; dz <= 6; dz++) {
            int r = Math.max(Math.abs(dx), Math.abs(dz));
            if (r == 4) set(ax + dx, Y - 1, az + dz, b(ModBlocks.HAZARD_BLOCK));
            else if (r >= 5) set(ax + dx, Y - 1, az + dz, b(BunkerBlocks.WARNING_LINE_CONCRETE));
        }
        for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++)
            if (Math.max(Math.abs(dx), Math.abs(dz)) >= 2) set(bx + dx, Y - 1, bz + dz, Math.max(Math.abs(dx), Math.abs(dz)) == 2 ? b(ModBlocks.HAZARD_BLOCK) : conc);
        for (int i = -7; i <= 7; i++) {
            set(ax + i, Y, az - 8, ew(b(ModBlocks.CAUTION_TAPE)));
            set(ax + i, Y, az + 8, ew(b(ModBlocks.CAUTION_TAPE)));
            set(ax - 8, Y, az + i, ns(b(ModBlocks.CAUTION_TAPE)));
            set(ax + 8, Y, az + i, ns(b(ModBlocks.CAUTION_TAPE)));
        }
        for (int[] c : new int[][]{{-8, -8}, {8, -8}, {-8, 8}, {8, 8}}) set(ax + c[0], Y, az + c[1], b(BunkerBlocks.STEEL_BEAM));
        for (int y = Y; y <= Y + 20; y++) set(-9, y, -6, b(BunkerBlocks.STEEL_BEAM));
        for (int y = Y; y <= Y + 18; y += 6) {
            if (y == Y) continue;
            set(-10, y, -6, b(BunkerBlocks.STEEL_BEAM).setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
            set(-8, y, -6, b(BunkerBlocks.STEEL_BEAM).setValue(RotatedPillarBlock.AXIS, Direction.Axis.X));
        }
        set(-9, Y + 21, -6, b(BunkerBlocks.EMERGENCY_LIGHT));
        for (int[] c : new int[][]{{-20, -16}, {32, -16}, {-20, 64}, {32, 64}, {8, 26}, {28, 40}}) {
            for (int y = Y; y <= Y + 5; y++) set(c[0], y, c[1], b(BunkerBlocks.STEEL_BEAM));
            set(c[0], Y + 6, c[1], b(BunkerBlocks.BUNKER_LAMP));
        }
        for (int dx = -21; dx <= 33; dx++) for (int dz : new int[]{-17, 65}) set(dx, Y, dz, dx >= 5 && dx <= 7 && dz == -17 ? air : b(BunkerBlocks.BARBED_WIRE));
        for (int dz = -17; dz <= 65; dz++) for (int dx : new int[]{-21, 33}) set(dx, Y, dz, b(BunkerBlocks.BARBED_WIRE));
        for (int dz = -17; dz <= 65; dz += 6) {
            set(-22, Y, dz, b(BunkerBlocks.TANK_TRAP));
            set(34, Y, dz, b(BunkerBlocks.TANK_TRAP));
        }
        for (int dx = 4; dx <= 8; dx += 4) set(dx, Y, -18, b(BunkerBlocks.CONCRETE_BARRIER).setValue(FacingBlock.FACING, Direction.SOUTH));
        // guards
        guard(-2, Y, -4, 180);
        guard(1, L, 10, 0);
        guard(6, L, 52, 90);

        BlockPos sp = new BlockPos(X + 2, Y, Z - 2);
        level.setDefaultSpawnPos(sp, 180f);
        level.getGameRules().getRule(net.minecraft.world.level.GameRules.RULE_SPAWN_RADIUS).set(0, server);
        log("base built; spawn {}", sp);
    }
}
