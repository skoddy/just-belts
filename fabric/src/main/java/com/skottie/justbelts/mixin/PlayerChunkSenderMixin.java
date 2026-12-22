package com.skottie.justbelts.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.skottie.justbelts.conveyor.SplitterFiltersPayload;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.PlayerChunkSender;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.chunk.LevelChunk;

/** Sends the splitter filters after a chunk was sent, like NeoForge's {@code ChunkWatchEvent.Sent}. */
@Mixin(PlayerChunkSender.class)
public abstract class PlayerChunkSenderMixin {
    @Inject(method = "sendChunk", at = @At("TAIL"))
    private static void justbelts$chunkSent(ServerGamePacketListenerImpl connection, ServerLevel level, LevelChunk chunk, CallbackInfo info) {
        SplitterFiltersPayload.chunkSent(connection.player, level, chunk.getPos());
    }
}
