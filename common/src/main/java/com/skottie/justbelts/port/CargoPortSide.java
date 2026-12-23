package com.skottie.justbelts.port;

import java.util.Locale;

import org.jspecify.annotations.Nullable;

import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;

/** What a belt's block holds besides the belt: a port on one side, a cargo sensor or nothing. */
public enum CargoPortSide implements StringRepresentable {
    NONE(null),
    NORTH(Direction.NORTH),
    EAST(Direction.EAST),
    SOUTH(Direction.SOUTH),
    WEST(Direction.WEST),
    SENSOR(null);

    private final @Nullable Direction store;

    CargoPortSide(@Nullable Direction store) {
        this.store = store;
    }

    /** Null without a port. */
    public @Nullable Direction store() {
        return store;
    }

    /** {@code side} has to be horizontal. */
    public static CargoPortSide towards(Direction side) {
        return switch (side) {
            case NORTH -> NORTH;
            case EAST -> EAST;
            case SOUTH -> SOUTH;
            case WEST -> WEST;
            default -> throw new IllegalArgumentException("A port lies on a side, not on " + side);
        };
    }

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }
}
