package com.skottie.justbelts.client.platform;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.jspecify.annotations.Nullable;

import com.mojang.blaze3d.platform.InputConstants;
import com.skottie.justbelts.client.render.TankLook;
import com.skottie.justbelts.platform.MekanismChemicals;
import com.skottie.justbelts.platform.NeoForgeTanks;
import com.skottie.justbelts.platform.TankContent;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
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
import net.minecraft.util.context.ContextKey;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.fluid.FluidTintSource;
import net.neoforged.neoforge.client.model.standalone.StandaloneModelKey;
import net.neoforged.neoforge.client.network.ClientPacketDistributor;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.transfer.fluid.FluidResource;

public final class NeoForgeClientPlatform implements ClientPlatform {
    /** NeoForge compares the keys by identity, so there is one per model. */
    private static final Map<Identifier, StandaloneModelKey<BlockStateModelPart>> STANDALONE = new ConcurrentHashMap<>();

    public static StandaloneModelKey<BlockStateModelPart> standaloneKey(Identifier model) {
        return STANDALONE.computeIfAbsent(model, id -> new StandaloneModelKey<>(id::toString));
    }

    @Override
    public void sendToServer(CustomPacketPayload payload) {
        ClientPacketDistributor.sendToServer(payload);
    }

    @Override
    public InputConstants.Key boundKey(KeyMapping mapping) {
        return mapping.getKey();
    }

    private record Key<T>(ContextKey<T> context) implements RenderKey<T> {
    }

    @Override
    public <T> RenderKey<T> renderKey(Identifier id) {
        return new Key<>(new ContextKey<>(id));
    }

    @Override
    @SuppressWarnings("unchecked") // only created by renderKey
    public <T> void putRenderData(LevelRenderState state, RenderKey<T> key, T value) {
        state.setRenderData(((Key<T>) key).context(), value);
    }

    @Override
    @SuppressWarnings("unchecked") // only created by renderKey
    public <T> @Nullable T renderData(LevelRenderState state, RenderKey<T> key) {
        return state.getRenderData(((Key<T>) key).context());
    }

    @Override
    public @Nullable BlockStateModelPart standaloneModel(Identifier model) {
        try {
            return Minecraft.getInstance().getModelManager().getStandaloneModel(standaloneKey(model));
        } catch (RuntimeException e) {
            return null;
        }
    }

    @Override
    public void collectParts(BlockStateModel model, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random,
            List<BlockStateModelPart> parts) {
        model.collectParts(level, pos, state, random, parts);
    }

    @Override
    public boolean hasMaterialFlag(BlockStateModel model, BlockAndTintGetter level, BlockPos pos, BlockState state, int flag) {
        return model.hasMaterialFlag(level, pos, state, flag);
    }

    @Override
    public void submitPictureInPicture(GuiGraphicsExtractor graphics, PictureInPictureRenderState state) {
        graphics.submitPictureInPictureRenderState(state);
    }

    @Override
    public @Nullable ScreenRectangle scissor(GuiGraphicsExtractor graphics) {
        return graphics.peekScissorStack();
    }

    @Override
    public TankLook tankLook(TankContent content) {
        if (NeoForgeTanks.MEKANISM && MekanismChemicals.is(content)) {
            return MekanismLooks.of(content);
        }
        FluidStack fluid = FluidResource.of(content.fluid(), content.components()).toStack(1);
        FluidTintSource tint = Minecraft.getInstance().getModelManager().getFluidStateModelSet().get(content.fluid().defaultFluidState()).fluidTintSource();
        return TankLook.ofFluid(content, tint == null ? -1 : tint.colorAsStack(fluid), content.fluid().getLightEmission());
    }

    @Override
    public @Nullable TankContent listed(Object ingredient) {
        return NeoForgeTanks.MEKANISM ? MekanismChemicals.listed(ingredient) : null;
    }

    @Override
    public RenderType renderType(String name, RenderSetup setup) {
        return RenderType.create(name, setup);
    }
}
