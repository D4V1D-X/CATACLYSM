package com.d4v1dx.cataclysm.trailer;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.entity.SwatEntity;
import com.d4v1dx.cataclysm.gun.GunLogic;
import com.d4v1dx.cataclysm.item.PistolItem;
import com.d4v1dx.cataclysm.registry.BunkerBlocks;
import com.d4v1dx.cataclysm.registry.ModBlocks;
import com.d4v1dx.cataclysm.registry.ModItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Pillager;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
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
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

import java.util.ArrayList;
import java.util.List;

/**
 * The SWAT village raid (-Ptrailer=true -Pproduction=swat): a village street at night, a SWAT truck with a flashing
 * light bar, four officers and two pillagers holed up in a house. Everything runs on one script clock that the
 * client's {@code SwatDirector} advances while it films, so the officers, the breach, every shot and the final
 * explosion land on the same frames in every take.
 */
@Mod.EventBusSubscriber(modid = CataclysmMod.MODID)
public final class SwatScenes {
    /** script ticks reached by the client (advanced only while recording) */
    public static volatile int clientTick;
    /** village anchor: street centre at its south end, ground level */
    public static volatile int vx, vy, vz;
    public static volatile boolean built;
    /** entity ids for the director (same JVM) */
    public static volatile int pillagerA = -1, pillagerB = -1;

    private static MinecraftServer server;
    private static ServerLevel level;
    private static BlockPos nominal;
    private static int processed = -1;
    private static final List<SwatEntity> team = new ArrayList<>();
    private static final List<Path> paths = new ArrayList<>();
    private static Pillager pa, pb;

    public static final int WALK = 100, BREACH = 445, FLASHBANG = 452, ENTRY = 462, CLEAR = 530, EXIT = 580, C4 = 640;

    private SwatScenes() {
    }

    private static void log(String msg, Object... args) {
        CataclysmMod.LOGGER.info("[cataclysmx swat] " + msg, args);
    }

