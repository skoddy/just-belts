package com.skottie.justbelts.mixin.client;

import java.util.List;

import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.skottie.justbelts.client.tooltip.WidgetTooltips;

import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Keeps the item and its lines for {@link WidgetTooltips}. Vanilla only keeps the text. */
@Mixin(Tooltip.class)
public abstract class TooltipMixin implements WidgetTooltips.ItemTooltip {
    @Unique
    private WidgetTooltips.@Nullable Drawn justbelts$drawn;

    /** All widgets with an item (slots, recipe book, stonecutter) use this method. */
    @Inject(method = "createForItem(Ljava/util/List;Lnet/minecraft/network/chat/Component;Lnet/minecraft/world/item/ItemStack;)"
            + "Lnet/minecraft/client/gui/components/Tooltip;", at = @At("RETURN"))
    private static void justbelts$keepItem(List<Component> lines, @Nullable Component narration, ItemStack item,
            CallbackInfoReturnable<Tooltip> callback) {
        if (!lines.isEmpty()) {
            ((WidgetTooltips.ItemTooltip) callback.getReturnValue()).justbelts$setItem(item, lines);
        }
    }

    @Override
    public void justbelts$setItem(ItemStack stack, List<Component> lines) {
        justbelts$drawn = new WidgetTooltips.Drawn(stack, lines);
    }

    @Override
    public WidgetTooltips.@Nullable Drawn justbelts$drawn() {
        return justbelts$drawn;
    }
}
