package com.skottie.justbelts.common;

import com.skottie.justbelts.JustBelts;

/** Translation keys for item tooltips, shared with the language provider. */
public final class TooltipKeys {
    private static final String PREFIX = "tooltip." + JustBelts.MODID + ".";
    /** {@code %s} packages per minute. */
    public static final String PER_MINUTE = PREFIX + "per_minute";
    /** {@code %s} blocks. */
    public static final String BLOCKS = PREFIX + "blocks";
    /** {@code %s} slots per output, {@code %s} outputs. */
    public static final String SLOTS = PREFIX + "slots";
    public static final String INSERTS = PREFIX + "inserts";
    public static final String EXTRACTS = PREFIX + "extracts";
    public static final String LAY = PREFIX + "control.lay";
    public static final String BEND = PREFIX + "control.bend";
    public static final String CANCEL = PREFIX + "control.cancel";
    public static final String PLACE_ON_BELT = PREFIX + "control.place_on_belt";
    public static final String PLACE_ON_STORAGE = PREFIX + "control.place_on_storage";
    public static final String OPEN_FILTER = PREFIX + "control.filter";
    public static final String OPEN_FILTERS = PREFIX + "control.filters";
    public static final String STACK = PREFIX + "control.stack";
    /** Action bar message with the length and the limit. */
    public static final String ROUTE_TOO_LONG = PREFIX + "route_too_long";
    /** Action bar message. */
    public static final String ROUTE_TOO_STEEP = PREFIX + "route_too_steep";

    private TooltipKeys() {
    }
}
