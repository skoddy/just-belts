package com.skottie.justbelts.client.filter;

import com.mojang.blaze3d.platform.InputConstants;
import com.skottie.justbelts.common.Parcel;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

/**
 * Stack size selector (1 to 64). Clicks step by 1, with Shift by 8, with Ctrl to the limit. Also reacts to the mouse
 * wheel. Coordinates are relative to the window.
 */
final class StackSizeControl {
    private static final int BUTTON = 16;
    private static final int VALUE_OFFSET = 18;
    private static final int VALUE_WIDTH = 32;
    private static final int PLUS_OFFSET = 52;
    private static final int LABEL_ABOVE = 12;
    private static final int STEP = 8;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int BLACK = 0xFF000000;

    static final int WIDTH = 68;

    private final int x;
    private final int y;

    StackSizeControl(int x, int y) {
        this.x = x;
        this.y = y;
    }

    /** Next multiple of 8, starting from 1. */
    private static int stepUp(int value) {
        return value < STEP ? STEP : (value / STEP + 1) * STEP;
    }

    private static int stepDown(int value) {
        return value <= STEP ? 1 : ((value + STEP - 1) / STEP - 1) * STEP;
    }

    static int plus(int now, boolean shift, boolean control) {
        return Math.clamp(control ? Parcel.MAX_COUNT : shift ? stepUp(now) : now + 1, 1, Parcel.MAX_COUNT);
    }

    static int minus(int now, boolean shift, boolean control) {
        return Math.clamp(control ? 1 : shift ? stepDown(now) : now - 1, 1, Parcel.MAX_COUNT);
    }

    boolean over(int left, int top, double mouseX, double mouseY) {
        return FilterWindowScreen.in(mouseX, mouseY, left + x, top + y, PLUS_OFFSET + BUTTON, BUTTON);
    }

    /** New stack size, or -1 if nothing was hit. */
    int click(int left, int top, MouseButtonEvent event, int now) {
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return -1;
        }
        if (FilterWindowScreen.in(event.x(), event.y(), left + x, top + y, BUTTON, BUTTON)) {
            return minus(now, event.hasShiftDown(), event.hasControlDown());
        }
        if (FilterWindowScreen.in(event.x(), event.y(), left + x + PLUS_OFFSET, top + y, BUTTON, BUTTON)) {
            return plus(now, event.hasShiftDown(), event.hasControlDown());
        }
        return -1;
    }

    /** New stack size, or -1 if nothing was hit. */
    int scroll(int left, int top, double mouseX, double mouseY, double scrollY, int now) {
        if (scrollY == 0 || !over(left, top, mouseX, mouseY)) {
            return -1;
        }
        return Math.clamp(now + (scrollY > 0 ? 1 : -1), 1, Parcel.MAX_COUNT);
    }

    void extract(GuiGraphicsExtractor graphics, Font font, int left, int top, int mouseX, int mouseY, int now) {
        graphics.text(font, FilterTexts.text("stack.label"), left + x + 1, top + y - LABEL_ABOVE, FilterWindowScreen.LABEL, false);
        int minusLeft = left + x;
        int plusLeft = left + x + PLUS_OFFSET;
        int buttonTop = top + y;
        VanillaButton.extract(graphics, font, minusLeft, buttonTop, BUTTON, BUTTON, Component.literal("-"), mouseX, mouseY);
        VanillaButton.extract(graphics, font, plusLeft, buttonTop, BUTTON, BUTTON, Component.literal("+"), mouseX, mouseY);
        int valueLeft = left + x + VALUE_OFFSET;
        graphics.fill(valueLeft, buttonTop, valueLeft + VALUE_WIDTH, buttonTop + BUTTON, 0xFFA0A0A0);
        graphics.fill(valueLeft + 1, buttonTop + 1, valueLeft + VALUE_WIDTH - 1, buttonTop + BUTTON - 1, BLACK);
        String value = Integer.toString(now);
        graphics.text(font, value, valueLeft + (VALUE_WIDTH - font.width(value)) / 2, buttonTop + 4, WHITE, false);
    }
}
