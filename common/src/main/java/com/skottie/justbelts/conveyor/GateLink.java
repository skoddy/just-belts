package com.skottie.justbelts.conveyor;

import net.minecraft.util.StringRepresentable;

/**
 * Connection state of one side of a splitter, merger or lift end. Directly connected blocks and belts are separate,
 * because a belt draws its own piece in the opening ({@link BeltEnd#GATE}).
 */
public enum GateLink implements StringRepresentable {
    NONE("none"),
    LINKED("linked"),
    WRONG("wrong"),
    JOINED("joined");

    private final String name;

    GateLink(String name) {
        this.name = name;
    }

    public boolean linked() {
        return this == LINKED || this == JOINED;
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
