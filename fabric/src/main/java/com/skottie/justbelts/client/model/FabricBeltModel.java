package com.skottie.justbelts.client.model;

import java.io.IOException;
import java.io.Reader;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.function.Predicate;

import org.jspecify.annotations.Nullable;

import com.mojang.serialization.JsonOps;
import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.client.conveyor.BeltModel;
import com.skottie.justbelts.registry.ModBlocks;

import net.fabricmc.fabric.api.client.model.loading.v1.ModelLoadingPlugin;
import net.fabricmc.fabric.api.client.model.loading.v1.PreparableModelLoadingPlugin;
import net.fabricmc.fabric.api.client.renderer.v1.mesh.QuadEmitter;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.PreparableReloadListener;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Fabric version of the {@link BeltModel}. Vanilla only understands the "variants" fallback in the blockstate file, so
 * this reads the parts itself and assigns the models to the block states.
 */
public final class FabricBeltModel extends BeltModel {
    private static final FileToIdConverter BLOCKSTATES = FileToIdConverter.json("blockstates");

    private FabricBeltModel(Shared shared, BlockState state) {
        super(shared, state);
    }

    public static void register() {
        PreparableModelLoadingPlugin.register(FabricBeltModel::load, FabricBeltModel::initialize);
    }

    private static CompletableFuture<Map<Block, Map<BlockState, BlockStateModel.UnbakedRoot>>> load(PreparableReloadListener.SharedState state,
            Executor executor) {
        return CompletableFuture.supplyAsync(() -> read(state.resourceManager()), executor);
    }

    /** Belts with an unreadable file are logged and use the fallback. */
    private static Map<Block, Map<BlockState, BlockStateModel.UnbakedRoot>> read(ResourceManager resources) {
        Map<Block, Map<BlockState, BlockStateModel.UnbakedRoot>> models = new HashMap<>();
        for (Block block : List.of(ModBlocks.SIMPLE_BELT.get(), ModBlocks.SWIFT_BELT.get(), ModBlocks.RAPID_BELT.get(), ModBlocks.LIGHTSPEED_BELT.get())) {
            Identifier file = BLOCKSTATES.idToFile(BuiltInRegistries.BLOCK.getKey(block));
            Resource resource = resources.getResource(file).orElse(null);
            if (resource == null) {
                JustBelts.LOGGER.error("Missing blockstate file {}", file);
                continue;
            }
            try (Reader reader = resource.openAsReader()) {
                BeltModel.Definition definition = BeltModel.Definition.MAP_CODEC.codec().parse(JsonOps.INSTANCE, GsonHelper.parse(reader))
                        .getOrThrow(message -> new IllegalArgumentException(message));
                models.put(block, definition.instantiate(block.getStateDefinition(), FabricBeltModel::new));
            } catch (IOException | RuntimeException e) {
                JustBelts.LOGGER.error("Could not read the belt model in {}", file, e);
            }
        }
        return models;
    }

    private static void initialize(Map<Block, Map<BlockState, BlockStateModel.UnbakedRoot>> models, ModelLoadingPlugin.Context context) {
        models.forEach((block, states) -> context.registerBlockStateResolver(block, resolver -> states.forEach(resolver::setModel)));
    }

    @Override
    public void emitQuads(QuadEmitter emitter, BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, Predicate<Direction> cullTest) {
        long seed = random.nextLong();
        for (BlockStateModel model : models(level, pos)) {
            random.setSeed(seed);
            model.emitQuads(emitter, level, pos, state, random, cullTest);
        }
    }

    @Override
    public @Nullable Object createGeometryKey(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
        return geometryKey(models(level, pos), random, model -> model.createGeometryKey(level, pos, state, random));
    }

    @Override
    public Material.Baked particleMaterial(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        return firstPart().particleMaterial(level, pos, state);
    }

    @Override
    public int materialFlags(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random) {
        long seed = random.nextLong();
        int flags = 0;
        for (BlockStateModel model : models(level, pos)) {
            random.setSeed(seed);
            flags |= model.materialFlags(level, pos, state, random);
        }
        return flags;
    }
}
