package com.skottie.justbelts.client.tooltip;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Tooltip icons defined as pixel rows, where {@code #} is a drawn pixel. */
public final class Pictograms {
    /** As high as the text beside it. */
    static final String[] SPEED = {
            "#..#....",
            ".#..#...",
            "..#..#..",
            "...#..#.",
            "..#..#..",
            ".#..#...",
            "#..#...."};
    public static final String[] IN = {
            "....#......",
            "....#......",
            "....#......",
            "..#####....",
            "...###.....",
            "#...#.....#",
            "#.........#",
            "#.........#",
            "#.........#",
            "###########"};
    public static final String[] OUT = {
            "....#......",
            "...###.....",
            "..#####....",
            "....#......",
            "....#......",
            "#...#.....#",
            "#.........#",
            "#.........#",
            "#.........#",
            "###########"};
    public static final String[] LIFT = {
            "....#....",
            "...###...",
            "..#####..",
            "....#....",
            "....#....",
            "....#....",
            "....#....",
            "..#####..",
            "...###...",
            "....#...."};

    private Pictograms() {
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
