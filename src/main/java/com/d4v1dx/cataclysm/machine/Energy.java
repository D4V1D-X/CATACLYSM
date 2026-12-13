package com.d4v1dx.cataclysm.machine;

import net.minecraftforge.energy.EnergyStorage;

/** Forge Energy buffer whose owner can set and spend it directly. */
public class Energy extends EnergyStorage {
    private final Runnable changed;

    public Energy(int capacity, int maxIn, int maxOut, Runnable changed) {
        super(capacity, maxIn, maxOut);
        this.changed = changed;
    }

    public void set(int e) {
        energy = Math.max(0, Math.min(capacity, e));
        changed.run();
    }

    public void add(int e) {
        set(energy + e);
    }

    /** Draws up to amount for the owner's own use; returns what it got. */
    public int spend(int amount) {
        int got = Math.min(energy, amount);
        energy -= got;
        if (got > 0) changed.run();
        return got;
    }

    public float fraction() {
        return capacity == 0 ? 0f : energy / (float) capacity;
    }

    @Override
    public int receiveEnergy(int maxReceive, boolean simulate) {
        int r = super.receiveEnergy(maxReceive, simulate);
        if (r > 0 && !simulate) changed.run();
        return r;
    }

    @Override
    public int extractEnergy(int maxExtract, boolean simulate) {
        int r = super.extractEnergy(maxExtract, simulate);
        if (r > 0 && !simulate) changed.run();
        return r;
    }
}
