package com.skottie.justbelts.registry;

import java.util.List;
import java.util.function.BiConsumer;

import com.skottie.justbelts.conveyor.BeltBendPayload;
import com.skottie.justbelts.conveyor.BeltBundlePayload;
import com.skottie.justbelts.conveyor.BeltNamesPayload;
import com.skottie.justbelts.conveyor.BeltResyncPayload;
import com.skottie.justbelts.conveyor.SplitterFiltersPayload;
import com.skottie.justbelts.filter.FilterShownPayload;
import com.skottie.justbelts.filter.FilterSlotPayload;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/**
 * All payloads. Handlers of client-bound payloads are in {@code client.ClientPayloads}, so common code does not
 * reference client classes. Handlers run on the main thread.
 */
public final class ModPayloads {
    public static final String PROTOCOL_VERSION = "2";

    public record ToClient<P extends CustomPacketPayload>(CustomPacketPayload.Type<P> type,
            StreamCodec<? super RegistryFriendlyByteBuf, P> codec) {
    }

    public record ToServer<P extends CustomPacketPayload>(CustomPacketPayload.Type<P> type,
            StreamCodec<? super RegistryFriendlyByteBuf, P> codec, BiConsumer<P, ServerPlayer> handler) {
    }

    public static final List<ToClient<?>> TO_CLIENT = List.of(
            new ToClient<>(BeltBundlePayload.TYPE, BeltBundlePayload.STREAM_CODEC),
            new ToClient<>(BeltNamesPayload.TYPE, BeltNamesPayload.STREAM_CODEC),
            new ToClient<>(SplitterFiltersPayload.TYPE, SplitterFiltersPayload.STREAM_CODEC),
            new ToClient<>(FilterShownPayload.TYPE, FilterShownPayload.STREAM_CODEC));

    public static final List<ToServer<?>> TO_SERVER = List.of(
            new ToServer<>(BeltResyncPayload.TYPE, BeltResyncPayload.STREAM_CODEC, BeltResyncPayload::handle),
            new ToServer<>(BeltBendPayload.TYPE, BeltBendPayload.STREAM_CODEC, BeltBendPayload::handle),
            new ToServer<>(FilterSlotPayload.TYPE, FilterSlotPayload.STREAM_CODEC, FilterSlotPayload::handle));

    private ModPayloads() {
    }
}
