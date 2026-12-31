package com.skottie.justbelts.dev.gametest;

import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;

import com.skottie.justbelts.dev.TestStructures;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.port.CargoPortMenu;
import com.skottie.justbelts.port.PortStore;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.entity.ChestBlockEntity;

import static com.skottie.justbelts.dev.gametest.CargoJunctionTests.*;
import static com.skottie.justbelts.dev.gametest.OnDemandTests.in;
import static com.skottie.justbelts.dev.gametest.OnDemandTests.order;
import static com.skottie.justbelts.dev.gametest.WarehouseTests.content;
import static com.skottie.justbelts.dev.gametest.WarehouseTests.warehouse;
import static net.minecraft.core.Direction.*;

/** Output ports that only send to warehouses. The chest stands at {@link #CHEST} and a belt leads east from its port to the warehouse. */
final class ToWarehouseTests {
    private static final BlockPos CHEST = new BlockPos(0, 2, 4);
    private static final BlockPos STORE = new BlockPos(6, 2, 4);

    private ToWarehouseTests() {
    }

    static void register() {
        ModGameTests.add("to_warehouse_collects_a_stack", AREA, 400, ToWarehouseTests::collects);
        ModGameTests.add("to_warehouse_waits_without_room", AREA, 500, ToWarehouseTests::noRoom);
        ModGameTests.add("to_warehouse_waits_without_a_warehouse", AREA, 300, ToWarehouseTests::noWarehouse);
        ModGameTests.add("to_warehouse_share_for_what_is_ordered", AREA, 500, ToWarehouseTests::share);
        ModGameTests.add("to_warehouse_producer_with_two_ports", AREA, 500, ToWarehouseTests::twoPorts);
        ModGameTests.add("to_warehouse_switch_works_and_is_saved", AREA, 20, ToWarehouseTests::switched);
    }

    /** An output port at the chest, whose belt runs {@code way}. */
    static BlockPos producer(GameTestHelper helper, BlockPos chest, Direction way, List<ItemStack> items) {
        BlockPos port = helper.absolutePos(chest.relative(way));
        TestStructures.placeChest(helper.getLevel(), helper.absolutePos(chest), List.of());
        TestStructures.placePort(helper.getLevel(), port, way, true);
        PortStore.in(helper.getLevel()).setToWarehouse(port, true);
        // not before, because a new port sends at once
        put(helper, chest, items);
        return port;
    }

    private static List<ItemStack> stacks(Item item, int count) {
        return IntStream.range(0, count).mapToObj(slot -> new ItemStack(item, 64)).toList();
    }

    /** Six from different slots, then a whole stack. */
    private static void collects(GameTestHelper helper) {
        warehouse(helper, STORE);
        producer(helper, CHEST, EAST, IntStream.range(0, 6).mapToObj(slot -> new ItemStack(Items.IRON_INGOT)).toList());
        line(helper, CHEST.east(2), EAST, STORE.getX() - 2);
        helper.runAfterDelay(180, () -> helper.assertValueEqual(in(helper, CHEST, Items.IRON_INGOT), 6, "iron that waits to become a stack"));
        helper.runAfterDelay(220, () -> {
            helper.assertValueEqual(in(helper, CHEST, Items.IRON_INGOT), 0, "iron left after ten seconds");
            put(helper, CHEST, List.of(new ItemStack(Items.IRON_INGOT, 40), new ItemStack(Items.IRON_INGOT, 30)));
        });
        helper.runAfterDelay(240, () -> helper.assertValueEqual(in(helper, CHEST, Items.IRON_INGOT), 6, "a stack leaves at once"));
        helper.runAfterDelay(380, () -> {
            helper.assertValueEqual(content(helper, STORE), Map.of(Items.IRON_INGOT, 70L), "iron in the warehouse");
            helper.succeed();
        });
    }

    private static void put(GameTestHelper helper, BlockPos chest, List<ItemStack> items) {
        ChestBlockEntity store = helper.getBlockEntity(chest, ChestBlockEntity.class);
        IntStream.range(0, items.size()).forEach(slot -> store.setItem(slot, items.get(slot)));
    }

    /** A full warehouse gets nothing, nothing stands on the belt, and it goes on as soon as there is room. */
    private static void noRoom(GameTestHelper helper) {
        warehouse(helper, STORE);
        WarehouseTests.put(helper, STORE, Items.COBBLESTONE, 64 * 1024 * 3 / 4 - 128);
        BlockPos port = producer(helper, CHEST, EAST, stacks(Items.COBBLESTONE, 5));
        line(helper, CHEST.east(2), EAST, STORE.getX() - 2);
        helper.runAfterDelay(200, () -> {
            helper.assertValueEqual(in(helper, CHEST, Items.COBBLESTONE), 3 * 64, "cobblestone that found no room");
            helper.assertValueEqual(content(helper, STORE), Map.of(Items.COBBLESTONE, 64L * 1024 * 3 / 4), "cobblestone in the warehouse");
            WarehouseTests.warehouses(helper).takeOut(helper.absolutePos(STORE), id(helper, Items.COBBLESTONE), 64);
        });
        helper.runAfterDelay(400, () -> {
            helper.assertValueEqual(in(helper, CHEST, Items.COBBLESTONE), 2 * 64, "one more has left");
            PortStore.in(helper.getLevel()).setToWarehouse(port, false);
        });
        helper.runAfterDelay(410, () -> {
            helper.assertTrue(in(helper, CHEST, Items.COBBLESTONE) < 2 * 64, "leaves as usual when it is off");
            helper.succeed();
        });
    }

