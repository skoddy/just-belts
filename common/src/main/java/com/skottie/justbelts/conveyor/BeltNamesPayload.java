package com.skottie.justbelts.conveyor;

import java.util.ArrayList;
import java.util.List;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.platform.Network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Maps cargo ids to items. Ids are per level, so the full list is sent on join and dimension change, and new ids as
 * they appear. A list starting at 0 replaces the old one.
 */
public record BeltNamesPayload(int first, List<ItemStack> pictures) implements CustomPacketPayload {
    public static final Type<BeltNamesPayload> TYPE = new Type<>(JustBelts.id("belt_cargo_names"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BeltNamesPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, BeltNamesPayload::first,
            ItemStack.OPTIONAL_STREAM_CODEC.apply(ByteBufCodecs.list()), BeltNamesPayload::pictures,
            BeltNamesPayload::new);

    @Override
    public Type<BeltNamesPayload> type() {
        return TYPE;
    }

    public boolean all() {
        return first == 0;
    }

    private static BeltNamesPayload of(BeltManager manager, int firstItem) {
        List<ItemStack> pictures = new ArrayList<>();
        for (int id = firstItem; id < manager.items().size(); id++) {
            pictures.add(manager.items().key(id).toStack(1));
        }
        return new BeltNamesPayload(firstItem, pictures);
    }

    static void sendNew(List<ServerPlayer> players, BeltManager manager, int firstItem) {
        BeltNamesPayload payload = of(manager, firstItem);
        players.forEach(player -> Network.INSTANCE.send(player, payload));
    }

    /** Called by the loader when a player joins or changes dimension. */
    public static void sendAll(ServerPlayer player) {
        // fake players and test players have no channel
        if (Network.INSTANCE.canSend(player, TYPE)) {
            Network.INSTANCE.send(player, of(BeltManager.get(player.level()), 0));
        }
    }
}
