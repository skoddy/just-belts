package com.skottie.justbelts.client.filter;

import java.util.Locale;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Counts on items that are too high for vanilla's. */
public final class ItemCounts {
    private static final int WHITE = 0xFFFFFFFF;

    private ItemCounts() {
    }

    /** In the lower right corner of a slot, half as large from three figures on. {@code x} and {@code y} are those of the item. */
    public static void extract(GuiGraphicsExtractor graphics, Font font, int x, int y, long count) {
        String text = small(count);
        float scale = text.length() > 2 ? 0.5F : 1;
        graphics.pose().pushMatrix();
        graphics.pose().translate(x + 17, y + 17);
        graphics.pose().scale(scale, scale);
        graphics.text(font, text, -font.width(text), -8, WHITE, true);
        graphics.pose().popMatrix();
    }

    public static String exact(long count) {
        return String.format(Locale.ROOT, "%,d", count);
    }

    /** At most four figures: 9999, 12k, 3.4M. */
    private static String small(long count) {
        if (count < 10_000) {
            return Long.toString(count);
        }
        if (count < 1_000_000) {
            return count / 1000 + "k";
        }
        return String.format(Locale.ROOT, "%.1fM", Math.floor(count / 100_000.0) / 10);
    }
}
