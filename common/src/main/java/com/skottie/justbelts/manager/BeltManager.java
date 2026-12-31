package com.skottie.justbelts.manager;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;

import org.jspecify.annotations.Nullable;

import com.mojang.serialization.Codec;
import com.mojang.serialization.DataResult;
import com.mojang.serialization.DynamicOps;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.filter.ItemFilter;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.linecore.TimerWheel;

import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.FileUtil;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.storage.LevelResource;

/**
 * Belts, lifts, junctions and cargo ports of one level as plain data, independent of chunks. Blocks report
 * changes here. When a chunk loads, its blocks are checked against this data.
 * <p>Saved in {@code <dimension>/data/justbelts/belts.dat}. The contents are split into {@link EntryStore}s, which the
 * mod's entry point registers ({@link #stores}).
 */
public final class BeltManager extends SavedData {
    /** The first entry is the empty filter. */
    private record SavedFilters(List<ItemFilter> slots) {
        static final MapCodec<SavedFilters> CODEC = ItemFilter.CODEC.listOf()
                .optionalFieldOf("item_filters", List.of()).xmap(SavedFilters::new, SavedFilters::slots);

        static SavedFilters of(FilterPalette palette) {
            return new SavedFilters(palette.saved());
        }

        FilterPalette palette(ItemPalette items) {
            return new FilterPalette(items, slots);
        }
    }

    /** Items that no longer exist become empty but keep their id. */
    public static final Codec<BeltManager> CODEC = RecordCodecBuilder.create(instance -> instance.group(
            ItemKey.CODEC.orElse(ItemKey.EMPTY).listOf().fieldOf("items").forGetter(manager -> manager.items.keys()),
            Codec.LONG.listOf().optionalFieldOf("destinations", List.of()).forGetter(manager -> manager.items.places()),
            SavedFilters.CODEC.forGetter(manager -> SavedFilters.of(manager.filters)),
            CompoundTag.CODEC.fieldOf("stores").forGetter(BeltManager::saveStores)
    ).apply(instance, BeltManager::load));
    public static final SavedDataType<BeltManager> TYPE = new SavedDataType<>(JustBelts.id("belts"), BeltManager::new, CODEC, null);

    /** Chunks loaded since the last tick. Can be filled from other threads. */
    private static final Map<ServerLevel, Queue<Long>> LOADED_CHUNKS = new ConcurrentHashMap<>();

    /** In load order. */
    private static List<StoreKey<?>> storeKeys = List.of();

    private static final int STORE_SHIFT = 24;
    private static final int ENTRY_MASK = (1 << STORE_SHIFT) - 1;

    private final ItemPalette items;
    private final FilterPalette filters;
    private final List<EntryStore> stores = createStores();
    /** Game tick timers. The value contains the store index and the entry id. */
    private final TimerWheel timers = new TimerWheel(1024);
    private long time;
    private boolean started;
    private @Nullable ServerLevel level;
    /** Parts of the save that failed to load. They are written back unchanged, so they are not lost. */
    private final Map<String, CompoundTag> unreadable = new LinkedHashMap<>();

    public BeltManager() {
        items = new ItemPalette();
        filters = new FilterPalette(items);
    }

    private BeltManager(List<ItemKey> savedItems, List<Long> places, SavedFilters savedFilters) {
        items = new ItemPalette(savedItems, places);
        filters = savedFilters.palette(items);
    }

    /**
     * Registers the stores, once at startup. They are loaded and ticked in this order, so stores that depend on others
     * go last.
     */
    public static void stores(StoreKey<?>... keys) {
        for (int index = 0; index < keys.length; index++) {
            keys[index].listedAt(index);
        }
        storeKeys = List.of(keys);
    }

    private List<EntryStore> createStores() {
        List<EntryStore> created = new ArrayList<>();
        for (StoreKey<?> key : storeKeys) {
            created.add(key.create(this));
        }
        return List.copyOf(created);
    }

    /**
     * If a store fails to load, it is logged and stays empty, and its data is kept for the next save. The remaining
     * stores are then loaded again from scratch, because the failed one may already have changed something.
     */
    private static BeltManager load(List<ItemKey> savedItems, List<Long> places, SavedFilters savedFilters, CompoundTag tag) {
        Set<String> broken = new HashSet<>();
        while (true) {
            BeltManager manager = new BeltManager(savedItems, places, savedFilters);
            String failed = manager.loadParts(tag, broken);
            if (failed == null) {
                return manager;
            }
            broken.add(failed);
        }
    }

    /** Returns the name of the first store that failed, or null. */
    private @Nullable String loadParts(CompoundTag tag, Set<String> broken) {
        for (int index = 0; index < stores.size(); index++) {
            String name = storeKeys.get(index).name();
            CompoundTag saved = tag.getCompoundOrEmpty(name);
            if (broken.contains(name)) {
                unreadable.put(name, saved.copy());
                continue;
            }
            try {
                stores.get(index).load(saved);
            } catch (RuntimeException exception) {
                JustBelts.LOGGER.error("The belts' '{}' could not be read and stay empty; their data stays in the save", name, exception);
                return name;
            }
        }
        return null;
    }

    public static BeltManager get(ServerLevel level) {
        BeltManager manager = level.getDataStorage().get(TYPE);
        if (manager == null) {
            Path data = DimensionType.getStorageFolder(level.dimension(), level.getServer().getWorldPath(LevelResource.ROOT)).resolve("data");
            keepUnreadable(TYPE.id().withSuffix(".dat").resolveAgainst(data));
            manager = level.getDataStorage().computeIfAbsent(TYPE);
        }
        manager.level = level;
        return manager;
    }

