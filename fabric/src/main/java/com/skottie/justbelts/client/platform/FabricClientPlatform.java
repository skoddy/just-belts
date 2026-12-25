package com.skottie.justbelts.client.platform;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.jspecify.annotations.Nullable;

import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import com.mojang.blaze3d.platform.InputConstants;
import com.skottie.justbelts.client.render.TankLook;
import com.skottie.justbelts.platform.TankContent;

import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.model.loading.v1.ExtraModelKey;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.renderer.v1.Renderer;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.fabric.api.transfer.v1.client.fluid.FluidVariantRendering;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariantAttributes;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.rendertype.RenderSetup;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.SimpleModelWrapper;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.resources.model.geometry.QuadCollection;
import net.minecraft.client.resources.model.sprite.AtlasManager;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;

/** Fabric implementation of {@link ClientPlatform}. Fabric API makes the required vanilla internals accessible. */
public final class FabricClientPlatform implements ClientPlatform {
    /** Fabric compares the keys by identity, so there is one per model. */
    private static final Map<Identifier, ExtraModelKey<BlockStateModelPart>> STANDALONE = new ConcurrentHashMap<>();

    public static ExtraModelKey<BlockStateModelPart> standaloneKey(Identifier model) {
        return STANDALONE.computeIfAbsent(model, id -> ExtraModelKey.create(id::toString));
    }

    @Override
    public void sendToServer(CustomPacketPayload payload) {
        ClientPlayNetworking.send(payload);
    }

    @Override
    public InputConstants.Key boundKey(KeyMapping mapping) {
        return KeyMappingHelper.getBoundKeyOf(mapping);
    }

    private record Key<T>(RenderStateDataKey<T> data) implements RenderKey<T> {
    }

    @Override
    public <T> RenderKey<T> renderKey(Identifier id) {
        return new Key<>(RenderStateDataKey.create(id::toString));
    }

    @Override
    @SuppressWarnings("unchecked") // only created by renderKey
    public <T> void putRenderData(LevelRenderState state, RenderKey<T> key, T value) {
        state.setData(((Key<T>) key).data(), value);
    }

    @Override
    @SuppressWarnings("unchecked") // only created by renderKey
    public <T> @Nullable T renderData(LevelRenderState state, RenderKey<T> key) {
        return state.getData(((Key<T>) key).data());
    }

    @Override
    public @Nullable BlockStateModelPart standaloneModel(Identifier model) {
        try {
            return Minecraft.getInstance().getModelManager().getModel(standaloneKey(model));
        } catch (RuntimeException e) {
            return null;
        }
    }

    /** Collects the quads through Fabric's renderer, so models that depend on their neighbors work. */
    @Override
    public void collectParts(BlockStateModel model, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random,
            List<BlockStateModelPart> parts) {
        AtlasManager atlases = Minecraft.getInstance().getAtlasManager();
        QuadCollection.Builder quads = new QuadCollection.Builder();
        QuadEmitter emitter = Renderer.get().quadEmitter(quad -> {
            TextureAtlasSprite sprite = atlases.getAtlasOrThrow(quad.atlas().getId()).spriteFinder().find(quad);
            BakedQuad baked = quad.toBakedQuad(sprite);
            Direction cull = quad.cullFace();
            if (cull == null) {
                quads.addUnculledFace(baked);
            } else {
                quads.addCulledFace(cull, baked);
            }
        });
        model.emitQuads(emitter, level, pos, state, random, face -> false);
        QuadCollection geometry = quads.build();
        if (geometry != QuadCollection.EMPTY) {
            // ambient occlusion is not used for submitted models
            parts.add(new SimpleModelWrapper(geometry, true, model.particleMaterial(level, pos, state)));
        }
    }

    @Override
    public boolean hasMaterialFlag(BlockStateModel model, BlockAndTintGetter level, BlockPos pos, BlockState state, int flag) {
        return model.hasMaterialFlag(level, pos, state, RandomSource.create(state.getSeed(pos)), flag);
    }

    @Override
    public void submitPictureInPicture(GuiGraphicsExtractor graphics, PictureInPictureRenderState state) {
        graphics.guiRenderState.addPicturesInPictureState(state);
    }

    @Override
    public @Nullable ScreenRectangle scissor(GuiGraphicsExtractor graphics) {
        return graphics.scissorStack.peek();
    }

    @Override
    public TankLook tankLook(TankContent content) {
        FluidVariant fluid = FluidVariant.of(content.fluid(), content.components());
        return TankLook.ofFluid(content, FluidVariantRendering.getColor(fluid), FluidVariantAttributes.getLuminance(fluid));
    }

    @Override
    public RenderPipeline.Snippet debugFilledSnippet() {
        return RenderPipelines.DEBUG_FILLED_SNIPPET;
    }

    @Override
    public RenderType renderType(String name, RenderSetup setup) {
        return RenderType.create(name, setup);
    }
}