    private static void noWarehouse(GameTestHelper helper) {
        producer(helper, CHEST, EAST, stacks(Items.IRON_INGOT, 2));
        line(helper, CHEST.east(2), EAST, STORE.getX() - 2);
        helper.runAfterDelay(100, () -> {
            helper.assertValueEqual(in(helper, CHEST, Items.IRON_INGOT), 128, "iron while there is no warehouse");
            warehouse(helper, STORE);
        });
        helper.runAfterDelay(280, () -> {
            helper.assertValueEqual(content(helper, STORE), Map.of(Items.IRON_INGOT, 128L), "iron in the new warehouse");
            helper.succeed();
        });
    }

    /** What nobody orders has filled three quarters, but the iron a port waits for still finds room. */
    private static void share(GameTestHelper helper) {
        warehouse(helper, STORE);
        WarehouseTests.put(helper, STORE, Items.COBBLESTONE, 64 * 1024 * 3 / 4);
        BlockPos furnace = STORE.north(3);
        TestStructures.placeChest(helper.getLevel(), helper.absolutePos(furnace), List.of());
        line(helper, STORE.north(), NORTH, 1);
        OnDemandTests.port(helper, STORE.north(2), NORTH);
        order(helper, STORE.north(2), 0, Items.IRON_INGOT, 64);
        List<ItemStack> mixed = List.of(new ItemStack(Items.COBBLESTONE, 64), new ItemStack(Items.IRON_INGOT, 64), new ItemStack(Items.IRON_INGOT, 64));
        producer(helper, CHEST, EAST, mixed);
        line(helper, CHEST.east(2), EAST, STORE.getX() - 2);
        helper.runAfterDelay(450, () -> {
            helper.assertValueEqual(in(helper, CHEST, Items.COBBLESTONE), 64, "cobblestone waits in the chest");
            helper.assertValueEqual(in(helper, CHEST, Items.IRON_INGOT), 0, "iron does not");
            helper.assertValueEqual(in(helper, furnace, Items.IRON_INGOT), 64, "iron at the port that ordered it");
            helper.succeed();
        });
    }

    /** Both see room for the same stack, but it is only given away once. */
    private static void twoPorts(GameTestHelper helper) {
        warehouse(helper, STORE);
        WarehouseTests.put(helper, STORE, Items.COBBLESTONE, 64 * 1024 * 3 / 4 - 3 * 64);
        BlockPos chest = CHEST.east();
        BlockPos east = producer(helper, chest, EAST, List.of());
        line(helper, chest.east(2), EAST, 3);
        BlockPos north = helper.absolutePos(chest.north());
        TestStructures.placePort(helper.getLevel(), north, NORTH, true);
        PortStore.in(helper.getLevel()).setToWarehouse(north, true);
        put(helper, chest, stacks(Items.COBBLESTONE, 8));
        line(helper, chest.north(2), EAST, 5);
        line(helper, STORE.north(2), SOUTH, 2);
        PortStore ports = PortStore.in(helper.getLevel());
        helper.assertTrue(ports.sendsToWarehouse(east) && ports.sendsToWarehouse(north), "both ports");
        helper.runAfterDelay(450, () -> {
            helper.assertValueEqual(in(helper, chest, Items.COBBLESTONE), 5 * 64, "cobblestone without room");
            helper.assertValueEqual(content(helper, STORE), Map.of(Items.COBBLESTONE, 64L * 1024 * 3 / 4), "cobblestone in the warehouse");
            helper.succeed();
        });
    }

    private static void switched(GameTestHelper helper) {
        BlockPos port = producer(helper, CHEST, EAST, List.of());
        PortStore ports = PortStore.in(helper.getLevel());
        ports.setToWarehouse(port, false);
        build(helper, builder -> {
            CargoPortMenu menu = new CargoPortMenu(9, builder.player().getInventory(), port);
            helper.assertFalse(menu.toWarehouse(), "off at first");
            helper.assertTrue(menu.clickMenuButton(builder.player(), CargoPortMenu.TO_WAREHOUSE), "the button");
            helper.assertTrue(menu.toWarehouse() && ports.sendsToWarehouse(port), "it is on");
        });
        BeltManager loaded = SaveTests.again(helper);
        helper.assertTrue(PortStore.of(loaded).sendsToWarehouse(port), "on after loading");
        helper.assertFalse(ports.setToWarehouse(port.above(), true), "a place without a port");
        helper.succeed();
    }
}
