package com.skottie.justbelts.dev.gametest;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import com.skottie.justbelts.common.Parcel;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.BeltShape;
import com.skottie.justbelts.conveyor.WarehouseStore;
import com.skottie.justbelts.dev.TestStructures;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.port.CargoPortSide;
import com.skottie.justbelts.port.PortStore;
import com.skottie.justbelts.registry.ModBlocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

import static com.skottie.justbelts.dev.gametest.CargoJunctionTests.*;
import static com.skottie.justbelts.dev.gametest.OnDemandTests.*;
import static com.skottie.justbelts.dev.gametest.WarehouseTests.content;
import static com.skottie.justbelts.dev.gametest.WarehouseTests.put;
import static com.skottie.justbelts.dev.gametest.WarehouseTests.warehouse;
import static net.minecraft.core.Direction.*;

/** Belts that ordered, stored and usual packages share: jams, blocks that break, and more than one warehouse. */
final class WarehouseNetworkTests {
    private static final BlockPos WEST_END = new BlockPos(0, 2, 4);
    private static final BlockPos JUNCTION = WEST_END.east(4);
    /** At the ends of the branches to the north and the south, a port and its chest behind one belt. */
    private static final BlockPos NORTH_PORT = JUNCTION.north(2);
    private static final BlockPos SOUTH_PORT = JUNCTION.south(2);
    private static final BlockPos NORTH_CHEST = NORTH_PORT.north();
    private static final BlockPos SOUTH_CHEST = SOUTH_PORT.south();

    private WarehouseNetworkTests() {
    }

    static void register() {
        ModGameTests.add("jam_in_a_branch_lets_the_others_pass", AREA, 700, WarehouseNetworkTests::jamInABranch);
        ModGameTests.add("jam_nothing_is_loaded_onto_it", AREA, 700, WarehouseNetworkTests::nothingOntoAJam);
        ModGameTests.add("jam_over_and_nothing_came_twice", AREA, 800, WarehouseNetworkTests::jamOver);
        ModGameTests.add("broken_port_its_packages_go_elsewhere", AREA, 400, WarehouseNetworkTests::brokenPort);
        ModGameTests.add("broken_port_its_packages_go_to_a_warehouse", AREA, 400, WarehouseNetworkTests::brokenPortToWarehouse);
        ModGameTests.add("broken_warehouse_its_packages_go_elsewhere", AREA, 500, WarehouseNetworkTests::brokenWarehouse);
        ModGameTests.add("usual_packages_stay_out_of_on_demand_branches", AREA, 400, WarehouseNetworkTests::usualStayOut);
        ModGameTests.add("usual_package_feeds_an_on_demand_port", AREA, 400, WarehouseNetworkTests::usualFeeds);
        ModGameTests.add("switched_on_with_a_full_branch", AREA, 500, WarehouseNetworkTests::fullBranch);
        ModGameTests.add("switched_off_takes_what_is_on_the_way", AREA, 400, WarehouseNetworkTests::switchedOff);
        ModGameTests.add("nearest_warehouse_first_then_the_other", AREA, 600, WarehouseNetworkTests::nearestFirst);
        ModGameTests.add("goods_go_where_they_are_needed", AREA, 500, WarehouseNetworkTests::whereNeeded);
        ModGameTests.add("warehouse_mixed_test_structure_runs", LARGE, 1500, WarehouseNetworkTests::mixed);
    }

    private static PortStore ports(GameTestHelper helper) {
        return PortStore.in(helper.getLevel());
    }

