package com.skottie.justbelts.client.conveyor;

import java.util.List;

import net.minecraft.world.phys.Vec3;

/** Hook for dev tools that record belt rendering per frame. Unused in a normal game. */
public interface BeltProbe {
    void mark(String kind, long value);

    /** Positions are relative to {@code camera}. */
    void frame(float partial, Vec3 camera, List<BeltRenderer.Parcel> parcels, List<BeltRenderer.Tray> trays);
}
