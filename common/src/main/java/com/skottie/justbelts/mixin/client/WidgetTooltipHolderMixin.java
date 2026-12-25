package com.skottie.justbelts.mixin.client;

import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.skottie.justbelts.client.tooltip.WidgetTooltips;

import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.WidgetTooltipHolder;

/** Sets the item of a widget's tooltip in {@link WidgetTooltips}. */
@Mixin(WidgetTooltipHolder.class)
public abstract class WidgetTooltipHolderMixin {
    @Shadow
    private @Nullable Tooltip tooltip;

    @Inject(method = "refreshTooltipForNextRenderPass", at = @At("HEAD"))
    private void justbelts$start(CallbackInfo callback) {
        WidgetTooltips.start((WidgetTooltips.ItemTooltip) tooltip);
    }

    @Inject(method = "refreshTooltipForNextRenderPass", at = @At("RETURN"))
    private void justbelts$end(CallbackInfo callback) {
        WidgetTooltips.end();
    }
}
