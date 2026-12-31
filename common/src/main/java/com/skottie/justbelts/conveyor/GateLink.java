package com.skottie.justbelts.conveyor;

import org.jspecify.annotations.Nullable;

import net.minecraft.util.StringRepresentable;

/**
 * Connection state of a lift end. Directly connected blocks and belts are separate,
 * because a belt draws its own piece in the opening ({@link BeltEnd#GATE}).
 * <p>A block of the shaft has no port, there it is the speed the lift runs at, {@link #NONE} while it stands.
 */
public enum GateLink implements StringRepresentable {
    NONE("none"),
    LINKED("linked"),
    WRONG("wrong"),
    JOINED("joined"),
    SIMPLE("simple", BeltTier.SIMPLE),
    SWIFT("swift", BeltTier.SWIFT),
    RAPID("rapid", BeltTier.RAPID),
    LIGHTSPEED("lightspeed", BeltTier.LIGHTSPEED);

    private final String name;
    private final @Nullable BeltTier tier;

    GateLink(String name) {
        this(name, null);
    }

    GateLink(String name, @Nullable BeltTier tier) {
        this.name = name;
        this.tier = tier;
    }

    /** For a block of the shaft. */
    static GateLink speed(int lift) {
        if (!LiftLinks.running(lift)) {
            return NONE;
        }
        return switch (LiftLinks.tier(lift)) {
            case SIMPLE -> SIMPLE;
            case SWIFT -> SWIFT;
            case RAPID -> RAPID;
            case LIGHTSPEED -> LIGHTSPEED;
        };
    }

    /** Speed of a lift, null while it stands and at its ends. */
    public @Nullable BeltTier tier() {
        return tier;
    }

    public boolean linked() {
        return this == LINKED || this == JOINED;
    }

    @Override
    public String getSerializedName() {
        return name;
    }
}
