package com.skottie.justbelts.client.tooltip;

import java.util.ArrayList;
import java.util.List;

import org.jspecify.annotations.Nullable;

import com.skottie.justbelts.client.ItemTooltips;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/**
 * Adds the drawn tooltip parts ({@link ItemTooltips#parts}) to the tooltips of widgets like slots. Those only pass on
 * text, and NeoForge has no event for them. {@code TooltipMixin} keeps the stack, {@code WidgetTooltipHolderMixin} sets it
 * here while the tooltip is built. Render thread only.
 */
public final class WidgetTooltips {
    /** Implemented by the vanilla {@code Tooltip}. */
    public interface ItemTooltip {
        void justbelts$setItem(ItemStack stack, List<Component> lines);

        /** Null for tooltips that were not made for an item. */
        @Nullable Drawn justbelts$drawn();
    }

    public record Drawn(ItemStack stack, List<Component> lines) {
    }

    /** Current widget tooltip, or null. */
    private static @Nullable Drawn drawn;

    private WidgetTooltips() {
    }

    /** @param tooltip null if the widget has none */
    public static void start(@Nullable ItemTooltip tooltip) {
        drawn = tooltip == null ? null : tooltip.justbelts$drawn();
    }

    public static void end() {
        drawn = null;
    }

    /**
     * {@link #gather(ItemStack, List, List)} for the current widget tooltip. Vanilla has already wrapped the lines of
     * {@code components}, so ours are made from the original ones.
     */
    public static List<ClientTooltipComponent> gather(List<ClientTooltipComponent> components) {
        if (drawn == null) {
            return components;
        }
        List<ClientTooltipComponent> lines = drawn.lines().stream().map(line -> ClientTooltipComponent.create(line.getVisualOrderText())).toList();
        List<ClientTooltipComponent> gathered = gather(drawn.stack(), drawn.lines(), lines);
        return gathered == lines ? components : gathered;
    }

    /**
     * Returns a new list with our parts, or {@code components} itself for other items. That list can be unmodifiable.
     */
    public static List<ClientTooltipComponent> gather(ItemStack stack, List<Component> lines, List<ClientTooltipComponent> components) {
        if (stack.isEmpty() || lines.isEmpty() || components.isEmpty()) {
            return components;
        }
        List<ClientTooltipComponent> parts = ItemTooltips.parts(stack, lines.getFirst(), Minecraft.getInstance().hasShiftDown());
        if (parts.isEmpty()) {
            return components;
        }
        List<ClientTooltipComponent> gathered = new ArrayList<>(components);
        ItemTooltips.ownLineUp(stack, lines, gathered);
        gathered.set(0, parts.getFirst());
        gathered.addAll(Math.min(1 + ItemTooltips.ownLines(stack), gathered.size()), parts.subList(1, parts.size()));
        return gathered;
    }
}
