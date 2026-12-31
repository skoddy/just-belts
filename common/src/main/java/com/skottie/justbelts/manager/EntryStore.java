package com.skottie.justbelts.manager;

import java.util.Arrays;
import java.util.Map;

import com.skottie.linecore.IdPool;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Entries of one type stored in parallel arrays, indexed by id. Ids are reused ({@link IdPool}) and change when saving
 * and loading. Subclasses add their own columns in {@link #grow}, {@link #saveColumns} and {@link #loadColumns}.
 */
public abstract class EntryStore {
    private static final int FIRST_CAPACITY = 16;

    protected final BeltManager manager;
    protected final IdPool ids = new IdPool();
    protected long[] pos = new long[FIRST_CAPACITY];
    private final Long2IntOpenHashMap at = new Long2IntOpenHashMap();
    protected final ChunkIndex chunks = new ChunkIndex();

    protected EntryStore(BeltManager manager) {
        this.manager = manager;
        at.defaultReturnValue(-1);
    }

    protected static int firstCapacity() {
        return FIRST_CAPACITY;
    }

    /** Resizes the columns of the subclass. */
    protected abstract void grow(int capacity);

    /** First tick after loading, when the level is available. */
    protected void afterLoad() {
    }

    /** Called for timers set with {@link BeltManager#schedule}. */
    protected void timer(int id) {
    }

    /** Runs after the timers. */
    protected void tick(ServerLevel level) {
    }

    /** Whether blocks like this one have an entry here. */
    protected abstract boolean owns(BlockState state);

    /**
     * Adds an entry for every block that has none or a different one. After a crash a chunk can be newer than the save of the
     * belts. Nothing is linked before {@link #chunkBack}, when all stores have done this.
     * @param blocks those in loaded chunks that any store owns
     */
    protected void adopt(Map<BlockPos, BlockState> blocks) {
    }

    /** A chunk was loaded, and the entries of all stores match its blocks ({@link #reconcile}, {@link #adopt}). */
    protected void chunkBack(ServerLevel level, long chunk) {
    }

    /** Whether the entry's block still exists. */
    protected abstract boolean standsAt(ServerLevel level, BlockPos pos);

    protected abstract void saveColumns(CompoundTag tag, int[] rows);

    /** Entries 0 to n-1 were already added by {@link #load}. */
    protected abstract void loadColumns(CompoundTag tag);

    /** -1 if there is none. */
    public final int idAt(BlockPos position) {
        return idAt(position.asLong());
    }

    /** -1 if there is none. */
    public final int idAt(long position) {
        return at.get(position);
    }

    public final BlockPos pos(int id) {
        return BlockPos.of(pos[id]);
    }

    public final int count() {
        return ids.count();
    }

    public final boolean isLive(int id) {
        return ids.isLive(id);
    }

    /** Returns the existing entry if there is one. */
    protected final int addEntry(BlockPos position) {
        long packed = position.asLong();
        int known = at.get(packed);
        if (known >= 0) {
            return known;
        }
        int id = ids.allocate();
        if (id >= pos.length) {
            int capacity = pos.length * 2;
            pos = Arrays.copyOf(pos, capacity);
            grow(capacity);
        }
        pos[id] = packed;
        at.put(packed, id);
        chunks.add(packed, id);
        manager.setDirty();
        return id;
    }

    public void remove(int id) {
        long packed = pos[id];
        at.remove(packed, id);
        chunks.remove(packed, id);
        ids.release(id);
        manager.setDirty();
    }

    /** Removes entries in {@code chunk} whose block is gone. */
    protected void reconcile(ServerLevel level, long chunk) {
        for (int id : chunks.in(chunk)) {
            if (!standsAt(level, BlockPos.of(pos[id]))) {
                remove(id);
            }
        }
    }

    /** Used ids in order, one row per id. */
    private int[] rows() {
        int[] rows = new int[ids.count()];
        int row = 0;
        for (int id = 0; id < ids.high(); id++) {
            if (ids.isLive(id)) {
                rows[row++] = id;
            }
        }
        return rows;
    }

    public final CompoundTag save() {
        CompoundTag tag = new CompoundTag();
        int[] rows = rows();
        long[] positions = new long[rows.length];
        for (int row = 0; row < rows.length; row++) {
            positions[row] = pos[rows[row]];
        }
        tag.putLongArray("pos", positions);
        saveColumns(tag, rows);
        return tag;
    }

    public final void load(CompoundTag tag) {
        for (long position : tag.getLongArray("pos").orElse(new long[0])) {
            addEntry(BlockPos.of(position));
        }
        loadColumns(tag);
    }

    protected static int[] saved(int[] column, int[] rows) {
        int[] saved = new int[rows.length];
        for (int row = 0; row < rows.length; row++) {
            saved[row] = column[rows[row]];
        }
        return saved;
    }

    protected static byte[] saved(byte[] column, int[] rows) {
        byte[] saved = new byte[rows.length];
        for (int row = 0; row < rows.length; row++) {
            saved[row] = column[rows[row]];
        }
        return saved;
    }

    protected static void loaded(CompoundTag tag, String name, int[] column) {
        int[] saved = tag.getIntArray(name).orElse(new int[0]);
        System.arraycopy(saved, 0, column, 0, Math.min(saved.length, column.length));
    }

    /** Leaves the column unchanged if the tag has no such entry. */
    protected static void loaded(CompoundTag tag, String name, byte[] column) {
        byte[] saved = tag.getByteArray(name).orElse(new byte[0]);
        System.arraycopy(saved, 0, column, 0, Math.min(saved.length, column.length));
    }
}
