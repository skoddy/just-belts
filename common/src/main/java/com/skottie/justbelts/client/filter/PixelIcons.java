package com.skottie.justbelts.client.filter;

import net.minecraft.client.gui.GuiGraphicsExtractor;

/** Small icons defined as pixel rows, where {@code #} is a drawn pixel. Stays sharp at any GUI scale. */
public final class PixelIcons {
    /** Signs of the rules. The curtains show the same ones. */
    public static final String[] BALANCE = {
            "######",
            "######",
            "......",
            "......",
            "......",
            "######",
            "######"};
    public static final String[] PRIORITY = {
            "..##..",
            ".###..",
            "..##..",
            "..##..",
            "..##..",
            "..##..",
            "..##.."};
    /** A bridge: one line passes under the other. */
    public static final String[] CROSSING = {
            "...##...",
            "...##...",
            "##.##.##",
            "##.##.##",
            "...##...",
            "...##..."};

    /** A box with a strip of tape. */
    static final String[] PARCEL = {
            "############",
            "#....##....#",
            "#....##....#",
            "############",
            "#..........#",
            "#..........#",
            "#..........#",
            "#..........#",
            "############"};

    /** An arrow down into a box. */
    static final String[] INTO_BOX = {
            ".....##.....",
            ".....##.....",
            "...######...",
            "....####....",
            "##...##...##",
            "#..........#",
            "#..........#",
            "#..........#",
            "############"};

    /** Two sheets. */
    static final String[] COPY = {
            "#######...",
            "#.....#...",
            "#..#######",
            "#..#.....#",
            "#..#.....#",
            "#..#.....#",
            "####.....#",
            "...#.....#",
            "...#######"};

    /** A sheet and an arrow into it. */
    static final String[] PASTE = {
            "....##....",
            "....##....",
            "..######..",
            "...####...",
            "....##....",
            "#........#",
            "#........#",
            "##########"};

    static final String[] ARROW_UP = {
            "...##...",
            "..####..",
            ".######.",
            "########",
            "...##...",
            "...##..."};
    static final String[] ARROW_DOWN = {
            "...##...",
            "...##...",
            "########",
            ".######.",
            "..####..",
            "...##..."};
    static final String[] ARROW_LEFT = {
            "..#...",
            ".##...",
            "###...",
            "######",
            "######",
            "###...",
            ".##...",
            "..#..."};
    static final String[] ARROW_RIGHT = {
            "...#..",
            "...##.",
            "...###",
            "######",
            "######",
            "...###",
            "...##.",
            "...#.."};
    /** Over an arrow that does not count. */
    static final String[] CROSSED_OUT = {
            "........##",
            ".......##.",
            "......##..",
            ".....##...",
            "....##....",
            "...##.....",
            "..##......",
            ".##.......",
            "##........",
            "#........."};

    private PixelIcons() {
    }

    /** Centered. */
    static void drawAround(GuiGraphicsExtractor graphics, int x, int y, String[] rows, int color) {
        draw(graphics, x - rows[0].length() / 2, y - rows.length / 2, rows, color);
    }

    static void draw(GuiGraphicsExtractor graphics, int x, int y, String[] rows, int color) {
        draw(graphics, x, y, rows, color, 1);
    }

    /** @param size of a drawn pixel */
    static void draw(GuiGraphicsExtractor graphics, int x, int y, String[] rows, int color, int size) {
        for (int row = 0; row < rows.length; row++) {
            String line = rows[row];
            int start = -1;
            for (int column = 0; column <= line.length(); column++) {
                boolean on = column < line.length() && line.charAt(column) == '#';
                if (on && start < 0) {
                    start = column;
                } else if (!on && start >= 0) {
                    graphics.fill(x + start * size, y + row * size, x + column * size, y + (row + 1) * size, color);
                    start = -1;
                }
            }
        }
    }
}
