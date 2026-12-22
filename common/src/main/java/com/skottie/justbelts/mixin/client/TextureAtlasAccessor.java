package com.skottie.justbelts.mixin.client;

import java.util.List;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.TextureAtlas;

/** Gives {@code BeltSurface} access to the animations and their upload. */
@Mixin(TextureAtlas.class)
public interface TextureAtlasAccessor {
    @Accessor("animatedTexturesStates")
    List<SpriteContents.AnimationState> justbelts$animationStates();

    @Invoker("uploadAnimationFrames")
    void justbelts$uploadAnimationFrames();
}
