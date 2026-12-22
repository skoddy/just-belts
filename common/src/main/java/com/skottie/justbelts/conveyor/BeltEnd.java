package com.skottie.justbelts.conveyor;

import net.minecraft.util.StringRepresentable;

/**
 * Shape of a belt's end, depending on what it connects to. Visual only.
 * <p>Ramps run at 45 degrees and transitions are rounded. Where a ramp meets a level belt, both blocks contain part of
 * the arc ({@link #LEVEL} on the ramp, {@link #UP} or {@link #DOWN} on the belt). Two opposite ramps share it ({@link
 * #TURN}). With nothing to share the arc with, the ramp levels out within its own block ({@link #ROUND}, {@link #CAP}).
 */
public enum BeltEnd implements StringRepresentable {
    /** Continues straight. */
    PLAIN("plain"),
    /** Unconnected end with caps. */
    CAP("cap"),
    /** Level belt rising to a ramp. */
    UP("up"),
    /** Level belt dipping to a ramp. */
    DOWN("down"),
    /** Ramp ending at a level belt. */
    LEVEL("level"),
    /** Ramp meeting a ramp in the other direction. */
    TURN("turn"),
    /** Ramp that levels out within its block. */
    ROUND("round"),
    /** Connected to a splitter, merger or lift. The belt extends into the opening up to the curtain. */
    GATE("gate");

    private final String name;

    BeltEnd(String name) {
        this.name = name;
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
