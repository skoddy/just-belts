package com.skottie.justbelts.client.filter;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Small icons defined as pixel rows, where {@code #} is a drawn pixel. Stays sharp at any GUI scale. */
final class PixelIcons {
    static final String[] TAB_LEFT = {
            "............",
            "............",
            ".....#......",
            "....##......",
            "...###......",
            "..#########.",
            ".##########.",
            "..#########.",
            "...###......",
            "....##......",
            ".....#......",
            "............"};
    static final String[] TAB_AHEAD = {
            "......#.....",
            ".....###....",
            "....#####...",
            "...#######..",
            "......#.....",
            ".....###....",
            ".....###....",
            ".....###....",
            ".....###....",
            ".....###....",
            ".....###....",
            "............"};
    static final String[] TAB_RIGHT = {
            "............",
            "............",
            "......#.....",
            "......##....",
            "......###...",
            ".#########..",
            ".##########.",
            ".#########..",
            "......###...",
            "......##....",
            "......#.....",
            "............"};
    static final String[] TAB_FILTER = {
            "............",
            ".##########.",
            "..########..",
            "...######...",
            "....####....",
            ".....##.....",
            ".....##.....",
            ".....##.....",
            ".....##.....",
            ".....##.....",
            "............",
            "............"};

    static final String[] TAB_SIDES = {
            "....####....",
            "..##....##..",
            "##........##",
            "#.##....##.#",
            "#...####...#",
            "#....##....#",
            "#....##....#",
            "#....##....#",
            "##...##...##",
            "..##.##.##..",
            "....####....",
            "............"};

    private PixelIcons() {
    }

    static void draw(GuiGraphicsExtractor graphics, int x, int y, String[] rows, int color) {
        for (int row = 0; row < rows.length; row++) {
            String line = rows[row];
            int start = -1;
            for (int column = 0; column <= line.length(); column++) {
                boolean on = column < line.length() && line.charAt(column) == '#';
                if (on && start < 0) {
                    start = column;
                } else if (!on && start >= 0) {
                    graphics.fill(x + start, y + row, x + column, y + row + 1, color);
                    start = -1;
                }
            }
        }
    }
}
