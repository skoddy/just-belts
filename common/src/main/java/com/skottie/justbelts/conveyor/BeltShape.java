package com.skottie.justbelts.conveyor;

import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;

/** Belts always exit at their facing. For curves the name is the side they come from, seen in travel direction. */
public enum BeltShape implements StringRepresentable {
    STRAIGHT("straight"),
    CURVE_LEFT("curve_left"),
    CURVE_RIGHT("curve_right"),
    RAMP_UP("ramp_up"),
    RAMP_DOWN("ramp_down");

    private final String name;

    BeltShape(String name) {
        this.name = name;
    }

    public boolean isRamp() {
        return this == RAMP_UP || this == RAMP_DOWN;
    }

    public boolean isCurve() {
        return this == CURVE_LEFT || this == CURVE_RIGHT;
    }

    /** Side that a belt of this shape comes from. */
    public Direction from(Direction facing) {
        return this == CURVE_LEFT ? facing.getCounterClockWise() : this == CURVE_RIGHT ? facing.getClockWise() : facing.getOpposite();
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
