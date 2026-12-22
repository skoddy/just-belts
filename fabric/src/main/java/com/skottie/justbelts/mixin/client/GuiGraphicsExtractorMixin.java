package com.skottie.justbelts.mixin.client;

import java.util.List;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.skottie.justbelts.client.FabricTooltips;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipPositioner;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/**
 * Adds our tooltip parts where vanilla builds item tooltips, like NeoForge's {@code
 * RenderTooltipEvent.GatherComponents}.
 */
@Mixin(GuiGraphicsExtractor.class)
public abstract class GuiGraphicsExtractorMixin {
    /** Used by the stonecutter, villager trades and item display widgets. */
    @WrapMethod(method = "setTooltipForNextFrame(Lnet/minecraft/client/gui/Font;Lnet/minecraft/world/item/ItemStack;II)V")
    private void justbelts$itemTooltip(Font font, ItemStack stack, int x, int y, Operation<Void> original) {
        ItemStack before = FabricTooltips.start(stack);
        try {
            original.call(font, stack, x, y);
        } finally {
            FabricTooltips.end(before);
        }
    }

    @WrapOperation(
            method = "setTooltipForNextFrame(Lnet/minecraft/client/gui/Font;Ljava/util/List;Ljava/util/Optional;II"
                    + "Lnet/minecraft/resources/Identifier;Z)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;setTooltipForNextFrameInternal("
                    + "Lnet/minecraft/client/gui/Font;Ljava/util/List;II"
                    + "Lnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;"
                    + "Lnet/minecraft/resources/Identifier;ZZ)V"))
    private void justbelts$gatherParts(GuiGraphicsExtractor graphics, Font font, List<ClientTooltipComponent> components, int x, int y,
            ClientTooltipPositioner positioner, Identifier style, boolean replace, boolean extraSpace, Operation<Void> original,
            @Local(argsOnly = true) List<Component> lines) {
        original.call(graphics, font, FabricTooltips.gather(lines, components), x, y, positioner, style, replace, extraSpace);
    }

    /** Overload without an image, used by recipe book ghost slots. Its component list is unmodifiable. */
    @WrapOperation(
            method = "setComponentTooltipForNextFrame(Lnet/minecraft/client/gui/Font;Ljava/util/List;II"
                    + "Lnet/minecraft/resources/Identifier;)V",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;setTooltipForNextFrameInternal("
                    + "Lnet/minecraft/client/gui/Font;Ljava/util/List;II"
                    + "Lnet/minecraft/client/gui/screens/inventory/tooltip/ClientTooltipPositioner;"
                    + "Lnet/minecraft/resources/Identifier;Z)V"))
    private void justbelts$gatherComponentParts(GuiGraphicsExtractor graphics, Font font, List<ClientTooltipComponent> components, int x,
            int y, ClientTooltipPositioner positioner, Identifier style, boolean replace, Operation<Void> original,
            @Local(argsOnly = true) List<Component> lines) {
        original.call(graphics, font, FabricTooltips.gather(lines, components), x, y, positioner, style, replace);
    }
}
