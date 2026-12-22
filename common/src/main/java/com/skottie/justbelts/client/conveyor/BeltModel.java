package com.skottie.justbelts.client.conveyor;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.skottie.justbelts.conveyor.BeltEnd;
import com.skottie.justbelts.conveyor.BeltEnds;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntList;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.block.dispatch.multipart.KeyValueCondition;
import net.minecraft.client.resources.model.ModelBaker;
import net.minecraft.client.resources.model.ResolvableModel;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.util.ExtraCodecs;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import org.jspecify.annotations.Nullable;

/**
 * Belt block model. Works like a multipart model, but parts can also depend on the belt's ends ({@link BeltEnds}),
 * which are not part of the block state. In a level the ends are derived from neighboring blocks. Without a level both
 * ends are plain.
 * <p>The parts are listed under "parts" in the blockstate file ({@link Definition}).
 */
@SuppressWarnings("deprecation") // deprecated by NeoForge, but still called when there is no level
public abstract class BeltModel implements BlockStateModel {
    /** Condition key for the input end. */
    public static final String BACK = "back";
    /** Condition key for the output end. */
    public static final String FRONT = "front";
    private static final int EVERY_END = (1 << BeltEnd.values().length) - 1;

    protected final Shared shared;
    private final BlockState state;
    /** Indices of the parts whose block state condition matches. */
    private final int[] candidates;
    /** Cached per {@link BeltEnds#pack}. */
    private @Nullable List<BlockStateModel> @Nullable [] byEnds;

    protected BeltModel(Shared shared, BlockState state) {
        this.shared = shared;
        this.state = state;
        candidates = shared.candidates(state).toIntArray();
    }

    protected final List<BlockStateModel> models(BlockGetter level, BlockPos pos) {
        return models(BeltEnds.of(level, pos, state).pack());
    }

    /**
     * Called from several meshing threads. The lists are never modified once stored, so a race only builds one twice.
     */
    @SuppressWarnings("unchecked")
    private List<BlockStateModel> models(int ends) {
        List<BlockStateModel>[] known = byEnds;
        if (known == null) {
            known = new List[BeltEnds.COUNT];
            byEnds = known;
        }
        List<BlockStateModel> models = known[ends];
        if (models == null) {
            models = shared.select(candidates, BeltEnds.unpack(ends));
            known[ends] = models;
        }
        return models;
    }

    @Override
    public void collectParts(RandomSource random, List<BlockStateModelPart> parts) {
        long seed = random.nextLong();
        for (BlockStateModel model : models(BeltEnds.PLAIN.pack())) {
            random.setSeed(seed);
            model.collectParts(random, parts);
        }
    }

    @Override
    public Material.Baked particleMaterial() {
        return shared.particle;
    }

    @Override
    public int materialFlags() {
        return shared.materialFlags;
    }

    /** Used for particles, as in vanilla multipart models. */
    protected final BlockStateModel firstPart() {
        return shared.models.getFirst();
    }

    /** Combined geometry key of all models, null if one of them has none. */
    protected static @Nullable Object geometryKey(List<BlockStateModel> models, RandomSource random, Function<BlockStateModel, @Nullable Object> keyOf) {
        long seed = random.nextLong();
        if (models.size() == 1) {
            random.setSeed(seed);
            return keyOf.apply(models.getFirst());
        }
        List<Object> keys = new ArrayList<>(models.size());
        for (BlockStateModel model : models) {
            random.setSeed(seed);
            Object key = keyOf.apply(model);
            if (key == null) {
                return null;
            }
            keys.add(key);
        }
        return new GeometryKey(keys);
    }

    private record GeometryKey(List<Object> parts) {
    }

    @FunctionalInterface
    public interface Factory {
        BeltModel create(Shared shared, BlockState state);
    }