    /** A file that is there but could not be read would be overwritten with the next save. Copies it to a free name beside it. */
    public static void keepUnreadable(Path file) {
        if (!Files.exists(file)) {
            return;
        }
        try {
            Path copy = file.resolveSibling(FileUtil.findAvailableName(file.getParent(), "belts_unreadable", ".dat"));
            Files.copy(file, copy);
            JustBelts.LOGGER.error("The belts in {} could not be read and start empty, the file is kept as {}", file, copy.getFileName());
        } catch (IOException exception) {
            JustBelts.LOGGER.error("The belts in {} could not be read and start empty, and the file could not be copied", file, exception);
        }
    }

    public ServerLevel level() {
        return Objects.requireNonNull(level);
    }

    /** For tests that decode a manager with {@link #CODEC}. */
    public BeltManager boundTo(ServerLevel level) {
        this.level = level;
        return this;
    }

    public ItemPalette items() {
        return items;
    }

    public FilterPalette filters() {
        return filters;
    }

    /** Usually called through a shorthand like {@code BeltStore.of(manager)}. */
    @SuppressWarnings("unchecked")
    public <S extends EntryStore> S store(StoreKey<S> key) {
        return (S) stores.get(key.index());
    }

    /** Calls {@link EntryStore#timer} after {@code delay} ticks. The returned handle can be used to cancel it. */
    public int schedule(int delay, EntryStore store, int id) {
        return timers.schedule(time + delay, stores.indexOf(store) << STORE_SHIFT | id);
    }

    public void cancelTimer(int handle) {
        timers.cancel(handle);
    }

    private void fire(int value) {
        EntryStore store = stores.get(value >>> STORE_SHIFT);
        int id = value & ENTRY_MASK;
        // the entry may have been removed in the meantime
        if (store.isLive(id)) {
            store.timer(id);
        }
    }

    /** Called by the loader at the end of a level tick. Skipped while the game is frozen. */
    public static void onLevelTick(ServerLevel level) {
        if (level.tickRateManager().runsNormally()) {
            get(level).tick(level);
        }
    }

    /** Called by the loader, possibly off-thread. Handled in the next tick. */
    public static void onChunkLoad(ServerLevel level, ChunkPos chunk) {
        LOADED_CHUNKS.computeIfAbsent(level, key -> new ConcurrentLinkedQueue<>()).add(chunk.pack());
    }

    public static void onLevelUnload(ServerLevel level) {
        LOADED_CHUNKS.remove(level);
    }

    private void tick(ServerLevel level) {
        reconcile(level);
        advance(level);
    }

    /** One tick without a look at the chunks. Public for tests that decode a manager with {@link #CODEC}. */
    public void advance(ServerLevel level) {
        if (!started) {
            started = true;
            // a store that could not be read may still hold any item
            if (unreadable.isEmpty()) {
                items.forgetUnused();
            }
            stores.forEach(EntryStore::afterLoad);
        }
        time++;
        timers.advanceTo(time, this::fire);
        for (EntryStore store : stores) {
            store.tick(level);
        }
    }

    /** Removes entries whose blocks were removed without an update, and adds those of blocks that came without one. */
    private void reconcile(ServerLevel level) {
        Queue<Long> chunks = LOADED_CHUNKS.get(level);
        if (chunks == null) {
            return;
        }
        List<Long> loaded = new ArrayList<>();
        // before anything else, because the stores change blocks to what their entries say
        Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
        for (Long chunk = chunks.poll(); chunk != null; chunk = chunks.poll()) {
            ChunkPos pos = ChunkPos.unpack(chunk);
            if (level.hasChunk(pos.x(), pos.z())) {
                loaded.add(chunk);
                findBlocks(level.getChunk(pos.x(), pos.z()), blocks);
            }
        }
        if (loaded.isEmpty()) {
            return;
        }
        loaded.forEach(chunk -> stores.forEach(store -> store.reconcile(level, chunk)));
        stores.forEach(store -> store.adopt(blocks));
        loaded.forEach(chunk -> stores.forEach(store -> store.chunkBack(level, chunk)));
    }

    /** Adds all blocks in the chunk that belong to a store. */
    private void findBlocks(LevelChunk chunk, Map<BlockPos, BlockState> found) {
        for (int index = 0; index < chunk.getSectionsCount(); index++) {
            LevelChunkSection section = chunk.getSection(index);
            // only looks at the kinds of blocks in the section
            if (!section.maybeHas(this::isOwned)) {
                continue;
            }
            BlockPos corner = chunk.getPos().getBlockAt(0, SectionPos.sectionToBlockCoord(chunk.getSectionYFromSectionIndex(index)), 0);
            for (BlockPos in : BlockPos.betweenClosed(0, 0, 0, 15, 15, 15)) {
                BlockState state = section.getBlockState(in.getX(), in.getY(), in.getZ());
                if (isOwned(state)) {
                    found.put(corner.offset(in), state);
                }
            }
        }
    }

    private boolean isOwned(BlockState state) {
        for (EntryStore store : stores) {
            if (store.owns(state)) {
                return true;
            }
        }
        return false;
    }

    private CompoundTag saveStores() {
        CompoundTag tag = new CompoundTag();
        for (int index = 0; index < stores.size(); index++) {
            String name = storeKeys.get(index).name();
            CompoundTag kept = unreadable.get(name);
            tag.put(name, kept != null ? kept.copy() : stores.get(index).save());
        }
        return tag;
    }
}
