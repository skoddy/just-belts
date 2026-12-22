package com.skottie.justbelts.conveyor;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import com.skottie.justbelts.JustBelts;
import com.skottie.linecore.BeltBundle;
import com.skottie.linecore.BeltSegment;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

/**
 * Belt updates for one player and one tick. Also sent when empty, because it tells the client it may advance to this
 * tick. Not sent during a pause.
 */
public record BeltBundlePayload(BeltBundle bundle) implements CustomPacketPayload {
    public static final Type<BeltBundlePayload> TYPE = new Type<>(JustBelts.id("belt_bundle"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BeltBundlePayload> STREAM_CODEC = StreamCodec.of(BeltBundlePayload::write, BeltBundlePayload::read);
    /** For the debug view. */
    public static final AtomicLong BYTES_READ = new AtomicLong();
    private static final int RESET = 1;
    private static final int LAST = 2;

    @Override
    public Type<BeltBundlePayload> type() {
        return TYPE;
    }

    private static void write(RegistryFriendlyByteBuf buffer, BeltBundlePayload payload) {
        BeltBundle bundle = payload.bundle;
        buffer.writeVarLong(bundle.tick());
        buffer.writeByte((bundle.reset() ? RESET : 0) | (bundle.last() ? LAST : 0));
        buffer.writeVarIntArray(bundle.before());
        buffer.writeVarIntArray(bundle.after());
        buffer.writeVarIntArray(bundle.gone());
        buffer.writeVarIntArray(bundle.checks());
        buffer.writeVarInt(bundle.segments().size());
        bundle.segments().forEach(segment -> writeSegment(buffer, segment));
    }

    private static BeltBundlePayload read(RegistryFriendlyByteBuf buffer) {
        int start = buffer.readerIndex();
        long tick = buffer.readVarLong();
        int flags = buffer.readByte();
        int[] before = buffer.readVarIntArray();
        int[] after = buffer.readVarIntArray();
        int[] gone = buffer.readVarIntArray();
        int[] checks = buffer.readVarIntArray();
        int count = buffer.readVarInt();
        List<BeltSegment> segments = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            segments.add(readSegment(buffer));
        }
        BYTES_READ.addAndGet(buffer.readerIndex() - start);
        return new BeltBundlePayload(new BeltBundle(tick, (flags & RESET) != 0, (flags & LAST) != 0, before, after, segments, gone, checks));
    }

    private static void writeSegment(RegistryFriendlyByteBuf buffer, BeltSegment segment) {
        buffer.writeVarInt(segment.id());
        buffer.writeVarInt(segment.version());
        // zigzag, the lead can be negative
        buffer.writeVarInt(segment.lead() << 1 ^ segment.lead() >> 31);
        buffer.writeVarInt(segment.speed());
        buffer.writeVarInt(segment.length());
        buffer.writeVarInt(segment.reserve());
        buffer.writeBoolean(segment.rigid());
        buffer.writeVarInt(segment.travelled());
        buffer.writeVarIntArray(segment.items());
        buffer.writeVarIntArray(segment.gaps());
        // only set if a cell is not one block long (ramps)
        buffer.writeVarIntArray(segment.lengths());
        long[] cells = segment.cells();
        buffer.writeVarInt(cells.length);
        buffer.writeLong(cells[0]);
        for (int i = 1; i < cells.length; i++) {
            buffer.writeByte(step(cells[i - 1], cells[i]));
        }
    }

    private static BeltSegment readSegment(RegistryFriendlyByteBuf buffer) {
        int id = buffer.readVarInt();
        int version = buffer.readVarInt();
        int zigzag = buffer.readVarInt();
        int lead = zigzag >>> 1 ^ -(zigzag & 1);
        int speed = buffer.readVarInt();
        int length = buffer.readVarInt();
        int reserve = buffer.readVarInt();
        boolean rigid = buffer.readBoolean();
        int travelled = buffer.readVarInt();
        int[] items = buffer.readVarIntArray();
        int[] gaps = buffer.readVarIntArray();
        int[] lengths = buffer.readVarIntArray();
        long[] cells = new long[buffer.readVarInt()];
        cells[0] = buffer.readLong();
        for (int i = 1; i < cells.length; i++) {
            cells[i] = stepped(cells[i - 1], buffer.readByte());
        }
        return new BeltSegment(id, version, cells, lead, speed, length, items, gaps, reserve, rigid, travelled, lengths);
    }

    /** Neighboring cells are at most one block apart per axis, so a direction fits in one byte. */
    private static int step(long from, long to) {
        return (BlockPos.getX(to) - BlockPos.getX(from) + 1) * 9 + (BlockPos.getY(to) - BlockPos.getY(from) + 1) * 3 + BlockPos.getZ(to) - BlockPos.getZ(from) + 1;
    }

    private static long stepped(long from, int step) {
        return BlockPos.asLong(BlockPos.getX(from) + step / 9 - 1, BlockPos.getY(from) + step / 3 % 3 - 1, BlockPos.getZ(from) + step % 3 - 1);
    }
}
