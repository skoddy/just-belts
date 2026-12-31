package com.skottie.justbelts.dev;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;

import com.skottie.justbelts.common.Parcel;
import com.skottie.justbelts.conveyor.BeltStore;
import com.skottie.justbelts.filter.ItemFilter;
import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.conveyor.BeltEnd;
import com.skottie.justbelts.conveyor.BeltRoute;
import com.skottie.justbelts.conveyor.BeltShape;
import com.skottie.justbelts.conveyor.BeltTier;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.CargoJunctionBlock;
import com.skottie.justbelts.conveyor.WarehouseStore;
import com.skottie.justbelts.dev.creative.CreativeBlocks;
import com.skottie.justbelts.dev.creative.CreativeItemSourceBlockEntity;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.platform.TankContent;
import com.skottie.justbelts.port.PortStore;
import com.skottie.justbelts.port.CargoPortSide;
import com.skottie.justbelts.port.CargoPortBlock;
import com.skottie.justbelts.registry.ModBlocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.FrontAndTop;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;

/** Test structures for {@code /justbelts-test place <name>} and the GameTests. All extend to the east. */
public final class TestStructures {
    @FunctionalInterface
    public interface Placer {
        void place(ServerLevel level, BlockPos pos);
    }

    private static final List<Direction> BELT_LOOP_SIDES = List.of(Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.NORTH);
    public static final int BELT_LOOP_WIDTH = 12;
    public static final int BELT_LOOP_DEPTH = 8;
    /** One loop each, from north to south. */
    public static final List<Supplier<? extends Block>> BELT_TIERS = List.of(ModBlocks.SIMPLE_BELT, ModBlocks.SWIFT_BELT,
            ModBlocks.RAPID_BELT, ModBlocks.LIGHTSPEED_BELT);
    public static final int TIER_LOOP_WIDTH = 10;
    public static final int TIER_LOOP_DEPTH = 3;
    public static final int TIER_LOOP_SPACING = 5;
    public static final int TIER_LOOP_ROUNDS = 2;
    private static final int JOIN_LINE_LENGTH = 11;
    private static final int JOIN_LINE_SPACING = 8;
    private static final int JOIN_FEED_LENGTH = 3;
    /** Distance between the two rows of {@code belt_bridge}. */
    public static final int BRIDGE_ROW_SPACING = 7;
    public static final int BRIDGE_ROUTE_LENGTH = 8;
    public static final int BRIDGE_FIRST_LINE = 3;
    public static final int BRIDGE_LINE_LENGTH = 5;

    /** Offsets to the east. */
    public static final int PORT_LINE_TARGET = 9;
    public static final List<ItemStack> PORT_LINE_FEED = List.of(new ItemStack(Items.IRON_INGOT, 16), new ItemStack(Items.COBBLESTONE, 16),
            new ItemStack(Items.COPPER_INGOT, 8), new ItemStack(Items.OAK_LOG, 8), new ItemStack(Items.COAL, 8));

    /** Stack sizes for {@code port_stacks}, one for each of vanilla's five stack models. */
    public static final List<Integer> PORT_STACKS_COUNTS = List.of(1, 8, 24, 40, 64);
    public static final int PORT_STACKS_BLOCKS = 8;
    public static final int PORT_STACKS_BELTS = 4;
    public static final int PORT_STACKS_ROW = 2;
    /** Offsets to the east. */
    public static final int PORT_FURNACE = 4;
    public static final int PORT_FURNACE_TARGET = PORT_FURNACE + 4;
    public static final int PORT_FURNACE_ORE = 4;
    /** Offsets to the east. */
    public static final int PORT_TAKEN_CHEST = 2;
    public static final int PORT_TAKEN_TARGET = 4;

    /** Offsets to the east. */
    public static final int SPLITTER_CHEST = 0;
    public static final int SPLITTER_BELT_START = 2;
    public static final int SPLITTER_POS = 5;
    public static final int SPLITTER_OUTPUT_LENGTH = 4;
    /** More than the outputs and the buffer can hold, so the input jams. */
    private static final int SPLITTER_ROUNDS = 13;

    /** Offsets to the east. The side inputs start this far to the north and south. */
    public static final int MERGER_POS = 5;
    public static final int MERGER_TARGET_CHEST = 10;
    public static final int MERGER_SIDE_CHEST = 4;
    private static final int MERGER_FEED = 16;

    /** Offsets to the east. */
    public static final int LIFT_CHEST = 0;
    public static final int LIFT_TARGET_CHEST = 15;
    private static final int LIFT_BELT_START = 2;
    private static final int LIFT_UP = 5;
    private static final int LIFT_DOWN = 9;
    private static final int LIFT_BELT_END = 13;
    private static final int LIFT_HEIGHT = 5;

    /** Offsets to the east. */
    public static final int SYSTEM_FILTER = 4;
    public static final int SYSTEM_LIFT_UP = 7;
    public static final int SYSTEM_LIFT_DOWN = 10;
    public static final int SYSTEM_SPLITTER = 12;
    public static final int SYSTEM_TARGET_CHEST = 16;
    /** Offset of the side chests to the north and south. */
    public static final int SYSTEM_BRANCH_CHEST = 4;
    private static final int SYSTEM_LIFT_HEIGHT = 3;

    public static final Map<String, Placer> ALL = Map.ofEntries(
            Map.entry("belt_loop", TestStructures::placeBeltLoop),
            Map.entry("belt_tiers", TestStructures::placeBeltTiers),
            Map.entry("belt_sides", TestStructures::placeBeltSides),
            Map.entry("belt_slopes", TestStructures::placeBeltSlopes),
            Map.entry("belt_bridge", TestStructures::placeBeltBridge),
            Map.entry("port_line", TestStructures::placePortLine),
            Map.entry("junction_basics", TestStructures::placeJunctionBasics),
            Map.entry("junction_one_way", TestStructures::placeJunctionOneWay),
            Map.entry("junction_bus", TestStructures::placeJunctionBus),
            Map.entry("junction_chain", TestStructures::placeJunctionChain),
            Map.entry("junction_rules", TestStructures::placeJunctionRules),
            Map.entry("cargo_void", TestStructures::placeVoid),
            Map.entry("warehouse", TestStructures::placeWarehouse),
            Map.entry("on_demand", TestStructures::placeOnDemand),
            Map.entry("on_demand_far", TestStructures::placeOnDemandFar),
            Map.entry("warehouse_mixed", TestStructures::placeWarehouseMixed),
            Map.entry("sensor", TestStructures::placeSensor),
            Map.entry("port_stacks", TestStructures::placePortStacks),
            Map.entry("cargo_ports", TestStructures::placeCargoPorts),
            Map.entry("tank_packages", TestStructures::placeTankPackages),
            Map.entry("port_furnace", TestStructures::placePortFurnace),
            Map.entry("port_taken_face", TestStructures::placePortTakenFace),
            Map.entry("creative_blocks", TestStructures::placeCreativeBlocks),
            Map.entry("parcels", TestStructures::placeParcels),
            Map.entry("belt_splitter", (level, pos) -> placeSplitterLine(level, pos, false, SPLITTER_ROUNDS)),
            Map.entry("belt_filter_splitter", (level, pos) -> placeSplitterLine(level, pos, true, SPLITTER_ROUNDS)),
            Map.entry("belt_merger", (level, pos) -> placeMergerLine(level, pos, BeltTier.RAPID, BeltTier.SIMPLE, BeltTier.SWIFT, BeltTier.RAPID,
                    MERGER_FEED)),
            Map.entry("belt_lift", TestStructures::placeBeltLift),
            Map.entry("lift_links", TestStructures::placeLiftLinks),
            Map.entry("lamp_crafter", TestStructures::placeLampCrafter),
            Map.entry("belt_system", TestStructures::placeBeltSystem),
            Map.entry("model_showcase", ModelShowcase::place));

    private TestStructures() {
    }

    /** A loop of 12x8 blocks with a small hill, filled directly through the graph. */
    private static void placeBeltLoop(ServerLevel level, BlockPos pos) {
        layLoop(level, pos, ModBlocks.SIMPLE_BELT.get(), BELT_LOOP_WIDTH, BELT_LOOP_DEPTH);
        loadBelt(level, pos, 4);
    }

