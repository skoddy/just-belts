package com.skottie.justbelts.client.platform;

import java.util.List;

import org.jspecify.annotations.Nullable;

import com.mojang.blaze3d.platform.InputConstants;
import com.skottie.justbelts.client.render.TankLook;
import com.skottie.justbelts.platform.Services;
import com.skottie.justbelts.platform.TankContent;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

/** Client features that differ between loaders. */
public interface ClientPlatform {
    ClientPlatform INSTANCE = Services.load(ClientPlatform.class);

    void sendToServer(CustomPacketPayload payload);

    InputConstants.Key boundKey(KeyMapping mapping);

    <T> RenderKey<T> renderKey(Identifier id);

    <T> void putRenderData(LevelRenderState state, RenderKey<T> key, T value);

    <T> @Nullable T renderData(LevelRenderState state, RenderKey<T> key);

    /** Standalone block model. Null if it was not registered or the models are not baked yet. */
    @Nullable BlockStateModelPart standaloneModel(Identifier model);

    void collectParts(BlockStateModel model, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random,
            List<BlockStateModelPart> parts);

    boolean hasMaterialFlag(BlockStateModel model, BlockAndTintGetter level, BlockPos pos, BlockState state, int flag);

    void submitPictureInPicture(GuiGraphicsExtractor graphics, PictureInPictureRenderState state);

    @Nullable ScreenRectangle scissor(GuiGraphicsExtractor graphics);

    TankLook tankLook(TankContent content);

    /** What another mod's entry in a recipe viewer stands for, null if a filter can't hold it. */
    default @Nullable TankContent listed(Object ingredient) {
        return null;
    }

    /** Private in vanilla. */
    RenderType renderType(String name, RenderSetup setup);
}
