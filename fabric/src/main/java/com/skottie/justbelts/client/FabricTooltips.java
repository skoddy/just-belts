package com.skottie.justbelts.client;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * Adds the drawn tooltip parts ({@link ItemTooltips#parts}) on Fabric, which has no event with both the stack and the
 * components. Mixins around the vanilla tooltip calls set the current stack instead ({@code GuiGraphicsExtractorMixin},
 * {@code AbstractContainerScreenMixin}, {@code GhostSlotsMixin}). Render thread only.
 */
public final class FabricTooltips {
    /** Stack of the current tooltip, or empty. */
    private static ItemStack drawn = ItemStack.EMPTY;

    private FabricTooltips() {
    }

    /** Returns the previous stack for {@link #end}. */
    public static ItemStack start(ItemStack stack) {
        ItemStack before = drawn;
        drawn = stack;
        return before;
    }

    public static void end(ItemStack before) {
        drawn = before;
    }

    /**
     * Returns a new list with our parts, or {@code components} itself for other items. That list can be unmodifiable.
     */
    public static List<ClientTooltipComponent> gather(List<Component> lines, List<ClientTooltipComponent> components) {
        if (drawn.isEmpty() || lines.isEmpty() || components.isEmpty()) {
            return components;
        }
        List<ClientTooltipComponent> parts = ItemTooltips.parts(drawn, lines.getFirst(), Minecraft.getInstance().hasShiftDown());
        if (parts.isEmpty()) {
            return components;
        }
        List<ClientTooltipComponent> gathered = new ArrayList<>(components);
        ItemTooltips.ownLineUp(drawn, lines, gathered);
        gathered.set(0, parts.getFirst());
        gathered.addAll(Math.min(1 + ItemTooltips.ownLines(drawn), gathered.size()), parts.subList(1, parts.size()));
        return gathered;
    }
}
