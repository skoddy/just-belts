package com.skottie.justbelts.common;

import com.skottie.justbelts.JustBelts;

/** Translation keys for item tooltips, shared with the language provider. */
public final class TooltipKeys {
    private static final String PREFIX = "tooltip." + JustBelts.MODID + ".";
    /** {@code %s} packages per minute. */
    public static final String PER_MINUTE = PREFIX + "per_minute";
    /** {@code %s} blocks. */
    public static final String BLOCKS = PREFIX + "blocks";
    /** {@code %s} stacks. */
    public static final String STACKS = PREFIX + "stacks";
    public static final String INPUT = PREFIX + "input";
    public static final String OUTPUT = PREFIX + "output";
    public static final String VOIDS = PREFIX + "voids";
    /** What a comparator reads. */
    public static final String COMPARATOR = PREFIX + "comparator";
    public static final String REDSTONE_LOCK = PREFIX + "redstone_lock";
    public static final String BEND = PREFIX + "control.bend";
    public static final String SHIFT = PREFIX + "control.shift";
    /** How a belt becomes a cargo sensor. */
    public static final String MAKES_SENSOR = PREFIX + "control.makes_sensor";
    public static final String ON_DEMAND = PREFIX + "on_demand";
    /** What a warehouse is for. */
    public static final String ABOUT_ON_DEMAND = PREFIX + "about_on_demand";
    /** What the cargo junction can be. */
    public static final String FUNCTIONS = PREFIX + "functions";
    /** Action bar message with the length and the limit. */
    public static final String ROUTE_TOO_LONG = PREFIX + "route_too_long";
    /** Action bar message. */
    public static final String ROUTE_TOO_STEEP = PREFIX + "route_too_steep";

    private TooltipKeys() {
    }
}
