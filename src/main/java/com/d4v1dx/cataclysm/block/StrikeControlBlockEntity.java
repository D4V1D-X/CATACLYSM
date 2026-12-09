package com.d4v1dx.cataclysm.block;

import com.d4v1dx.cataclysm.config.CataclysmConfig;
import com.d4v1dx.cataclysm.item.MissileItem;
import com.d4v1dx.cataclysm.menu.StrikeControlMenu;
import com.d4v1dx.cataclysm.registry.ModBlocks;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/** The Strike Control's state: linked launchers, single/salvo mode and the target. */
public class StrikeControlBlockEntity extends BlockEntity implements MenuProvider {
    public static final int MAX_LINKS = 24;
    /** status of a linked launcher */
    public static final int OK = 0, NO_CONTACT = 1;

    private final List<BlockPos> links = new ArrayList<>();
    public boolean salvo, hasTarget;
    public int targetX, targetZ;

    public StrikeControlBlockEntity(BlockPos pos, BlockState state) {
        super(ModBlocks.STRIKE_CONTROL_BE.get(), pos, state);
    }

    public List<BlockPos> links() {
        return links;
    }

    public enum LinkResult {ADDED, ALREADY, FULL, NOT_A_LAUNCHER}

    public LinkResult link(BlockPos launcher) {
        if (level == null || !(level.getBlockEntity(launcher) instanceof MissileLauncherBlockEntity)) return LinkResult.NOT_A_LAUNCHER;
        if (links.contains(launcher)) return LinkResult.ALREADY;
        if (links.size() >= MAX_LINKS) return LinkResult.FULL;
        links.add(launcher.immutable());
        setChanged();
        return LinkResult.ADDED;
    }

    public void unlink(int i) {
        if (i >= 0 && i < links.size()) {
            links.remove(i);
            setChanged();
        }
    }

    public void setTarget(int x, int z) {
        hasTarget = true;
        targetX = x;
        targetZ = z;
        setChanged();
    }

    public void setSalvo(boolean s) {
        salvo = s;
        setChanged();
    }

    @Nullable
    private MissileLauncherBlockEntity launcher(BlockPos p) {
        if (!(level instanceof ServerLevel sl) || !sl.isLoaded(p)) return null;
        return sl.getBlockEntity(p) instanceof MissileLauncherBlockEntity be ? be : null;
    }

    /** Drops links to launchers that have been broken (only where the chunk is loaded and we can tell). */
    private void prune() {
        if (!(level instanceof ServerLevel sl)) return;
        if (links.removeIf(p -> sl.isLoaded(p) && !(sl.getBlockEntity(p) instanceof MissileLauncherBlockEntity))) setChanged();
    }

    // ------------------------------------------------------------------ state for the screen

    /** One linked launcher as the screen shows it. */
    public record Entry(BlockPos pos, int status, int kind, boolean pad) {
    }

    /** Everything the screen shows, read and written the same way on both sides. */
    public static final class State {
        public boolean salvo, hasTarget;
        public int targetX, targetZ, range;
        public final List<Entry> entries = new ArrayList<>();

        public void read(FriendlyByteBuf b) {
            salvo = b.readBoolean();
            hasTarget = b.readBoolean();
            targetX = b.readInt();
            targetZ = b.readInt();
            range = b.readVarInt();
            entries.clear();
            int n = b.readVarInt();
            for (int i = 0; i < n; i++) entries.add(new Entry(b.readBlockPos(), b.readByte(), b.readVarInt() - 1, b.readBoolean()));
        }
    }

