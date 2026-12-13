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
    private static BlockPos base, gen, cent, reactor, battery, hot, vault, slide, hatch;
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
        for (BlockPos d : new BlockPos[]{vault, slide, hatch})
            if (l.getBlockEntity(d) instanceof com.d4v1dx.cataclysm.door.AnimatedDoorBlockEntity be) be.setOpen(true);
        log("built at {}", base);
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
        ok = u235 > 0 && u238 > 0 && stored > 10_000 && reactorStanding && meltedDown && fallout > 1f && recipesOk && oresOk && vaultOk && slideOk && hatchOk;
        log("{}", ok ? "OK" : "FAIL");
    }
}
