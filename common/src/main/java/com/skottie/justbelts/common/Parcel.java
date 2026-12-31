package com.skottie.justbelts.common;

/**
 * Packs a package into an int: item id in the low bits, count above, then whether it is wrapped. The belts treat it as opaque,
 * only filters look at the item with {@link #KIND_MASK}. A single item is just its id.
 */
public final class Parcel {
    public static final int MAX_COUNT = 64;
    private static final int COUNT_SHIFT = 24;
    public static final int KIND_MASK = (1 << COUNT_SHIFT) - 1;
    /** Shown as a parcel instead of its item. Changes nothing else. */
    private static final int WRAPPED = 1 << 30;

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
        return ((cargo & ~WRAPPED) >>> COUNT_SHIFT) + 1;
    }

    /** The same package with another count. */
    public static int withCount(int cargo, int count) {
        return of(kind(cargo), count) | cargo & WRAPPED;
    }

    /** The same package of another item. */
    public static int withKind(int cargo, int kind) {
        return cargo & ~KIND_MASK | kind;
    }

    public static int wrapped(int cargo) {
        return cargo | WRAPPED;
    }

    public static boolean isWrapped(int cargo) {
        return (cargo & WRAPPED) != 0;
    }
}