    public void writeState(FriendlyByteBuf b) {
        prune();
        b.writeBoolean(salvo);
        b.writeBoolean(hasTarget);
        b.writeInt(targetX);
        b.writeInt(targetZ);
        b.writeVarInt(CataclysmConfig.getI(CataclysmConfig.COMMON.missileMaxRange));
        b.writeVarInt(links.size());
        for (BlockPos p : links) {
            MissileLauncherBlockEntity be = launcher(p);
            int kind = be != null && be.missile().getItem() instanceof MissileItem mi ? mi.kind : -1;
            b.writeBlockPos(p);
            b.writeByte(be == null ? NO_CONTACT : OK);
            b.writeVarInt(kind + 1);
            b.writeBoolean(be != null ? be.isPad() : level != null && level.getBlockState(p).getBlock() instanceof LaunchPadBlock);
        }
    }

    // ------------------------------------------------------------------ firing

    /**
     * Impact points for a salvo of {@code n} missiles: one on the target, the rest spread evenly on a ring around it so
     * the salvo blankets an area instead of stacking craters.
     */
    public static int[][] salvoPattern(int tx, int tz, int n, int spacing) {
        int[][] out = new int[n][2];
        for (int i = 0; i < n; i++) {
            if (i == 0) {
                out[i] = new int[]{tx, tz};
                continue;
            }
            int ring = n <= 7 ? 1 : (i <= 6 ? 1 : 2);
            int inRing = ring == 1 ? Math.min(n - 1, 6) : n - 7;
            int k = ring == 1 ? i - 1 : i - 7;
            double a = k * Math.PI * 2 / inRing + (ring == 2 ? Math.PI / inRing : 0);
            double r = spacing * ring;
            out[i] = new int[]{tx + (int) Math.round(Math.cos(a) * r), tz + (int) Math.round(Math.sin(a) * r)};
        }
        return out;
    }

    /**
     * Impact points for a salvo, in the order of {@code kinds}. Missiles of one sort share the target and the ring
     * around it; when nukes and conventional missiles are mixed, the nukes take the middle and the conventional ones
     * land on a ring just outside the biggest nuclear blast instead of disappearing inside it.
     */
    public static int[][] aimPoints(int tx, int tz, int[] kinds) {
        int n = kinds.length;
        int[][] out = new int[n][];
        if (n == 1) {
            out[0] = new int[]{tx, tz};
            return out;
        }
        List<Integer> nukes = new ArrayList<>(), others = new ArrayList<>();
        int minAll = Integer.MAX_VALUE, minNuke = Integer.MAX_VALUE, maxNuke = 0;
        for (int i = 0; i < n; i++) {
            int r = MissileItem.blastRadius(kinds[i]);
            minAll = Math.min(minAll, r);
            if (MissileItem.nuclear(kinds[i])) {
                nukes.add(i);
                minNuke = Math.min(minNuke, r);
                maxNuke = Math.max(maxNuke, r);
            } else others.add(i);
        }
        if (nukes.isEmpty() || others.isEmpty()) {
            int[][] p = salvoPattern(tx, tz, n, salvoSpacing(minAll));
            System.arraycopy(p, 0, out, 0, n);
            return out;
        }
        int sp = salvoSpacing(minNuke);
        int[][] np = salvoPattern(tx, tz, nukes.size(), sp);
        for (int k = 0; k < nukes.size(); k++) out[nukes.get(k)] = np[k];
        int ring = (int) (maxNuke * 1.15) + 8 + (nukes.size() > 1 ? sp * (nukes.size() > 7 ? 2 : 1) : 0);
        for (int k = 0; k < others.size(); k++) {
            double a = k * Math.PI * 2 / others.size() + Math.PI / 4;
            out[others.get(k)] = new int[]{tx + (int) Math.round(Math.cos(a) * ring), tz + (int) Math.round(Math.sin(a) * ring)};
        }
        return out;
    }

    /** Spacing between salvo impacts: a bit less than the blast radius of the smallest warhead in it. */
    public static int salvoSpacing(int smallestBlast) {
        return Math.max(8, Math.min(60, (int) (smallestBlast * 0.75)));
    }

