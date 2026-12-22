package com.skottie.justbelts.config;

import com.skottie.justbelts.JustBelts;

import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * Server settings. {@code SYNCED} means one file per world (in {@code syncedconfig}, overrides the global one), sent to
 * clients on join. They need the values to draw lifts correctly.
 */
public final class ServerConfig {
    private static final String TRANSLATION_PREFIX = JustBelts.MODID + ".configuration.";
    private static final ModConfigSpec.Builder BUILDER = new ModConfigSpec.Builder();

    public static final ModConfigSpec.IntValue LIFT_MAX_HEIGHT;

    static {
        BUILDER.comment("Conveyor lift: carries packages up or down at the speed of the belt at its inlet").translation(TRANSLATION_PREFIX + "lift").push("lift");
        LIFT_MAX_HEIGHT = BUILDER.comment("Most blocks of a lift, inlet and outlet included.")
                .translation(TRANSLATION_PREFIX + "lift.maxHeight").defineInRange("maxHeight", 9, 2, 64);
        BUILDER.pop();
    }

    public static final ModConfigSpec SPEC = BUILDER.build();

    private ServerConfig() {
    }

    /** Falls back to the default before a world is loaded, since tooltips can be requested at startup. */
    public static int valueOrDefault(ModConfigSpec.IntValue value) {
        return SPEC.isLoaded() ? value.get() : value.getDefault();
    }
}
