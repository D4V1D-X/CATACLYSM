package com.d4v1dx.cataclysm.machine;

/** The powered blocks. */
public enum MachineKind {
    GENERATOR, SOLAR, BATTERY, CENTRIFUGE, REACTOR, CABLE;

    public boolean hasMenu() {
        return this == GENERATOR || this == CENTRIFUGE || this == REACTOR;
    }

    /** item slots */
    public int slots() {
        return switch (this) {
            case GENERATOR -> 1;
            case CENTRIFUGE -> 5;
            case REACTOR -> 4;
            default -> 0;
        };
    }

    /** synced numbers for the screen */
    public int dataCount() {
        return 6;
    }
}
