package com.skottie.justbelts.filter;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.platform.Network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * Sends the current value of a filter to everyone who has it open, including the player who changed it.
 * @param containerId ignored if this menu is no longer open
 * @param slot        filter index, for splitters the output
 */
public record FilterShownPayload(int containerId, int slot, ItemFilter filter) implements CustomPacketPayload {
    public static final Type<FilterShownPayload> TYPE = new Type<>(JustBelts.id("filter_shown"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FilterShownPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, FilterShownPayload::containerId,
            ByteBufCodecs.VAR_INT, FilterShownPayload::slot,
            ItemFilter.STREAM_CODEC, FilterShownPayload::filter,
            FilterShownPayload::new);

    @Override
    public Type<FilterShownPayload> type() {
        return TYPE;
    }

    /** Updates the player who made the change and all others looking at the same filter. */
    public static void showAll(ServerPlayer changer, FilterMenu changed, int slot) {
        send(changer, slot, changed.shown(slot));
        for (ServerPlayer player : changer.level().getServer().getPlayerList().getPlayers()) {
            if (player != changer && player.containerMenu instanceof FilterMenu holder && player.level() instanceof ServerLevel level) {
                for (int other = 0; other < holder.filters(); other++) {
                    ItemFilter stored = holder.stored(level, other);
                    if (!stored.equals(holder.shown(other))) {
                        holder.show(other, stored);
                        send(player, other, stored);
                    }
                }
            }
        }
    }

    /** Skips fake players and test players, which have no channel. */
    private static void send(ServerPlayer player, int slot, ItemFilter filter) {
        if (Network.INSTANCE.canSend(player, TYPE)) {
            Network.INSTANCE.send(player, new FilterShownPayload(player.containerMenu.containerId, slot, filter));
        }
    }
}
