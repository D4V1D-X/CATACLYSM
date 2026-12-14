package com.d4v1dx.cataclysm.machine;

/** The powered blocks. */
public enum MachineKind {
    GENERATOR, SOLAR, BATTERY, CENTRIFUGE, REACTOR, CABLE, LARGE_REACTOR;

    public boolean isReactor() {
        return this == REACTOR || this == LARGE_REACTOR;
    }

    public boolean hasMenu() {
        return this == GENERATOR || this == CENTRIFUGE || isReactor();
    }

    /** item slots */
    public int slots() {
        return switch (this) {
            case GENERATOR -> 1;
            case CENTRIFUGE -> 5;
            case REACTOR -> 4;
            case LARGE_REACTOR -> 9;
            default -> 0;
        };
    }

    /** synced numbers for the screen */
    public int dataCount() {
        return 6;
    }
}
