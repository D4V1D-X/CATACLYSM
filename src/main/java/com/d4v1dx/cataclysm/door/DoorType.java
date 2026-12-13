package com.d4v1dx.cataclysm.door;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/** The animated doors: footprint, opening, timing. */
public enum DoorType {
    /** round Fallout-style cog door in a 5x5 wall frame: pulls out, then rolls aside along the wall */
    VAULT(-2, 2, 0, 4, true, 130),
    /** two heavy leaves in a 5x4 frame that slide apart into the wall */
    SLIDING(-2, 2, 0, 3, true, 60),
    /** round lid in a 3x3 floor frame, swinging up on a hinge */
    HATCH(-1, 1, -1, 1, false, 44);

    public final int aMin, aMax, bMin, bMax, ticks;
    /** in a wall (a along the wall, b up) or in the floor (a across, b along the facing) */
    public final boolean wall;

    DoorType(int aMin, int aMax, int bMin, int bMax, boolean wall, int ticks) {
        this.aMin = aMin;
        this.aMax = aMax;
        this.bMin = bMin;
        this.bMax = bMax;
        this.wall = wall;
        this.ticks = ticks;
    }

    /** World offset of footprint cell (a, b) for a door facing this way. */
    public BlockPos offset(Direction facing, int a, int b) {
        Direction right = facing.getCounterClockWise();
        return wall ? new BlockPos(right.getStepX() * a, b, right.getStepZ() * a)
                : new BlockPos(right.getStepX() * a + facing.getStepX() * b, 0, right.getStepZ() * a + facing.getStepZ() * b);
    }

    /** Is this cell part of the doorway (passable when open) rather than the frame? */
    public boolean inOpening(int a, int b) {
        return switch (this) {
            case VAULT -> Math.abs(a) <= 1 && b >= 1 && b <= 3;
            case SLIDING, HATCH -> true;
        };
    }

    /** How far through the opening animation the way through is clear. */
    public float passableAt() {
        return switch (this) {
            case VAULT -> 0.8f;   // the cog has rolled clear of the doorway
            case SLIDING -> 0.8f;
            case HATCH -> 0.65f;
        };
    }
}
