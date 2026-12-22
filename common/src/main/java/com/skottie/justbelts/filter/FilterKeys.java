package com.skottie.justbelts.filter;

import com.skottie.justbelts.JustBelts;

/** Translation keys for the filter screens, shared with datagen. */
public final class FilterKeys {
    public static final String PREFIX = "gui." + JustBelts.MODID + ".filter.";

    private FilterKeys() {
    }

    public static String key(String name) {
        return PREFIX + name;
    }
}
