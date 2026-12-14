package com.d4v1dx.cataclysm.selftest;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.machine.BatteryBlockEntity;
import com.d4v1dx.cataclysm.machine.CentrifugeBlockEntity;
import com.d4v1dx.cataclysm.machine.GeneratorBlockEntity;
import com.d4v1dx.cataclysm.machine.ReactorBlockEntity;
import com.d4v1dx.cataclysm.nuclear.RadiationManager;
import com.d4v1dx.cataclysm.registry.NuclearRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The nuclear chain end to end on a platform in the sky: a combustion generator feeds a gas centrifuge over power
 * cables and the centrifuge must split uranium into U-235 and U-238; a water-cooled reactor must charge a battery
 * without melting down; a dry reactor with its rods pulled must melt down and leave the land radioactive. Recipes and
 * ore generation must be loaded.
 */
final class NuclearSelfTest {
    private static BlockPos base, gen, cent, cent2, reactor, battery, hot, vault, slide, hatch, big;
    static boolean ok = true;

    private NuclearSelfTest() {
    }

    private static void log(String msg, Object... args) {
        CataclysmMod.LOGGER.info("[cataclysmx selftest] nuclear: " + msg, args);
    }

    private static void set(ServerLevel l, BlockPos p, BlockState s) {
        l.setBlock(p, s, Block.UPDATE_ALL);
    }

