package com.skottie.justbelts.conveyor;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.common.Parcel;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.manager.EntryStore;
import com.skottie.justbelts.manager.StoreKey;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.platform.WarehouseContent;
import com.skottie.justbelts.port.PortRole;
import com.skottie.justbelts.port.PortStore;
import com.skottie.justbelts.registry.ModBlocks;
import com.skottie.justbelts.registry.ModDataComponents;
import com.skottie.justbelts.registry.ModItems;
import com.skottie.linecore.BeltGraph;
import com.skottie.linecore.Demand;
import com.skottie.linecore.Stock;
import com.skottie.linecore.Supply;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/**
 * What is in the cargo warehouses, and who gets it ({@link Supply}). Where they stand is known to the {@link BeltStore} as well, which
 * links them to the belts.
 * <p>Runs after belts and ports. Item ids are those of the {@link com.skottie.justbelts.manager.ItemPalette} without a destination.
 */
public final class WarehouseStore extends EntryStore {
    /** Whether the block has content. Then it drops itself and the loot table drops nothing. */
    public static final BooleanProperty FILLED = BooleanProperty.create("filled");
    /** What is connected at each side of the block. Set by the {@link BeltStore}. */
    public static final Map<Direction, EnumProperty<CargoJunctionBlock.Side>> SIDES = new EnumMap<>(Map.of(
            Direction.NORTH, side("north"), Direction.EAST, side("east"), Direction.SOUTH, side("south"), Direction.WEST, side("west")));
    public static final StoreKey<WarehouseStore> KEY = new StoreKey<>("warehouses", WarehouseStore::new);

    private final Stock stock = new Stock(this::stackSize);
    private final Int2IntOpenHashMap stackSizes = new Int2IntOpenHashMap();
    /** Created with the first use, because the belts have to be there. */
    private @Nullable Supply supply;
    /** Content of blocks that were just placed. The placement can still be refused, so it goes in with the next tick. */
    private final Map<Long, Map<Integer, Long>> placed = new HashMap<>();
    /** New blocks, whose state may not fit to their content. It changes with the next tick, for the same reason. */
    private final LongOpenHashSet entered = new LongOpenHashSet();
    /** Blocks that show {@link #FILLED}. */
    private final LongOpenHashSet filled = new LongOpenHashSet();

    private static EnumProperty<CargoJunctionBlock.Side> side(String name) {
        return EnumProperty.create(name, CargoJunctionBlock.Side.class, CargoJunctionBlock.Side.NONE, CargoJunctionBlock.Side.IN, CargoJunctionBlock.Side.OUT);
    }

    public WarehouseStore(BeltManager manager) {
        super(manager);
    }

    public static WarehouseStore of(BeltManager manager) {
        return manager.store(KEY);
    }

    public static WarehouseStore in(ServerLevel level) {
        return of(BeltManager.get(level));
    }

    private int stackSize(int item) {
        return stackSizes.computeIfAbsent(item, id -> manager.items().key(id).maxStackSize());
    }

    /** Null if there is no block. */
    public Stock.@Nullable Warehouse warehouse(BlockPos position) {
        return stock.at(position.asLong());
    }

    // ---- what is sent ------------------------------------------------------------------------------------------------

    public Supply supply() {
        if (supply == null) {
            supply = new Supply(BeltStore.of(manager).graph(), stock, new Supply.Goods() {
                @Override
                public long placeOf(int cargo) {
                    return manager.items().place(cargo);
                }

                @Override
                public int itemOf(int cargo) {
                    return manager.items().plain(cargo);
                }

                @Override
                public int count(int cargo) {
                    return Parcel.count(cargo);
                }

                @Override
                public int withCount(int item, int count) {
                    return Parcel.of(item, count);
                }

                @Override
                public int stackSize(int item) {
                    return WarehouseStore.this.stackSize(item);
                }

                @Override
                public int sendTo(int cargo, long place) {
                    return Parcel.withKind(cargo, manager.items().sendTo(cargo, place));
                }

                @Override
                public boolean isPort(long place) {
                    return PortStore.of(manager).roleAt(BlockPos.of(place)) == PortRole.INPUT;
                }
            });
        }
        return supply;
    }

    /** The belts that lead away from this block. */
    void exitsChanged(long position, long... belts) {
        supply().setExits(position, belts);
    }

    /** The place of a block for packages that have it as their destination. */
    BeltGraph.Taker taker(long position) {
        return new BeltGraph.Taker() {
            @Override
            public boolean take(int cargo) {
                return WarehouseStore.this.take(position, cargo);
            }

            @Override
            public long place() {
                return position;
            }
        };
    }

