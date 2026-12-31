package com.skottie.justbelts.client.tooltip;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.inventory.tooltip.TooltipComponent;

/** Tooltip components for item tooltips: icons, values and a key cap. The text is gray as in the game's own descriptions. */
public final class TooltipParts {
    public static final int GRAY = 0xFFAAAAAA;
    private static final int WHITE = 0xFFFFFFFF;
    /** Where the text beside an icon starts. */
    private static final int TEXT_X = 17;

    private TooltipParts() {
    }

    /** Plain text version for logs. */
    public interface Described {
        String describe();
    }

    /** Wraps a component so it can be added to the tooltip elements. Registered by the client entry point. */
    public record Carrier(ClientTooltipComponent part) implements TooltipComponent {
    }

    public record Gap(int height) implements ClientTooltipComponent {
        @Override
        public int getHeight(Font font) {
            return height;
        }

        @Override
        public int getWidth(Font font) {
            return 0;
        }
    }

    /** A fact that needs no icon, spaced like any line of text. */
    public record Plain(Component text) implements ClientTooltipComponent, Described {
        @Override
        public int getHeight(Font font) {
            return 10;
        }

        @Override
        public int getWidth(Font font) {
            return font.width(text);
        }

        @Override
        public void extractImage(Font font, int x, int y, int w, int h, GuiGraphicsExtractor graphics) {
            graphics.text(font, text, x, y, GRAY, true);
        }

        @Override
        public String describe() {
            return text.getString();
        }
    }

    /** A sentence, over several lines if it is long. */
    public record Sentence(Component text) implements ClientTooltipComponent, Described {
        private static final int WIDEST = 200;
        private static final int LINE = 10;
        private static final int ABOVE = 2;

        @Override
        public int getHeight(Font font) {
            return ABOVE + LINE * font.split(text, WIDEST).size();
        }

        @Override
        public int getWidth(Font font) {
            return font.split(text, WIDEST).stream().mapToInt(font::width).max().orElse(0);
        }

        @Override
        public void extractImage(Font font, int x, int y, int w, int h, GuiGraphicsExtractor graphics) {
            int top = y + ABOVE;
            for (FormattedCharSequence line : font.split(text, WIDEST)) {
                graphics.text(font, line, x, top, GRAY, true);
                top += LINE;
            }
        }

        @Override
        public String describe() {
            return text.getString();
        }
    }

    public record Spec(String[] icon, int iconColor, Component text) implements ClientTooltipComponent, Described {
        private static final int ICON_HEIGHT = 10;

        @Override
        public int getHeight(Font font) {
            return 12;
        }

        @Override
        public int getWidth(Font font) {
            return TEXT_X + font.width(text);
        }

        @Override
        public void extractImage(Font font, int x, int y, int w, int h, GuiGraphicsExtractor graphics) {
            Pictograms.draw(graphics, x, y + 1 + (ICON_HEIGHT - icon.length + 1) / 2, icon, iconColor);
            graphics.text(font, text, x + TEXT_X, y + 2, GRAY, true);
        }

        @Override
        public String describe() {
            return text.getString();
        }
    }

    /** Belt tier as lit pips, followed by the throughput. */
    public record Pips(int lit, int of, int color, Component value) implements ClientTooltipComponent, Described {
        @Override
        public int getHeight(Font font) {
            return 12;
        }

        @Override
        public int getWidth(Font font) {
            return TEXT_X + of * 5 + 4 + font.width(value);
        }

        @Override
        public void extractImage(Font font, int x, int y, int w, int h, GuiGraphicsExtractor graphics) {
            Pictograms.draw(graphics, x, y + 2, Pictograms.SPEED, GRAY);
            int left = x + TEXT_X;
            for (int pip = 0; pip < of; pip++) {
                graphics.fill(left + pip * 5, y + 3, left + pip * 5 + 4, y + 9, pip < lit ? color : 0xFF3A3A3A);
            }
            graphics.text(font, value, left + of * 5 + 4, y + 2, GRAY, true);
        }

        @Override
        public String describe() {
            return "tier " + lit + "/" + of + " " + value.getString();
        }
    }

    /** A key as a cap and what it does. */
    public record KeyHint(Component key, Component effect) implements ClientTooltipComponent, Described {
        private static final int CAP_HEIGHT = 12;

        private int capWidth(Font font) {
            return font.width(key) + 6;
        }

        /** Behind the cap, but in line with the text of the other rows if there is room. */
        private int textX(Font font) {
            return Math.max(TEXT_X, capWidth(font) + 4);
        }

        @Override
        public int getHeight(Font font) {
            return 14;
        }

        @Override
        public int getWidth(Font font) {
            return textX(font) + font.width(effect);
        }

        @Override
        public void extractImage(Font font, int x, int y, int w, int h, GuiGraphicsExtractor graphics) {
            int width = capWidth(font);
            graphics.fill(x, y, x + width, y + CAP_HEIGHT, 0xFF8A8A8A);
            graphics.fill(x + 1, y + 1, x + width - 1, y + CAP_HEIGHT - 2, 0xFF2A2C30);
            graphics.fill(x + 1, y + CAP_HEIGHT - 2, x + width - 1, y + CAP_HEIGHT - 1, 0xFF55585E);
            graphics.text(font, key, x + 3, y + 2, WHITE, false);
            graphics.text(font, effect, x + textX(font), y + 2, GRAY, true);
        }

        @Override
        public String describe() {
            return key.getString() + ": " + effect.getString();
        }
    }
}
