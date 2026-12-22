package com.skottie.justbelts.mixin.client;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.client.conveyor.BeltSurface;

import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.resources.Identifier;

/** Marks belt surface animations. Done here because the sprite name is not available later. */
@Mixin(targets = "net.minecraft.client.renderer.texture.SpriteContents$AnimatedTexture")
public abstract class SpriteAnimatedTextureMixin {
    @Shadow
    @Final
    SpriteContents this$0;

    @Inject(method = "createAnimationState", at = @At("RETURN"))
    private void justbelts$markBeltSurface(CallbackInfoReturnable<SpriteContents.AnimationState> info) {
        Identifier name = this$0.name();
        BeltSurface.Glide glide = name.getNamespace().equals(JustBelts.MODID) ? BeltSurface.glideOf(name.getPath()) : null;
        if (glide != null) {
            ((BeltSurface.Scrolling) info.getReturnValue()).justbelts$markGlide(glide);
        }
    }
}
