package com.skottie.justbelts.conveyor;

import net.minecraft.util.StringRepresentable;

/**
 * Part of a lift. {@link #SINGLE} blocks do nothing yet. The inlet is at the bottom if the lift runs up, otherwise at
 * the top.
 */
public enum LiftPart implements StringRepresentable {
    SINGLE("single"),
    INLET("inlet"),
    SHAFT("shaft"),
    OUTLET("outlet");

    private final String name;

    LiftPart(String name) {
        this.name = name;
    }

    public static LiftPart bottom(boolean down) {
        return down ? OUTLET : INLET;
    }

    public static LiftPart top(boolean down) {
        return down ? INLET : OUTLET;
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
