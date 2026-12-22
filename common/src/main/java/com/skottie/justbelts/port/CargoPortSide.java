package com.skottie.justbelts.port;

import java.util.Locale;

import org.jspecify.annotations.Nullable;

import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;

/** Side of the port in a belt's block, or none. */
public enum CargoPortSide implements StringRepresentable {
    NONE(null),
    NORTH(Direction.NORTH),
    EAST(Direction.EAST),
    SOUTH(Direction.SOUTH),
    WEST(Direction.WEST);

    private final @Nullable Direction store;

    CargoPortSide(@Nullable Direction store) {
        this.store = store;
    }

    /** Null for {@link #NONE}. */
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
