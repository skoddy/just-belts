package com.skottie.justbelts.compat.jade;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import com.skottie.justbelts.conveyor.BeltStore;
import com.skottie.justbelts.conveyor.CargoJunctionBlock;
import com.skottie.justbelts.conveyor.WarehouseStore;
import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.manager.ItemPalette;
import com.skottie.linecore.Stock;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.StreamServerDataProvider;

/**
 * Server data for Jade. Our blocks have no block entities, so it is looked up in the {@link BeltManager} by position.
 */
public final class JadeData {
    public static final Identifier PORT = JustBelts.id("cargo_port");
    /** Replaces the belt's name and icon when looking at the port part of a belt block. */
    public static final Identifier PORT_ON_BELT = JustBelts.id("port_on_belt");
    public static final Identifier JUNCTION = JustBelts.id("junction");
    public static final Identifier BELT = JustBelts.id("belt");
    public static final Identifier WAREHOUSE = JustBelts.id("warehouse");
    /** Kinds of items shown for a warehouse. */
    private static final int LISTED = 5;

    private JadeData() {
    }

    private static ItemStack stack(BeltManager manager, int cargo) {
        return cargo == ItemPalette.EMPTY ? ItemStack.EMPTY : manager.items().stack(cargo);
    }

    public static Junction junction(ServerLevel level, BlockPos pos) {
        BeltStore store = BeltStore.in(level);
        BlockState state = level.getBlockState(pos);
        return new Junction(store.graph().buffered(pos.asLong()), state.getBlock() instanceof CargoJunctionBlock && store.filtersCount(pos));
    }

    /** Items on one belt block, merged by type, nearest to the exit first. */
    public static Belt belt(ServerLevel level, BlockPos pos) {
        BeltManager manager = BeltManager.get(level);
        List<ItemStack> cargo = new ArrayList<>();
        for (int id : BeltStore.of(manager).graph().cargoOn(pos.asLong())) {
            ItemStack stack = stack(manager, id);
            ItemStack same = cargo.stream().filter(held -> ItemStack.isSameItemSameComponents(held, stack)).findFirst().orElse(null);
            if (same != null) {
                same.grow(stack.getCount());
            } else {
                cargo.add(stack);
            }
        }
        return new Belt(cargo, BeltStore.of(manager).sensorReading(pos));
    }

    /** All blocks that touch together, with the items it has most of. */
    public static Warehouse warehouse(ServerLevel level, BlockPos pos) {
        BeltManager manager = BeltManager.get(level);
        Stock.Warehouse warehouse = WarehouseStore.of(manager).warehouse(pos);
        if (warehouse == null) {
            return new Warehouse(0, 0, List.of());
        }
        List<Goods> most = warehouse.content().entrySet().stream().sorted(Map.Entry.<Integer, Long>comparingByValue().reversed().thenComparing(Map.Entry.comparingByKey()))
                .limit(LISTED).map(entry -> new Goods(manager.items().key(entry.getKey()).toStack(1), entry.getValue())).toList();
        return new Warehouse(warehouse.shown(), warehouse.content().size() - most.size(), most);
    }

    /** {@code filtered}: a filter at an output counts, only for the cargo junction. */
    public record Junction(int buffered, boolean filtered) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Junction> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_INT, Junction::buffered,
                ByteBufCodecs.BOOL, Junction::filtered, Junction::new);
    }

    /** {@code signal}: what a comparator reads, 0 without a sensor. */
    public record Belt(List<ItemStack> cargo, int signal) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Belt> CODEC = StreamCodec.composite(ItemStack.OPTIONAL_LIST_STREAM_CODEC, Belt::cargo,
                ByteBufCodecs.VAR_INT, Belt::signal, Belt::new);
    }

    public record Goods(ItemStack item, long count) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Goods> CODEC = StreamCodec.composite(ItemStack.STREAM_CODEC, Goods::item,
                ByteBufCodecs.VAR_LONG, Goods::count, Goods::new);
    }

    /** {@code used} and {@code size} in stacks, {@code more}: kinds that are not in the list. */
    public record Warehouse(long used, int more, List<Goods> most) {
        public static final StreamCodec<RegistryFriendlyByteBuf, Warehouse> CODEC = StreamCodec.composite(ByteBufCodecs.VAR_LONG, Warehouse::used,
                ByteBufCodecs.VAR_INT, Warehouse::more, Goods.CODEC.apply(ByteBufCodecs.list()), Warehouse::most, Warehouse::new);
    }

    public enum JunctionProvider implements StreamServerDataProvider<BlockAccessor, Junction> {
        INSTANCE;

        @Override
        public Junction streamData(BlockAccessor accessor) {
            return junction((ServerLevel) accessor.getLevel(), accessor.getPosition());
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, Junction> streamCodec() {
            return Junction.CODEC;
        }

        @Override
        public Identifier getUid() {
            return JUNCTION;
        }
    }

    public enum BeltProvider implements StreamServerDataProvider<BlockAccessor, Belt> {
        INSTANCE;

        @Override
        public Belt streamData(BlockAccessor accessor) {
            return belt((ServerLevel) accessor.getLevel(), accessor.getPosition());
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, Belt> streamCodec() {
            return Belt.CODEC;
        }

        @Override
        public Identifier getUid() {
            return BELT;
        }
    }

    public enum WarehouseProvider implements StreamServerDataProvider<BlockAccessor, Warehouse> {
        INSTANCE;

        @Override
        public Warehouse streamData(BlockAccessor accessor) {
            return warehouse((ServerLevel) accessor.getLevel(), accessor.getPosition());
        }

        @Override
        public StreamCodec<RegistryFriendlyByteBuf, Warehouse> streamCodec() {
            return Warehouse.CODEC;
        }

        @Override
        public Identifier getUid() {
            return WAREHOUSE;
        }
    }
}
