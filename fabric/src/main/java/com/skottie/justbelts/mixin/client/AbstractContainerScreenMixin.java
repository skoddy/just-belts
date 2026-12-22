package com.skottie.justbelts.mixin.client;

import java.util.List;
import java.util.Optional;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.skottie.justbelts.client.FabricTooltips;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.ItemStack;

/** Passes the hovered item to {@link FabricTooltips}. Vanilla only forwards its text lines. */
@Mixin(AbstractContainerScreen.class)
public abstract class AbstractContainerScreenMixin {
    @WrapOperation(method = "extractTooltip", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;setTooltipForNextFrame(Lnet/minecraft/client/gui/Font;Ljava/util/List;"
                    + "Ljava/util/Optional;IILnet/minecraft/resources/Identifier;Z)V"))
    private void justbelts$slotTooltip(GuiGraphicsExtractor graphics, Font font, List<Component> lines, Optional<TooltipComponent> image,
            int x, int y, Identifier style, boolean extraSpace, Operation<Void> original, @Local ItemStack item) {
        ItemStack before = FabricTooltips.start(item);
        try {
            original.call(graphics, font, lines, image, x, y, style, extraSpace);
        } finally {
            FabricTooltips.end(before);
        }
    }
}
