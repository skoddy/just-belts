package com.skottie.justbelts.manager;

import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

/** Entry ids by chunk. */
public final class ChunkIndex {
    private static final IntArrayList NONE = new IntArrayList();

    private final Long2ObjectOpenHashMap<IntArrayList> ids = new Long2ObjectOpenHashMap<>();

    public void add(long pos, int id) {
        ids.computeIfAbsent(chunk(pos), key -> new IntArrayList()).add(id);
    }

    public void remove(long pos, int id) {
        long chunk = chunk(pos);
        IntArrayList list = ids.get(chunk);
        if (list != null) {
            list.rem(id);
            if (list.isEmpty()) {
                ids.remove(chunk);
            }
        }
    }

    /** Returns a copy, so entries can be removed while iterating. */
    public int[] in(long chunk) {
        return ids.getOrDefault(chunk, NONE).toIntArray();
    }

    private static long chunk(long pos) {
        return ChunkPos.pack(BlockPos.getX(pos) >> 4, BlockPos.getZ(pos) >> 4);
    }
}
