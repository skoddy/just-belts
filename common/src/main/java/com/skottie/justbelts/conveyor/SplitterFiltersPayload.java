package com.skottie.justbelts.conveyor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.platform.Network;

import it.unimi.dsi.fastutil.longs.LongArrayList;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.ChunkPos;

/**
 * Sends splitter filters to clients, which show them on the blocks. Sent with the chunk and after each change.
 * @param splitters affected splitters, their old filters are removed first
 * @param outputs   output belt per filter
 * @param pictures  icon per filter
 */
public record SplitterFiltersPayload(long[] splitters, long[] filterSplitters, long[] outputs, List<Item> pictures) implements CustomPacketPayload {
    public static final Type<SplitterFiltersPayload> TYPE = new Type<>(JustBelts.id("splitter_filters"));
    public static final StreamCodec<RegistryFriendlyByteBuf, SplitterFiltersPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.LONG_ARRAY, SplitterFiltersPayload::splitters,
            ByteBufCodecs.LONG_ARRAY, SplitterFiltersPayload::filterSplitters,
            ByteBufCodecs.LONG_ARRAY, SplitterFiltersPayload::outputs,
            ByteBufCodecs.registry(Registries.ITEM).apply(ByteBufCodecs.list()), SplitterFiltersPayload::pictures,
            SplitterFiltersPayload::new);

    @Override
    public Type<SplitterFiltersPayload> type() {
        return TYPE;
    }

    private static SplitterFiltersPayload of(BeltManager manager, long[] splitters) {
        LongArrayList filterSplitters = new LongArrayList();
        LongArrayList outputs = new LongArrayList();
        List<Item> pictures = new ArrayList<>();
        for (long splitter : splitters) {
            for (Map.Entry<Long, Integer> entry : BeltStore.of(manager).graph().filters(splitter).entrySet()) {
                filterSplitters.add(splitter);
                outputs.add(entry.getKey().longValue());
                pictures.add(manager.filters().filter(entry.getValue()).picture());
            }
        }
        return new SplitterFiltersPayload(splitters, filterSplitters.toLongArray(), outputs.toLongArray(), pictures);
    }

    public static void sendChanged(ServerLevel level, BeltManager manager, BlockPos pos) {
        if (!level.players().isEmpty()) {
            Network.INSTANCE.sendTracking(level, ChunkPos.containing(pos), of(manager, new long[] {pos.asLong()}));
        }
    }

    /** Called by the loader after a chunk was sent to a player. */
    public static void chunkSent(ServerPlayer player, ServerLevel level, ChunkPos chunk) {
        // fake players and test players have no channel
        if (!Network.INSTANCE.canSend(player, TYPE)) {
            return;
        }
        BeltManager manager = BeltManager.get(level);
        long[] splitters = BeltStore.of(manager).splittersIn(chunk.pack());
        if (splitters.length > 0) {
            Network.INSTANCE.send(player, of(manager, splitters));
        }
    }
}
