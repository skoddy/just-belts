package com.skottie.justbelts.common;

/**
 * Packs a package into an int: item id in the low bits, count above. The belts treat it as opaque, only filters look at
 * the item with {@link #KIND_MASK}. A single item is just its id.
 */
public final class Parcel {
    public static final int MAX_COUNT = 64;
    private static final int COUNT_SHIFT = 24;
    public static final int KIND_MASK = (1 << COUNT_SHIFT) - 1;

    private Parcel() {
    }

    public static int of(int kind, int count) {
        return kind | (count - 1) << COUNT_SHIFT;
    }

    /** Id in the level's item palette. */
    public static int kind(int cargo) {
        return cargo & KIND_MASK;
    }

    public static int count(int cargo) {
        return (cargo >>> COUNT_SHIFT) + 1;
    }
}
