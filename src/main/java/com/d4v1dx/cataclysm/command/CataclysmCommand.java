package com.d4v1dx.cataclysm.command;

import com.d4v1dx.cataclysm.destruction.BlockDamageManager;
import com.d4v1dx.cataclysm.destruction.DestructionScheduler;
import com.d4v1dx.cataclysm.fire.FireManager;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.BoolArgumentType;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.context.CommandContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.coordinates.Vec3Argument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * {@code /cataclysm detonate <pos> <power> [fire]} - test explosions of any size.
 * {@code /cataclysm repair <radius>} - clear crack damage around you.
 * {@code /cataclysm stats} - simulation statistics for this dimension.
 */
public final class CataclysmCommand {
    private CataclysmCommand() {
    }

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("cataclysm")
                .requires(s -> s.hasPermission(2))
                .then(Commands.literal("detonate")
                        .then(Commands.argument("pos", Vec3Argument.vec3())
                                .then(Commands.argument("power", FloatArgumentType.floatArg(0.5f, 64f))
                                        .executes(ctx -> detonate(ctx, false))
                                        .then(Commands.argument("fire", BoolArgumentType.bool())
                                                .executes(ctx -> detonate(ctx, BoolArgumentType.getBool(ctx, "fire")))))))
                .then(Commands.literal("repair")
                        .then(Commands.argument("radius", IntegerArgumentType.integer(1, 256))
                                .executes(CataclysmCommand::repair)))
                .then(Commands.literal("stats").executes(CataclysmCommand::stats)));
    }

    private static int detonate(CommandContext<CommandSourceStack> ctx, boolean fire) {
        Vec3 pos = Vec3Argument.getVec3(ctx, "pos");
        float power = FloatArgumentType.getFloat(ctx, "power");
        ServerLevel level = ctx.getSource().getLevel();
        level.explode(null, pos.x, pos.y, pos.z, power, fire, Level.ExplosionInteraction.TNT);
        ctx.getSource().sendSuccess(() -> Component.literal("CATACLYSM: detonated power " + power), true);
        return 1;
    }

    private static int repair(CommandContext<CommandSourceStack> ctx) {
        int radius = IntegerArgumentType.getInteger(ctx, "radius");
        ServerLevel level = ctx.getSource().getLevel();
        BlockDamageManager.get(level).clearArea(level, BlockPos.containing(ctx.getSource().getPosition()), radius);
        ctx.getSource().sendSuccess(() -> Component.literal("CATACLYSM: cleared crack damage within " + radius + " blocks"), true);
        return 1;
    }

    private static int stats(CommandContext<CommandSourceStack> ctx) {
        ServerLevel level = ctx.getSource().getLevel();
        int damaged = BlockDamageManager.get(level).size();
        int queued = DestructionScheduler.pending(level);
        int fires = FireManager.tracked(level);
        ctx.getSource().sendSuccess(() -> Component.literal("CATACLYSM: " + damaged + " cracked blocks, " + queued
                + " queued block operations, " + fires + " tracked explosion fires"), false);
        return 1;
    }
}
