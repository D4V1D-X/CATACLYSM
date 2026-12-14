package com.d4v1dx.cataclysm.machine;

import com.d4v1dx.cataclysm.CataclysmMod;
import com.d4v1dx.cataclysm.item.FuelRodItem;
import com.d4v1dx.cataclysm.nuclear.RadiationManager;
import com.d4v1dx.cataclysm.registry.ModSounds;
import com.d4v1dx.cataclysm.registry.NuclearRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Research reactor. Up to four uranium fuel rods; each fissions harder with more rods beside it. The control rods
 * (0 = withdrawn, 10 = fully in) throttle it. Fission makes power (150 FE/t per rod at full) and heat; water touching
 * the reactor carries heat away. Past 70% heat the alarm sounds; at 100% the core melts down.
 */
public class ReactorBlockEntity extends MachineBlockEntity {
    public static final float MAX_HEAT = 1000f;
    protected float heat;
    protected int rods = 10;
    private int burnTimer, alarmTimer;
    protected float lastPower;

    public ReactorBlockEntity(BlockPos pos, BlockState state) {
        super(NuclearRegistry.REACTOR_BE.get(), pos, state, MachineKind.REACTOR, 1_000_000, 0, 6000);
    }

    protected ReactorBlockEntity(net.minecraft.world.level.block.entity.BlockEntityType<?> type, BlockPos pos, BlockState state, MachineKind kind, int capacity, int out) {
        super(type, pos, state, kind, capacity, 0, out);
    }

    // ---- what the large reactor changes
    /** how many fuel rods can fission at once */
    protected int rodChannels(Level level) {
        return 4;
    }

    /** cooling water: the sides touching water */
    protected int coolant(Level level) {
        return water(level);
    }

    protected float coolBase(int w) {
        return 0.4f + w * 0.35f;
    }

    protected float coolProportional(int w) {
        return 0.0015f * (1f + w * 0.5f);
    }

    /** synced as data[5] */
    protected int statusWord(int w) {
        return w;
    }

    protected void afterTick(Level level, BlockPos pos, float fission) {
    }

    protected float meltdownPower() {
        return 16f;
    }

    protected int meltdownRadius() {
        return 112;
    }

    public float heat() {
        return heat;
    }

    public int rods() {
        return rods;
    }

    public float power() {
        return lastPower;
    }

    public void moveRods(int delta) {
        rods = delta == 99 ? 10 : Math.max(0, Math.min(10, rods + delta));
        setChanged();
    }

    private int water(Level level) {
        int n = 0;
        for (Direction d : Direction.values()) if (level.getFluidState(worldPosition.relative(d)).is(FluidTags.WATER)) n++;
        return n;
    }

    @Override
    public void serverTick(Level level, BlockPos pos, BlockState state) {
        int fuel = 0, channels = rodChannels(level);
        for (int i = 0; i < items.getContainerSize(); i++) if (items.getItem(i).getItem() instanceof FuelRodItem) fuel++;
        fuel = Math.min(fuel, channels);
        float perRod = (10 - rods) / 10f * (1f + 0.25f * Math.max(0, fuel - 1));
        float fission = perRod * fuel;
        int w = coolant(level);
        heat += fission * 1.6f;
        heat -= coolBase(w) + heat * coolProportional(w);
        heat = Math.max(0f, heat);
        int power = (int) (fission * 150f);
        if (power > 0) energy.add(power);
        lastPower = power;
        push(6000);
        // burn the fuel down, one point a second at full power
        if (fission > 0 && ++burnTimer >= 20) {
            burnTimer = 0;
            for (int i = 0, burnt = 0; i < items.getContainerSize() && burnt < fuel; i++) {
                ItemStack s = items.getItem(i);
                if (!(s.getItem() instanceof FuelRodItem)) continue;
                burnt++;
                int dmg = Math.max(1, Math.round(perRod));
                if (s.getDamageValue() + dmg >= s.getMaxDamage()) items.setItem(i, new ItemStack(NuclearRegistry.DEPLETED_FUEL_ROD.get()));
                else s.setDamageValue(s.getDamageValue() + dmg);
            }
            items.setChanged();
        }
        if (heat >= MAX_HEAT * 0.7f && --alarmTimer <= 0) {
            alarmTimer = 40;
            level.playSound(null, pos, ModSounds.REACTOR_ALARM.get(), SoundSource.BLOCKS, 1.5f, 1f);
        }
        data[0] = (int) (energy.fraction() * 1000);
        data[1] = Math.min(32767, energy.getEnergyStored() / 100);
        data[2] = (int) heat;
        data[3] = power;
        data[4] = rods;
        data[5] = statusWord(w);
        boolean on = fission > 0.01f;
        if (state.getValue(MachineBlock.ACTIVE) != on) MachineBlock.setActive(level, pos, state, on);
        afterTick(level, pos, fission);
        if (heat >= MAX_HEAT) meltdown((ServerLevel) level, pos);
    }

    protected void meltdown(ServerLevel level, BlockPos pos) {
        CataclysmMod.LOGGER.info("CATACLYSM reactor at {} melted down", pos);
        items.clearContent();
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
        RadiationManager.contaminate(level, pos, 45f, meltdownRadius());
        level.explode(null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, meltdownPower(), true, Level.ExplosionInteraction.BLOCK);
        level.getServer().getPlayerList().broadcastSystemMessage(Component.translatable("message.cataclysmx.meltdown",
                pos.getX(), pos.getY(), pos.getZ()), false);
    }

    @Override
    public Component status() {
        return Component.translatable("message.cataclysmx.reactor", (int) heat, rods, (int) lastPower);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        tag.putFloat("heat", heat);
        tag.putInt("rods", rods);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        heat = tag.getFloat("heat");
        rods = tag.contains("rods") ? tag.getInt("rods") : 10;
    }
}
