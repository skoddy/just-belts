package com.skottie.justbelts.port;

/** Encodes a port's role and face into an int small enough for a menu data slot (16 bits). */
public final class PortSides {
    /** No port on that side. */
    public static final int NONE = 0;

    private PortSides() {
    }

    /** {@code access} is a 3D data value or {@link PortStore#NO_ACCESS}. */
    public static int encode(PortRole role, int access) {
        return 1 | role.ordinal() << 1 | (access + 1) << 3;
    }

    public static boolean present(int side) {
        return (side & 1) != 0;
    }

    public static PortRole role(int side) {
        return PortRole.values()[Math.floorMod(side >> 1 & 3, PortRole.values().length)];
    }

    /** {@code access} is a 3D data value or {@link PortStore#NO_ACCESS}. */
    public static int access(int side) {
        int access = (side >> 3 & 7) - 1;
        return access < 6 ? access : PortStore.NO_ACCESS;
    }
}
