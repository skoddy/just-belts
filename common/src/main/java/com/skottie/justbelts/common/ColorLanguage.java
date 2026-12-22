package com.skottie.justbelts.common;

/** Shared colors (opaque ARGB) for gates, ports, lifts, overlays and text. */
public final class ColorLanguage {
    public static final int ITEMS_IN = 0xFF59A8FE;
    public static final int ITEMS_OUT = 0xFFED8725;
    /** Route preview, can be built. Same green as the first belt tier. */
    public static final int PLACEABLE = 0xFF62D87A;
    /** Belt facing the wrong way at a gate, or a blocked route. */
    public static final int WRONG = 0xFFED4A4C;
    /** Highlighted text in item tooltips and Jade. */
    public static final int TEXT_HIGHLIGHT = 0xFFF5E4B5;

    private ColorLanguage() {
    }
}
