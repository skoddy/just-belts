package com.skottie.justbelts.filter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/**
 * Filter with four item slots. Compares only the item type, not components. An empty filter lets everything through.
 * @param slots always {@link #SLOTS} entries, {@link Items#AIR} if empty
 */
public record ItemFilter(List<Item> slots) {
    public static final int SLOTS = 4;
    public static final ItemFilter NONE = new ItemFilter(Collections.nCopies(SLOTS, Items.AIR));

    public static final Codec<ItemFilter> CODEC = BuiltInRegistries.ITEM.byNameCodec().listOf()
            .comapFlatMap(slots -> slots.size() == SLOTS ? DataResult.success(new ItemFilter(slots))
                    : DataResult.error(() -> "A filter has " + SLOTS + " slots, not " + slots.size()), ItemFilter::slots);
    public static final StreamCodec<RegistryFriendlyByteBuf, ItemFilter> STREAM_CODEC = ByteBufCodecs.registry(Registries.ITEM)
            .apply(ByteBufCodecs.list(SLOTS)).map(ItemFilter::of, ItemFilter::slots);

    public ItemFilter {
        slots = List.copyOf(slots);
        if (slots.size() != SLOTS) {
            throw new IllegalArgumentException("A filter has " + SLOTS + " slots, not " + slots.size());
        }
    }

    /** Items beyond {@link #SLOTS} are dropped. */
    public static ItemFilter of(List<Item> items) {
        List<Item> slots = new ArrayList<>(Collections.nCopies(SLOTS, Items.AIR));
        for (int slot = 0; slot < Math.min(SLOTS, items.size()); slot++) {
            slots.set(slot, items.get(slot));
        }
        return new ItemFilter(slots);
    }

    public static ItemFilter of(Item... items) {
        return of(List.of(items));
    }

    public boolean isNone() {
        return slots.stream().allMatch(item -> item == Items.AIR);
    }

    public boolean matches(Item item) {
        return item != Items.AIR && slots.contains(item);
    }

    /** {@link Items#AIR} if empty. */
    public Item item(int slot) {
        return slots.get(slot);
    }

    /** Returns this filter unchanged if the slot is invalid or the item is already in another slot. */
    public ItemFilter with(int slot, Item item) {
        if (slot < 0 || slot >= SLOTS || item != Items.AIR && slots.contains(item) && slots.get(slot) != item) {
            return this;
        }
        List<Item> changed = new ArrayList<>(slots);
        changed.set(slot, item);
        return new ItemFilter(changed);
    }

    /** First item, shown as the filter's icon. */
    public Item picture() {
        return slots.stream().filter(item -> item != Items.AIR).findFirst().orElse(Items.AIR);
    }

    /** First empty slot or -1. */
    public int firstFree() {
        return slots.indexOf(Items.AIR);
    }
}