    private static final int TANK_LINE = 8;
    private static final List<Integer> TANK_AMOUNTS = List.of(1, 8, 16, 32, 40, 64);
    /** Registry and names, those of a missing mod are left out. */
    private static final Map<String, List<String>> TANK_CONTENTS = Map.of("minecraft:fluid", List.of("minecraft:water", "minecraft:lava"),
            "mekanism:chemical", List.of("mekanism:hydrogen", "mekanism:oxygen", "mekanism:chlorine", "mekanism:ethene", "mekanism:gold", "mekanism:dirty_iron"));

    /** A row of waiting packages per fluid and gas, from little to much, and a running line of full ones beside them. */
    private static void placeTankPackages(ServerLevel level, BlockPos pos) {
        BlockPos source = pos.south(TANK_AMOUNTS.size() + 1);
        layLine(level, source.east(2), Direction.EAST, TANK_LINE, ModBlocks.SIMPLE_BELT.get());
        level.setBlockAndUpdate(source.east(TANK_LINE + 3), CreativeBlocks.VOID.get().defaultBlockState());
        level.setBlockAndUpdate(source.east(TANK_LINE + 2), portBelt(Direction.EAST, Direction.EAST));
        level.setBlockAndUpdate(source, CreativeBlocks.SOURCE.get().defaultBlockState());
        level.setBlockAndUpdate(source.east(), portBelt(Direction.EAST, Direction.WEST));
        PortStore.in(level).setTake(source.east(), Parcel.MAX_COUNT);
        if (level.getBlockEntity(source) instanceof CreativeItemSourceBlockEntity creative) {
            creative.setFluid(FluidResource.of(Fluids.WATER));
        }
        BeltManager manager = BeltManager.get(level);
        int row = 0;
        for (String registry : TANK_CONTENTS.keySet().stream().sorted().toList().reversed()) {
            for (String name : TANK_CONTENTS.get(registry)) {
                TankContent content = new TankContent(Identifier.parse(registry), Identifier.parse(name), DataComponentPatch.EMPTY);
                if (!content.exists(level.registryAccess())) {
                    continue;
                }
                for (int column = 0; column < TANK_AMOUNTS.size(); column++) {
                    BlockPos at = pos.offset(2 * row, 0, column);
                    // placed again, the old package would stay on the belt
                    level.setBlockAndUpdate(at, Blocks.AIR.defaultBlockState());
                    layLine(level, at, Direction.WEST, 1, ModBlocks.SIMPLE_BELT.get());
                    BeltStore.of(manager).graph().putAt(at.asLong(), 128, Parcel.of(manager.items().idOf(ItemKey.of(content)), TANK_AMOUNTS.get(column)));
                }
                row++;
            }
        }
    }

    private static void placeBeltTiers(ServerLevel level, BlockPos pos) {
        for (int tier = 0; tier < BELT_TIERS.size(); tier++) {
            BlockPos start = pos.south(tier * TIER_LOOP_SPACING);
            layLoop(level, start, BELT_TIERS.get(tier).get(), TIER_LOOP_WIDTH, TIER_LOOP_DEPTH);
            loadBelt(level, start, TIER_LOOP_ROUNDS);
        }
    }

    /**
     * One row per tier with belts from both sides: against the side of a belt (not connected), into a merger, and down
     * a ramp into a merger. Ends in a queue.
     */
    private static void placeBeltSides(ServerLevel level, BlockPos pos) {
        for (int tier = 0; tier < BELT_TIERS.size(); tier++) {
            BlockPos line = pos.south(JOIN_FEED_LENGTH + tier * JOIN_LINE_SPACING);
            Block belt = BELT_TIERS.get(tier).get();
            layLine(level, line, Direction.EAST, JOIN_LINE_LENGTH, belt);
            BlockPos left = line.east(2).north(JOIN_FEED_LENGTH);
            BlockPos right = line.east(5).south(JOIN_FEED_LENGTH);
            BlockPos both = line.east(8).south(JOIN_FEED_LENGTH);
            BlockPos ramp = line.east(8).north(JOIN_FEED_LENGTH - 1).above();
            layLine(level, left, Direction.SOUTH, JOIN_FEED_LENGTH, belt);
            layLine(level, right, Direction.NORTH, JOIN_FEED_LENGTH, belt);
            layLine(level, both, Direction.NORTH, JOIN_FEED_LENGTH, belt);
            layLine(level, ramp, Direction.SOUTH, 1, belt);
            level.setBlockAndUpdate(line.east(8).north(), belt.defaultBlockState()
                    .setValue(BeltBlock.FACING, Direction.SOUTH).setValue(BeltBlock.SHAPE, BeltShape.RAMP_DOWN));
            for (int merger : new int[] {5, 8}) {
                level.setBlockAndUpdate(line.east(merger), merger(Direction.EAST));
            }
            for (BlockPos feed : List.of(line, left, right, both, ramp)) {
                loadBelt(level, feed, 1);
            }
        }
    }

    /** Routes planned with {@link BeltRoute} that cross one and two other belts. */
    private static void placeBeltBridge(ServerLevel level, BlockPos pos) {
        Block belt = ModBlocks.SIMPLE_BELT.get();
        for (int lines = 1; lines <= 2; lines++) {
            BlockPos row = pos.south(BRIDGE_LINE_LENGTH / 2 + (lines - 1) * BRIDGE_ROW_SPACING);
            List<BlockPos> feeds = new ArrayList<>();
            for (int line = 0; line < lines; line++) {
                BlockPos from = row.east(BRIDGE_FIRST_LINE + line).north(BRIDGE_LINE_LENGTH / 2);
                layLine(level, from, Direction.SOUTH, BRIDGE_LINE_LENGTH, belt);
                feeds.add(from);
            }
            BeltRoute.Route route = BeltRoute.plan(level, new BeltRoute.Anchor(row, Optional.empty()),
                    new BeltRoute.Anchor(row.east(BRIDGE_ROUTE_LENGTH), Optional.empty()), Direction.EAST);
            if (!route.placeable()) {
                JustBelts.LOGGER.warn("[test structures] no bridge over {} lines at {}: {}", lines, row, route.steps());
                continue;
            }
            for (BeltRoute.Step step : route.steps()) {
                level.setBlockAndUpdate(step.pos(), belt.defaultBlockState().setValue(BeltBlock.FACING, step.facing())
                        .setValue(BeltBlock.SHAPE, step.shape()));
            }
            feeds.add(row);
            for (BlockPos feed : feeds) {
                loadBelt(level, feed, 1);
            }
        }
    }

    /** One character per belt: level, ramp up, ramp down. */
    public static final List<String> SLOPES = List.of("--///--\\\\\\--", "--/\\/\\/--", "//--\\\\", "--//");
    private static final int SLOPE_SPACING = 3;

    /** Ramps in all combinations with level belts, other ramps, open ends and a curve ({@link BeltEnd}). */
    private static void placeBeltSlopes(ServerLevel level, BlockPos pos) {
        Block belt = ModBlocks.SIMPLE_BELT.get();
        for (int line = 0; line < SLOPES.size(); line++) {
            BlockPos start = pos.south(line * SLOPE_SPACING);
            BlockPos end = laySlopes(level, start, Direction.EAST, SLOPES.get(line), belt);
            if (line == SLOPES.size() - 1) {
                level.setBlockAndUpdate(end, belt.defaultBlockState().setValue(BeltBlock.FACING, Direction.NORTH));
                layLine(level, end.north(), Direction.NORTH, 2, belt);
            }
            loadBelt(level, start, 2);
        }
    }

    /** Places a belt per character: {@code -} level, {@code /} up, backslash down. Returns the next position. */
    public static BlockPos laySlopes(ServerLevel level, BlockPos from, Direction along, String shapes, Block belt) {
        BlockPos pos = from;
        for (char shape : shapes.toCharArray()) {
            // falling ramps are one block below the previous belt, rising ones one block below the next
            pos = shape == '\\' ? pos.below() : pos;
            level.setBlockAndUpdate(pos, belt.defaultBlockState().setValue(BeltBlock.FACING, along)
                    .setValue(BeltBlock.SHAPE, shape == '/' ? BeltShape.RAMP_UP : shape == '\\' ? BeltShape.RAMP_DOWN : BeltShape.STRAIGHT));
            pos = pos.relative(along);
            pos = shape == '/' ? pos.above() : pos;
        }
        return pos;
    }

