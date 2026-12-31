package com.skottie.justbelts.client.conveyor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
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
    void texturesBlendInAsManySteps() throws IOException {
        for (String tier : TIERS) {
            for (String name : List.of(tier, tier + "_reverse")) {
                try (InputStream file = BeltSurface.class.getResourceAsStream("/assets/justbelts/textures/block/" + name + ".png.mcmeta")) {
                    String animation = new String(file.readAllBytes(), StandardCharsets.UTF_8).replaceAll("\\s", "");
                    assertEquals("{\"animation\":{\"interpolate\":true,\"frametime\":" + BeltSurface.BLENDS + "}}", animation, name);
                }
            }
        }
    }

    @Test
    void otherSpritesDoNotGlide() {
        assertNull(BeltSurface.glideOf("block/belt_rail_marks"));
        assertNull(BeltSurface.glideOf("block/stone"));
    }
}
