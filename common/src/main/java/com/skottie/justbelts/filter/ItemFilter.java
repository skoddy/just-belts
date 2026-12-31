package com.skottie.justbelts.filter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.stream.Stream;

import com.mojang.datafixers.util.Either;
import com.mojang.datafixers.util.Pair;
import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.Decoder;
import com.mojang.serialization.DynamicOps;
import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.platform.TankContent;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ItemLike;

/**
 * Filter with four slots for items and contents of tanks. Compares only the type ({@link ItemKey#kind}), not
 * components. An empty filter lets everything through.
 * @param slots always {@link #SLOTS} entries, {@link ItemKey#EMPTY} if empty
 */
public record ItemFilter(List<ItemKey> slots) {
    public static final int SLOTS = 4;
    public static final ItemFilter NONE = new ItemFilter(Collections.nCopies(SLOTS, ItemKey.EMPTY));

    /** Items are only their name. */
    private static final Codec<ItemKey> SLOT_CODEC = Codec.either(BuiltInRegistries.ITEM.byNameCodec(), TankContent.CODEC)
            .xmap(ItemFilter::joined, ItemFilter::split);
    static final StreamCodec<RegistryFriendlyByteBuf, ItemKey> SLOT_STREAM_CODEC = ByteBufCodecs
            .either(ByteBufCodecs.registry(Registries.ITEM), TankContent.KIND_STREAM_CODEC).map(ItemFilter::joined, ItemFilter::split);

    /** For saves: an item that no longer exists leaves its slot empty, and what cannot be read at all loads as {@link #NONE}. */
    public static final Codec<ItemFilter> CODEC = orElse(orElse(SLOT_CODEC, ItemKey.EMPTY, "An item of a filter could not be read, its slot is empty now").listOf()
            .comapFlatMap(slots -> slots.size() == SLOTS ? DataResult.success(new ItemFilter(slots))
                    : DataResult.error(() -> "A filter has " + SLOTS + " slots, not " + slots.size()), ItemFilter::slots), NONE, "A filter could not be read, it lets nothing through");
    public static final StreamCodec<RegistryFriendlyByteBuf, ItemFilter> STREAM_CODEC = SLOT_STREAM_CODEC
            .apply(ByteBufCodecs.list(SLOTS)).map(ItemFilter::of, ItemFilter::slots);

    public ItemFilter {
        slots = slots.stream().map(ItemKey::kind).toList();
        if (slots.size() != SLOTS) {
            throw new IllegalArgumentException("A filter has " + SLOTS + " slots, not " + slots.size());
        }
    }

    /** One broken entry must not invalidate the whole save. {@link Codec#orElse} would hide the error, so this is done by hand. */
    private static <F> Codec<F> orElse(Codec<F> codec, F fallback, String lost) {
        return Codec.of(codec, new Decoder<>() {
            @Override
            public <T> DataResult<Pair<F, T>> decode(DynamicOps<T> ops, T input) {
                DataResult<Pair<F, T>> result = codec.decode(ops, input);
                if (result.isSuccess()) {
                    return result;
                }
                JustBelts.LOGGER.error("{}: {}", lost, result.error().map(DataResult.Error::message).orElse(""));
                return DataResult.success(Pair.of(fallback, input));
            }
        });
    }

    private static ItemKey joined(Either<Item, TankContent> slot) {
        return slot.map(ItemKey::of, ItemKey::of);
    }

    private static Either<Item, TankContent> split(ItemKey slot) {
        TankContent content = slot.tank();
        return content == null ? Either.left(slot.item()) : Either.right(content);
    }

    /** Entries beyond {@link #SLOTS} are dropped. */
    public static ItemFilter of(List<ItemKey> keys) {
        return new ItemFilter(Stream.concat(keys.stream(), NONE.slots.stream()).limit(SLOTS).toList());
    }

    public static ItemFilter of(ItemLike... items) {
        return of(Stream.of(items).map(ItemKey::of).toList());
    }

    public boolean isNone() {
        return slots.stream().allMatch(ItemKey::isEmpty);
    }

    public boolean matches(ItemKey key) {
        return !key.isEmpty() && indexOf(key) >= 0;
    }

    /** -1 if no slot holds it. */
    private int indexOf(ItemKey key) {
        for (int slot = 0; slot < SLOTS; slot++) {
            if (slots.get(slot).sameKind(key)) {
                return slot;
            }
        }
        return -1;
    }

    /** {@link ItemKey#EMPTY} if empty. */
    public ItemKey key(int slot) {
        return slots.get(slot);
    }

    /** Returns this filter unchanged if the slot is invalid or another slot already holds the same. */
    public ItemFilter with(int slot, ItemKey key) {
        if (slot < 0 || slot >= SLOTS || !key.isEmpty() && matches(key) && indexOf(key) != slot) {
            return this;
        }
        List<ItemKey> changed = new ArrayList<>(slots);
        changed.set(slot, key);
        return new ItemFilter(changed);
    }

    /** First entry, shown as the filter's icon. */
    public ItemKey picture() {
        return slots.stream().filter(key -> !key.isEmpty()).findFirst().orElse(ItemKey.EMPTY);
    }

    /** First empty slot or -1. */
    public int firstFree() {
        return indexOf(ItemKey.EMPTY);
    }
}
