package com.skottie.justbelts.client.model;

import com.mojang.serialization.MapCodec;
import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.client.conveyor.BeltModel;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.neoforged.neoforge.client.model.block.CustomBlockModelDefinition;
import net.neoforged.neoforge.client.registries.NeoForgeClientRegistries;
import net.neoforged.neoforge.registries.RegisterEvent;
import org.jspecify.annotations.Nullable;

/** NeoForge version of the {@link BeltModel}. The blockstate files refer to it by {@link #TYPE}. */
public final class NeoForgeBeltModel extends BeltModel {
    /** Value of {@code "neoforge:definition_type"}. */
    public static final Identifier TYPE = JustBelts.id("belt");

    private NeoForgeBeltModel(Shared shared, BlockState state) {
        super(shared, state);
    }

    /** A client registry, so it is filled here and not in the registry package. */
    public static void register(RegisterEvent event) {
        event.register(NeoForgeClientRegistries.Keys.BLOCK_STATE_MODEL_DISPATCHER_TYPE, TYPE, () -> Definition.MAP_CODEC);
    }

    @Override
    public void collectParts(BlockAndTintGetter level, BlockPos pos, BlockState state, RandomSource random, List<BlockStateModelPart> parts) {
        long seed = random.nextLong();
        for (BlockStateModel model : models(level, pos)) {
            random.setSeed(seed);
            model.collectParts(level, pos, state, random, parts);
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
    public int materialFlags(BlockAndTintGetter level, BlockPos pos, BlockState state) {
        int flags = 0;
        for (BlockStateModel model : models(level, pos)) {
            flags |= model.materialFlags(level, pos, state);
        }
        return flags;
    }

    public record Definition(BeltModel.Definition parts) implements CustomBlockModelDefinition {
        public static final MapCodec<Definition> MAP_CODEC = BeltModel.Definition.MAP_CODEC.xmap(Definition::new, Definition::parts);

        @Override
        public Map<BlockState, BlockStateModel.UnbakedRoot> instantiate(StateDefinition<Block, BlockState> states, Supplier<String> sourceSupplier) {
            return parts.instantiate(states, NeoForgeBeltModel::new);
        }

        @Override
        public MapCodec<? extends CustomBlockModelDefinition> codec() {
            return MAP_CODEC;
        }
    }
}
