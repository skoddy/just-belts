package com.skottie.justbelts.platform;

import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;

/** Sends payloads to clients. They are registered in {@code registry.ModPayloads}. */
public interface Network {
    Network INSTANCE = Services.load(Network.class);

    /** False for players without our channel, like fake players and test players. */
    boolean canSend(ServerPlayer player, CustomPacketPayload.Type<?> type);

    /** Check {@link #canSend} first. */
    void send(ServerPlayer player, CustomPacketPayload payload);

    /** Sends to all players tracking the chunk. */
    void sendTracking(ServerLevel level, ChunkPos chunk, CustomPacketPayload payload);
}