    static void onServerStarted(MinecraftServer s) {
        server = s;
        level = s.overworld();
        BlockPos sp = level.getSharedSpawnPos();
        nominal = new BlockPos(sp.getX() + 160, 0, sp.getZ() + 140);
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, s);
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, s);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, s);
        level.getGameRules().getRule(GameRules.RULE_DOFIRETICK).set(false, s);
        level.setDayTime(18000);
        level.setWeatherParameters(12000, 0, false, false);
        for (int cx = (nominal.getX() >> 4) - 5; cx <= (nominal.getX() >> 4) + 5; cx++)
            for (int cz = (nominal.getZ() >> 4) - 4; cz <= (nominal.getZ() >> 4) + 8; cz++) level.setChunkForced(cx, cz, true);
        log("started, village near {}", nominal);
        if (s.isDedicatedServer()) TrailerScenes.beginPregen(s);
    }

    static void onPlayerJoin(ServerPlayer p) {
        p.setGameMode(GameType.SPECTATOR);
        p.setInvulnerable(true);
        p.teleportTo(level, nominal.getX() + 0.5, level.getHeight(Heightmap.Types.WORLD_SURFACE, nominal.getX(), nominal.getZ()) + 30, nominal.getZ() + 0.5, 0, 30);
        ItemStack gun = new ItemStack(ModItems.PISTOL.get());
        PistolItem.setAmmo(gun, PistolItem.MAG);
        p.getInventory().setItem(0, gun);
        p.getInventory().setItem(1, new ItemStack(ModItems.PISTOL_AMMO.get(), 64));
        p.getInventory().selected = 0;
    }

    /** Game mode for a shot: spectator for the cameras, adventure (holding the pistol) for the bodycam. */
    public static void cameraMode(boolean bodycam) {
        for (ServerPlayer p : level.players()) {
            p.setGameMode(bodycam ? GameType.ADVENTURE : GameType.SPECTATOR);
            p.setInvulnerable(true);
            p.getInventory().selected = 0;
        }
    }

    // ------------------------------------------------------------------ the script

    /** A piecewise-linear walk: keyframes (tick, x, z). */
    private static final class Path {
        final List<double[]> keys = new ArrayList<>();
        double faceX, faceZ;

        Path at(double t, double x, double z) {
            keys.add(new double[]{t, x, z});
            return this;
        }

        /** Walks on to (x, z) at `speed` blocks a tick, starting from the last keyframe no earlier than `from`. */
        Path walk(double from, double x, double z, double speed) {
            double[] k = keys.get(keys.size() - 1);
            double start = Math.max(from, k[0]);
            if (start > k[0]) keys.add(new double[]{start, k[1], k[2]});
            double d = Math.hypot(x - k[1], z - k[2]);
            keys.add(new double[]{start + d / speed, x, z});
            return this;
        }

        double[] pos(double t) {
            double[] a = keys.get(0);
            if (t <= a[0]) return new double[]{a[1], a[2], 0, 0};
            for (int i = 1; i < keys.size(); i++) {
                double[] b = keys.get(i);
                if (t <= b[0]) {
                    double f = (t - a[0]) / Math.max(1e-6, b[0] - a[0]);
                    return new double[]{a[1] + (b[1] - a[1]) * f, a[2] + (b[2] - a[2]) * f, b[1] - a[1], b[2] - a[2]};
                }
                a = b;
            }
            return new double[]{a[1], a[2], 0, 0};
        }
    }

    private static Vec3 p(double dx, double dy, double dz) {
        return new Vec3(vx + dx, vy + dy, vz + dz);
    }

    private static float yawTo(double dx, double dz) {
        return (float) (Math.atan2(dz, dx) * 180 / Math.PI) - 90f;
    }

    @SubscribeEvent
    public static void onTick(TickEvent.ServerTickEvent e) {
        if (!TrailerScenes.SWAT_FILM || e.phase != TickEvent.Phase.END || !built || level == null) return;
        int target = clientTick;
        while (processed < target) {
            processed++;
            event(processed);
        }
        place(Math.max(0, processed));
        // the truck's light bar
        long t = level.getGameTime();
        if (t % 5 == 0) {
            boolean red = (t / 5) % 2 == 0;
            BlockState r = BunkerBlocks.EMERGENCY_LIGHT.get().defaultBlockState(), b = Blocks.SEA_LANTERN.defaultBlockState();
            level.setBlock(BlockPos.containing(p(4, 4, -13)), red ? r : b, Block.UPDATE_CLIENTS);
            level.setBlock(BlockPos.containing(p(5, 4, -13)), red ? b : r, Block.UPDATE_CLIENTS);
        }
    }

    private static void place(int t) {
        for (int i = 0; i < team.size(); i++) {
            SwatEntity s = team.get(i);
            Path path = paths.get(i);
            double[] q = path.pos(t);
            boolean moving = Math.abs(q[2]) + Math.abs(q[3]) > 1e-6;
            float yaw = moving ? yawTo(q[2], q[3]) : yawTo(path.faceX - q[0], path.faceZ - q[1]);
            s.stage(new Vec3(q[0], vy, q[1]), yaw, 0f);
            s.setDeltaMovement(Vec3.ZERO);
            s.setAiming(t >= WALK - 10 && t < CLEAR);
        }
        for (Pillager pil : new Pillager[]{pa, pb}) {
            if (pil != null && pil.isAlive()) {
                float y = yawTo(vx + 2.5 - pil.getX(), vz + 37.5 - pil.getZ());
                pil.setYRot(y);
                pil.yBodyRot = y;
                pil.yHeadRot = y;
            }
        }
    }

    private static void face(int i, double x, double z) {
        paths.get(i).faceX = vx + x;
        paths.get(i).faceZ = vz + z;
    }

    private static void fire(int i, Pillager target) {
        if (target == null || !target.isAlive() || i >= team.size()) return;
        GunLogic.npcFire(level, team.get(i), target.getEyePosition().add(0, -0.1, 0));
    }

    private static void event(int t) {
        switch (t) {
            case BREACH -> {
                BlockPos door = BlockPos.containing(p(3, 0, 37));
                BlockState st = level.getBlockState(door);
                if (st.getBlock() instanceof DoorBlock d) d.setOpen(team.get(0), level, st, door, true);
                log("breach");
            }
            case FLASHBANG -> {
                level.explode(null, vx + 6.5, vy + 1, vz + 37.5, 1.2f, false, Level.ExplosionInteraction.NONE);
                log("flashbang");
            }
            case 470, 476, 482, 488 -> fire(0, pa != null && pa.isAlive() ? pa : pb);
            case 480, 514, 520 -> fire(1, pb != null && pb.isAlive() ? pb : pa);
            case C4 -> {
                level.explode(null, vx + 6.5, vy + 1.5, vz + 37.5, 5.5f, true, Level.ExplosionInteraction.TNT);
                log("C4");
            }
            default -> {
            }
        }
        if (t == 900) log("script reached {}", t);
    }

    /** Builds the village, the truck and the cast (server thread). */
    public static void build() {
        try {
            int x = nominal.getX(), z = nominal.getZ();
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z + 20);
            if (y < level.getSeaLevel() + 1) y = level.getSeaLevel() + 1;
            vx = x;
            vy = y;
            vz = z;
            level.setDayTime(18000);
            ground(-22, -26, 22, 74);
            BlockState path = Blocks.DIRT_PATH.defaultBlockState();
            for (int dx = -1; dx <= 1; dx++) for (int dz = -26; dz <= 74; dz++) set(dx, -1, dz, path);
            // houses: door facing the street
            house(-9, 6, true);
            house(3, 10, false);
            house(-9, 24, true);
            house(3, 34, false); // the target
            house(-9, 44, true);
            house(3, 54, false);
            // lamp posts
            for (int dz = -4; dz <= 68; dz += 12) for (int side : new int[]{-2, 2}) {
                int zz = dz + (side > 0 ? 6 : 0);
                set(side, 0, zz, Blocks.OAK_FENCE.defaultBlockState());
                set(side, 1, zz, Blocks.OAK_FENCE.defaultBlockState());
                set(side, 2, zz, Blocks.LANTERN.defaultBlockState());
            }
            // a field and hay
            for (int dx = -18; dx <= -12; dx++) for (int dz = 14; dz <= 21; dz++) {
                set(dx, -1, dz, dx == -15 ? Blocks.WATER.defaultBlockState() : Blocks.FARMLAND.defaultBlockState());
                if (dx != -15) set(dx, 0, dz, Blocks.WHEAT.defaultBlockState().setValue(CropBlock.AGE, 7));
            }
            set(11, 0, 20, Blocks.HAY_BLOCK.defaultBlockState());
            set(11, 0, 21, Blocks.HAY_BLOCK.defaultBlockState());
            set(11, 1, 20, Blocks.HAY_BLOCK.defaultBlockState());
            set(-11, 0, 33, Blocks.HAY_BLOCK.defaultBlockState());
            // target house interior: chest and barrels
            set(8, 0, 35, Blocks.CHEST.defaultBlockState());
            set(5, 3, 35, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
            set(5, 3, 39, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
            set(7, 3, 37, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
            set(8, 0, 39, Blocks.BARREL.defaultBlockState());
            set(8, 1, 39, Blocks.BARREL.defaultBlockState());
            truck();
            cast();
            built = true;
            log("village built at {} {} {}", vx, vy, vz);
        } catch (Throwable t) {
            CataclysmMod.LOGGER.error("[cataclysmx swat] build failed", t);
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

    /** A 7x7 plains-style house; `east` = door in the east wall (west side of the street), else in the west wall. */
    private static void house(int x0, int z0, boolean east) {
        BlockState planks = Blocks.OAK_PLANKS.defaultBlockState(), log = Blocks.OAK_LOG.defaultBlockState(),
                cobble = Blocks.COBBLESTONE.defaultBlockState(), roof = Blocks.SPRUCE_PLANKS.defaultBlockState();
        for (int dx = 0; dx < 7; dx++) for (int dz = 0; dz < 7; dz++) {
            set(x0 + dx, -1, z0 + dz, cobble);
            boolean wall = dx == 0 || dx == 6 || dz == 0 || dz == 6;
            boolean corner = (dx == 0 || dx == 6) && (dz == 0 || dz == 6);
            for (int dy = 0; dy < 4; dy++) set(x0 + dx, dy, z0 + dz, wall ? (corner ? log : planks) : Blocks.AIR.defaultBlockState());
        }
        for (int i = 0; i <= 3; i++)
            for (int dx = -1 + i; dx <= 7 - i; dx++) for (int dz = -1; dz <= 7; dz++) set(x0 + dx, 4 + i, z0 + dz, roof);
        // windows
        for (int dz : new int[]{2, 4}) {
            set(x0, 1, z0 + dz, Blocks.GLASS_PANE.defaultBlockState());
            set(x0 + 6, 1, z0 + dz, Blocks.GLASS_PANE.defaultBlockState());
        }
        set(x0 + 3, 1, z0, Blocks.GLASS_PANE.defaultBlockState());
        set(x0 + 3, 1, z0 + 6, Blocks.GLASS_PANE.defaultBlockState());
        // door
        int dxDoor = east ? 6 : 0;
        Direction f = east ? Direction.EAST : Direction.WEST;
        BlockState door = Blocks.OAK_DOOR.defaultBlockState().setValue(DoorBlock.FACING, f.getOpposite());
        set(x0 + dxDoor, 0, z0 + 3, door.setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER));
        set(x0 + dxDoor, 1, z0 + 3, door.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER));
        // a light inside, a bed and a table
        set(x0 + 3, 3, z0 + 3, Blocks.LANTERN.defaultBlockState().setValue(LanternBlock.HANGING, true));
        set(x0 + (east ? 1 : 5), 0, z0 + 1, Blocks.CRAFTING_TABLE.defaultBlockState());
    }

    private static void truck() {
        BlockState body = Blocks.BLACK_CONCRETE.defaultBlockState(), glass = Blocks.BLACK_STAINED_GLASS.defaultBlockState(),
                wheel = Blocks.POLISHED_BLACKSTONE.defaultBlockState();
        for (int dx = 3; dx <= 6; dx++) for (int dz = -21; dz <= -11; dz++) {
            for (int dy = 1; dy <= 3; dy++) {
                boolean cab = dz >= -13;
                if (cab && dy == 3 && (dz == -11 || dx == 3 || dx == 6)) set(dx, dy, dz, glass);
                else set(dx, dy, dz, body);
            }
        }
        for (int dz : new int[]{-20, -19, -13, -12}) {
            set(3, 0, dz, wheel);
            set(6, 0, dz, wheel);
        }
        set(3, 1, -11, BunkerBlocks.BUNKER_LAMP.get().defaultBlockState());
        set(6, 1, -11, BunkerBlocks.BUNKER_LAMP.get().defaultBlockState());
        for (int dz = -20; dz <= -15; dz++) set(3, 2, dz, ModBlocks.HAZARD_BLOCK.get().defaultBlockState());
    }

    private static void cast() {
        AABB area = new AABB(vx - 30, vy - 5, vz - 30, vx + 30, vy + 20, vz + 80);
        for (Mob m : level.getEntitiesOfClass(Mob.class, area)) m.discard();
        team.clear();
        paths.clear();
        // four officers in a column by the truck
        for (int i = 0; i < 4; i++) {
            SwatEntity s = ModBlocks.SWAT.get().create(level);
            s.scripted = true;
            s.setNoAi(true);
            s.setInvulnerable(true);
            s.setSilent(true);
            double sx = -0.5 + (i % 2 == 0 ? -0.45 : 0.45), sz = -6 - 1.6 * i;
            s.moveTo(vx + sx, vy, vz + sz, 0, 0);
            level.addFreshEntity(s);
            team.add(s);
            Path path = new Path().at(0, vx + sx, vz + sz);
            // up the street in a column, then stack on the wall south of the target door
            path.walk(WALK + i * 4, vx + sx, vz + 30 - 1.6 * i, 0.13);
            double stackZ = 36.2 - 1.05 * i;
            path.walk(0, vx + 2.3, vz + stackZ, 0.11);
            paths.add(path);
        }
        // the entry: two go in, two hold the door
        Path p0 = paths.get(0), p1 = paths.get(1), p2 = paths.get(2), p3 = paths.get(3);
        p0.walk(ENTRY, vx + 3.5, vz + 37.5, 0.16).walk(0, vx + 4.8, vz + 36.1, 0.14);
        p1.walk(ENTRY + 6, vx + 3.5, vz + 37.5, 0.16).walk(0, vx + 4.8, vz + 38.9, 0.14);
        p2.walk(ENTRY + 2, vx + 2.1, vz + 38.9, 0.2);
        p3.walk(ENTRY + 4, vx + 2.0, vz + 35.6, 0.1);
        // out and away down the street, with the house going up behind them
        p0.walk(EXIT, vx + 3.5, vz + 37.5, 0.13).walk(0, vx + 0.6, vz + 33.5, 0.13).walk(0, vx + 0.6, vz - 14, 0.13);
        p1.walk(EXIT + 8, vx + 3.5, vz + 37.5, 0.13).walk(0, vx - 0.6, vz + 33.0, 0.13).walk(0, vx - 0.6, vz - 13, 0.13);
        p2.walk(EXIT + 2, vx + 1.4, vz + 31.5, 0.13).walk(0, vx + 1.4, vz - 12, 0.13);
        p3.walk(EXIT + 4, vx - 1.4, vz + 31.0, 0.13).walk(0, vx - 1.4, vz - 11, 0.13);
        face(0, 7.5, 36);
        face(1, 7.5, 39);
        face(2, 3, 40);
        face(3, 3, 35);
        // the bad guys
        pa = pillager(7.5, 35.9);
        pb = pillager(7.6, 38.7);
        pillagerA = pa.getId();
        pillagerB = pb.getId();
        // villagers peeking out of their doorways
        villager(-4.5, 9.5);
        villager(-4.4, 27.5);
        log("team paths: leader stacks at {}", (int) p0.keys.get(2)[0]);
    }

    private static Pillager pillager(double dx, double dz) {
        Pillager p = EntityType.PILLAGER.create(level);
        p.moveTo(vx + dx, vy, vz + dz, 90, 0);
        p.setNoAi(true);
        p.setPersistenceRequired();
        p.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.CROSSBOW));
        level.addFreshEntity(p);
        return p;
    }

    private static void villager(double dx, double dz) {
        Villager v = EntityType.VILLAGER.create(level);
        v.moveTo(vx + dx, vy, vz + dz, -90, 0);
        v.setNoAi(true);
        v.setPersistenceRequired();
        level.addFreshEntity(v);
    }

    /** Officer positions at a script tick (used by the director to frame its shots). */
    public static Vec3 officer(int i, double t) {
        if (i >= paths.size()) return p(0, 0, 0);
        double[] q = paths.get(i).pos(t);
        return new Vec3(q[0], vy, q[1]);
    }

    public static LivingEntity pillagerEntity(boolean a) {
        return a ? pa : pb;
    }
}
