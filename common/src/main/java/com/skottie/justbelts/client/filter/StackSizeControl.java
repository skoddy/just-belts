package com.skottie.justbelts.client.filter;

import org.jspecify.annotations.Nullable;

import com.mojang.blaze3d.platform.InputConstants;
import com.skottie.justbelts.port.AmountStep;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Selector for a stack size or another amount. Clicks step by 1, with Shift by 8 or a stack, with Ctrl to the limit. Also reacts to the mouse
 * wheel. Coordinates are relative to the window.
 */
final class StackSizeControl {
    private static final int BUTTON = FilterWindowScreen.CONTROLS_HEIGHT;
    private static final int VALUE_OFFSET = 20;
    private static final int VALUE_WIDTH = 40;
    private static final int PLUS_OFFSET = 62;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int BLACK = 0xFF000000;

    static final int WIDTH = PLUS_OFFSET + BUTTON;

    private final int x;
    private final int y;

    StackSizeControl(int x, int y) {
        this.x = x;
        this.y = y;
    }

    /** Whether the number between the buttons was hit. */
    boolean overValue(int left, int top, double mouseX, double mouseY) {
        return FilterWindowScreen.in(mouseX, mouseY, left + x + VALUE_OFFSET, top + y, VALUE_WIDTH, BUTTON);
    }

    boolean over(int left, int top, double mouseX, double mouseY) {
        return FilterWindowScreen.in(mouseX, mouseY, left + x, top + y, WIDTH, BUTTON);
    }

    /** Null if nothing was hit. */
    @Nullable AmountStep click(int left, int top, MouseButtonEvent event) {
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return null;
        }
        if (FilterWindowScreen.in(event.x(), event.y(), left + x, top + y, BUTTON, BUTTON)) {
            return event.hasControlDown() ? AmountStep.LEAST : event.hasShiftDown() ? AmountStep.STACK_LESS : AmountStep.LESS;
        }
        if (FilterWindowScreen.in(event.x(), event.y(), left + x + PLUS_OFFSET, top + y, BUTTON, BUTTON)) {
            return event.hasControlDown() ? AmountStep.MOST : event.hasShiftDown() ? AmountStep.STACK_MORE : AmountStep.MORE;
        }
        return null;
    }

    /** Null if nothing was hit. */
    @Nullable AmountStep scroll(int left, int top, double mouseX, double mouseY, double scrollY) {
        if (scrollY == 0 || !over(left, top, mouseX, mouseY)) {
            return null;
        }
        return scrollY > 0 ? AmountStep.MORE : AmountStep.LESS;
    }

    void extract(GuiGraphicsExtractor graphics, Font font, int left, int top, int mouseX, int mouseY, int now) {
        int minusLeft = left + x;
        int plusLeft = left + x + PLUS_OFFSET;
        int buttonTop = top + y;
        VanillaButton.extract(graphics, font, minusLeft, buttonTop, BUTTON, BUTTON, Component.literal("-"), mouseX, mouseY);
        VanillaButton.extract(graphics, font, plusLeft, buttonTop, BUTTON, BUTTON, Component.literal("+"), mouseX, mouseY);
        int valueLeft = left + x + VALUE_OFFSET;
        graphics.fill(valueLeft, buttonTop, valueLeft + VALUE_WIDTH, buttonTop + BUTTON, 0xFFA0A0A0);
        graphics.fill(valueLeft + 1, buttonTop + 1, valueLeft + VALUE_WIDTH - 1, buttonTop + BUTTON - 1, BLACK);
        String value = Integer.toString(now);
        graphics.text(font, value, valueLeft + (VALUE_WIDTH - font.width(value) + 1) / 2, buttonTop + 5, WHITE, false);
    }
}
