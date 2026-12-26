package com.skottie.justbelts.compat.jade;

import com.skottie.justbelts.JustBelts;

/** Translation keys for Jade. Kept free of Jade classes because datagen uses it too. */
public final class JadeTexts {
    private static final String PREFIX = "jade." + JustBelts.MODID + ".";
    /** Jade appends the provider's path to this. */
    public static final String CONFIG = "config.jade.plugin_" + JustBelts.MODID + ".";

    public static final String ROLE_NEUTRAL = PREFIX + "role.neutral";
    public static final String PORT_IN = PREFIX + "port.in";
    public static final String PORT_OUT = PREFIX + "port.out";
    /** The port has no face of its store. */
    public static final String PORT_UNLINKED = PREFIX + "port.unlinked";
    public static final String HOLDING = PREFIX + "holding";
    public static final String COUNT = PREFIX + "count";
    /** Of a fluid. */
    public static final String AMOUNT = PREFIX + "amount";
    /** What a comparator beside a sensor reads. */
    public static final String COMPARATOR = PREFIX + "comparator";
    /** A signal holds the belt at a sensor. */
    public static final String LOCKED = PREFIX + "locked";

    private JadeTexts() {
    }
}
