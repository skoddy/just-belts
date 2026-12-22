package com.skottie.justbelts.client.render;

import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.state.level.BlockOutlineRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;

/** Draws a custom block outline instead of the vanilla one. */
@FunctionalInterface
public interface OutlineDrawer {
    void draw(BlockOutlineRenderState outline, MultiBufferSource.BufferSource buffers, PoseStack pose, LevelRenderState levelState);
}
