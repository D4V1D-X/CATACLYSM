package com.d4v1dx.cataclysm.network;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;
import net.minecraftforge.network.NetworkEvent;

import java.util.function.Supplier;

/** Everything a client needs to render one explosion and its debris. */
public final class ExplosionFxPacket {
    public static final int FLAG_FIRE = 1;
    public static final int FLAG_INTERACTS = 2;
    public static final int FLAG_WATER = 4;
    public static final int FLAG_BURNING = 8;
    public static final int FLAG_ENCLOSED = 16;

    public static final byte KIND_DESTROY = 0;
    public static final byte KIND_SHATTER = 1;
    public static final byte KIND_FLATTEN = 2;
    public static final byte KIND_STRIP = 3;

    public static final int MAX_ENTRIES = 1200;

    public final double x, y, z;
    public final float power;
    public final int flags;
    public final int seed;
    public final int dustColor;
    public final int destroyedTotal;
    public final int count;
    public final long[] positions;
    public final int[] states;
    public final byte[] delays;
    public final byte[] kinds;

    public ExplosionFxPacket(double x, double y, double z, float power, int flags, int seed, int dustColor, int destroyedTotal,
                             int count, long[] positions, int[] states, byte[] delays, byte[] kinds) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.power = power;
        this.flags = flags;
        this.seed = seed;
        this.dustColor = dustColor;
        this.destroyedTotal = destroyedTotal;
        this.count = count;
        this.positions = positions;
        this.states = states;
        this.delays = delays;
        this.kinds = kinds;
    }

    public boolean has(int flag) {
        return (flags & flag) != 0;
    }

    public void encode(FriendlyByteBuf buf) {
        buf.writeDouble(x);
        buf.writeDouble(y);
        buf.writeDouble(z);
        buf.writeFloat(power);
        buf.writeVarInt(flags);
        buf.writeInt(seed);
        buf.writeInt(dustColor);
        buf.writeVarInt(destroyedTotal);
        buf.writeVarInt(count);
        for (int i = 0; i < count; i++) {
            buf.writeLong(positions[i]);
            buf.writeVarInt(states[i]);
            buf.writeByte(delays[i]);
            buf.writeByte(kinds[i]);
        }
    }

    public static ExplosionFxPacket decode(FriendlyByteBuf buf) {
        double x = buf.readDouble(), y = buf.readDouble(), z = buf.readDouble();
        float power = buf.readFloat();
        int flags = buf.readVarInt();
        int seed = buf.readInt();
        int dust = buf.readInt();
        int total = buf.readVarInt();
        int n = Math.min(buf.readVarInt(), MAX_ENTRIES);
        long[] pos = new long[n];
        int[] st = new int[n];
        byte[] dl = new byte[n];
        byte[] kd = new byte[n];
        for (int i = 0; i < n; i++) {
            pos[i] = buf.readLong();
            st[i] = buf.readVarInt();
            dl[i] = buf.readByte();
            kd[i] = buf.readByte();
        }
        return new ExplosionFxPacket(x, y, z, power, flags, seed, dust, total, n, pos, st, dl, kd);
    }

    public static void handle(ExplosionFxPacket msg, Supplier<NetworkEvent.Context> ctx) {
        DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.d4v1dx.cataclysm.client.ClientPacketHandler.onExplosion(msg));
    }

    /** Collects entries on the server, sampling evenly when there are more than the packet can hold. */
    public static final class Builder {
        private final long[] pos = new long[MAX_ENTRIES];
        private final int[] st = new int[MAX_ENTRIES];
        private final byte[] dl = new byte[MAX_ENTRIES];
        private final byte[] kd = new byte[MAX_ENTRIES];
        private int n;
        private int seen;
        private final java.util.Random random;

        public Builder(long seed) {
            this.random = new java.util.Random(seed);
        }

        /** Reservoir sampling keeps a uniform sample of every entry offered. */
        public void add(long position, int stateId, int delay, byte kind) {
            seen++;
            int slot;
            if (n < MAX_ENTRIES) {
                slot = n++;
            } else {
                int r = random.nextInt(seen);
                if (r >= MAX_ENTRIES) return;
                slot = r;
            }
            pos[slot] = position;
            st[slot] = stateId;
            dl[slot] = (byte) Math.max(0, Math.min(127, delay));
            kd[slot] = kind;
        }

        public ExplosionFxPacket build(double x, double y, double z, float power, int flags, int seed, int dustColor, int destroyedTotal) {
            return new ExplosionFxPacket(x, y, z, power, flags, seed, dustColor, destroyedTotal, n,
                    java.util.Arrays.copyOf(pos, n), java.util.Arrays.copyOf(st, n), java.util.Arrays.copyOf(dl, n), java.util.Arrays.copyOf(kd, n));
        }
    }
}
