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
    /** Frame set by {@link BeltSurface}. */
    @Unique
    private int justbelts$shown;

    @Override
    public BeltSurface.@Nullable Glide justbelts$glide() {
        return justbelts$glide;
    }

    @Override
    public void justbelts$markGlide(BeltSurface.Glide glide) {
        justbelts$glide = glide;
    }

    @Override
    public void justbelts$show(int shown) {
        isDirty = shown != frame;
        frame = shown;
        subFrame = 0;
        justbelts$shown = shown;
    }

    /** Reverts the vanilla step. */
    @Inject(method = "tick", at = @At("TAIL"))
    private void justbelts$keepBeltSurface(CallbackInfo info) {
        if (justbelts$glide != null) {
            frame = justbelts$shown;
            subFrame = 0;
            isDirty = false;
        }
    }
}
