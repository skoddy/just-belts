package com.skottie.justbelts.conveyor;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.platform.Network;

import io.netty.buffer.Unpooled;

import net.minecraft.core.RegistryAccess;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/**
 * Maps cargo ids to items. Ids are per level, so all of them are sent on join and dimension change, and new ones as they
 * appear.
 * @param all whether these replace the old ones
 */
public record BeltNamesPayload(boolean all, Map<Integer, ItemStack> pictures) implements CustomPacketPayload {
    /** Together they stay below the 1 MiB that a payload may have. */
    private static final int MOST_ITEMS = 100;
    private static final int MOST_BYTES = 8192;
    public static final Type<BeltNamesPayload> TYPE = new Type<>(JustBelts.id("belt_cargo_names"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BeltNamesPayload> STREAM_CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, BeltNamesPayload::all,
            ByteBufCodecs.map(HashMap::new, ByteBufCodecs.VAR_INT, ItemStack.OPTIONAL_STREAM_CODEC), BeltNamesPayload::pictures,
            BeltNamesPayload::new);

    @Override
    public Type<BeltNamesPayload> type() {
        return TYPE;
    }

    /** Every item of the level. */
    public static List<BeltNamesPayload> all(BeltManager manager) {
        return of(manager, IntStream.range(0, manager.items().size()).toArray(), true);
    }

    /** @param all whether these are all items of the level */
    static List<BeltNamesPayload> of(BeltManager manager, int[] ids, boolean all) {
        List<BeltNamesPayload> parts = new ArrayList<>();
        for (int first = 0; first < ids.length; first += MOST_ITEMS) {
            Map<Integer, ItemStack> pictures = new HashMap<>();
            for (int id : Arrays.copyOfRange(ids, first, Math.min(ids.length, first + MOST_ITEMS))) {
                pictures.put(id, picture(manager.items().key(id), manager.level().registryAccess()));
            }
            parts.add(new BeltNamesPayload(all && first == 0, pictures));
        }
        return parts;
    }

    /** Without its components if they are too big, like those of a box full of written books, or can't be sent. */
    private static ItemStack picture(ItemKey key, RegistryAccess registries) {
        ItemStack stack = key.toStack(1);
        if (key.patch().isEmpty()) {
            return stack;
        }
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(256, MOST_BYTES), registries);
        try {
            ItemStack.OPTIONAL_STREAM_CODEC.encode(buffer, stack);
            return stack;
        } catch (RuntimeException tooBig) {
            return new ItemStack(key.item());
        } finally {
            buffer.release();
        }
    }

    /** Called by the loader when a player joins or changes dimension. */
    public static void sendAll(ServerPlayer player) {
        // fake players and test players have no channel
        if (Network.INSTANCE.canSend(player, TYPE)) {
            all(BeltManager.get(player.level())).forEach(payload -> Network.INSTANCE.send(player, payload));
        }
    }
}
