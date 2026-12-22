package com.skottie.justbelts.client.conveyor;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.junit.jupiter.api.Test;

class BeltSurfaceTest {
    private static final List<String> TIERS = List.of("simple_belt", "swift_belt", "rapid_belt", "lightspeed_belt");

    @Test
    void everyTierGlidesAtItsOwnSpeed() {
        Set<BeltSurface.Glide> glides = new HashSet<>();
        for (String tier : TIERS) {
            BeltSurface.Glide glide = BeltSurface.glideOf("block/" + tier);
            assertNotNull(glide, tier + " glides");
            assertSame(glide, BeltSurface.glideOf("block/" + tier + "_reverse"), tier + " turned around glides with it");
            glides.add(glide);
        }
        assertNotSame(BeltSurface.glideOf("block/simple_belt"), BeltSurface.glideOf("block/lightspeed_belt"));
        assert glides.size() == TIERS.size() : "one glide for each tier";
    }

    @Test
    void otherSpritesDoNotGlide() {
        assertNull(BeltSurface.glideOf("block/belt_rail_glow"));
        assertNull(BeltSurface.glideOf("block/stone"));
    }
}
