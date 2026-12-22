package com.skottie.justbelts.conveyor;

import com.skottie.justbelts.JustBelts;

import io.netty.buffer.ByteBuf;

import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/** Sends the player's bend choice to the server, so it builds the same route as the preview. */
public record BeltBendPayload(BeltRoute.Bend bend) implements CustomPacketPayload {
    public static final Type<BeltBendPayload> TYPE = new Type<>(JustBelts.id("belt_bend"));
    public static final StreamCodec<ByteBuf, BeltBendPayload> STREAM_CODEC =
            BeltRoute.Bend.STREAM_CODEC.map(BeltBendPayload::new, BeltBendPayload::bend);

    @Override
    public Type<BeltBendPayload> type() {
        return TYPE;
    }

    public static void handle(BeltBendPayload payload, ServerPlayer player) {
        BeltBends.set(player, payload.bend());
    }
}
