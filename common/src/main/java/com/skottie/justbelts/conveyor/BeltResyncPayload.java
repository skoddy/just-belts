package com.skottie.justbelts.conveyor;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.common.StreamCodecs;

import io.netty.buffer.ByteBuf;

import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/**
 * Requests full data for segments that do not match the server. Should never happen, but keeps a bug from being visible
 * forever.
 */
public record BeltResyncPayload(int[] segments) implements CustomPacketPayload {
    public static final Type<BeltResyncPayload> TYPE = new Type<>(JustBelts.id("belt_resync"));
    /** Limit per payload. The client sends the rest in the next tick. */
    public static final int MAX_SEGMENTS = 4096;
    public static final StreamCodec<ByteBuf, BeltResyncPayload> STREAM_CODEC =
            StreamCodecs.varIntArray(MAX_SEGMENTS).map(BeltResyncPayload::new, BeltResyncPayload::segments);

    @Override
    public Type<BeltResyncPayload> type() {
        return TYPE;
    }

    public static void handle(BeltResyncPayload payload, ServerPlayer player) {
        BeltStore.in(player.level()).sync().resync(player, payload.segments());
    }
}
