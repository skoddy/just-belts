package com.skottie.linecore;

/**
 * Events of a segment, encoded as ints: a head with segment and type, followed by the arguments. They only contain what
 * the client cannot work out itself ({@link BeltReplica}).
 */
public final class BeltEvents {
    /** Cargo added at the start by a feeder. Arguments: cargo. */
    public static final int FED = 0;
    /**
     * Cargo received from another line. Arguments: cargo, {@linkplain #zigzag overshoot}, and the distance it moved
     * this tick, since the other line can have a different speed.
     */
    public static final int HANDED = 1;
    /**
     * Same as {@link #HANDED}, but the line feeds itself, which happens while it moves. Arguments: cargo, overshoot.
     */
    public static final int HANDED_TO_ITSELF = 2;
    /** Number of packages that left the line this tick. */
    public static final int EXITS = 3;
    /** New reserve at the end of the line, 0 for none. */
    public static final int RESERVE = 4;
    /** The last cargo was taken by a taker while still at the start of the line. Arguments: cargo. */
    public static final int TAKEN_AT_START = 6;
    /** A taker took part of the front cargo. Applied after the line moved. Arguments: remaining cargo. */
    public static final int FRONT_PARTED = 7;

    private static final int TYPE_BITS = 3;

    private BeltEvents() {
    }

    static int head(int segment, int type) {
        return segment << TYPE_BITS | type;
    }

    static int segment(int head) {
        return head >>> TYPE_BITS;
    }

    static int type(int head) {
        return head & (1 << TYPE_BITS) - 1;
    }

    /** The overshoot is negative if the line has not moved yet in this tick. */
    static int zigzag(int value) {
        return value << 1 ^ value >> 31;
    }

    static int unzigzag(int value) {
        return value >>> 1 ^ -(value & 1);
    }
}
