package com.skottie.justbelts.conveyor;

/**
 * Belt tiers with color (RGB) and speed in units per tick, for 75, 150, 300 and 600 packages per minute. The speed has
 * to divide {@link com.skottie.linecore.TransportLine#ITEM_SPACING}, so a package always takes a whole number of ticks.
 * Each tier is twice as fast as the previous one, which makes splitting and merging add up.
 */
public enum BeltTier {
    SIMPLE(0xFF62D87A, 15),
    SWIFT(0xFF6FB4FF, 30),
    RAPID(0xFFA47CF4, 60),
    LIGHTSPEED(0xFFFF8000, 120);

    /** Brightness of the marks on the belt. */
    private static final float DIM = 0.5F;

    private final int color;
    private final int speed;

    BeltTier(int color, int speed) {
        this.color = color;
        this.speed = speed;
    }

    /** Used for the item. */
    public int color() {
        return color;
    }

    /** Used for the marks on the belt. */
    public int dim() {
        int red = Math.round(((color >> 16) & 0xFF) * DIM);
        int green = Math.round(((color >> 8) & 0xFF) * DIM);
        int blue = Math.round((color & 0xFF) * DIM);
        return 0xFF000000 | red << 16 | green << 8 | blue;
    }

    public int nameColor() {
        return color & 0xFFFFFF;
    }

    /** Units per tick. */
    public int speed() {
        return speed;
    }
}