    /** Fires the selected launchers (server). Returns the message for the operator. */
    public Component fire(@Nullable Player p, int[] selection) {
        if (!(level instanceof ServerLevel sl)) return Component.empty();
        if (!hasTarget) return Component.literal("Set a target on the map first").withStyle(ChatFormatting.RED);
        List<MissileLauncherBlockEntity> ready = new ArrayList<>();
        List<Integer> kinds = new ArrayList<>();
        int noContact = 0, empty = 0;
        for (int idx : selection) {
            if (idx < 0 || idx >= links.size()) continue;
            if (!salvo && !ready.isEmpty()) break;
            MissileLauncherBlockEntity be = launcher(links.get(idx));
            if (be == null) {
                noContact++;
                continue;
            }
            if (!(be.missile().getItem() instanceof MissileItem mi)) {
                empty++;
                continue;
            }
            ready.add(be);
            kinds.add(mi.kind);
        }
        if (ready.isEmpty()) {
            sl.playSound(null, worldPosition, SoundEvents.DISPENSER_FAIL, SoundSource.BLOCKS, 1f, 0.8f);
            return Component.literal(noContact > 0 ? "No contact with the launcher (its chunk is not loaded)" : empty > 0 ? "No missile loaded" : "Pick a launcher first")
                    .withStyle(ChatFormatting.RED);
        }
        int[][] aim = aimPoints(targetX, targetZ, kinds.stream().mapToInt(Integer::intValue).toArray());
        int fired = 0;
        Component lastErr = null;
        for (int i = 0; i < ready.size(); i++) {
            MissileLauncherBlockEntity be = ready.get(i);
            Component err = be.setTarget(aim[i][0], aim[i][1]);
            if (err != null) {
                lastErr = err;
                continue;
            }
            BlockPos lp = be.getBlockPos();
            int delay = fired * 12; // a ripple of launches, not all on one tick
            if (delay == 0) be.launch(null);
            else com.d4v1dx.cataclysm.destruction.ServerTasks.schedule(sl, delay, l -> {
                if (l.getBlockEntity(lp) instanceof MissileLauncherBlockEntity b) b.launch(null);
            });
            fired++;
        }
        if (fired == 0) return lastErr != null ? lastErr : Component.literal("Nothing could be launched").withStyle(ChatFormatting.RED);
        sl.playSound(null, worldPosition, SoundEvents.NOTE_BLOCK_BIT.value(), SoundSource.BLOCKS, 1f, 0.5f);
        String what = fired == 1 ? "Missile away" : "Salvo away: " + fired + " missiles";
        String extra = (noContact > 0 ? ", " + noContact + " out of contact" : "") + (empty > 0 ? ", " + empty + " empty" : "")
                + (lastErr != null ? ", some out of range" : "");
        return Component.literal(what + " -> " + targetX + ", " + targetZ + extra).withStyle(ChatFormatting.GOLD);
    }

    // ------------------------------------------------------------------ menu

    public void open(ServerPlayer sp) {
        StrikeControlBlock.openMenu(sp, this);
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.cataclysmx.strike_control");
    }

    @Nullable
    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inv, Player player) {
        return new StrikeControlMenu(id, inv, this);
    }

    public boolean stillValid(Player p) {
        return level != null && level.getBlockEntity(worldPosition) == this
                && p.distanceToSqr(worldPosition.getX() + 0.5, worldPosition.getY() + 0.5, worldPosition.getZ() + 0.5) < 64;
    }

    // ------------------------------------------------------------------ save

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        long[] l = new long[links.size()];
        for (int i = 0; i < l.length; i++) l[i] = links.get(i).asLong();
        tag.putLongArray("Links", l);
        tag.putBoolean("Salvo", salvo);
        tag.putBoolean("HasTarget", hasTarget);
        tag.putInt("TargetX", targetX);
        tag.putInt("TargetZ", targetZ);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        links.clear();
        for (long v : tag.getLongArray("Links")) links.add(BlockPos.of(v));
        salvo = tag.getBoolean("Salvo");
        hasTarget = tag.getBoolean("HasTarget");
        targetX = tag.getInt("TargetX");
        targetZ = tag.getInt("TargetZ");
    }
}
