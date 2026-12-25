package com.skottie.justbelts.platform;

import java.util.Locale;
import java.util.Optional;

import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import net.minecraft.core.HolderGetter;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;

/**
 * Something that is stored in tanks, without an amount.
 * @param registry fluids, or the registry of another mod
 */
public record TankContent(Identifier registry, Identifier id, DataComponentPatch components) {
    private static final Identifier FLUIDS = Registries.FLUID.identifier();
    /** The fluid that stands for none. */
    private static final Identifier EMPTY = Identifier.withDefaultNamespace("empty");

    /** Fails for contents that no longer exist. */
    public static final Codec<TankContent> CODEC = RecordCodecBuilder.<TankContent>create(instance -> instance.group(
            Identifier.CODEC.optionalFieldOf("registry", FLUIDS).forGetter(TankContent::registry),
            Identifier.CODEC.fieldOf("id").forGetter(TankContent::id),
            DataComponentPatch.CODEC.optionalFieldOf("components", DataComponentPatch.EMPTY).forGetter(TankContent::components)
    ).apply(instance, TankContent::new)).mapResult(new Codec.ResultFunction<>() {
        /** The registry can come from a datapack, so the one of the world is asked. */
        @Override
        public <T> DataResult<Pair<TankContent, T>> apply(DynamicOps<T> ops, T input, DataResult<Pair<TankContent, T>> read) {
            return read.flatMap(found -> found.getFirst().exists(key -> ops instanceof RegistryOps<T> world ? world.getter(key) : Optional.empty()) ? read
                    : DataResult.error(() -> "Unknown content of a tank: " + found.getFirst().id));
        }

        @Override
        public <T> DataResult<T> coApply(DynamicOps<T> ops, TankContent content, DataResult<T> written) {
            return written;
        }
    });

    public static final StreamCodec<RegistryFriendlyByteBuf, TankContent> STREAM_CODEC = StreamCodec.composite(
            Identifier.STREAM_CODEC, TankContent::registry,
            Identifier.STREAM_CODEC, TankContent::id,
            DataComponentPatch.STREAM_CODEC, TankContent::components,
            TankContent::new);

    /** Without components. */
    public static final StreamCodec<RegistryFriendlyByteBuf, TankContent> KIND_STREAM_CODEC = StreamCodec.composite(
            Identifier.STREAM_CODEC, TankContent::registry,
            Identifier.STREAM_CODEC, TankContent::id,
            (registry, id) -> new TankContent(registry, id, DataComponentPatch.EMPTY));

    public static TankContent of(Fluid fluid) {
        return of(fluid, DataComponentPatch.EMPTY);
    }

    public static TankContent of(Fluid fluid, DataComponentPatch components) {
        return new TankContent(FLUIDS, BuiltInRegistries.FLUID.getKey(fluid), components);
    }

    /** {@link Fluids#EMPTY} if it is not a fluid. */
    public Fluid fluid() {
        return registry.equals(FLUIDS) ? BuiltInRegistries.FLUID.getValue(id) : Fluids.EMPTY;
    }

    public boolean exists(HolderLookup.Provider registries) {
        return exists(registries::lookup);
    }

    private boolean exists(Lookup known) {
        ResourceKey<Registry<Object>> key = ResourceKey.createRegistryKey(registry);
        return !EMPTY.equals(id) && known.find(key).flatMap(getter -> getter.get(ResourceKey.create(key, id))).isPresent();
    }

    @FunctionalInterface
    private interface Lookup {
        Optional<? extends HolderGetter<Object>> find(ResourceKey<Registry<Object>> registry);
    }

    /** Of {@code count} units, as text in mB. */
    public static String amount(int count) {
        return String.format(Locale.ROOT, "%,d", (long) count * ItemStore.UNIT);
    }

    TankContent kind() {
        return components.isEmpty() ? this : new TankContent(registry, id, DataComponentPatch.EMPTY);
    }

    boolean sameKind(TankContent other) {
        return id.equals(other.id) && registry.equals(other.registry);
    }
}
