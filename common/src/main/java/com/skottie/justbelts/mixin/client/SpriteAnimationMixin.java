package com.skottie.justbelts.mixin.client;

import org.jspecify.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.skottie.justbelts.client.conveyor.BeltSurface;

import net.minecraft.client.renderer.texture.SpriteContents;

/**
 * Stops vanilla from advancing the belt textures, {@link BeltSurface} does that per frame. The tick method itself still
 * runs, because Sodium uses it to track visible sprites. The frame is restored afterwards.
 */
@Mixin(SpriteContents.AnimationState.class)
public abstract class SpriteAnimationMixin implements BeltSurface.Scrolling {
    @Shadow
    private int frame;
    @Shadow
    private int subFrame;
    @Shadow
    private boolean isDirty;

    @Unique
    private BeltSurface.@Nullable Glide justbelts$glide;
    /** Frame set by {@link BeltSurface}, and how far it is blended with the next one. */
    @Unique
    private int justbelts$shown;
    @Unique
    private int justbelts$blend;

    @Override
    public BeltSurface.@Nullable Glide justbelts$glide() {
        return justbelts$glide;
    }

    @Override
    public void justbelts$markGlide(BeltSurface.Glide glide) {
        justbelts$glide = glide;
    }

    @Override
    public void justbelts$show(int shown, int blend) {
        // only counts for a resource pack without interpolation
        isDirty = shown != frame;
        frame = shown;
        subFrame = blend;
        justbelts$shown = shown;
        justbelts$blend = blend;
    }

    /** Reverts the vanilla step. */
    @Inject(method = "tick", at = @At("TAIL"))
    private void justbelts$keepBeltSurface(CallbackInfo info) {
        if (justbelts$glide != null) {
            frame = justbelts$shown;
            subFrame = justbelts$blend;
            isDirty = false;
        }
    }
}
