package com.skottie.justbelts.conveyor;

import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongSet;

/**
 * The lift ends, linked junctions and belts with a port the renderer has to look at. New ones are added from their
 * block states: the client belts lag 2 to 3 ticks behind, and the curtain would be missing for that time. The renderer adds
 * those that were already there. Only used on the client thread, but called from common block code.
 */
public final class LiftEndChanges {
    private static final LongSet ENDS = new LongOpenHashSet();
    private static final LongSet JUNCTIONS = new LongOpenHashSet();
    private static final LongSet PORTS = new LongOpenHashSet();

    private LiftEndChanges() {
    }

    static void became(long position) {
        ENDS.add(position);
    }

    public static void linked(long position) {
        JUNCTIONS.add(position);
    }

    public static void tookPort(long position) {
        PORTS.add(position);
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
