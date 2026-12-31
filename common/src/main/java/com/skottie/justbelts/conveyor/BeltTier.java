package com.skottie.justbelts.conveyor;

/**
 * Belt tiers with color (RGB) and speed in units per tick, for 75, 150, 300 and 600 packages per minute. The speed has
 * to divide {@link com.skottie.linecore.TransportLine#ITEM_SPACING}, so a package always takes a whole number of ticks.
 * The colors follow the usual rarities (uncommon, rare, epic, legendary) in the shades of emerald, diamond, amethyst and copper.
 * Each tier is twice as fast as the previous one, which makes splitting and merging add up.
 */
public enum BeltTier {
    SIMPLE(0xFF17DD62, 0.36F, 15),
    SWIFT(0xFF4BEDE6, 0.32F, 30),
    RAPID(0xFFA678F1, 0.48F, 60),
    LIGHTSPEED(0xFFE77C56, 0.45F, 120);

    private final int color;
    /** Share of the color in the line of light. Differs, so that the lines of all tiers look equally bright. */
    private final float light;
    private final int speed;

    BeltTier(int color, float light, int speed) {
        this.color = color;
        this.light = light;
        this.speed = speed;
    }

    /** Used for the item and its tooltip. */
    public int color() {
        return color;
    }

    /** Used for the line of light on the belt and on a lift's shaft. */
    public int dim() {
        int red = Math.round(((color >> 16) & 0xFF) * light);
        int green = Math.round(((color >> 8) & 0xFF) * light);
        int blue = Math.round((color & 0xFF) * light);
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
