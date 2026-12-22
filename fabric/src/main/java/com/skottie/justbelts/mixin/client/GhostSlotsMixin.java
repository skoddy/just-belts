package com.skottie.justbelts.mixin.client;

import java.util.List;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.skottie.justbelts.client.FabricTooltips;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.recipebook.GhostSlots;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/** Passes the ghost ingredient of the recipe book to {@link FabricTooltips}. */
@Mixin(GhostSlots.class)
public abstract class GhostSlotsMixin {
    @WrapOperation(method = "extractTooltip", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/gui/GuiGraphicsExtractor;setComponentTooltipForNextFrame(Lnet/minecraft/client/gui/Font;"
                    + "Ljava/util/List;IILnet/minecraft/resources/Identifier;)V"))
    private void justbelts$ghostTooltip(GuiGraphicsExtractor graphics, Font font, List<Component> lines, int x, int y, Identifier style,
            Operation<Void> original, @Local ItemStack item) {
        ItemStack before = FabricTooltips.start(item);
        try {
            original.call(graphics, font, lines, x, y, style);
        } finally {
            FabricTooltips.end(before);
        }
    }
}
