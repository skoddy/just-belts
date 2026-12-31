package com.skottie.justbelts.conveyor;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

class BeltTierTest {
    /** The eye sees green much brighter than violet, so each tier has its own share of its color in the line of light. */
    @Test
    void linesOfLightAreEquallyBright() {
        double simple = luminance(BeltTier.SIMPLE.dim());
        for (BeltTier tier : BeltTier.values()) {
            assertEquals(1, luminance(tier.dim()) / simple, 0.1, tier + " against SIMPLE");
        }
    }

    /** Relative luminance of an sRGB color. */
    private static double luminance(int color) {
        return 0.2126 * linear(color >> 16 & 0xFF) + 0.7152 * linear(color >> 8 & 0xFF) + 0.0722 * linear(color & 0xFF);
    }

    private static double linear(int channel) {
        double value = channel / 255.0;
        return value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
    }
}
