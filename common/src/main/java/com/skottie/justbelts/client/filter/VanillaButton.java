package com.skottie.justbelts.client.filter;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/** Vanilla-style button. Not a widget, because the screen needs the Shift and Ctrl state of the click. */
final class VanillaButton {
    private static final Identifier SURFACE = Identifier.withDefaultNamespace("widget/button");
    private static final Identifier HIGHLIGHTED = Identifier.withDefaultNamespace("widget/button_highlighted");
    private static final int WHITE = 0xFFFFFFFF;

    private VanillaButton() {
    }

    static void extract(GuiGraphicsExtractor graphics, Font font, int x, int y, int width, int height, Component label, int mouseX, int mouseY) {
        boolean hovered = FilterWindowScreen.in(mouseX, mouseY, x, y, width, height);
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, hovered ? HIGHLIGHTED : SURFACE, x, y, width, height);
        graphics.text(font, label, x + (width - font.width(label) + 1) / 2, y + (height - 8) / 2, WHITE, true);
    }
}