    static void build(ServerLevel l, BlockPos origin) {
        base = origin.offset(60, 40, 60);
        for (int cx = (base.getX() - 8) >> 4; cx <= (base.getX() + 72) >> 4; cx++)
            for (int cz = (base.getZ() - 8) >> 4; cz <= (base.getZ() + 8) >> 4; cz++) l.setChunkForced(cx, cz, true);
        for (int x = -2; x <= 16; x++) for (int z = -4; z <= 4; z++) set(l, base.offset(x, -1, z), Blocks.STONE.defaultBlockState());
        // generator -> 3 cables -> centrifuge
        gen = base;
        set(l, gen, NuclearRegistry.COMBUSTION_GENERATOR.get().defaultBlockState());
        for (int i = 1; i <= 3; i++) set(l, base.offset(i, 0, 0), NuclearRegistry.POWER_CABLE.get().defaultBlockState());
        cent = base.offset(4, 0, 0);
        set(l, cent, NuclearRegistry.CENTRIFUGE.get().defaultBlockState());
        if (l.getBlockEntity(gen) instanceof GeneratorBlockEntity g) g.items.setItem(0, new ItemStack(Items.COAL, 32));
        if (l.getBlockEntity(cent) instanceof CentrifugeBlockEntity c) c.items.setItem(0, new ItemStack(NuclearRegistry.URANIUM_INGOT.get(), 8));
        // a second centrifuge, charged directly (tells the machine apart from the wiring)
        cent2 = base.offset(4, 0, -3);
        set(l, cent2, NuclearRegistry.CENTRIFUGE.get().defaultBlockState());
        if (l.getBlockEntity(cent2) instanceof CentrifugeBlockEntity c) {
            c.items.setItem(0, new ItemStack(NuclearRegistry.DEPLETED_FUEL_ROD.get(), 2));
            c.energy.set(40_000);
        }
        // water-cooled reactor, battery on top
        reactor = base.offset(12, 0, 0);
        for (int x = -2; x <= 2; x++) for (int z = -2; z <= 2; z++) for (int y = 0; y <= 1; y++)
            if (Math.abs(x) == 2 || Math.abs(z) == 2) set(l, reactor.offset(x, y, z), Blocks.GLASS.defaultBlockState());
        for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) set(l, reactor.offset(x, 0, z), Blocks.WATER.defaultBlockState());
        set(l, reactor, NuclearRegistry.NUCLEAR_REACTOR.get().defaultBlockState());
        battery = reactor.above();
        set(l, battery, NuclearRegistry.BATTERY_BOX.get().defaultBlockState());
        if (l.getBlockEntity(reactor) instanceof ReactorBlockEntity r) {
            for (int i = 0; i < 4; i++) r.items.setItem(i, new ItemStack(NuclearRegistry.URANIUM_FUEL_ROD.get()));
            r.moveRods(-5); // half way out
        }
        // the one that melts: no water, rods fully out
        hot = base.offset(64, 0, 0);
        set(l, hot.below(), Blocks.STONE.defaultBlockState());
        set(l, hot, NuclearRegistry.NUCLEAR_REACTOR.get().defaultBlockState());
        if (l.getBlockEntity(hot) instanceof ReactorBlockEntity r) {
            for (int i = 0; i < 4; i++) r.items.setItem(i, new ItemStack(NuclearRegistry.URANIUM_FUEL_ROD.get()));
            r.moveRods(-10);
        }
        // the three animated doors, opened straight away
        vault = base.offset(4, 0, 8);
        slide = base.offset(12, 0, 8);
        hatch = base.offset(4, 0, -8);
        for (int x = -4; x <= 16; x++) for (int z = 5; z <= 10; z++) set(l, base.offset(x, -1, z), Blocks.STONE.defaultBlockState());
        for (int x = -2; x <= 10; x++) for (int z = -10; z <= -5; z++) set(l, base.offset(x, -1, z), Blocks.AIR.defaultBlockState());
        set(l, hatch.below(), Blocks.AIR.defaultBlockState());
        ((com.d4v1dx.cataclysm.door.AnimatedDoorBlock) NuclearRegistry.VAULT_DOOR.get()).build(l, vault, net.minecraft.core.Direction.SOUTH, true);
        ((com.d4v1dx.cataclysm.door.AnimatedDoorBlock) NuclearRegistry.SLIDING_BLAST_DOOR.get()).build(l, slide, net.minecraft.core.Direction.SOUTH, true);
        ((com.d4v1dx.cataclysm.door.AnimatedDoorBlock) NuclearRegistry.BUNKER_HATCH.get()).build(l, hatch, net.minecraft.core.Direction.SOUTH, true);
        buildLarge(l);
        log("built at {}", base);
    }

    /**
     * The large reactor: a 5x5x5 vessel (glass on the side facing the camera), nine fuel assemblies across the middle
     * of the flooded core, the controller in the middle of the west wall loaded with nine fuel rods, rods 40% in.
     */
    private static void buildLarge(ServerLevel l) {
        big = base.offset(26, 0, -30); // well clear of the dry reactor that melts down
        BlockPos c = big.above(2);
        for (int cx = (c.getX() - 8) >> 4; cx <= (c.getX() + 8) >> 4; cx++)
            for (int cz = (c.getZ() - 14) >> 4; cz <= (c.getZ() + 8) >> 4; cz++) l.setChunkForced(cx, cz, true);
        for (int x = -4; x <= 4; x++) for (int z = -12; z <= 4; z++) {
            set(l, c.offset(x, -3, z), Blocks.STONE.defaultBlockState());
            for (int y = -2; y <= 4; y++) set(l, c.offset(x, y, z), Blocks.AIR.defaultBlockState());
        }
        BlockState casing = NuclearRegistry.REACTOR_CASING.get().defaultBlockState(), glass = NuclearRegistry.REACTOR_GLASS.get().defaultBlockState();
        for (int x = -2; x <= 2; x++) for (int y = -2; y <= 2; y++) for (int z = -2; z <= 2; z++) {
            int edge = (Math.abs(x) == 2 ? 1 : 0) + (Math.abs(y) == 2 ? 1 : 0) + (Math.abs(z) == 2 ? 1 : 0);
            BlockPos p = c.offset(x, y, z);
            if (edge >= 2) set(l, p, casing);
            else if (edge == 1) set(l, p, z == -2 || y == 2 ? glass : casing); // north wall and roof are glass
            else if (y == 0) set(l, p, NuclearRegistry.FUEL_ASSEMBLY.get().defaultBlockState()
                    .setValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED, true));
            else set(l, p, Blocks.WATER.defaultBlockState());
        }
        BlockPos ctrl = c.offset(-2, 0, 0);
        set(l, ctrl, NuclearRegistry.LARGE_REACTOR.get().defaultBlockState()
                .setValue(com.d4v1dx.cataclysm.machine.MachineBlock.FACING, net.minecraft.core.Direction.WEST));
        if (l.getBlockEntity(ctrl) instanceof ReactorBlockEntity r) {
            for (int i = 0; i < 9; i++) r.items.setItem(i, new ItemStack(NuclearRegistry.URANIUM_FUEL_ROD.get()));
            r.moveRods(-4); // 6 of 10 in: settles near a quarter heat, ~1600 FE/t
        }
        big = ctrl;
        log("large reactor built, controller at {}", ctrl);
    }

    /** Where to stand to see the large reactor glowing through its glass wall and roof. */
    static net.minecraft.world.phys.Vec3[] reactorView() {
        BlockPos c = big.offset(2, 0, 0);
        return new net.minecraft.world.phys.Vec3[]{new net.minecraft.world.phys.Vec3(c.getX() + 0.5, c.getY() + 5.5, c.getZ() - 8.5),
                new net.minecraft.world.phys.Vec3(c.getX() + 0.5, c.getY() + 0.5, c.getZ() + 0.5)};
    }

    /** Door showcase: where to stand to watch door i open, and the spot to look at. */
    static net.minecraft.world.phys.Vec3[] view(int i) {
        BlockPos d = i == 0 ? vault : i == 1 ? slide : hatch;
        return switch (i) {
            case 0 -> new net.minecraft.world.phys.Vec3[]{new net.minecraft.world.phys.Vec3(d.getX() - 1.0, d.getY() + 2.6, d.getZ() + 11.5),
                    new net.minecraft.world.phys.Vec3(d.getX() - 1.0, d.getY() + 2.5, d.getZ() + 1.0)};
            case 1 -> new net.minecraft.world.phys.Vec3[]{new net.minecraft.world.phys.Vec3(d.getX() + 0.5, d.getY() + 2.0, d.getZ() + 9.5),
                    new net.minecraft.world.phys.Vec3(d.getX() + 0.5, d.getY() + 2.0, d.getZ() + 0.5)};
            default -> new net.minecraft.world.phys.Vec3[]{new net.minecraft.world.phys.Vec3(d.getX() + 0.5, d.getY() + 4.2, d.getZ() + 5.0),
                    new net.minecraft.world.phys.Vec3(d.getX() + 0.5, d.getY() + 0.5, d.getZ() + 0.5)};
        };
    }

    static void open(ServerLevel l, int i) {
        BlockPos d = i == 0 ? vault : i == 1 ? slide : hatch;
        if (l.getBlockEntity(d) instanceof com.d4v1dx.cataclysm.door.AnimatedDoorBlockEntity be) be.setOpen(true);
        log("opening door {}", i);
    }

    private static boolean passable(ServerLevel l, BlockPos p) {
        return l.getBlockState(p).getCollisionShape(l, p).isEmpty();
    }

    static void verify(ServerLevel l) {
        int u235 = 0, u238 = 0;
        if (l.getBlockEntity(cent) instanceof CentrifugeBlockEntity c) {
            for (int i = 1; i < 5; i++) {
                ItemStack s = c.items.getItem(i);
                if (s.is(NuclearRegistry.U235_NUGGET.get())) u235 += s.getCount();
                if (s.is(NuclearRegistry.U238_NUGGET.get())) u238 += s.getCount();
            }
        }
        StringBuilder chain = new StringBuilder();
        for (int i = 0; i <= 4; i++) {
            if (l.getBlockEntity(base.offset(i, 0, 0)) instanceof com.d4v1dx.cataclysm.machine.MachineBlockEntity m)
                chain.append(m.kind).append('=').append(m.energy.getEnergyStored()).append(' ');
            else chain.append(l.getBlockState(base.offset(i, 0, 0)).getBlock()).append("(no BE) ");
        }
        int fuelLeft = l.getBlockEntity(gen) instanceof GeneratorBlockEntity g ? g.items.getItem(0).getCount() : -1;
        int inLeft = l.getBlockEntity(cent) instanceof CentrifugeBlockEntity c ? c.items.getItem(0).getCount() : -1;
        int pu = 0;
        if (l.getBlockEntity(cent2) instanceof CentrifugeBlockEntity c)
            for (int i = 1; i < 5; i++) if (c.items.getItem(i).is(NuclearRegistry.PLUTONIUM_NUGGET.get())) pu += c.items.getItem(i).getCount();
        log("power chain: {}| coal left {} | uranium left {} | direct centrifuge made {} plutonium", chain, fuelLeft, inLeft, pu);
        int stored = l.getBlockEntity(battery) instanceof BatteryBlockEntity b ? b.energy.getEnergyStored() : -1;
        boolean reactorStanding = l.getBlockState(reactor).is(NuclearRegistry.NUCLEAR_REACTOR.get());
        boolean meltedDown = !l.getBlockState(hot).is(NuclearRegistry.NUCLEAR_REACTOR.get());
        float fallout = RadiationManager.landRate(l, hot);
        var recipes = l.getRecipeManager();
        boolean recipesOk = recipes.byKey(CataclysmMod.id("nuclear_missile")).isPresent() && recipes.byKey(CataclysmMod.id("implosion_assembly")).isPresent()
                && recipes.byKey(CataclysmMod.id("uranium_ingot_from_raw_from_smelting")).isPresent() && recipes.byKey(CataclysmMod.id("centrifuge")).isPresent();
        boolean oresOk = l.registryAccess().registryOrThrow(Registries.PLACED_FEATURE).containsKey(new ResourceLocation(CataclysmMod.MODID, "ore_uranium"));
        // doors: the doorway is clear, the frame is not
        boolean vaultOk = passable(l, vault.above(2)) && !passable(l, vault.above(4)) && !passable(l, vault.east(2));
        boolean slideOk = passable(l, slide.above()) && passable(l, slide.east(2).above(3));
        boolean hatchOk = passable(l, hatch) && passable(l, hatch.north());
        log("doors open: vault {} sliding {} hatch {}", vaultOk, slideOk, hatchOk);
        log("centrifuge made {} U-235 and {} U-238 nuggets; battery {} FE; cooled reactor standing {}; dry reactor melted {}; fallout {} RAD/s; recipes {}; ores {}",
                u235, u238, stored, reactorStanding, meltedDown, String.format("%.1f", fallout), recipesOk, oresOk);
        boolean bigOk = false;
        if (l.getBlockEntity(big) instanceof com.d4v1dx.cataclysm.machine.LargeReactorBlockEntity lr) {
            int lit = 0;
            BlockPos c = big.offset(2, 0, 0);
            for (int x = -1; x <= 1; x++) for (int z = -1; z <= 1; z++) {
                BlockState a = l.getBlockState(c.offset(x, 0, z));
                if (a.is(NuclearRegistry.FUEL_ASSEMBLY.get()) && a.getValue(com.d4v1dx.cataclysm.machine.FuelAssemblyBlock.ACTIVE)) lit++;
            }
            log("large reactor: {} | problem '{}' | assemblies lit {} | glowing {}", lr.status().getString(), lr.problem(), lit,
                    l.getBlockState(big).getValue(com.d4v1dx.cataclysm.machine.MachineBlock.ACTIVE));
            bigOk = lr.power() > 0 && lit == 9 && lr.problem().isEmpty() && lr.heat() < 700f;
        } else {
            log("large reactor: controller missing (melted down?) {}", l.getBlockState(big));
        }
        log("large reactor {}", bigOk ? "OK" : "FAIL");
        ok = bigOk && u235 > 0 && u238 > 0 && pu > 0 && stored > 10_000 && reactorStanding && meltedDown && fallout > 1f && recipesOk && oresOk && vaultOk && slideOk && hatchOk;
        log("{}", ok ? "OK" : "FAIL");
    }
}