    /** What was sent here always goes in, because its room was kept. Everything else waits until it fits. */
    private boolean take(long position, int cargo) {
        Stock.Warehouse warehouse = stock.at(position);
        ItemKey key = manager.items().key(cargo);
        if (warehouse == null || key.isEmpty() || key.tank() != null || WarehouseContent.isIn(key)) {
            return false;
        }
        int item = manager.items().plain(cargo);
        int count = Parcel.count(cargo);
        boolean promised = manager.items().place(cargo) == position;
        if (!promised && !supply().fits(warehouse, item, count)) {
            return false;
        }
        warehouse.store(item, count);
        if (promised) {
            supply().arrived(cargo);
        }
        manager.setDirty();
        return true;
    }

    /** Takes items out by hand, at most {@code most}. */
    public ItemStack takeOut(BlockPos position, int item, int most) {
        Stock.Warehouse warehouse = warehouse(position);
        if (warehouse == null) {
            return ItemStack.EMPTY;
        }
        ItemStack taken = manager.items().key(item).toStack((int) warehouse.take(item, most));
        manager.setDirty();
        showFilled();
        return taken;
    }

    /** What was taken out and found no place. */
    public void putBack(BlockPos position, int item, int count) {
        Stock.Warehouse warehouse = warehouse(position);
        if (warehouse != null && count > 0) {
            warehouse.store(item, count);
            manager.setDirty();
            showFilled();
        }
    }

    // ---- blocks ------------------------------------------------------------------------------------------------------

    /** Does nothing if it is known already. */
    public void add(BlockPos position) {
        if (idAt(position) < 0) {
            enter(position);
            BeltStore.of(manager).placedWarehouse(position);
        }
    }

    private void enter(BlockPos position) {
        addEntry(position);
        stock.add(position.asLong());
        entered.add(position.asLong());
    }

    /** Call this when a player places a block with content. */
    public void placedWith(BlockPos position, WarehouseContent content) {
        // not later, because saving must not add to the list of items
        Map<Integer, Long> items = new LinkedHashMap<>();
        content.entries().forEach(entry -> items.merge(manager.items().idOf(entry.item()), entry.count(), Long::sum));
        placed.put(position.asLong(), items);
    }

    private void fillPlaced() {
        if (!placed.isEmpty()) {
            placed.forEach(this::fill);
            placed.clear();
            manager.setDirty();
        }
    }

    private void fill(long position, Map<Integer, Long> content) {
        if (idAt(position) >= 0) {
            content.forEach(stock.at(position)::store);
        }
    }

    /** Another block of this mod took its place. */
    void removeAt(BlockPos position) {
        removeAt(position, false);
    }

    /** @param shownFilled the block state the loot table was asked with */
    public void removeAt(BlockPos position, boolean shownFilled) {
        int id = idAt(position);
        if (id < 0) {
            return;
        }
        boolean empty = stock.content(pos[id]).isEmpty() && !placed.containsKey(pos[id]);
        remove(id);
        if (empty && shownFilled) {
            // a copy of a block with content that is broken right away
            Block.popResource(manager.level(), position, new ItemStack(ModItems.CARGO_WAREHOUSE.get()));
        }
    }

    /** The block keeps what it held as an item, whoever took it away. */
    @Override
    public void remove(int id) {
        BlockPos position = pos(id);
        // a block that is broken right after it was placed
        fill(pos[id], placed.getOrDefault(pos[id], Map.of()));
        placed.remove(pos[id]);
        Map<Integer, Long> content = stock.remove(pos[id]);
        filled.remove(pos[id]);
        entered.remove(pos[id]);
        super.remove(id);
        BeltStore.of(manager).removedWarehouse(position);
        if (!content.isEmpty()) {
            drop(position, new WarehouseContent(content.entrySet().stream()
                    .map(entry -> new WarehouseContent.Entry(manager.items().key(entry.getKey()), entry.getValue())).toList()));
        }
    }

    /** {@link Block#popResource} drops nothing while NeoForge takes back a refused block. */
    private void drop(BlockPos at, WarehouseContent content) {
        ItemStack stack = new ItemStack(ModItems.CARGO_WAREHOUSE.get());
        stack.set(ModDataComponents.WAREHOUSE_CONTENT.get(), content);
        ItemEntity item = new ItemEntity(manager.level(), at.getX() + 0.5, at.getY() + 0.375, at.getZ() + 0.5, stack);
        item.setDefaultPickUpDelay();
        manager.level().addFreshEntity(item);
    }

