package com.skottie.justbelts.common;

import io.netty.buffer.ByteBuf;

import net.minecraft.network.VarInt;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

public final class StreamCodecs {
    private StreamCodecs() {
    }

    /**
     * Same format as {@code FriendlyByteBuf.writeVarIntArray}, but limited to {@code maxSize} before anything is
     * allocated. Use a tight limit for data sent by clients.
     */
    public static StreamCodec<ByteBuf, int[]> varIntArray(int maxSize) {
        return StreamCodec.of(
                (buffer, ints) -> {
                    ByteBufCodecs.writeCount(buffer, ints.length, maxSize);
                    for (int value : ints) {
                        VarInt.write(buffer, value);
                    }
                },
                buffer -> {
                    int[] ints = new int[ByteBufCodecs.readCount(buffer, maxSize)];
                    for (int i = 0; i < ints.length; i++) {
                        ints[i] = VarInt.read(buffer);
                    }
                    return ints;
                });
    }
}
