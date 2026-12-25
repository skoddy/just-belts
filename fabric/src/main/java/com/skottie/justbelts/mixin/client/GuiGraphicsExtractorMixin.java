package com.skottie.justbelts.mixin.client;

import java.util.List;
import java.util.Optional;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.skottie.justbelts.client.tooltip.WidgetTooltips;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;

/**
 * Adds our tooltip parts where vanilla builds a tooltip directly from a stack, like NeoForge's {@code
 * RenderTooltipEvent.GatherComponents}. Widgets are handled by {@code WidgetTooltipPartsMixin}.
 */
@Mixin(GuiGraphicsExtractor.class)
public abstract class GuiGraphicsExtractorMixin {
    /** Used by villager trades and item display widgets. */
    @WrapOperation(
            method = {"setTooltipForNextFrame(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;II)V",
                "setTooltipForNextFrame(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;"
                        + "Lnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;II)V"},
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;createTooltipComponents("
                    + "Ljava/util/List;Ljava/util/Optional;)Ljava/util/List;"))
    private List<ClientTooltipComponent> justbelts$itemParts(List<Component> lines, Optional<TooltipComponent> image,
            Operation<List<ClientTooltipComponent>> original, @Local(argsOnly = true) ItemStack stack) {
        return WidgetTooltips.gather(stack, lines, original.call(lines, image));
    }
}
