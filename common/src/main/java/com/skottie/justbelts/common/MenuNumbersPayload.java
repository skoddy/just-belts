package com.skottie.justbelts.common;

import java.util.Arrays;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.platform.Network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.server.level.ServerPlayer;

/**
 * Numbers for the open menu, whose meaning only the menu knows. Vanilla's data slots cut numbers to 16 bits.
 * @param containerId ignored if this menu is no longer open
 */
public record MenuNumbersPayload(int containerId, long[] numbers) implements CustomPacketPayload {
    private static final int MOST = 256;
    public static final Type<MenuNumbersPayload> TYPE = new Type<>(JustBelts.id("menu_numbers"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MenuNumbersPayload> STREAM_CODEC = StreamCodec.of((buffer, payload) -> {
        buffer.writeVarInt(payload.containerId);
        buffer.writeVarInt(payload.numbers.length);
        for (long number : payload.numbers) {
            buffer.writeVarLong(number);
        }
    }, buffer -> {
        int containerId = buffer.readVarInt();
        long[] numbers = new long[Math.min(buffer.readVarInt(), MOST)];
        Arrays.setAll(numbers, index -> buffer.readVarLong());
        return new MenuNumbersPayload(containerId, numbers);
    });

    /** A menu that shows numbers. */
    public interface Shows {
        /** Client side. */
        void showNumbers(long[] numbers);
    }

    /** The numbers of one menu as they were sent last. */
    public static final class Sent {
        private long[] last = {};

        /** Sends them if they changed. */
        public void send(ServerPlayer player, int containerId, long... numbers) {
            // fake players and test players have no channel
            if (!Arrays.equals(numbers, last) && Network.INSTANCE.canSend(player, TYPE)) {
                last = numbers;
                Network.INSTANCE.send(player, new MenuNumbersPayload(containerId, numbers));
            }
        }
    }

    @Override
    public Type<MenuNumbersPayload> type() {
        return TYPE;
    }
}