    private static void layLine(ServerLevel level, BlockPos from, Direction along, int length, Block belt) {
        for (int step = 0; step < length; step++) {
            level.setBlockAndUpdate(from.relative(along, step), belt.defaultBlockState().setValue(BeltBlock.FACING, along));
        }
    }

    private static void layLoop(ServerLevel level, BlockPos pos, Block belt, int width, int depth) {
        BlockPos corner = pos;
        for (int side = 0; side < 4; side++) {
            Direction along = BELT_LOOP_SIDES.get(side);
            int length = along.getAxis() == Direction.Axis.X ? width : depth;
            for (int step = 0; step < length; step++) {
                BeltShape shape = side != 0 ? BeltShape.STRAIGHT : switch (step) {
                    case 3 -> BeltShape.RAMP_UP;
                    case 6 -> BeltShape.RAMP_DOWN;
                    default -> BeltShape.STRAIGHT;
                };
                int height = side == 0 && (step == 4 || step == 5) ? 1 : 0;
                level.setBlockAndUpdate(corner.relative(along, step).above(height), belt.defaultBlockState()
                        .setValue(BeltBlock.FACING, along).setValue(BeltBlock.SHAPE, shape));
            }
            corner = corner.relative(along, length);
        }
    }

    public static void loadBelt(ServerLevel level, BlockPos pos, int rounds) {
        BeltManager manager = BeltManager.get(level);
        Deque<Integer> cargo = new ArrayDeque<>();
        for (int round = 0; round < rounds; round++) {
            for (Item item : List.of(Items.IRON_INGOT, Items.COBBLESTONE, Items.OAK_LOG, Items.COAL, Items.GLASS, Items.REDSTONE)) {
                cargo.add(manager.items().idOf(ItemKey.of(item)));
            }
        }
        BeltStore.of(manager).graph().addFeedPoint(pos.asLong());
        feedBelt(manager, pos.asLong(), cargo);
    }

    /**
     * Feeds the cargo as space becomes available. Drops the rest if the belt no longer exists, because {@code whenRoom}
     * would then call back immediately and recurse forever.
     */
    static void feedBelt(BeltManager manager, long pos, Deque<Integer> cargo) {
        while (!cargo.isEmpty() && BeltStore.of(manager).graph().feed(pos, cargo.peek())) {
            cargo.pop();
        }
        if (!cargo.isEmpty()) {
            boolean[] calling = {true};
            BeltStore.of(manager).graph().whenRoom(pos, () -> {
                if (calling[0]) {
                    JustBelts.LOGGER.info("[test structures] no belt starts at {} any more, {} packages not fed", BlockPos.of(pos), cargo.size());
                    cargo.clear();
                } else {
                    feedBelt(manager, pos, cargo);
                }
            });
            calling[0] = false;
        }
    }

    /** Chest, output port, belt, input port, chest. */
    private static void placePortLine(ServerLevel level, BlockPos pos) {
        placeChest(level, pos.east(PORT_LINE_TARGET), List.of());
        placePort(level, pos.east(PORT_LINE_TARGET - 1), Direction.WEST, false);
        for (int step = 2; step < PORT_LINE_TARGET - 1; step++) {
            belt(level, pos.east(step), Direction.EAST);
        }
        placeSource(level, pos, PORT_LINE_FEED);
    }

    /** Offsets of the junctions of {@code junction_basics}: splitter, merger, crossing and two that touch. */
    public static final List<BlockPos> JUNCTION_BASICS = List.of(new BlockPos(3, 0, 3), new BlockPos(11, 0, 3), new BlockPos(3, 0, 11),
            new BlockPos(11, 0, 11), new BlockPos(12, 0, 11));