    /** Shows which blocks have content, where that has changed. */
    private void showFilled() {
        for (int id = 0; id < ids.high(); id++) {
            if (isLive(id) && filled.contains(pos[id]) == stock.content(pos[id]).isEmpty()) {
                showFilled(pos[id]);
            }
        }
    }

    private void showFilled(long position) {
        boolean full = !stock.content(position).isEmpty();
        if (full ? filled.add(position) : filled.remove(position)) {
            manager.setDirty();
        }
        ServerLevel level = manager.level();
        BlockPos pos = BlockPos.of(position);
        if (level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) {
            BlockState state = level.getBlockState(pos);
            if (owns(state) && state.getValue(FILLED) != full) {
                level.setBlock(pos, state.setValue(FILLED, full), Block.UPDATE_CLIENTS);
            }
        }
    }

    @Override
    protected void grow(int capacity) {
    }

    @Override
    protected void tick(ServerLevel level) {
        fillPlaced();
        if (BeltStore.of(manager).graph().tickCount() % Demand.POLL == 0) {
            supply().count();
        }
        supply().tick();
        entered.forEach(this::showFilled);
        entered.clear();
        showFilled();
    }

    @Override
    protected boolean owns(BlockState state) {
        return state.is(ModBlocks.CARGO_WAREHOUSE.get());
    }

    @Override
    protected boolean standsAt(ServerLevel level, BlockPos position) {
        return owns(level.getBlockState(position));
    }

    @Override
    protected void reconcile(ServerLevel level, long chunk) {
        for (int id : chunks.in(chunk)) {
            if (!standsAt(level, pos(id)) && !stock.content(pos[id]).isEmpty()) {
                JustBelts.LOGGER.warn("The cargo warehouse at {} in {} is gone, its content lies there as an item", pos(id).toShortString(),
                        level.dimension().identifier());
            }
        }
        super.reconcile(level, chunk);
    }

    @Override
    protected void adopt(Map<BlockPos, BlockState> blocks) {
        blocks.forEach((position, state) -> {
            if (owns(state) && idAt(position) < 0) {
                enter(position);
                BeltStore.of(manager).adoptWarehouse(position);
            }
        });
    }

    /** The belts may have lost their part of the save. */
    @Override
    protected void afterLoad() {
        for (int id = 0; id < ids.high(); id++) {
            if (isLive(id)) {
                BeltStore.of(manager).adoptWarehouse(pos(id));
            }
        }
    }

    @Override
    protected void chunkBack(ServerLevel level, long chunk) {
        for (int id : chunks.in(chunk)) {
            showFilled(pos[id]);
        }
    }

    /** Rows of the content of all blocks: how many kinds each block has, then all kinds and counts. */
    @Override
    protected void saveColumns(CompoundTag tag, int[] rows) {
        fillPlaced();
        int[] kinds = new int[rows.length];
        List<Integer> items = new ArrayList<>();
        List<Long> counts = new ArrayList<>();
        for (int row = 0; row < rows.length; row++) {
            Map<Integer, Long> content = stock.content(pos[rows[row]]);
            kinds[row] = content.size();
            items.addAll(content.keySet());
            counts.addAll(content.values());
        }
        tag.putIntArray("kinds", kinds);
        tag.putIntArray("items", items.stream().mapToInt(item -> item).toArray());
        tag.putLongArray("counts", counts.stream().mapToLong(count -> count).toArray());
    }

    @Override
    protected void loadColumns(CompoundTag tag) {
        int[] kinds = tag.getIntArray("kinds").orElse(new int[0]);
        int[] items = tag.getIntArray("items").orElse(new int[0]);
        long[] counts = tag.getLongArray("counts").orElse(new long[0]);
        manager.items().use(items);
        int next = 0;
        for (int row = 0; row < count(); row++) {
            stock.add(pos[row]);
            Map<Integer, Long> content = new LinkedHashMap<>();
            for (int left = row < kinds.length ? kinds[row] : 0; left > 0; left--, next++) {
                // an item that no longer exists is empty
                if (!manager.items().key(items[next]).isEmpty() && counts[next] > 0) {
                    content.merge(manager.items().plain(items[next]), counts[next], Long::sum);
                }
            }
            content.forEach(stock.at(pos[row])::store);
            if (!content.isEmpty()) {
                filled.add(pos[row]);
            }
        }
    }
}
