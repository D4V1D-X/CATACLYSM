package com.d4v1dx.cataclysm.strike;

import com.d4v1dx.cataclysm.config.CataclysmConfig;
import com.d4v1dx.cataclysm.network.CataclysmNetwork;
import com.d4v1dx.cataclysm.network.StrikePacket;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;
import net.minecraftforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.UUID;

/** Server-side queue of incoming strikes called in with the Strike Designator. */
public final class StrikeManager {
    private record Strike(int id, UUID owner, ResourceKey<Level> dim, BlockPos pos, float power, long impactTick) {
    }

    private static final List<Strike> ACTIVE = new ArrayList<>();
    private static int nextId = 1;

    private StrikeManager() {
    }

    public static boolean schedule(ServerPlayer player, ServerLevel level, BlockPos target, float power) {
        int max = CataclysmConfig.getI(CataclysmConfig.COMMON.strikeMaxActive);
        long mine = ACTIVE.stream().filter(s -> s.owner.equals(player.getUUID())).count();
        if (mine >= max) {
            player.displayClientMessage(Component.literal("Too many strikes inbound").withStyle(ChatFormatting.RED), true);
            return false;
        }
        int ticks = CataclysmConfig.getI(CataclysmConfig.COMMON.strikeCountdownSeconds) * 20;
        Strike s = new Strike(nextId++, player.getUUID(), level.dimension(), target.immutable(), power, level.getGameTime() + ticks);
        ACTIVE.add(s);
        player.displayClientMessage(Component.literal("Strike confirmed at " + target.getX() + " " + target.getY() + " " + target.getZ())
                .withStyle(ChatFormatting.GOLD), true);
        // the caller gets the countdown HUD; everyone nearby gets the incoming whistle and the falling round
        CataclysmNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> player), new StrikePacket(s.id, target.asLong(), power, ticks, true));
        double range = CataclysmConfig.getI(CataclysmConfig.COMMON.effectRange);
        for (ServerPlayer other : level.players()) {
            if (other != player && other.blockPosition().distSqr(target) < range * range) {
                CataclysmNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> other), new StrikePacket(s.id, target.asLong(), power, ticks, false));
            }
        }
        return true;
    }

    /** Strike without a designating player (self test, other mods). Nearby players still get the arrival effects. */
    public static void scheduleInternal(ServerLevel level, BlockPos target, float power, int ticks, ServerPlayer owner) {
        Strike s = new Strike(nextId++, owner != null ? owner.getUUID() : new UUID(0, 0), level.dimension(), target.immutable(), power, level.getGameTime() + ticks);
        ACTIVE.add(s);
        for (ServerPlayer other : level.players()) {
            CataclysmNetwork.CHANNEL.send(PacketDistributor.PLAYER.with(() -> other), new StrikePacket(s.id, target.asLong(), power, ticks, other == owner));
        }
    }

    public static void tick(ServerLevel level) {
        if (ACTIVE.isEmpty()) return;
        long now = level.getGameTime();
        Iterator<Strike> it = ACTIVE.iterator();
        List<Strike> due = new ArrayList<>();
        while (it.hasNext()) {
            Strike s = it.next();
            if (s.dim == level.dimension() && s.impactTick <= now) {
                it.remove();
                due.add(s);
            }
        }
        for (Strike s : due) {
            if (!level.isLoaded(s.pos)) continue;
            level.explode(null, s.pos.getX() + 0.5, s.pos.getY() + 1.0, s.pos.getZ() + 0.5, s.power, false, Level.ExplosionInteraction.TNT);
        }
    }

    public static void clear() {
        ACTIVE.clear();
    }

    public static int active() {
        return ACTIVE.size();
    }
}
