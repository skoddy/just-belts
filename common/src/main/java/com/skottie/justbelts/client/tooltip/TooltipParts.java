package com.skottie.justbelts.client.tooltip;

import java.util.List;
import java.util.stream.Collectors;

import com.mojang.blaze3d.platform.InputConstants;
import com.skottie.justbelts.client.platform.ClientPlatform;
import com.skottie.justbelts.common.ColorLanguage;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.world.inventory.tooltip.TooltipComponent;

/** Tooltip components for item tooltips: icons, values, key caps and a mouse picture. */
public final class TooltipParts {
    static final int GRAY = 0xFFA8A8A8;
    static final int DARK_GRAY = 0xFF6A6A6A;
    static final int IVORY = ColorLanguage.TEXT_HIGHLIGHT;
    static final int WHITE = 0xFFFFFFFF;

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

    /** Item name with a Shift cap at the right edge, which lights up while Shift is held. */
    public record Name(FormattedText name, boolean cap, boolean shift) implements ClientTooltipComponent, Described {
        @Override
        public int getHeight(Font font) {
            return 12;
        }

        @Override
        public int getWidth(Font font) {
            return font.width(name) + (cap ? 10 + Keys.capWidth(font, Keys.SHIFT) : 0);
        }

        @Override
        public void extractText(GuiGraphicsExtractor graphics, Font font, int x, int y) {
            graphics.text(font, Language.getInstance().getVisualOrder(name), x, y + 1, WHITE, true);
        }

        @Override
        public void extractImage(Font font, int x, int y, int w, int h, GuiGraphicsExtractor graphics) {
            if (cap) {
                Keys.cap(graphics, font, x + w - Keys.capWidth(font, Keys.SHIFT), y, Keys.SHIFT, shift);
            }
        }

        @Override
        public String describe() {
            return name.getString(Integer.MAX_VALUE) + (!cap ? "" : shift ? " [Shift held]" : " [Shift]");
        }
    }

    /**
     * A key combination and what it does.
     * @param column x position of the effect text, shared by all rows of a tooltip
     */
    public record Control(List<Keys.Key> keys, Component effect, int column) implements ClientTooltipComponent, Described {
        @Override
        public int getHeight(Font font) {
            return 14;
        }

        @Override
        public int getWidth(Font font) {
            return column + 6 + font.width(effect);
        }

        @Override
        public void extractImage(Font font, int x, int y, int w, int h, GuiGraphicsExtractor graphics) {
            Keys.draw(graphics, font, x, y, keys);
            graphics.text(font, effect, x + column + 6, y + 2, IVORY, true);
        }

        @Override
        public String describe() {
            return keys.stream().map(key -> key.name().getString()).collect(Collectors.joining(" + ")) + ": " + effect.getString();
        }
    }

    public record Spec(String[] icon, int iconColor, List<Value> values) implements ClientTooltipComponent, Described {
        private static final int ICON_HEIGHT = 10;

        public record Value(Component text, int color) {
        }

        @Override
        public int getHeight(Font font) {
            return 12;
        }

        @Override
        public int getWidth(Font font) {
            int width = 13;
            for (Value value : values) {
                width += 4 + font.width(value.text());
            }
            return width;
        }

        @Override
        public void extractImage(Font font, int x, int y, int w, int h, GuiGraphicsExtractor graphics) {
            Pictograms.draw(graphics, x, y + 1 + (ICON_HEIGHT - icon.length + 1) / 2, icon, iconColor);
            int at = x + 13;
            for (Value value : values) {
                graphics.text(font, value.text(), at + 4, y + 2, value.color(), true);
                at += 4 + font.width(value.text());
            }
        }

        @Override
        public String describe() {
            return values.stream().map(value -> value.text().getString()).collect(Collectors.joining(" "));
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
            return 13 + 4 + of * 5 + 4 + font.width(value);
        }

        @Override
        public void extractImage(Font font, int x, int y, int w, int h, GuiGraphicsExtractor graphics) {
            Pictograms.draw(graphics, x, y + 1, Pictograms.SPEED, GRAY);
            int left = x + 17;
            for (int pip = 0; pip < of; pip++) {
                graphics.fill(left + pip * 5, y + 3, left + pip * 5 + 4, y + 9, pip < lit ? color : 0xFF3A3A3A);
            }
            graphics.text(font, value, left + of * 5 + 4, y + 2, IVORY, true);
        }

