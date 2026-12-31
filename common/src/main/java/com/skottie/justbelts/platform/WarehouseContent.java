package com.skottie.justbelts.platform;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import com.skottie.justbelts.registry.ModDataComponents;

import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * What a cargo warehouse holds while it is an item.
 * @param cut on a client that got only a part of it, what the server knows the whole by. Otherwise 0.
 */
public record WarehouseContent(List<Entry> entries, int cut) {
    /** Most bytes that clients get. A list can be too long for a packet, and an inventory can hold several of them. */
    private static final int SENT = 1 << 16;
    /**
     * The last ones that were sent in part. In Creative the client sends items back when it moves them, and nothing may be missing then.
     */
    private static final Map<Integer, WarehouseContent> SHORTENED = Collections.synchronizedMap(new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Integer, WarehouseContent> eldest) {
            return size() > 64;
        }
    });

    public record Entry(ItemKey item, long count) {
        /** An item that no longer exists is empty. */
        private static final Codec<Entry> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                ItemKey.CODEC.orElse(ItemKey.EMPTY).fieldOf("item").forGetter(Entry::item),
                Codec.LONG.fieldOf("count").forGetter(Entry::count)
        ).apply(instance, Entry::new));
        private static final StreamCodec<RegistryFriendlyByteBuf, Entry> STREAM_CODEC = StreamCodec.composite(
                ByteBufCodecs.registry(Registries.ITEM), entry -> entry.item.item(),
                DataComponentPatch.STREAM_CODEC, entry -> entry.item.patch(),
                ByteBufCodecs.VAR_LONG, Entry::count,
                (item, patch, count) -> new Entry(ItemKey.of(item, patch), count));
    }

    public static final Codec<WarehouseContent> CODEC = Entry.CODEC.listOf().xmap(WarehouseContent::new, WarehouseContent::entries);
    /** Only as much as fits, whoever reads it is told nothing about the rest. */
    public static final StreamCodec<RegistryFriendlyByteBuf, WarehouseContent> STREAM_CODEC = StreamCodec.of((buffer, content) -> {
        int start = buffer.writerIndex();
        int left = 0;
        for (Entry entry : content.entries) {
            int before = buffer.writerIndex();
            buffer.writeBoolean(true);
            Entry.STREAM_CODEC.encode(buffer, entry);
            if (buffer.writerIndex() - start > SENT) {
                buffer.writerIndex(before);
                left++;
            }
        }
        buffer.writeBoolean(false);
        buffer.writeInt(left > 0 ? content.shortened() : content.cut);
    }, buffer -> {
        List<Entry> entries = new ArrayList<>();
        while (buffer.readBoolean()) {
            entries.add(Entry.STREAM_CODEC.decode(buffer));
        }
        int cut = buffer.readInt();
        WarehouseContent whole = cut == 0 ? null : SHORTENED.get(cut);
        return whole == null ? new WarehouseContent(entries, cut) : whole;
    });

    public WarehouseContent(List<Entry> entries) {
        this(entries, 0);
    }

    private int shortened() {
        int id = entries.hashCode();
        while (id == 0 || !equals(SHORTENED.getOrDefault(id, this))) {
            id++;
        }
        SHORTENED.put(id, this);
        return id;
    }

    public WarehouseContent {
        entries = entries.stream().filter(entry -> !entry.item.isEmpty() && entry.count > 0).toList();
    }

    /** Whether this is a warehouse with something in it. Those stay off the belts, whose item list would keep all of it. */
    public static boolean isIn(ItemKey key) {
        return !key.patch().isEmpty() && key.patch().get(DataComponentMap.EMPTY, ModDataComponents.WAREHOUSE_CONTENT.get()) != null;
    }
}