    private static void placeJunctionBasics(ServerLevel level, BlockPos pos) {
        Block belt = ModBlocks.SIMPLE_BELT.get();
        for (BlockPos at : JUNCTION_BASICS) {
            level.setBlockAndUpdate(pos.offset(at), cargoJunction(at.equals(JUNCTION_BASICS.get(2)) ? CargoJunctionBlock.Rule.CROSSING
                    : CargoJunctionBlock.Rule.BALANCE, Direction.WEST, Direction.EAST));
        }
        BlockPos splitter = pos.offset(JUNCTION_BASICS.get(0));
        BlockPos merger = pos.offset(JUNCTION_BASICS.get(1));
        BlockPos crossing = pos.offset(JUNCTION_BASICS.get(2));
        BlockPos west = pos.offset(JUNCTION_BASICS.get(3));
        BlockPos east = pos.offset(JUNCTION_BASICS.get(4));
        for (BlockPos end : List.of(splitter, crossing, west)) {
            layLine(level, end.west(3), Direction.EAST, 3, belt);
        }
        for (Direction way : List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH)) {
            layLine(level, splitter.relative(way), way, 3, belt);
            layLine(level, merger.relative(way.getOpposite(), 3), way, 3, belt);
        }
        layLine(level, merger.east(), Direction.EAST, 3, belt);
        layLine(level, crossing.east(), Direction.EAST, 3, belt);
        layLine(level, crossing.north(3), Direction.SOUTH, 3, belt);
        layLine(level, crossing.south(), Direction.SOUTH, 3, belt);
        layLine(level, west.north(3), Direction.SOUTH, 3, belt);
        layLine(level, east.north(), Direction.NORTH, 3, belt);
        layLine(level, east.east(), Direction.EAST, 3, belt);
        layLine(level, east.south(), Direction.SOUTH, 3, belt);
        for (BlockPos feed : List.of(splitter.west(3), merger.west(3), merger.north(3), merger.south(3), crossing.west(3), crossing.north(3), west.west(3),
                west.north(3))) {
            loadBelt(level, feed, 1);
        }
    }

    /** Offsets of the junctions of {@code junction_one_way}: four inputs with packages, four outputs. The south side comes last. */
    public static final BlockPos ONE_WAY_IN = new BlockPos(3, 0, 3);
    public static final BlockPos ONE_WAY_OUT = ONE_WAY_IN.east(8);

    private static void placeJunctionOneWay(ServerLevel level, BlockPos pos) {
        Block belt = ModBlocks.SIMPLE_BELT.get();
        for (BlockPos at : List.of(ONE_WAY_IN, ONE_WAY_OUT)) {
            BlockPos junction = pos.offset(at);
            level.setBlockAndUpdate(junction, ModBlocks.CARGO_JUNCTION.get().defaultBlockState());
            for (Direction side : List.of(Direction.NORTH, Direction.EAST, Direction.WEST, Direction.SOUTH)) {
                if (at == ONE_WAY_IN) {
                    layLine(level, junction.relative(side, 3), side.getOpposite(), 3, belt);
                    loadBelt(level, junction.relative(side, 3), 3);
                } else {
                    layLine(level, junction.relative(side), side, 3, belt);
                }
            }
        }
    }

    /** Offsets of the junctions of {@code junction_rules}, each with a chest three blocks away at every side in use. */
    public static final BlockPos RULES_SPLITTER = new BlockPos(3, 0, 3);
    public static final BlockPos RULES_MERGER = RULES_SPLITTER.east(7);
    public static final BlockPos RULES_BALANCER = RULES_MERGER.east(7);
    public static final BlockPos RULES_OVERFLOW = RULES_SPLITTER.south(7);
    public static final BlockPos RULES_FIRST_INPUT = RULES_OVERFLOW.east(7);
    public static final BlockPos RULES_CROSSING = RULES_FIRST_INPUT.east(7);
    public static final BlockPos RULES_SORTER = RULES_OVERFLOW.south(7);
    public static final int RULES_CHEST = 3;
    /** Items in each source chest, a port sends them one by one. */
    public static final int RULES_FEED = 24;

    /** One junction per function. Iron comes from the west, copper from the north or south, everything goes on to the others. */
    private static void placeJunctionRules(ServerLevel level, BlockPos pos) {
        for (BlockPos at : List.of(RULES_SPLITTER, RULES_MERGER, RULES_BALANCER, RULES_SORTER)) {
            level.setBlockAndUpdate(pos.offset(at), ModBlocks.CARGO_JUNCTION.get().defaultBlockState());
        }
        for (BlockPos at : List.of(RULES_OVERFLOW, RULES_FIRST_INPUT)) {
            level.setBlockAndUpdate(pos.offset(at), ModBlocks.CARGO_JUNCTION.get().defaultBlockState()
                    .setValue(CargoJunctionBlock.RULE, CargoJunctionBlock.Rule.PRIORITY));
        }
        level.setBlockAndUpdate(pos.offset(RULES_CROSSING), ModBlocks.CARGO_JUNCTION.get().defaultBlockState()
                .setValue(CargoJunctionBlock.RULE, CargoJunctionBlock.Rule.CROSSING));
        BeltStore.in(level).setFilter(pos.offset(RULES_SORTER), Direction.NORTH, ItemFilter.of(Items.COPPER_INGOT));
        for (BlockPos at : List.of(RULES_SPLITTER, RULES_MERGER, RULES_BALANCER, RULES_OVERFLOW, RULES_FIRST_INPUT, RULES_CROSSING, RULES_SORTER)) {
            armOut(level, pos.offset(at), Direction.EAST, at == RULES_OVERFLOW);
        }
        for (BlockPos at : List.of(RULES_SPLITTER, RULES_OVERFLOW)) {
            armOut(level, pos.offset(at), Direction.NORTH, false);
            armOut(level, pos.offset(at), Direction.SOUTH, false);
        }
        for (BlockPos at : List.of(RULES_BALANCER, RULES_SORTER)) {
            armOut(level, pos.offset(at), Direction.NORTH, false);
        }
        armOut(level, pos.offset(RULES_CROSSING), Direction.SOUTH, false);
        for (BlockPos at : List.of(RULES_MERGER, RULES_BALANCER, RULES_SORTER)) {
            armIn(level, pos.offset(at), Direction.SOUTH, Items.COPPER_INGOT);
        }
        for (BlockPos at : List.of(RULES_FIRST_INPUT, RULES_CROSSING)) {
            armIn(level, pos.offset(at), Direction.NORTH, Items.COPPER_INGOT);
        }
        for (BlockPos at : List.of(RULES_SPLITTER, RULES_MERGER, RULES_BALANCER, RULES_OVERFLOW, RULES_FIRST_INPUT, RULES_CROSSING, RULES_SORTER)) {
            armIn(level, pos.offset(at), Direction.WEST, Items.IRON_INGOT);
        }
    }

    /** Offsets of the voids and junctions of {@code cargo_void}. The first one is fed from all sides, the others from the west. */
    public static final BlockPos VOID_ALONE = new BlockPos(3, 0, 3);
    public static final BlockPos VOID_SPARE = VOID_ALONE.south(6);
    public static final BlockPos VOID_FULL = VOID_SPARE.south(4);
    public static final BlockPos VOID_STOPPED = VOID_FULL.south(3);

    /** One after four belts, one beside a junction whose chest has room, one beside a junction whose chest is full, and a stopped one. */
    private static void placeVoid(ServerLevel level, BlockPos pos) {
        BlockState cargoVoid = ModBlocks.CARGO_VOID.get().defaultBlockState();
        level.setBlockAndUpdate(pos.offset(VOID_ALONE), cargoVoid);
        level.setBlockAndUpdate(pos.offset(VOID_STOPPED).east(), Blocks.REDSTONE_BLOCK.defaultBlockState());
        level.setBlockAndUpdate(pos.offset(VOID_STOPPED), cargoVoid);
        for (BlockPos at : List.of(VOID_SPARE, VOID_FULL)) {
            level.setBlockAndUpdate(pos.offset(at), ModBlocks.CARGO_JUNCTION.get().defaultBlockState());
            level.setBlockAndUpdate(pos.offset(at).north(), cargoVoid);
            armOut(level, pos.offset(at), Direction.EAST, at == VOID_FULL);
        }
        for (Direction side : Direction.Plane.HORIZONTAL) {
            armIn(level, pos.offset(VOID_ALONE), side, Items.IRON_INGOT);
        }
        for (BlockPos at : List.of(VOID_SPARE, VOID_FULL, VOID_STOPPED)) {
            armIn(level, pos.offset(at), Direction.WEST, Items.IRON_INGOT);
        }
    }

    /** Offset of the western of the two warehouses of {@code warehouse}. */
    public static final BlockPos WAREHOUSE = new BlockPos(4, 0, 4);

    /** Two warehouses side by side, one gets iron from the west, the other one copper from the north. */
    private static void placeWarehouse(ServerLevel level, BlockPos pos) {
        for (BlockPos at : List.of(pos.offset(WAREHOUSE), pos.offset(WAREHOUSE).east())) {
            level.setBlockAndUpdate(at, ModBlocks.CARGO_WAREHOUSE.get().defaultBlockState());
        }
        armIn(level, pos.offset(WAREHOUSE), Direction.WEST, Items.IRON_INGOT);
        armIn(level, pos.offset(WAREHOUSE).east(), Direction.NORTH, Items.COPPER_INGOT);
    }

    /** Offsets of the warehouse of {@code on_demand}, its furnace and the port at it. */
    public static final BlockPos ORDER_WAREHOUSE = new BlockPos(4, 0, 2);
    public static final BlockPos ORDER_FURNACE = ORDER_WAREHOUSE.east(8);
    public static final BlockPos ORDER_PORT = ORDER_FURNACE.west();

    /** Iron ore comes from a chest and goes on to a furnace, as much as that needs, with coal that is in the warehouse. */
    private static void placeOnDemand(ServerLevel level, BlockPos pos) {
        BlockPos warehouse = pos.offset(ORDER_WAREHOUSE);
        level.setBlockAndUpdate(warehouse, ModBlocks.CARGO_WAREHOUSE.get().defaultBlockState());
        fill(level, warehouse, Items.COAL, 300);
        armIn(level, warehouse, Direction.WEST, Items.RAW_IRON);
        level.setBlockAndUpdate(pos.offset(ORDER_FURNACE), Blocks.FURNACE.defaultBlockState());
        layLine(level, warehouse.east(), Direction.EAST, ORDER_PORT.getX() - ORDER_WAREHOUSE.getX() - 1, ModBlocks.SIMPLE_BELT.get());
        BlockPos port = pos.offset(ORDER_PORT);
        placePort(level, port, Direction.WEST, false);
        order(level, port, 0, Items.RAW_IRON, 16);
        order(level, port, 1, Items.COAL, 8);
    }

    /** Offsets of the warehouse of {@code on_demand_far} and the chest at its end. */
    public static final BlockPos FAR_WAREHOUSE = new BlockPos(1, 0, 1);
    private static final int FAR_WIDTH = 16;
    private static final int FAR_ROWS = 3;
    public static final BlockPos FAR_CHEST = FAR_WAREHOUSE.south(2 * FAR_ROWS);

    /** A belt in long rows between the warehouse and a chest that a hopper empties without a break. */
    private static void placeOnDemandFar(ServerLevel level, BlockPos pos) {
        BlockPos warehouse = pos.offset(FAR_WAREHOUSE);
        BlockPos chest = pos.offset(FAR_CHEST);
        level.setBlockAndUpdate(warehouse, ModBlocks.CARGO_WAREHOUSE.get().defaultBlockState());
        fill(level, warehouse, Items.IRON_INGOT, 20_000);
        BlockPos at = warehouse.east();
        for (int row = 0; row < FAR_ROWS; row++) {
            Direction way = row % 2 == 0 ? Direction.EAST : Direction.WEST;
            int length = row == 0 ? FAR_WIDTH - 1 : FAR_WIDTH;
            layLine(level, at, way, length, ModBlocks.SIMPLE_BELT.get());
            layLine(level, at.relative(way, length), Direction.SOUTH, 2, ModBlocks.SIMPLE_BELT.get());
            at = at.relative(way, length).south(2);
        }
        layLine(level, at, Direction.WEST, FAR_WIDTH - 1, ModBlocks.SIMPLE_BELT.get());
        placeUser(level, chest);
        placePort(level, chest.east(), Direction.EAST, false);
        order(level, chest.east(), 0, Items.IRON_INGOT, 64);
    }

    /** A chest that a hopper empties, about 2.5 items a second. */
    private static void placeUser(ServerLevel level, BlockPos chest) {
        placeChest(level, chest, List.of());
        level.setBlockAndUpdate(chest.below(), Blocks.HOPPER.defaultBlockState().setValue(HopperBlock.FACING, Direction.WEST));
        level.setBlockAndUpdate(chest.below().west(), CreativeBlocks.VOID.get().defaultBlockState());
    }

    /** Offsets of the warehouse of {@code warehouse_mixed}, the furnace and the two chests that are used up, and the chest for cobblestone. */
    public static final BlockPos MIXED_WAREHOUSE = new BlockPos(1, 0, 4);
    public static final BlockPos MIXED_FURNACE = MIXED_WAREHOUSE.offset(6, 0, -3);
    public static final BlockPos MIXED_IRON = MIXED_WAREHOUSE.offset(6, 0, 3);
    public static final BlockPos MIXED_COAL = MIXED_WAREHOUSE.offset(9, 0, -3);
    public static final BlockPos MIXED_COBBLESTONE = MIXED_WAREHOUSE.offset(9, 0, 3);

    /**
     * Everything on the same belts: iron on its way to the warehouse, cobblestone for whoever takes it, and what a furnace and two other
     * machines order. What is left at the end comes back to the warehouse.
     */
    private static void placeWarehouseMixed(ServerLevel level, BlockPos pos) {
        BlockPos warehouse = pos.offset(MIXED_WAREHOUSE);
        level.setBlockAndUpdate(warehouse, ModBlocks.CARGO_WAREHOUSE.get().defaultBlockState());
        fill(level, warehouse, Items.RAW_IRON, 500);
        fill(level, warehouse, Items.COAL, 5_000);
        layLine(level, warehouse.east(), Direction.EAST, 12, ModBlocks.RAPID_BELT.get());
        layLine(level, warehouse.east(13), Direction.SOUTH, 5, ModBlocks.RAPID_BELT.get());
        layLine(level, warehouse.offset(13, 0, 5), Direction.WEST, 13, ModBlocks.RAPID_BELT.get());
        layLine(level, warehouse.south(5), Direction.NORTH, 5, ModBlocks.RAPID_BELT.get());
        for (int step = 3; step <= 9; step += 3) {
            level.setBlockAndUpdate(warehouse.east(step), ModBlocks.CARGO_JUNCTION.get().defaultBlockState());
        }
        BlockPos producers = warehouse.east(3);
        for (Direction side : List.of(Direction.NORTH, Direction.SOUTH)) {
            belt(level, producers.relative(side), side.getOpposite());
            placeChest(level, producers.relative(side, 3), List.of());
            placePort(level, producers.relative(side, 2), side.getOpposite(), true);
        }
        PortStore.in(level).setToWarehouse(producers.south(2), true);
        PortStore.in(level).setTake(producers.north(2), 16);
        placeChest(level, producers.north(3), Collections.nCopies(27, new ItemStack(Items.COBBLESTONE, 64)));
        placeChest(level, producers.south(3), Collections.nCopies(27, new ItemStack(Items.IRON_INGOT, 64)));
        level.setBlockAndUpdate(pos.offset(MIXED_FURNACE), Blocks.FURNACE.defaultBlockState());
        placeUser(level, pos.offset(MIXED_IRON));
        placeUser(level, pos.offset(MIXED_COAL));
        placeChest(level, pos.offset(MIXED_COBBLESTONE), List.of());
        for (int step = 6; step <= 9; step += 3) {
            for (Direction side : List.of(Direction.NORTH, Direction.SOUTH)) {
                belt(level, warehouse.offset(step, 0, 0).relative(side), side);
                placePort(level, warehouse.offset(step, 0, 0).relative(side, 2), side.getOpposite(), false);
            }
        }
        order(level, pos.offset(MIXED_FURNACE).south(), 0, Items.RAW_IRON, 16);
        order(level, pos.offset(MIXED_FURNACE).south(), 1, Items.COAL, 8);
        order(level, pos.offset(MIXED_IRON).north(), 0, Items.IRON_INGOT, 64);
        order(level, pos.offset(MIXED_COAL).south(), 0, Items.COAL, 64);
    }

    static void fill(ServerLevel level, BlockPos warehouse, Item item, int count) {
        WarehouseStore.in(level).putBack(warehouse, BeltManager.get(level).items().idOf(ItemKey.of(item)), count);
    }

    static void order(ServerLevel level, BlockPos port, int slot, Item item, int amount) {
        PortStore ports = PortStore.in(level);
        ports.setOnDemand(port, true);
        ports.setOrder(port, slot, ItemKey.of(item));
        ports.setOrderAmount(port, slot, amount);
    }

    /** Offsets of the belts with a sensor of {@code sensor}, each from a chest in the west to one in the east. */
    public static final BlockPos SENSOR_READS = new BlockPos(3, 0, 2);
    public static final BlockPos SENSOR_STOPPED = SENSOR_READS.south(5);

    /** Both have a comparator with a lamp, the second belt is stopped by a redstone block. */
    private static void placeSensor(ServerLevel level, BlockPos pos) {
        for (BlockPos offset : List.of(SENSOR_READS, SENSOR_STOPPED)) {
            BlockPos at = pos.offset(offset);
            level.setBlockAndUpdate(at.north().below(), Blocks.STONE.defaultBlockState());
            level.setBlockAndUpdate(at.north(2), Blocks.REDSTONE_LAMP.defaultBlockState());
            level.setBlockAndUpdate(at, ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.EAST)
                    .setValue(BeltBlock.PORT, CargoPortSide.SENSOR));
            level.setBlockAndUpdate(at.north(), Blocks.COMPARATOR.defaultBlockState().setValue(ComparatorBlock.FACING, Direction.SOUTH));
            if (offset == SENSOR_STOPPED) {
                level.setBlockAndUpdate(at.south(), Blocks.REDSTONE_BLOCK.defaultBlockState());
            }
            armOut(level, at, Direction.EAST, false);
            armIn(level, at, Direction.WEST, Items.IRON_INGOT);
        }
    }

    /** Belt, port and chest leading away from a junction. */
    private static void armOut(ServerLevel level, BlockPos junction, Direction side, boolean full) {
        placeChest(level, junction.relative(side, RULES_CHEST), full ? Collections.nCopies(27, new ItemStack(Items.COBBLESTONE, 64)) : List.of());
        placePort(level, junction.relative(side, 2), side.getOpposite(), false);
        belt(level, junction.relative(side), side);
    }

    /** Chest, port and belt leading into a junction. */
    private static void armIn(ServerLevel level, BlockPos junction, Direction side, Item item) {
        belt(level, junction.relative(side), side.getOpposite());
        placeChest(level, junction.relative(side, RULES_CHEST), List.of(new ItemStack(item, RULES_FEED)));
        placePort(level, junction.relative(side, 2), side.getOpposite(), true);
    }

    /** Offset of the first junction of {@code junction_bus}, the others follow to the south. */
    public static final BlockPos BUS_FIRST = new BlockPos(4, 0, 4);
    public static final int BUS_LINES = 3;
    public static final List<Item> BUS_ITEMS = List.of(Items.IRON_INGOT, Items.COPPER_INGOT, Items.GOLD_INGOT, Items.COAL);

    /** Three lines side by side, crossed by a fourth one from the north. */
    private static void placeJunctionBus(ServerLevel level, BlockPos pos) {
        BlockPos first = pos.offset(BUS_FIRST);
        for (int line = 0; line < BUS_LINES; line++) {
            level.setBlockAndUpdate(first.south(line), cargoJunction(CargoJunctionBlock.Rule.CROSSING, Direction.NORTH, Direction.SOUTH));
        }
        for (int line = 0; line < BUS_LINES; line++) {
            busLine(level, first.south(line), first.south(line), Direction.EAST, BUS_ITEMS.get(line));
        }
        busLine(level, first, first.south(BUS_LINES - 1), Direction.SOUTH, BUS_ITEMS.get(BUS_LINES));
    }

    /** Ends four blocks before the first and after the last junction. */
    private static void busLine(ServerLevel level, BlockPos first, BlockPos last, Direction way, Item item) {
        layLine(level, first.relative(way, -2), way, 2, ModBlocks.SIMPLE_BELT.get());
        layLine(level, last.relative(way), way, 2, ModBlocks.SIMPLE_BELT.get());
        placeChest(level, last.relative(way, 4), List.of());
        placePort(level, last.relative(way, 3), way.getOpposite(), false);
        placeChest(level, first.relative(way, -4), List.of(new ItemStack(item, RULES_FEED)));
        placePort(level, first.relative(way, -3), way, true);
    }

    /** Joined to the junction behind it, from which it takes, and to the one ahead. The default state stays apart from both. */
    public static BlockState cargoJunction(CargoJunctionBlock.Rule rule, Direction behind, Direction ahead) {
        return ModBlocks.CARGO_JUNCTION.get().defaultBlockState().setValue(CargoJunctionBlock.RULE, rule)
                .setValue(CargoJunctionBlock.SIDES.get(behind), CargoJunctionBlock.Side.IN)
                .setValue(CargoJunctionBlock.SIDES.get(ahead), CargoJunctionBlock.Side.OUT);
    }

    /** Takes from behind and gives to the three other sides. */
    public static BlockState splitter(Direction facing) {
        return allSides(CargoJunctionBlock.Side.OUT).setValue(CargoJunctionBlock.SIDES.get(facing.getOpposite()), CargoJunctionBlock.Side.IN);
    }

    /** Takes from three sides and gives to the one ahead. */
    public static BlockState merger(Direction facing) {
        return allSides(CargoJunctionBlock.Side.IN).setValue(CargoJunctionBlock.SIDES.get(facing), CargoJunctionBlock.Side.OUT);
    }

    private static BlockState allSides(CargoJunctionBlock.Side side) {
        BlockState state = ModBlocks.CARGO_JUNCTION.get().defaultBlockState();
        for (EnumProperty<CargoJunctionBlock.Side> property : CargoJunctionBlock.SIDES.values()) {
            state = state.setValue(property, side);
        }
        return state;
    }

    /** Junctions and ports directly next to each other without belts. */
    private static void placeJunctionChain(ServerLevel level, BlockPos pos) {
        BlockPos first = pos.east(2);
        BlockPos second = pos.east(3);
        BlockPos merger = pos.east(4);
        placeChest(level, first.north(2), List.of());
        placePort(level, first.north(), Direction.SOUTH, false);
        level.setBlockAndUpdate(first, splitter(Direction.EAST));
        level.setBlockAndUpdate(second, splitter(Direction.EAST));
        for (int step = 1; step <= 3; step++) {
            belt(level, second.south(step), Direction.SOUTH);
        }
        level.setBlockAndUpdate(merger, merger(Direction.EAST));
        placeChest(level, pos.east(6), List.of());
        placePort(level, pos.east(5), Direction.WEST, false);
        placePort(level, merger.north(), Direction.SOUTH, true);
        placeChest(level, merger.north(2), List.of(new ItemStack(Items.COBBLESTONE, 32)));
        // sources last, so the items have somewhere to go
        placeSource(level, pos, PORT_LINE_FEED);
    }

    /** Creative source, belt, creative void. */
    private static void placeCreativeBlocks(ServerLevel level, BlockPos pos) {
        placeCreativeItemSource(level, pos, Items.IRON_INGOT);
        placePort(level, pos.east(), Direction.EAST, true);
        for (int step = 2; step < PORT_LINE_TARGET - 1; step++) {
            belt(level, pos.east(step), Direction.EAST);
        }
        placePort(level, pos.east(PORT_LINE_TARGET - 1), Direction.WEST, false);
        level.setBlockAndUpdate(pos.east(PORT_LINE_TARGET), CreativeBlocks.VOID.get().defaultBlockState());
    }

    /** The line of {@code creative_blocks}, its output sends parcels. */
    private static void placeParcels(ServerLevel level, BlockPos pos) {
        placeCreativeBlocks(level, pos);
        PortStore.in(level).setWrap(pos.east(), true);
    }

    private static void placeCreativeItemSource(ServerLevel level, BlockPos pos, Item item) {
        level.setBlockAndUpdate(pos, CreativeBlocks.SOURCE.get().defaultBlockState());
        if (level.getBlockEntity(pos) instanceof CreativeItemSourceBlockEntity source) {
            source.setItem(ItemResource.of(item));
        }
    }

    /**
     * All variants of the cargo port: alone, output, input after a curve, output before a curve, unused, and a chest with
     * ports on all sides.
     */
    private static void placeCargoPorts(ServerLevel level, BlockPos pos) {
        for (int row = 0; row < 5; row++) {
            placeChest(level, pos.south(row * 3), row == 1 ? List.of(new ItemStack(Items.IRON_INGOT, 16)) : List.of());
        }
        level.setBlockAndUpdate(pos.east(), ModBlocks.CARGO_PORT.get().defaultBlockState().setValue(CargoPortBlock.FACING, Direction.EAST));
        BlockPos out = pos.south(3).east();
        placePort(level, out, Direction.EAST, true);
        belt(level, out.east(), Direction.EAST);
        belt(level, out.east(2), Direction.EAST);
        BlockPos in = pos.south(6).east();
        placePort(level, in, Direction.EAST, false);
        belt(level, in.east().south(2), Direction.NORTH);
        belt(level, in.east().south(), Direction.NORTH);
        belt(level, in.east(), Direction.WEST);
        BlockPos curve = pos.south(9).east();
        placePort(level, curve, Direction.EAST, true);
        belt(level, curve.east(), Direction.SOUTH);
        belt(level, curve.east().south(), Direction.SOUTH);
        BlockPos along = pos.south(12).east();
        level.setBlockAndUpdate(along, portBelt(Direction.NORTH, Direction.WEST));
        belt(level, along.south(), Direction.NORTH);
        BlockPos round = pos.south(16).east(2);
        placeChest(level, round, List.of());
        for (Direction gate : Direction.Plane.HORIZONTAL) {
            level.setBlockAndUpdate(round.relative(gate), ModBlocks.CARGO_PORT.get().defaultBlockState().setValue(CargoPortBlock.FACING, gate));
        }
    }

    /**
     * A furnace with three ports on faces other than the ones they are attached to: raw iron to the top, coal to the
     * side, results from the bottom.
     */
    private static void placePortFurnace(ServerLevel level, BlockPos pos) {
        BlockPos furnace = pos.east(PORT_FURNACE);
        level.setBlockAndUpdate(furnace, Blocks.FURNACE.defaultBlockState());
        PortStore ports = PortStore.in(level);
        // results first, otherwise this port would extract the fuel through its default face
        placePort(level, furnace.east(), Direction.EAST, true);
        ports.setAccess(furnace.east(), Direction.DOWN.get3DDataValue());
        belt(level, furnace.east(2), Direction.EAST);
        placePort(level, furnace.east(3), Direction.WEST, false);
        placeChest(level, pos.east(PORT_FURNACE_TARGET), List.of());
        placePort(level, furnace.west(), Direction.WEST, false);
        ports.setAccess(furnace.west(), Direction.UP.get3DDataValue());
        placePort(level, furnace.north(), Direction.NORTH, false);
        placePort(level, furnace.north(2), Direction.SOUTH, true);
        placeChest(level, furnace.north(3), List.of(new ItemStack(Items.COAL, 1)));
        for (int step = 2; step < PORT_FURNACE - 1; step++) {
            belt(level, pos.east(step), Direction.EAST);
        }
        placePort(level, pos.east(), Direction.EAST, true);
        placeChest(level, pos, List.of(new ItemStack(Items.RAW_IRON, PORT_FURNACE_ORE)));
    }

    /**
     * A port whose face is already used by another one, so it stays unlinked with its lamps off. A second output works
     * normally.
     */
    private static void placePortTakenFace(ServerLevel level, BlockPos pos) {
        BlockPos chest = pos.east(PORT_TAKEN_CHEST);
        PortStore ports = PortStore.in(level);
        placeChest(level, chest, List.of(new ItemStack(Items.IRON_INGOT, 16)));
        // the input goes first and takes the face
        belt(level, chest.west(2), Direction.EAST);
        placePort(level, chest.west(), Direction.WEST, false);
        ports.setAccess(chest.west(), Direction.NORTH.get3DDataValue());
        placePort(level, chest.north(), Direction.NORTH, true);
        belt(level, chest.north(2), Direction.NORTH);
        placePort(level, chest.east(), Direction.EAST, true);
        for (int step = 2; step < PORT_TAKEN_TARGET - 1; step++) {
            belt(level, chest.east(step), Direction.EAST);
        }
        placePort(level, chest.east(PORT_TAKEN_TARGET - 1), Direction.WEST, false);
        placeChest(level, chest.east(PORT_TAKEN_TARGET), List.of());
    }

    /**
     * Packages of different sizes, with ingots in the west and blocks in the east. The belts are dead ends, so the
     * packages stay in place.
     */
    private static void placePortStacks(ServerLevel level, BlockPos pos) {
        for (int row = 0; row < PORT_STACKS_COUNTS.size(); row++) {
            int count = PORT_STACKS_COUNTS.get(row);
            for (Item item : List.of(Items.IRON_INGOT, Items.COBBLESTONE)) {
                BlockPos start = pos.south(row * PORT_STACKS_ROW).east(item == Items.IRON_INGOT ? 0 : PORT_STACKS_BLOCKS);
                placePort(level, start.east(), Direction.EAST, true);
                // before placing the chest, otherwise the first package has the wrong size
                PortStore.in(level).setTake(start.east(), count);
                placeChest(level, start, Collections.nCopies(PORT_STACKS_BELTS, new ItemStack(item, count)));
                for (int step = 0; step < PORT_STACKS_BELTS; step++) {
                    belt(level, start.east(2 + step), Direction.EAST);
                }
            }
        }
    }

    /** Iron and cobblestone alternating, one item per slot. */
    private static List<ItemStack> splitterFeed(int rounds) {
        List<ItemStack> items = new ArrayList<>();
        for (int round = 0; round < rounds; round++) {
            items.add(new ItemStack(Items.IRON_INGOT));
            items.add(new ItemStack(Items.COBBLESTONE));
        }
        return items;
    }

    /** Chest with an output port to the east. */
    private static void placeSource(ServerLevel level, BlockPos pos, List<ItemStack> items) {
        placeChest(level, pos, items);
        placePort(level, pos.east(), Direction.EAST, true);
    }

    /**
     * Chest with iron and cobblestone, belt, splitter with three output belts. {@code filter} puts iron on the southern
     * output. Max 27 {@code rounds}.
     */
    public static void placeSplitterLine(ServerLevel level, BlockPos pos, boolean filter, int rounds) {
        for (int step = SPLITTER_BELT_START; step < SPLITTER_POS; step++) {
            belt(level, pos.east(step), Direction.EAST);
        }
        BlockPos splitter = pos.east(SPLITTER_POS);
        level.setBlockAndUpdate(splitter, splitter(Direction.EAST));
        if (filter) {
            BeltManager manager = BeltManager.get(level);
            BeltStore.of(manager).graph().setFilter(splitter.asLong(), splitter.south().asLong(), manager.filters().idOf(ItemFilter.of(Items.IRON_INGOT)));
            manager.setDirty();
        }
        for (int step = 1; step <= SPLITTER_OUTPUT_LENGTH; step++) {
            for (Direction output : List.of(Direction.EAST, Direction.SOUTH, Direction.NORTH)) {
                belt(level, splitter.relative(output, step), output);
            }
        }
        // source last, so the items have somewhere to go
        placeSource(level, pos.east(SPLITTER_CHEST), splitterFeed(rounds));
    }

    /**
     * Merger with up to three inputs (null to leave one out), each from its own chest and with its own item. The output
     * goes into a fourth chest.
     */
    public static void placeMergerLine(ServerLevel level, BlockPos pos, @Nullable BeltTier back, @Nullable BeltTier north,
            @Nullable BeltTier south, BeltTier output, int count) {
        BlockPos merger = pos.east(MERGER_POS);
        level.setBlockAndUpdate(merger, merger(Direction.EAST));
        for (int step = 1; step < MERGER_TARGET_CHEST - MERGER_POS - 1; step++) {
            tierBelt(level, merger.east(step), Direction.EAST, output);
        }
        placeChest(level, pos.east(MERGER_TARGET_CHEST), List.of());
        placePort(level, pos.east(MERGER_TARGET_CHEST - 1), Direction.WEST, false);
        // sources last, so the items have somewhere to go
        if (back != null) {
            for (int step = 2; step < MERGER_POS; step++) {
                tierBelt(level, pos.east(step), Direction.EAST, back);
            }
            placeSource(level, pos, List.of(new ItemStack(Items.IRON_INGOT, count)));
        }
        mergerSide(level, merger, Direction.NORTH, north, new ItemStack(Items.COBBLESTONE, count));
        mergerSide(level, merger, Direction.SOUTH, south, new ItemStack(Items.RAW_COPPER, count));
    }

    private static void mergerSide(ServerLevel level, BlockPos merger, Direction side, @Nullable BeltTier tier, ItemStack items) {
        if (tier == null) {
            return;
        }
        for (int step = 1; step < MERGER_SIDE_CHEST - 1; step++) {
            tierBelt(level, merger.relative(side, step), side.getOpposite(), tier);
        }
        placeChest(level, merger.relative(side, MERGER_SIDE_CHEST), List.of(items));
        placePort(level, merger.relative(side, MERGER_SIDE_CHEST - 1), side.getOpposite(), true);
    }

    static Block beltOf(BeltTier tier) {
        return switch (tier) {
            case SIMPLE -> ModBlocks.SIMPLE_BELT.get();
            case SWIFT -> ModBlocks.SWIFT_BELT.get();
            case RAPID -> ModBlocks.RAPID_BELT.get();
            case LIGHTSPEED -> ModBlocks.LIGHTSPEED_BELT.get();
        };
    }

    private static void tierBelt(ServerLevel level, BlockPos pos, Direction facing, BeltTier tier) {
        level.setBlockAndUpdate(pos, beltOf(tier).defaultBlockState().setValue(BeltBlock.FACING, facing));
    }

    /** Filled with more items, so it runs longer. */
    public static final int LIFT_LINK_ROWS = 5;
    public static final int LIFT_LINK_SPACING = 3;

    /**
     * Two-block lifts with different connections at their ports, to check the lamps: correct, wrong direction, and turned
     * by a junction. In the last row two junctions stand apart.
     */
    private static void placeLiftLinks(ServerLevel level, BlockPos pos) {
        for (int row = 0; row < LIFT_LINK_ROWS; row++) {
            BlockPos west = pos.south(row * LIFT_LINK_SPACING);
            BlockPos bottom = west.east();
            BlockPos east = bottom.above().east();
            if (row < LIFT_LINK_ROWS - 1) {
                ModBlocks.CARGO_LIFT.get().place(level, bottom, Direction.EAST);
                ModBlocks.CARGO_LIFT.get().place(level, bottom.above(), Direction.WEST);
            }
            switch (row) {
                case 0 -> {
                    level.setBlockAndUpdate(west, splitter(Direction.EAST));
                    level.setBlockAndUpdate(east, merger(Direction.EAST));
                }
                case 1 -> belt(level, east, Direction.WEST);
                case 2 -> {
                    belt(level, west, Direction.EAST);
                    belt(level, east, Direction.WEST);
                }
                case 3 -> {
                    level.setBlockAndUpdate(west, splitter(Direction.EAST));
                    level.setBlockAndUpdate(east, merger(Direction.WEST));
                }
                default -> {
                    level.setBlockAndUpdate(west, ModBlocks.CARGO_JUNCTION.get().defaultBlockState());
                    level.setBlockAndUpdate(bottom, ModBlocks.CARGO_JUNCTION.get().defaultBlockState());
                }
            }
        }
    }

    public static final int LAMP_CRAFTER_ROWS = 6;

    /** Lit lamps next to powered Crafters for a color comparison. */
    private static void placeLampCrafter(ServerLevel level, BlockPos pos) {
        for (int row = 0; row < LAMP_CRAFTER_ROWS; row++) {
            BlockPos west = pos.south(row);
            BlockPos block = west.east();
            switch (row) {
                case 0 -> {
                    level.setBlockAndUpdate(block, splitter(Direction.EAST));
                    belt(level, west, Direction.EAST);
                }
                case 2 -> {
                    level.setBlockAndUpdate(block, merger(Direction.WEST));
                    belt(level, west, Direction.WEST);
                }
                case 4 -> {
                    // a belt into both ends, the upper one is red
                    ModBlocks.CARGO_LIFT.get().place(level, block, Direction.EAST);
                    ModBlocks.CARGO_LIFT.get().place(level, block.above(), Direction.EAST);
                    belt(level, west, Direction.EAST);
                    belt(level, west.above(), Direction.EAST);
                }
                default -> {
                    level.setBlockAndUpdate(block.below(), Blocks.REDSTONE_BLOCK.defaultBlockState());
                    level.setBlockAndUpdate(block, Blocks.CRAFTER.defaultBlockState()
                            .setValue(BlockStateProperties.ORIENTATION, FrontAndTop.EAST_UP).setValue(BlockStateProperties.TRIGGERED, true));
                }
            }
        }
    }

    private static void placeBeltLift(ServerLevel level, BlockPos pos) {
        List<ItemStack> full = new ArrayList<>();
        for (int slot = 0; slot < 27; slot++) {
            full.add(new ItemStack(slot % 2 == 0 ? Items.IRON_INGOT : Items.COBBLESTONE, 64));
        }
        placeLiftLine(level, pos, full);
    }

    /** Chest, lift up, belt, lift down, chest. */
    public static void placeLiftLine(ServerLevel level, BlockPos pos, List<ItemStack> items) {
        placeChest(level, pos.east(LIFT_TARGET_CHEST), List.of());
        placePort(level, pos.east(LIFT_TARGET_CHEST - 1), Direction.WEST, false);
        for (int step = LIFT_BELT_START; step < LIFT_UP; step++) {
            belt(level, pos.east(step), Direction.EAST);
        }
        // belts come from the west and leave to the east at both lifts
        for (int height = 0; height < LIFT_HEIGHT; height++) {
            ModBlocks.CARGO_LIFT.get().place(level, pos.east(LIFT_UP).above(height), height == LIFT_HEIGHT - 1 ? Direction.WEST : Direction.EAST);
        }
        for (int step = LIFT_UP + 1; step < LIFT_DOWN; step++) {
            belt(level, pos.east(step).above(LIFT_HEIGHT - 1), Direction.EAST);
        }
        for (int height = LIFT_HEIGHT - 1; height >= 0; height--) {
            ModBlocks.CARGO_LIFT.get().place(level, pos.east(LIFT_DOWN).above(height), height == 0 ? Direction.WEST : Direction.EAST);
        }
        for (int step = LIFT_DOWN + 1; step <= LIFT_BELT_END; step++) {
            belt(level, pos.east(step), Direction.EAST);
        }
        placeSource(level, pos.east(LIFT_CHEST), items);
    }

    /** All parts in one line: chest, filter splitter, lift up and down, splitter, and three target chests. */
    private static void placeBeltSystem(ServerLevel level, BlockPos pos) {
        List<ItemStack> feed = new ArrayList<>();
        for (int slot = 0; slot < 27; slot++) {
            feed.add(new ItemStack(slot % 2 == 0 ? Items.RAW_IRON : Items.COBBLESTONE, 64));
        }
        for (int step = 2; step < SYSTEM_FILTER; step++) {
            belt(level, pos.east(step), Direction.EAST);
        }
        BlockPos filter = pos.east(SYSTEM_FILTER);
        level.setBlockAndUpdate(filter, splitter(Direction.EAST));
        for (int step = SYSTEM_FILTER + 1; step < SYSTEM_LIFT_UP; step++) {
            belt(level, pos.east(step), Direction.EAST);
        }
        BeltManager manager = BeltManager.get(level);
        BeltStore.of(manager).graph().setFilter(filter.asLong(), filter.east().asLong(), manager.filters().idOf(ItemFilter.of(Items.RAW_IRON)));
        branch(level, filter, Direction.NORTH);
        for (int height = 0; height < SYSTEM_LIFT_HEIGHT; height++) {
            ModBlocks.CARGO_LIFT.get().place(level, pos.east(SYSTEM_LIFT_UP).above(height), height == SYSTEM_LIFT_HEIGHT - 1 ? Direction.WEST : Direction.EAST);
        }
        for (int step = SYSTEM_LIFT_UP + 1; step < SYSTEM_LIFT_DOWN; step++) {
            belt(level, pos.east(step).above(SYSTEM_LIFT_HEIGHT - 1), Direction.EAST);
        }
        for (int height = SYSTEM_LIFT_HEIGHT - 1; height >= 0; height--) {
            ModBlocks.CARGO_LIFT.get().place(level, pos.east(SYSTEM_LIFT_DOWN).above(height), height == 0 ? Direction.WEST : Direction.EAST);
        }
        for (int step = SYSTEM_LIFT_DOWN + 1; step < SYSTEM_SPLITTER; step++) {
            belt(level, pos.east(step), Direction.EAST);
        }
        BlockPos splitter = pos.east(SYSTEM_SPLITTER);
        level.setBlockAndUpdate(splitter, splitter(Direction.EAST));
        branch(level, splitter, Direction.SOUTH);
        for (int step = SYSTEM_SPLITTER + 1; step < SYSTEM_TARGET_CHEST - 1; step++) {
            belt(level, pos.east(step), Direction.EAST);
        }
        placePort(level, pos.east(SYSTEM_TARGET_CHEST - 1), Direction.WEST, false);
        placeChest(level, pos.east(SYSTEM_TARGET_CHEST), List.of());
        // source last, so the items have somewhere to go
        placeSource(level, pos, feed);
    }

    private static void branch(ServerLevel level, BlockPos splitter, Direction side) {
        belt(level, splitter.relative(side), side);
        belt(level, splitter.relative(side, 2), side);
        placePort(level, splitter.relative(side, SYSTEM_BRANCH_CHEST - 1), side.getOpposite(), false);
        placeChest(level, splitter.relative(side, SYSTEM_BRANCH_CHEST), List.of());
    }

    /** One stack per slot, in order. */
    public static void placeChest(ServerLevel level, BlockPos pos, List<ItemStack> items) {
        level.setBlockAndUpdate(pos, Blocks.CHEST.defaultBlockState());
        if (level.getBlockEntity(pos) instanceof ChestBlockEntity chest) {
            for (int slot = 0; slot < items.size() && slot < chest.getContainerSize(); slot++) {
                chest.setItem(slot, items.get(slot).copy());
            }
        }
    }

    /** -1 if there is no chest. */
    public static int count(ServerLevel level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof ChestBlockEntity chest)) {
            return -1;
        }
        int count = 0;
        for (int slot = 0; slot < chest.getContainerSize(); slot++) {
            count += chest.getItem(slot).getCount();
        }
        return count;
    }

    /** State of a belt with a port. Placing it also registers the port. */
    public static BlockState portBelt(Direction facing, Direction store) {
        return ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, facing)
                .setValue(BeltBlock.PORT, CargoPortSide.towards(store));
    }

    /** Places a belt with a port, leading away from the store if {@code output} is set. */
    public static void placePort(ServerLevel level, BlockPos pos, Direction gate, boolean output) {
        level.setBlockAndUpdate(pos, portBelt(output ? gate : gate.getOpposite(), gate.getOpposite()));
    }

    private static void belt(ServerLevel level, BlockPos pos, Direction facing) {
        level.setBlockAndUpdate(pos, ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, facing));
    }
}
