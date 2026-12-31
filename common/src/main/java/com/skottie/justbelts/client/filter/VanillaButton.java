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
    private static final Identifier PRESSED = Identifier.withDefaultNamespace("widget/button_disabled");
    private static final int WHITE = 0xFFFFFFFF;
    private static final int PALE = 0xFFD8D8D8;
    private static final int GRAY = 0xFF8C8C8C;

    private VanillaButton() {
    }

    static void extract(GuiGraphicsExtractor graphics, Font font, int x, int y, int width, int height, Component label, int mouseX, int mouseY) {
        boolean hovered = FilterWindowScreen.in(mouseX, mouseY, x, y, width, height);
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, hovered ? HIGHLIGHTED : SURFACE, x, y, width, height);
        graphics.text(font, label, x + (width - font.width(label) + 1) / 2, y + (height - 8) / 2, WHITE, true);
    }

    /** A switch with an icon ({@link PixelIcons}), pressed while it is on. */
    static void toggle(GuiGraphicsExtractor graphics, int x, int y, int width, int height, String[] icon, boolean on, int mouseX, int mouseY) {
        boolean hovered = FilterWindowScreen.in(mouseX, mouseY, x, y, width, height);
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, on ? PRESSED : hovered ? HIGHLIGHTED : SURFACE, x, y, width, height);
        PixelIcons.drawAround(graphics, x + width / 2, y + height / 2, icon, on ? WHITE : PALE);
    }

    /** One that does nothing right now. Not vanilla's dark one, which is a switch that is on here. */
    static void grayed(GuiGraphicsExtractor graphics, Font font, int x, int y, int width, int height, Component label) {
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SURFACE, x, y, width, height);
        graphics.text(font, label, x + (width - font.width(label) + 1) / 2, y + (height - 8) / 2, GRAY, false);
    }

    /** The same with an icon. */
    static void grayed(GuiGraphicsExtractor graphics, int x, int y, int width, int height, String[] icon) {
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SURFACE, x, y, width, height);
        PixelIcons.drawAround(graphics, x + width / 2, y + height / 2, icon, GRAY);
    }
}