    /** Contents of the blockstate file. "variants" is the fallback for readers that only know vanilla blockstates. */
    public record Definition(List<Part> parts, Map<String, BlockStateModel.Unbaked> fallback) {
        public static final MapCodec<Definition> MAP_CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
                        ExtraCodecs.nonEmptyList(Part.CODEC.listOf()).fieldOf("parts").forGetter(Definition::parts),
                        Codec.unboundedMap(Codec.STRING, BlockStateModel.Unbaked.CODEC).optionalFieldOf("variants", Map.of())
                                .forGetter(Definition::fallback))
                .apply(instance, Definition::new));

        public Map<BlockState, BlockStateModel.UnbakedRoot> instantiate(StateDefinition<Block, BlockState> states, Factory factory) {
            Unbaked root = new Unbaked(this, states, factory);
            Map<BlockState, BlockStateModel.UnbakedRoot> models = new HashMap<>();
            for (BlockState state : states.getPossibleStates()) {
                models.put(state, root);
            }
            return models;
        }
    }

    /** One model part. Condition values can be combined with "|" as in vanilla multipart. */
    public record Part(Optional<KeyValueCondition> when, BlockStateModel.Unbaked apply) {
        public static final Codec<Part> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                        KeyValueCondition.CODEC.optionalFieldOf("when").forGetter(Part::when),
                        BlockStateModel.Unbaked.CODEC.fieldOf("apply").forGetter(Part::apply))
                .apply(instance, Part::new));
    }

    /** Shares the baked parts between all states of a block. */
    private static final class Unbaked implements BlockStateModel.UnbakedRoot {
        private final List<Part> parts;
        private final Conditions conditions;
        private final Factory factory;
        private final ModelBaker.SharedOperationKey<Shared> sharedKey = new ModelBaker.SharedOperationKey<>() {
            @Override
            public Shared compute(ModelBaker baker) {
                List<BlockStateModel> models = new ArrayList<>(parts.size());
                for (Part part : parts) {
                    models.add(part.apply().bake(baker));
                }
                return new Shared(List.copyOf(models), conditions);
            }
        };

        Unbaked(Definition definition, StateDefinition<Block, BlockState> states, Factory factory) {
            parts = definition.parts();
            conditions = Conditions.of(parts, states);
            this.factory = factory;
        }

        @Override
        public Object visualEqualityGroup(BlockState state) {
            record Key(Unbaked model, IntList candidates) {
            }
            return new Key(this, conditions.candidates(state));
        }

        @Override
        public void resolveDependencies(ResolvableModel.Resolver resolver) {
            parts.forEach(part -> part.apply().resolveDependencies(resolver));
        }

        @Override
        public BlockStateModel bake(BlockState state, ModelBaker baker) {
            return factory.create(baker.compute(sharedKey), state);
        }
    }

    /** One block state test per part, plus a bit set of accepted ends for each side. */
    record Conditions(List<Predicate<BlockState>> stateTests, int[] backs, int[] fronts) {
        static Conditions of(List<Part> parts, StateDefinition<Block, BlockState> states) {
            List<Predicate<BlockState>> stateTests = new ArrayList<>(parts.size());
            int[] backs = new int[parts.size()];
            int[] fronts = new int[parts.size()];
            for (int part = 0; part < parts.size(); part++) {
                Map<String, KeyValueCondition.Terms> stateTerms = new LinkedHashMap<>();
                backs[part] = EVERY_END;
                fronts[part] = EVERY_END;
                for (Map.Entry<String, KeyValueCondition.Terms> test : parts.get(part).when().map(KeyValueCondition::tests).orElse(Map.of()).entrySet()) {
                    switch (test.getKey()) {
                        case BACK -> backs[part] = ends(test.getKey(), test.getValue());
                        case FRONT -> fronts[part] = ends(test.getKey(), test.getValue());
                        default -> stateTerms.put(test.getKey(), test.getValue());
                    }
                }
                stateTests.add(stateTerms.isEmpty() ? state -> true : new KeyValueCondition(stateTerms).instantiate(states));
            }
            return new Conditions(List.copyOf(stateTests), backs, fronts);
        }

        /** Accepted ends as a bit set by {@link BeltEnd#ordinal}. */
        private static int ends(String key, KeyValueCondition.Terms terms) {
            int accepted = 0;
            for (KeyValueCondition.Term term : terms.entries()) {
                BeltEnd end = Arrays.stream(BeltEnd.values()).filter(value -> value.getSerializedName().equals(term.value())).findFirst()
                        .orElseThrow(() -> new IllegalArgumentException(String.format(Locale.ROOT, "Unknown value '%s' of '%s'", term.value(), key)));
                accepted |= term.negated() ? EVERY_END & ~(1 << end.ordinal()) : 1 << end.ordinal();
            }
            return accepted;
        }

        IntList candidates(BlockState state) {
            IntList candidates = new IntArrayList();
            for (int part = 0; part < stateTests.size(); part++) {
                if (stateTests.get(part).test(state)) {
                    candidates.add(part);
                }
            }
            return candidates;
        }

        IntList select(int[] candidates, BeltEnds ends) {
            int back = 1 << ends.back().ordinal();
            int front = 1 << ends.front().ordinal();
            IntList selected = new IntArrayList();
            for (int part : candidates) {
                if ((backs[part] & back) != 0 && (fronts[part] & front) != 0) {
                    selected.add(part);
                }
            }
            return selected;
        }
    }

    /** Baked parts and conditions shared by all states of a block. */
    public static final class Shared {
        private final List<BlockStateModel> models;
        private final Conditions conditions;
        private final Material.Baked particle;
        private final int materialFlags;

        private Shared(List<BlockStateModel> models, Conditions conditions) {
            this.models = models;
            this.conditions = conditions;
            particle = models.getFirst().particleMaterial();
            int flags = 0;
            for (BlockStateModel model : models) {
                flags |= model.materialFlags();
            }
            materialFlags = flags;
        }

        IntList candidates(BlockState state) {
            return conditions.candidates(state);
        }

        List<BlockStateModel> select(int[] candidates, BeltEnds ends) {
            IntList selected = conditions.select(candidates, ends);
            List<BlockStateModel> chosen = new ArrayList<>(selected.size());
            selected.forEach(part -> chosen.add(models.get(part)));
            return List.copyOf(chosen);
        }
    }
}
