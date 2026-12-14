package com.d4v1dx.cataclysm.machine;

import com.d4v1dx.cataclysm.registry.NuclearRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/**
 * Large pool reactor: a 5x5x5 vessel. Edges and corners are Reactor Casing, the faces casing or Reactor Glass, with this
 * controller in the middle of one face. The 3x3x3 core inside is flooded with water and holds Fuel Assemblies: each
 * assembly is one channel a fuel rod from the controller can fission in. The water cools the core; when it runs, the
 * assemblies glow and the pool lights up Cherenkov blue.
 */
public class LargeReactorBlockEntity extends ReactorBlockEntity {
    private boolean formed;
    private int assemblies, waterCells, checkTimer;
    private String problem = "";

    public LargeReactorBlockEntity(BlockPos pos, BlockState state) {
        super(NuclearRegistry.LARGE_REACTOR_BE.get(), pos, state, MachineKind.LARGE_REACTOR, 8_000_000, 20000);
    }

    /** Centre of the vessel: two blocks in from the controller, opposite the way it faces. */
    public static BlockPos centre(BlockPos controller, Direction facing) {
        return controller.relative(facing.getOpposite(), 2);
    }

    public boolean formed() {
        return formed;
    }

    public int assemblies() {
        return assemblies;
    }

    public String problem() {
        return problem;
    }

    /** Checks the vessel block by block; sets formed / assemblies / water / problem. */
    void check(Level level) {
        BlockPos pos = getBlockPos();
        Direction facing = getBlockState().getValue(MachineBlock.FACING);
        BlockPos c = centre(pos, facing);
        int asm = 0, wet = 0;
        for (int x = -2; x <= 2; x++) for (int y = -2; y <= 2; y++) for (int z = -2; z <= 2; z++) {
            BlockPos p = c.offset(x, y, z);
            BlockState s = level.getBlockState(p);
            int out = (Math.abs(x) == 2 ? 1 : 0) + (Math.abs(y) == 2 ? 1 : 0) + (Math.abs(z) == 2 ? 1 : 0);
            if (out >= 2) { // edge or corner
                if (!s.is(NuclearRegistry.REACTOR_CASING.get())) {
                    fail("Edges and corners must be Reactor Casing", p);
                    return;
                }
            } else if (out == 1) { // face
                if (p.equals(pos)) continue;
                if (!s.is(NuclearRegistry.REACTOR_CASING.get()) && !s.is(NuclearRegistry.REACTOR_GLASS.get())) {
                    fail("The walls must be Reactor Casing or Reactor Glass", p);
                    return;
                }
            } else { // core
                if (s.is(NuclearRegistry.FUEL_ASSEMBLY.get())) {
                    asm++;
                    if (s.getValue(BlockStateProperties.WATERLOGGED)) wet++;
                } else if (s.getFluidState().is(FluidTags.WATER) && s.getFluidState().isSource()) {
                    wet++;
                } else {
                    fail("The core must be flooded with water", p);
                    return;
                }
            }
        }
        if (asm == 0) {
            fail("Put Fuel Assemblies in the core", c);
            return;
        }
        formed = true;
        assemblies = asm;
        waterCells = wet;
        problem = "";
    }

    private void fail(String why, BlockPos at) {
        formed = false;
        assemblies = 0;
        waterCells = 0;
        problem = why + " (" + at.getX() + " " + at.getY() + " " + at.getZ() + ")";
    }

    @Override
    public void serverTick(Level level, BlockPos pos, BlockState state) {
        if (--checkTimer <= 0) {
            checkTimer = 20;
            check(level);
        }
        super.serverTick(level, pos, state);
    }

    @Override
    protected int rodChannels(Level level) {
        return formed ? Math.min(9, assemblies) : 0;
    }

    @Override
    protected int coolant(Level level) {
        return formed ? waterCells : 0;
    }

    @Override
    protected float coolBase(int w) {
        return 0.4f + w * 0.5f;
    }

    @Override
    protected float coolProportional(int w) {
        return 0.002f * (1f + w * 0.25f);
    }

    /** formed * 10000 + assemblies * 100 + water cells */
    @Override
    protected int statusWord(int w) {
        return (formed ? 10000 : 0) + assemblies * 100 + w;
    }

    private boolean glowing;

    @Override
    protected void afterTick(Level level, BlockPos pos, float fission) {
        boolean on = formed && fission > 0.01f;
        if (on == glowing && level.getGameTime() % 40 != 0) return;
        glowing = on;
        // light the fuel assemblies while the core fissions
        BlockPos c = centre(pos, getBlockState().getValue(MachineBlock.FACING));
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-1, -1, -1), c.offset(1, 1, 1))) {
            BlockState s = level.getBlockState(p);
            if (s.is(NuclearRegistry.FUEL_ASSEMBLY.get()) && s.getValue(FuelAssemblyBlock.ACTIVE) != on)
                level.setBlock(p, s.setValue(FuelAssemblyBlock.ACTIVE, on), 3);
        }
    }

    @Override
    protected float meltdownPower() {
        return 28f;
    }

    @Override
    protected int meltdownRadius() {
        return 200;
    }

    @Override
    protected void meltdown(ServerLevel level, BlockPos pos) {
        // the core goes up: the fuel assemblies and the water flash off before the blast
        BlockPos c = centre(pos, getBlockState().getValue(MachineBlock.FACING));
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-1, -1, -1), c.offset(1, 1, 1))) level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
        super.meltdown(level, c.immutable());
    }

    @Override
    public net.minecraft.world.phys.AABB getRenderBoundingBox() {
        return new net.minecraft.world.phys.AABB(getBlockPos()).inflate(5);
    }

    @Override
    public Component status() {
        if (!formed) return Component.literal("Not formed: " + problem).withStyle(net.minecraft.ChatFormatting.RED);
        return Component.translatable("message.cataclysmx.large_reactor", (int) heat(), rods(), (int) power(), assemblies, waterCells);
    }
}