    /** Slow, so that there is time to change something while packages are on the way. */
    private static void slowLine(GameTestHelper helper, BlockPos from, Direction way, int length) {
        for (int step = 0; step < length; step++) {
            helper.setBlock(from.relative(way, step), ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, way));
        }
    }

    /** An output of the junction to a port with a chest. */
    private static void branch(GameTestHelper helper, Direction side) {
        line(helper, JUNCTION.relative(side), side, 1);
        helper.setBlock(JUNCTION.relative(side, 3), Blocks.CHEST);
        port(helper, JUNCTION.relative(side, 2), side);
    }

    /** Stops the branch to the north with a sensor, or lets it go. */
    private static void stop(GameTestHelper helper, boolean stopped) {
        BlockPos at = JUNCTION.north();
        helper.setBlock(at, belt(NORTH, BeltShape.STRAIGHT).setValue(BeltBlock.PORT, CargoPortSide.SENSOR));
        helper.setBlock(at.east(), stopped ? Blocks.REDSTONE_BLOCK : Blocks.AIR);
    }

    /** A warehouse in the west and two branches that order 16 iron each. The one to the north is stopped. */
    private static void jammed(GameTestHelper helper) {
        warehouse(helper, WEST_END);
        put(helper, WEST_END, Items.IRON_INGOT, 1_000);
        line(helper, WEST_END.east(), EAST, 3);
        helper.setBlock(JUNCTION, ModBlocks.CARGO_JUNCTION.get());
        branch(helper, NORTH);
        branch(helper, SOUTH);
        stop(helper, true);
        order(helper, NORTH_PORT, 0, Items.IRON_INGOT, 16);
        order(helper, SOUTH_PORT, 0, Items.IRON_INGOT, 16);
    }

    /** Items of ordered packages for a place, on belts and in junctions. */
    private static int underWay(GameTestHelper helper, BlockPos place) {
        BeltManager manager = BeltManager.get(helper.getLevel());
        int[] moving = {0};
        WarehouseStore.in(helper.getLevel()).supply().ways().forEachMoving((cargo, stands) ->
                moving[0] += manager.items().place(cargo) == helper.absolutePos(place).asLong() ? Parcel.count(cargo) : 0);
        return moving[0];
    }

    private static void jamInABranch(GameTestHelper helper) {
        jammed(helper);
        helper.onEachTick(() -> {
            if (helper.getTick() > 150 && helper.getTick() % 10 == 0) {
                helper.assertValueEqual(use(helper, SOUTH_CHEST, Items.IRON_INGOT, 1), 1, "iron for the machine in the south");
            }
        });
        helper.runAfterDelay(650, () -> {
            helper.assertValueEqual(in(helper, NORTH_CHEST, Items.IRON_INGOT), 0, "nothing passes the stopped belt");
            helper.succeed();
        });
    }

    private static void nothingOntoAJam(GameTestHelper helper) {
        jammed(helper);
        helper.runAfterDelay(650, () -> {
            helper.assertValueEqual(underWay(helper, NORTH_PORT), 16, "iron that waits before the stopped belt");
            helper.assertValueEqual(content(helper, WEST_END), Map.of(Items.IRON_INGOT, 1_000L - 32), "iron in the warehouse");
            helper.succeed();
        });
    }

    private static void jamOver(GameTestHelper helper) {
        jammed(helper);
        helper.runAfterDelay(500, () -> stop(helper, false));
        helper.runAfterDelay(750, () -> {
            helper.assertValueEqual(in(helper, NORTH_CHEST, Items.IRON_INGOT), 16, "iron in the north");
            helper.assertValueEqual(in(helper, SOUTH_CHEST, Items.IRON_INGOT), 16, "iron in the south");
            helper.assertValueEqual(content(helper, WEST_END), Map.of(Items.IRON_INGOT, 1_000L - 32), "iron in the warehouse");
            helper.succeed();
        });
    }

    /** The last iron is on its way to the north when that port breaks. */
    private static void lastIronForTheNorth(GameTestHelper helper) {
        warehouse(helper, WEST_END);
        put(helper, WEST_END, Items.IRON_INGOT, 64);
        slowLine(helper, WEST_END.east(), EAST, 3);
        helper.setBlock(JUNCTION, ModBlocks.CARGO_JUNCTION.get());
        branch(helper, NORTH);
        order(helper, NORTH_PORT, 0, Items.IRON_INGOT, 64);
        helper.runAfterDelay(20, () -> {
            helper.assertValueEqual(underWay(helper, NORTH_PORT), 64, "iron on the way to the north");
            helper.setBlock(NORTH_PORT, Blocks.AIR);
        });
    }

    private static void brokenPort(GameTestHelper helper) {
        lastIronForTheNorth(helper);
        branch(helper, SOUTH);
        order(helper, SOUTH_PORT, 0, Items.IRON_INGOT, 64);
        ports(helper).setOrdersFirst(helper.absolutePos(NORTH_PORT), true);
        helper.runAfterDelay(300, () -> {
            helper.assertValueEqual(in(helper, SOUTH_CHEST, Items.IRON_INGOT), 64, "iron in the south");
            helper.succeed();
        });
    }

    private static void brokenPortToWarehouse(GameTestHelper helper) {
        lastIronForTheNorth(helper);
        BlockPos other = JUNCTION.east(3);
        line(helper, JUNCTION.east(), EAST, 2);
        warehouse(helper, other);
        helper.runAfterDelay(300, () -> {
            helper.assertValueEqual(content(helper, other), Map.of(Items.IRON_INGOT, 64L), "iron in the other warehouse");
            helper.succeed();
        });
    }

    private static void brokenWarehouse(GameTestHelper helper) {
        BlockPos near = NORTH_PORT;
        BlockPos far = JUNCTION.south(4);
        helper.setBlock(JUNCTION, ModBlocks.CARGO_JUNCTION.get());
        line(helper, JUNCTION.north(), NORTH, 1);
        warehouse(helper, near);
        line(helper, JUNCTION.south(), SOUTH, 3);
        warehouse(helper, far);
        slowLine(helper, WEST_END.east(2), EAST, 2);
        ToWarehouseTests.producer(helper, WEST_END, EAST, List.of(new ItemStack(Items.IRON_INGOT, 64)));
        helper.runAfterDelay(20, () -> {
            helper.assertValueEqual(underWay(helper, near), 64, "iron on the way to the near one");
            helper.setBlock(near, Blocks.AIR);
        });
        helper.runAfterDelay(300, () -> {
            helper.assertValueEqual(content(helper, far), Map.of(Items.IRON_INGOT, 64L), "iron in the far one");
            helper.succeed();
        });
    }

    /** Usual packages come in from the west, a port in the north orders iron and everything else ends in the east. */
    private static Cargo usual(GameTestHelper helper, Item item) {
        line(helper, WEST_END, EAST, 4);
        helper.setBlock(JUNCTION, ModBlocks.CARGO_JUNCTION.get());
        branch(helper, NORTH);
        line(helper, JUNCTION.east(), EAST, 2);
        return new Cargo(helper).feed(WEST_END, item).end(JUNCTION.east(2), "east");
    }

    private static void usualStayOut(GameTestHelper helper) {
        Cargo cargo = usual(helper, Items.COBBLESTONE);
        order(helper, NORTH_PORT, 0, Items.IRON_INGOT, 16);
        helper.onEachTick(() -> helper.assertValueEqual(onBelt(helper, JUNCTION.north()), 0, "packages on the belt to the north"));
        helper.runAfterDelay(300, () -> {
            helper.assertTrue(cargo.got("east", Items.COBBLESTONE) > 20, "cobblestone in the east, got " + cargo.got);
            helper.assertValueEqual(in(helper, NORTH_CHEST, Items.COBBLESTONE), 0, "cobblestone in the north");
            helper.succeed();
        });
    }

    private static void usualFeeds(GameTestHelper helper) {
        Cargo cargo = usual(helper, Items.IRON_INGOT);
        order(helper, NORTH_PORT, 0, Items.IRON_INGOT, 16);
        helper.runAfterDelay(300, () -> {
            helper.assertValueEqual(in(helper, NORTH_CHEST, Items.IRON_INGOT), 16, "iron for the port that orders it");
            helper.assertTrue(cargo.got("east", Items.IRON_INGOT) > 5, "the rest goes on, got " + cargo.got);
            helper.succeed();
        });
    }

    /** Cobblestone stands before a full chest when its port starts to order iron. */
    private static void fullBranch(GameTestHelper helper) {
        warehouse(helper, WEST_END);
        put(helper, WEST_END, Items.IRON_INGOT, 100);
        line(helper, WEST_END.east(), EAST, 3);
        helper.setBlock(JUNCTION, ModBlocks.CARGO_JUNCTION.get());
        branch(helper, NORTH);
        TestStructures.placeChest(helper.getLevel(), helper.absolutePos(NORTH_CHEST), Collections.nCopies(27, new ItemStack(Items.DIRT, 64)));
        line(helper, JUNCTION.south(3), NORTH, 3);
        Cargo cargo = new Cargo(helper).feed(JUNCTION.south(3), Items.COBBLESTONE);
        helper.runAfterDelay(150, () -> {
            helper.assertTrue(onBelt(helper, JUNCTION.north()) > 0, "cobblestone stands in the branch");
            order(helper, NORTH_PORT, 0, Items.IRON_INGOT, 16);
            ((Container) helper.getLevel().getBlockEntity(helper.absolutePos(NORTH_CHEST))).setItem(0, ItemStack.EMPTY);
        });
        helper.runAfterDelay(450, () -> {
            helper.assertValueEqual(in(helper, NORTH_CHEST, Items.IRON_INGOT), 16, "iron, although " + cargo.fed() + " cobblestone came before");
            helper.assertValueEqual(in(helper, NORTH_CHEST, Items.COBBLESTONE), 0, "cobblestone stays in the port");
            helper.succeed();
        });
    }

    private static void switchedOff(GameTestHelper helper) {
        warehouse(helper, WEST_END);
        put(helper, WEST_END, Items.IRON_INGOT, 500);
        slowLine(helper, WEST_END.east(), EAST, 3);
        helper.setBlock(JUNCTION, ModBlocks.CARGO_JUNCTION.get());
        branch(helper, NORTH);
        order(helper, NORTH_PORT, 0, Items.IRON_INGOT, 64);
        helper.runAfterDelay(20, () -> {
            helper.assertValueEqual(underWay(helper, NORTH_PORT), 64, "iron on the way");
            ports(helper).setOnDemand(helper.absolutePos(NORTH_PORT), false);
        });
        helper.runAfterDelay(300, () -> {
            helper.assertValueEqual(in(helper, NORTH_CHEST, Items.IRON_INGOT), 64, "what was on the way");
            helper.assertValueEqual(content(helper, WEST_END), Map.of(Items.IRON_INGOT, 436L), "iron in the warehouse");
            helper.succeed();
        });
    }

    private static void nearestFirst(GameTestHelper helper) {
        BlockPos near = JUNCTION.south(2);
        warehouse(helper, WEST_END);
        put(helper, WEST_END, Items.IRON_INGOT, 500);
        line(helper, WEST_END.east(), EAST, 3);
        warehouse(helper, near);
        put(helper, near, Items.IRON_INGOT, 100);
        line(helper, near.north(), NORTH, 1);
        helper.setBlock(JUNCTION, ModBlocks.CARGO_JUNCTION.get());
        branch(helper, NORTH);
        order(helper, NORTH_PORT, 0, Items.IRON_INGOT, 64);
        helper.runAfterDelay(150, () -> {
            helper.assertValueEqual(in(helper, NORTH_CHEST, Items.IRON_INGOT), 64, "iron in the chest");
            helper.assertValueEqual(content(helper, near), Map.of(Items.IRON_INGOT, 36L), "from the near warehouse");
            use(helper, NORTH_CHEST, Items.IRON_INGOT, 60);
        });
        helper.runAfterDelay(400, () -> {
            helper.assertTrue(in(helper, NORTH_CHEST, Items.IRON_INGOT) >= 60, "iron in the chest again");
            helper.assertTrue(content(helper, WEST_END).get(Items.IRON_INGOT) <= 440, "a whole package from the far one");
            helper.succeed();
        });
    }

    /** Iron passes the near warehouse, because only from the other one it gets to the port that orders it. */
    private static void whereNeeded(GameTestHelper helper) {
        BlockPos near = NORTH_PORT;
        BlockPos other = JUNCTION.east(3);
        helper.setBlock(JUNCTION, ModBlocks.CARGO_JUNCTION.get());
        line(helper, JUNCTION.north(), NORTH, 1);
        warehouse(helper, near);
        line(helper, JUNCTION.east(), EAST, 2);
        warehouse(helper, other);
        line(helper, other.south(), SOUTH, 1);
        BlockPos chest = other.south(3);
        helper.setBlock(chest, Blocks.CHEST);
        port(helper, other.south(2), SOUTH);
        order(helper, other.south(2), 0, Items.IRON_INGOT, 16);
        line(helper, WEST_END.east(2), EAST, 2);
        ToWarehouseTests.producer(helper, WEST_END, EAST, List.of(new ItemStack(Items.IRON_INGOT, 64), new ItemStack(Items.COBBLESTONE, 64)));
        helper.runAfterDelay(350, () -> {
            helper.assertValueEqual(content(helper, near), Map.of(Items.COBBLESTONE, 64L), "in the near warehouse");
            helper.assertValueEqual(content(helper, other), Map.of(Items.IRON_INGOT, 48L), "in the other one");
            helper.assertValueEqual(in(helper, chest, Items.IRON_INGOT), 16, "iron where it was ordered");
            helper.succeed();
        });
    }

    private static void mixed(GameTestHelper helper) {
        BlockPos origin = new BlockPos(2, 2, 3);
        TestStructures.ALL.get("warehouse_mixed").place(helper.getLevel(), helper.absolutePos(origin));
        List<BlockPos> machines = List.of(origin.offset(TestStructures.MIXED_IRON), origin.offset(TestStructures.MIXED_COAL));
        helper.onEachTick(() -> {
            if (helper.getTick() > 800) {
                helper.assertTrue(in(helper, machines.get(0), Items.IRON_INGOT) > 0 && in(helper, machines.get(1), Items.COAL) > 0, "both chests have something");
            }
        });
        helper.runAfterDelay(1400, () -> {
            helper.assertTrue(in(helper, origin.offset(TestStructures.MIXED_FURNACE), Items.IRON_INGOT) > 3, "the furnace smelts");
            helper.assertTrue(in(helper, origin.offset(TestStructures.MIXED_COBBLESTONE), Items.COBBLESTONE) > 64, "cobblestone where it is taken");
            helper.assertTrue(content(helper, origin.offset(TestStructures.MIXED_WAREHOUSE)).getOrDefault(Items.COBBLESTONE, 0L) > 0, "the rest is back in the warehouse");
            helper.succeed();
        });
    }

    private static int onBelt(GameTestHelper helper, BlockPos at) {
        int[] there = {0};
        store(helper).graph().forEachCargo((pos, distance, cargo) -> there[0] += pos == helper.absolutePos(at).asLong() ? 1 : 0);
        return there[0];
    }
}
