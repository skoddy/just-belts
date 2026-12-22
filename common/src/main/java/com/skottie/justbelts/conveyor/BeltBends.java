package com.skottie.justbelts.conveyor;

import java.util.Map;

import com.google.common.collect.MapMaker;

import net.minecraft.world.entity.player.Player;

/**
 * Bend choice per player ({@link BeltRoute.Bend}). Not saved.
 * <p>Weak keys compare by identity. That matters because {@code Entity.equals} compares entity ids, and a respawned
 * player keeps its id.
 */
public final class BeltBends {
    /** Used by client and server players. Each thread only touches its own. */
    private static final Map<Player, BeltRoute.Bend> BENDS = new MapMaker().weakKeys().makeMap();

    private BeltBends() {
    }

    /** {@link BeltRoute.Bend#NONE} if nothing was chosen. */
    public static BeltRoute.Bend of(Player player) {
        return BENDS.getOrDefault(player, BeltRoute.Bend.NONE);
    }

    public static void set(Player player, BeltRoute.Bend bend) {
        BENDS.put(player, bend);
    }
}