        @Override
        public String describe() {
            return "tier " + lit + "/" + of + " " + value.getString();
        }
    }

    public static final class Keys {
        public record Key(InputConstants.Key key, Component name) {
            public static Key of(KeyMapping mapping) {
                InputConstants.Key key = ClientPlatform.INSTANCE.boundKey(mapping);
                return new Key(key, key.getType() == InputConstants.Type.KEYBOARD ? shortName(key.getValue(), mapping.getTranslatedKeyMessage())
                        : mapping.getTranslatedKeyMessage());
            }

            /** Drops left/right from modifier keys. */
            private static Component shortName(int key, Component name) {
                return switch (key) {
                    case InputConstants.KEY_LSHIFT, InputConstants.KEY_RSHIFT -> SHIFT;
                    case InputConstants.KEY_LCONTROL, InputConstants.KEY_RCONTROL -> Component.literal("Ctrl");
                    case InputConstants.KEY_LALT, InputConstants.KEY_RALT -> Component.literal("Alt");
                    default -> name;
                };
            }
        }

        static final Component SHIFT = Component.literal("Shift");
        private static final int CAP_HEIGHT = 12;
        private static final int MOUSE_WIDTH = 9;

        private Keys() {
        }

        static int capWidth(Font font, Component name) {
            return font.width(name) + 6;
        }

        private static boolean mouse(Key key) {
            return key.key().getType() == InputConstants.Type.MOUSE && key.key().getValue() <= InputConstants.MOUSE_BUTTON_RIGHT;
        }

        public static int width(Font font, List<Key> keys) {
            int width = 0;
            for (int i = 0; i < keys.size(); i++) {
                width += (i > 0 ? font.width("+") + 4 : 0) + (mouse(keys.get(i)) ? MOUSE_WIDTH : capWidth(font, keys.get(i).name()));
            }
            return width;
        }

        static void draw(GuiGraphicsExtractor graphics, Font font, int x, int y, List<Key> keys) {
            int at = x;
            for (int i = 0; i < keys.size(); i++) {
                if (i > 0) {
                    graphics.text(font, "+", at + 2, y + 2, DARK_GRAY, true);
                    at += font.width("+") + 4;
                }
                Key key = keys.get(i);
                if (mouse(key)) {
                    mouse(graphics, at, y, key.key().getValue());
                    at += MOUSE_WIDTH;
                } else {
                    cap(graphics, font, at, y, key.name(), true);
                    at += capWidth(font, key.name());
                }
            }
        }

        static void cap(GuiGraphicsExtractor graphics, Font font, int x, int y, Component name, boolean lit) {
            int width = capWidth(font, name);
            graphics.fill(x, y, x + width, y + CAP_HEIGHT, lit ? 0xFF8A8A8A : 0xFF4A4A4A);
            graphics.fill(x + 1, y + 1, x + width - 1, y + CAP_HEIGHT - 2, lit ? 0xFF2A2C30 : 0xFF1E1F22);
            graphics.fill(x + 1, y + CAP_HEIGHT - 2, x + width - 1, y + CAP_HEIGHT - 1, lit ? 0xFF55585E : 0xFF2E3034);
            graphics.text(font, name, x + 3, y + 2, lit ? WHITE : DARK_GRAY, false);
        }

        static void mouse(GuiGraphicsExtractor graphics, int x, int y, int button) {
            Pictograms.draw(graphics, x, y, Pictograms.MOUSE, 0xFF8A8A8A);
            if (button == InputConstants.MOUSE_BUTTON_LEFT) {
                graphics.fill(x + 1, y + 1, x + 4, y + 5, IVORY);
            } else if (button == InputConstants.MOUSE_BUTTON_RIGHT) {
                graphics.fill(x + 5, y + 1, x + 8, y + 5, IVORY);
            } else {
                graphics.fill(x + 4, y + 1, x + 5, y + 5, IVORY);
            }
        }
    }
}
