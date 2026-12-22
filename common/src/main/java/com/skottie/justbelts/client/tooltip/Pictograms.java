package com.skottie.justbelts.client.tooltip;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Tooltip icons defined as pixel rows, where {@code #} is a drawn pixel. */
final class Pictograms {
    /** The pressed button is filled in when drawing. */
    static final String[] MOUSE = {
            ".#######.",
            "#...#...#",
            "#...#...#",
            "#...#...#",
            "#...#...#",
            "#########",
            "#.......#",
            "#.......#",
            "#.......#",
            "#.......#",
            ".#.....#.",
            "..#####.."};
    static final String[] SPEED = {
            "..........",
            "#...#.....",
            ".#...#....",
            "..#...#...",
            "...#...#..",
            "....#...#.",
            "...#...#..",
            "..#...#...",
            ".#...#....",
            "#...#....."};
    static final String[] OUTPUTS = {
            "#....#....#",
            ".#...#...#.",
            "..#..#..#..",
            "...#.#.#...",
            "....###....",
            ".....#.....",
            ".....#.....",
            ".....#.....",
            ".....#.....",
            ".....#....."};
    static final String[] INPUTS = {
            ".....#.....",
            ".....#.....",
            ".....#.....",
            ".....#.....",
            ".....#.....",
            "....###....",
            "...#.#.#...",
            "..#..#..#..",
            ".#...#...#.",
            "#....#....#"};
    static final String[] FUNNEL = {
            "###########",
            ".#########.",
            "..#######..",
            "...#####...",
            "....###....",
            "....###....",
            "....###....",
            "....###....",
            "....##.....",
            "....#......"};
    static final String[] IN = {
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
    static final String[] OUT = {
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
    static final String[] LIFT = {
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
