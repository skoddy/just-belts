package com.skottie.justbelts.conveyor;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;

/**
 * Remembers new lift ends, linked junctions, belts with a port and shredders from their block states. The client belts lag 2 to 3
 * ticks behind, and without this the curtain would be missing for that time. Only used on the client thread, but called
 * from common block code.
 */
public final class LiftEndChanges {
    private static final LongSet ENDS = new LongOpenHashSet();
    private static final LongSet JUNCTIONS = new LongOpenHashSet();
    private static final LongSet PORTS = new LongOpenHashSet();
    private static final LongSet SHREDDERS = new LongOpenHashSet();

    private LiftEndChanges() {
    }

    static void became(long position) {
        ENDS.add(position);
    }

    static void linked(long position) {
        JUNCTIONS.add(position);
    }

    public static void tookPort(long position) {
        PORTS.add(position);
    }

    public static void shredder(long position) {
        SHREDDERS.add(position);
    }

    /** Maintained by the renderer, which drops entries once they are no longer needed. */
    public static LongSet shredders() {
        return SHREDDERS;
    }

    /** Maintained by the renderer, which drops entries once they are no longer needed. */
    public static LongSet ports() {
        return PORTS;
    }

    /** Maintained by the renderer, which drops entries once they are no longer needed. */
    public static LongSet junctions() {
        return JUNCTIONS;
    }

    /** Maintained by the renderer, which drops entries once they are no longer needed. */
    public static LongSet ends() {
        return ENDS;
    }
}
