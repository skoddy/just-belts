package com.skottie.justbelts.dev.gametest;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.BiConsumer;
import java.util.stream.IntStream;

import com.skottie.justbelts.conveyor.BeltInput;
import com.skottie.justbelts.conveyor.BeltShape;
import com.skottie.justbelts.conveyor.CargoJunctionBlock.Side;
import com.skottie.justbelts.conveyor.WarehouseStore;
import com.skottie.justbelts.dev.TestStructures;
import com.skottie.justbelts.dev.gametest.CargoJunctionTests.Cargo;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.platform.TankContent;
import com.skottie.justbelts.platform.WarehouseContent;
import com.skottie.justbelts.registry.ModBlocks;
import com.skottie.justbelts.registry.ModDataComponents;
import com.skottie.justbelts.registry.ModItems;
import com.skottie.justbelts.warehouse.WarehouseMenu;
import com.skottie.linecore.Stock;

import io.netty.buffer.Unpooled;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.core.component.DataComponents;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.connection.ConnectionType;

import static com.skottie.justbelts.dev.gametest.CargoJunctionTests.*;
import static net.minecraft.core.Direction.*;

/** The cargo warehouse as a block: what goes in, and that its content is never lost or doubled. */
final class WarehouseTests {
    private static final long STACK = 64;
    private static final long ROOM = Stock.STACKS * STACK;
    /** A quarter stays free for what ports order. */
    private static final long FULL = ROOM / 4 * 3;

    private WarehouseTests() {
    }

    static void register() {
        ModGameTests.add("warehouse_takes_packages_from_every_side", AREA, 400, WarehouseTests::everySide);
        ModGameTests.add("warehouse_junction_and_lift_lead_in", AREA, 500, WarehouseTests::junctionAndLift);
        ModGameTests.add("warehouse_full_holds_usual_packages_back", AREA, 400, WarehouseTests::full);
        ModGameTests.add("warehouse_takes_no_fluid", AREA, 200, WarehouseTests::noFluid);
        ModGameTests.add("warehouse_content_survives_saving", AREA, 40, WarehouseTests::saved);
        ModGameTests.add("warehouse_broken_by_hand_keeps_its_content", AREA, 40, helper -> broken(helper, (at, player) -> player.gameMode.destroyBlock(at), GameType.SURVIVAL));
        ModGameTests.add("warehouse_broken_in_creative_keeps_its_content", AREA, 40, helper -> broken(helper, (at, player) -> player.gameMode.destroyBlock(at), GameType.CREATIVE));
        ModGameTests.add("warehouse_broken_by_an_explosion_keeps_its_content", AREA, 40, helper -> broken(helper, (at, player) ->
                helper.getLevel().explode(null, at.getX() + 0.5, at.getY() + 1.2, at.getZ() + 0.5, 6, Level.ExplosionInteraction.BLOCK), GameType.SURVIVAL));
        ModGameTests.add("warehouse_broken_by_a_command_keeps_its_content", AREA, 40, helper -> broken(helper, (at, player) ->
                helper.getLevel().getServer().getCommands().performPrefixedCommand(helper.getLevel().getServer().createCommandSourceStack(),
                        "setblock " + at.getX() + " " + at.getY() + " " + at.getZ() + " air destroy"), GameType.SURVIVAL));
        ModGameTests.add("warehouse_gone_without_a_word_keeps_its_content", AREA, 40, helper -> broken(helper, (at, player) -> {
            helper.getLevel().setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
            BeltManager.onChunkLoad(helper.getLevel(), ChunkPos.containing(at));
        }, GameType.SURVIVAL));
        ModGameTests.add("warehouse_empty_drops_a_plain_one", AREA, 40, WarehouseTests::emptyDrops);
        ModGameTests.add("warehouse_set_again_has_its_content", AREA, 40, WarehouseTests::setAgain);
        ModGameTests.add("warehouse_neighbours_stay_apart", AREA, 40, WarehouseTests::neighbours);
        ModGameTests.add("warehouse_full_leaves_the_one_beside_it_empty", AREA, 400, WarehouseTests::fullBesideEmpty);
        ModGameTests.add("warehouse_usual_packages_do_not_run_through", AREA, 300, WarehouseTests::notThrough);
        ModGameTests.add("warehouse_set_onto_a_belt_takes_its_place", AREA, 200, WarehouseTests::ontoBelt);
        ModGameTests.add("filled_warehouse_stays_off_belts", AREA, 300, WarehouseTests::offBelts);
        ModGameTests.add("warehouse_shows_what_is_connected_at_each_side", AREA, 100, WarehouseTests::sides);
        ModGameTests.add("warehouse_full_turns_the_lamps_of_its_input_yellow", AREA, 200, WarehouseTests::jam);
        ModGameTests.add("warehouse_screen_takes_stacks_out", AREA, 40, WarehouseTests::screen);
        ModGameTests.add("warehouse_long_content_comes_back_whole", AREA, 20, WarehouseTests::longContent);
        ModGameTests.add("warehouse_test_structure_fills", LARGE, 700, WarehouseTests::structure);
    }

    static WarehouseStore warehouses(GameTestHelper helper) {
        return WarehouseStore.in(helper.getLevel());
    }

    static void warehouse(GameTestHelper helper, BlockPos at) {
        helper.setBlock(at, ModBlocks.CARGO_WAREHOUSE.get());
    }

    static void put(GameTestHelper helper, BlockPos at, Item item, long count) {
        warehouses(helper).putBack(helper.absolutePos(at), id(helper, item), (int) count);
    }

    /** What the warehouse at this place holds. */
    static Map<Item, Long> content(GameTestHelper helper, BlockPos at) {
        return content(BeltManager.get(helper.getLevel()), helper.absolutePos(at));
    }

    private static Map<Item, Long> content(BeltManager manager, BlockPos absolute) {
        Stock.Warehouse warehouse = WarehouseStore.of(manager).warehouse(absolute);
        if (warehouse == null) {
            return Map.of();
        }
        Map<Item, Long> content = new HashMap<>();
        warehouse.content().forEach((id, count) -> content.merge(manager.items().key(id).item(), count, Long::sum));
        return content;
    }

    /** The item of a block with this content. */
    static ItemStack filled(Map<Item, Long> content) {
        ItemStack stack = new ItemStack(ModItems.CARGO_WAREHOUSE.get());
        stack.set(ModDataComponents.WAREHOUSE_CONTENT.get(), new WarehouseContent(content.entrySet().stream()
                .map(entry -> new WarehouseContent.Entry(ItemKey.of(entry.getKey()), entry.getValue())).toList()));
        return stack;
    }

    /** In Creative the client sends back what it was sent. */
    private static void longContent(GameTestHelper helper) {
        List<WarehouseContent.Entry> entries = IntStream.range(0, 5000).mapToObj(number -> {
            ItemStack stack = new ItemStack(Items.STICK);
            stack.set(DataComponents.CUSTOM_NAME, Component.literal("A stick with a rather long name and the number " + number));
            return new WarehouseContent.Entry(ItemKey.of(stack), 7);
        }).toList();
        WarehouseContent content = new WarehouseContent(entries);
        RegistryFriendlyByteBuf buffer = new RegistryFriendlyByteBuf(Unpooled.buffer(), helper.getLevel().registryAccess(), ConnectionType.NEOFORGE);
        WarehouseContent.STREAM_CODEC.encode(buffer, content);
        helper.assertTrue(buffer.readableBytes() < 1 << 17, "it stays small, got " + buffer.readableBytes());
        helper.assertTrue(WarehouseContent.STREAM_CODEC.decode(buffer).equals(content), "nothing is missing when it comes back");
        helper.succeed();
    }

    private static List<ItemStack> dropped(GameTestHelper helper) {
        return helper.getLevel().getEntitiesOfClass(ItemEntity.class, helper.getBounds().inflate(2)).stream().map(ItemEntity::getItem)
                .filter(stack -> stack.is(ModItems.CARGO_WAREHOUSE.get())).toList();
    }

    static Map<Item, Long> inside(ItemStack stack) {
        WarehouseContent content = stack.get(ModDataComponents.WAREHOUSE_CONTENT.get());
        Map<Item, Long> inside = new HashMap<>();
        if (content != null) {
            content.entries().forEach(entry -> inside.merge(entry.item().item(), entry.count(), Long::sum));
        }
        return inside;
    }

    private static void everySide(GameTestHelper helper) {
        warehouse(helper, AT);
        List<Item> items = List.of(Items.IRON_INGOT, Items.COPPER_INGOT, Items.GOLD_INGOT, Items.COAL);
        for (Direction side : Plane.HORIZONTAL) {
            line(helper, AT.relative(side, 3), side.getOpposite(), 3);
            new Cargo(helper).limit(20).feed(AT.relative(side, 3), items.get(side.get2DDataValue()));
        }
        helper.runAfterDelay(300, () -> {
            Map<Item, Long> expected = new HashMap<>();
            items.forEach(item -> expected.put(item, 20L));
            helper.assertValueEqual(content(helper, AT), expected, "the content");
            helper.assertBlockProperty(AT, WarehouseStore.FILLED, true);
            helper.succeed();
        });
    }

    /** A junction beside it gives it a share like any output, and a lift reaches it from above. */
    private static void junctionAndLift(GameTestHelper helper) {
        warehouse(helper, AT);
        line(helper, AT.west(4), EAST, 3);
        helper.setBlock(AT.west(), ModBlocks.CARGO_JUNCTION.get());
        line(helper, AT.west().north(), NORTH, 2);
        Cargo cargo = new Cargo(helper).limit(20).feed(AT.west(4), Items.IRON_INGOT).end(AT.west().north(2), "belt");
        // down a ramp from the other side
        helper.setBlock(AT.east(3).above(), belt(WEST, BeltShape.STRAIGHT));
        helper.setBlock(AT.east(2), belt(WEST, BeltShape.RAMP_DOWN));
        helper.setBlock(AT.east(), belt(WEST, BeltShape.STRAIGHT));
        new Cargo(helper).limit(10).feed(AT.east(3).above(), Items.COPPER_INGOT);
        helper.runAfterDelay(400, () -> {
            Map<Item, Long> content = content(helper, AT);
            helper.assertValueEqual(content.get(Items.COPPER_INGOT), 10L, "down the ramp");
            helper.assertValueEqual(content.get(Items.IRON_INGOT), 10L, "its share");
            helper.assertValueEqual(cargo.all("belt"), 10, "the share of the belt");
            helper.succeed();
        });
    }

    private static void full(GameTestHelper helper) {
        warehouse(helper, AT);
        put(helper, AT, Items.COBBLESTONE, FULL - 5);
        line(helper, AT.west(3), EAST, 3);
        Cargo cargo = new Cargo(helper).feed(AT.west(3), Items.COBBLESTONE);
        int[] fed = {0};
        helper.runAfterDelay(200, () -> {
            helper.assertValueEqual(content(helper, AT), Map.of(Items.COBBLESTONE, FULL), "it is full and not more");
            fed[0] = cargo.fed();
        });
        helper.runAfterDelay(250, () -> {
            helper.assertValueEqual(cargo.fed(), fed[0], "the belt waits");
            warehouses(helper).takeOut(helper.absolutePos(AT), id(helper, Items.COBBLESTONE), 64);
        });
        helper.runAfterDelay(350, () -> {
            helper.assertTrue(cargo.fed() > fed[0], "it goes on with room again");
            helper.succeed();
        });
    }

    private static void noFluid(GameTestHelper helper) {
        warehouse(helper, AT);
        line(helper, AT.west(3), EAST, 3);
        BeltManager manager = BeltManager.get(helper.getLevel());
        int water = manager.items().idOf(ItemKey.of(new TankContent(Identifier.parse("minecraft:fluid"), Identifier.parse("minecraft:water"), DataComponentPatch.EMPTY)));
        store(helper).graph().putAt(helper.absolutePos(AT.west(2)).asLong(), 128, water);
        helper.runAfterDelay(150, () -> {
            helper.assertValueEqual(content(helper, AT), Map.of(), "the content");
            helper.assertValueEqual(CargoJunctionTests.inside(helper, AT), 1, "the package that waits");
            helper.succeed();
        });
    }

    private static void saved(GameTestHelper helper) {
        warehouse(helper, AT);
        warehouse(helper, AT.north(2));
        put(helper, AT, Items.IRON_INGOT, 40_000);
        put(helper, AT, Items.ENDER_PEARL, 17);
        put(helper, AT.north(2), Items.COAL, 3);
        BeltManager manager = BeltManager.get(helper.getLevel());
        ItemStack named = new ItemStack(Items.IRON_SWORD);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("mine"));
        int sword = manager.items().idOf(ItemKey.of(named));
        warehouses(helper).putBack(helper.absolutePos(AT), sword, 2);
        // a block with content that is not in yet
        warehouse(helper, AT.south(2));
        warehouses(helper).placedWith(helper.absolutePos(AT.south(2)), new WarehouseContent(List.of(new WarehouseContent.Entry(ItemKey.of(Items.BRICK), 9))));
        RegistryOps<Tag> ops = RegistryOps.create(NbtOps.INSTANCE, helper.getLevel().registryAccess());
        CompoundTag saved = (CompoundTag) BeltManager.CODEC.encodeStart(ops, manager).getOrThrow();
        BeltManager loaded = BeltManager.CODEC.parse(ops, saved).getOrThrow().boundTo(helper.getLevel());
        helper.assertValueEqual(content(loaded, helper.absolutePos(AT)), Map.of(Items.IRON_INGOT, 40_000L, Items.ENDER_PEARL, 17L, Items.IRON_SWORD, 2L), "the content");
        helper.assertValueEqual(content(loaded, helper.absolutePos(AT.north(2))), Map.of(Items.COAL, 3L), "the content of the other");
        helper.assertValueEqual(content(loaded, helper.absolutePos(AT.south(2))), Map.of(Items.BRICK, 9L), "what was just placed");
        helper.assertTrue(WarehouseStore.of(loaded).warehouse(helper.absolutePos(AT)).content().keySet().stream()
                .anyMatch(id -> loaded.items().key(id).equals(ItemKey.of(named))), "the name of the sword");
        // without the part of the belts it still stands there
        saved.getCompoundOrEmpty("stores").remove("belts");
        BeltManager without = BeltManager.CODEC.parse(ops, saved).getOrThrow().boundTo(helper.getLevel());
        helper.assertValueEqual(content(without, helper.absolutePos(AT.north(2))), Map.of(Items.COAL, 3L), "the content without belts");
        helper.succeed();
    }

    private static void broken(GameTestHelper helper, BiConsumer<BlockPos, ServerPlayer> breaking, GameType mode) {
        warehouse(helper, AT);
        put(helper, AT, Items.IRON_INGOT, 40_000);
        put(helper, AT, Items.COAL, 7);
        @SuppressWarnings("removal")
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        player.setGameMode(mode);
        player.setPos(Vec3.atCenterOf(helper.absolutePos(AT.north(2))));
        helper.runAfterDelay(3, () -> {
            helper.assertBlockProperty(AT, WarehouseStore.FILLED, true);
            breaking.accept(helper.absolutePos(AT), player);
        });
        helper.runAfterDelay(6, () -> {
            helper.assertBlockPresent(Blocks.AIR, AT);
            List<ItemStack> dropped = new ArrayList<>(dropped(helper));
            dropped.addAll(player.getInventory().getNonEquipmentItems().stream().filter(stack -> stack.is(ModItems.CARGO_WAREHOUSE.get())).toList());
            player.discard();
            helper.getLevel().getServer().getPlayerList().remove(player);
            helper.assertValueEqual(dropped.size(), 1, "items of the block");
            helper.assertValueEqual(dropped.getFirst().getCount(), 1, "its count");
            helper.assertValueEqual(inside(dropped.getFirst()), Map.of(Items.IRON_INGOT, 40_000L, Items.COAL, 7L), "the content of the item");
            helper.assertValueEqual(content(helper, AT), Map.of(), "nothing is left in the store");
            helper.succeed();
        });
    }

    /** Also one whose last items were just taken out, and a copy of one with content. */
    private static void emptyDrops(GameTestHelper helper) {
        warehouse(helper, AT);
        put(helper, AT, Items.IRON_INGOT, 5);
        warehouses(helper).takeOut(helper.absolutePos(AT), id(helper, Items.IRON_INGOT), 64);
        helper.setBlock(AT.north(2), ModBlocks.CARGO_WAREHOUSE.get().defaultBlockState().setValue(WarehouseStore.FILLED, true));
        for (BlockPos at : List.of(AT, AT.north(2))) {
            helper.getLevel().destroyBlock(helper.absolutePos(at), true);
        }
        List<ItemStack> dropped = dropped(helper);
        helper.assertValueEqual(dropped.stream().mapToInt(ItemStack::getCount).sum(), 2, "items of the blocks");
        helper.assertTrue(dropped.stream().noneMatch(stack -> stack.has(ModDataComponents.WAREHOUSE_CONTENT.get())), "without content");
        helper.succeed();
    }

    private static void setAgain(GameTestHelper helper) {
        Map<Item, Long> content = Map.of(Items.IRON_INGOT, 40_000L, Items.ENDER_PEARL, 3L);
        build(helper, builder -> {
            builder.player().setGameMode(GameType.SURVIVAL);
            hold(builder, content);
            builder.set(ModItems.CARGO_WAREHOUSE.get(), AT);
        });
        helper.runAfterDelay(3, () -> {
            helper.assertValueEqual(content(helper, AT), content, "the content");
            helper.assertBlockProperty(AT, WarehouseStore.FILLED, true);
            helper.killAllEntitiesOfClass(ItemEntity.class);
            // broken in the tick in which it was placed
            build(helper, builder -> {
                hold(builder, content);
                builder.set(ModItems.CARGO_WAREHOUSE.get(), AT.north(3));
            });
            helper.getLevel().destroyBlock(helper.absolutePos(AT.north(3)), true);
            helper.assertValueEqual(dropped(helper).stream().map(WarehouseTests::inside).toList(), List.of(content), "broken at once");
            helper.succeed();
        });
    }

    private static void hold(Builder builder, Map<Item, Long> content) {
        builder.player().setItemInHand(InteractionHand.MAIN_HAND, filled(content));
    }

    /** At every side and above, also when one of them is broken. */
    private static void neighbours(GameTestHelper helper) {
        List<BlockPos> blocks = List.of(AT, AT.above(), AT.east(), AT.north());
        for (int index = 0; index < blocks.size(); index++) {
            warehouse(helper, blocks.get(index));
            put(helper, blocks.get(index), Items.IRON_INGOT, 1000 * (index + 1));
        }
        helper.getLevel().destroyBlock(helper.absolutePos(AT), true);
        for (int index = 1; index < blocks.size(); index++) {
            helper.assertValueEqual(content(helper, blocks.get(index)), Map.of(Items.IRON_INGOT, 1000L * (index + 1)), "content of block " + index);
        }
        helper.assertValueEqual(dropped(helper).stream().map(WarehouseTests::inside).toList(), List.of(Map.of(Items.IRON_INGOT, 1000L)), "content of the broken block");
        helper.succeed();
    }

    /** What does not fit waits on the belt and does not go into the block behind. */
    private static void fullBesideEmpty(GameTestHelper helper) {
        warehouse(helper, AT);
        warehouse(helper, AT.east());
        put(helper, AT, Items.IRON_INGOT, FULL);
        line(helper, AT.west(3), EAST, 3);
        new Cargo(helper).limit(3).feed(AT.west(3), Items.IRON_INGOT);
        helper.runAfterDelay(200, () -> {
            helper.assertValueEqual(content(helper, AT), Map.of(Items.IRON_INGOT, FULL), "the full one");
            helper.assertValueEqual(content(helper, AT.east()), Map.of(), "the one beside it");
            helper.succeed();
        });
    }

    private static void notThrough(GameTestHelper helper) {
        warehouse(helper, AT);
        line(helper, AT.west(3), EAST, 3);
        line(helper, AT.east(), EAST, 3);
        Cargo cargo = new Cargo(helper).limit(20).feed(AT.west(3), Items.IRON_INGOT).end(AT.east(3), "end");
        helper.runAfterDelay(250, () -> {
            cargo.nothing("end");
            helper.assertValueEqual(content(helper, AT), Map.of(Items.IRON_INGOT, 20L), "the content");
            helper.succeed();
        });
    }

    /** The package of the belt goes in. */
    private static void ontoBelt(GameTestHelper helper) {
        line(helper, AT.west(3), EAST, 4);
        Cargo cargo = new Cargo(helper).limit(4).feed(AT.west(3), Items.IRON_INGOT);
        helper.runAfterDelay(100, () -> {
            helper.assertValueEqual(cargo.fed(), 4, "packages fed");
            warehouse(helper, AT);
        });
        helper.runAfterDelay(180, () -> {
            helper.assertValueEqual(content(helper, AT).getOrDefault(Items.IRON_INGOT, 0L), 4L, "the content");
            helper.succeed();
        });
    }

    private static void offBelts(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        TestStructures.placeChest(level, helper.absolutePos(AT.west(2)), List.of(filled(Map.of(Items.COAL, 9L)), new ItemStack(Items.IRON_INGOT, 4),
                new ItemStack(ModItems.CARGO_WAREHOUSE.get())));
        TestStructures.placePort(level, helper.absolutePos(AT.west()), EAST, true);
        warehouse(helper, AT);
        helper.runAfterDelay(200, () -> {
            helper.assertValueEqual(content(helper, AT), Map.of(Items.IRON_INGOT, 4L, ModItems.CARGO_WAREHOUSE.get(), 1L), "the content");
            ChestBlockEntity chest = helper.getBlockEntity(AT.west(2), ChestBlockEntity.class);
            helper.assertValueEqual(inside(chest.getItem(0)), Map.of(Items.COAL, 9L), "the filled one stays");
            helper.succeed();
        });
    }

    private static void assertSides(GameTestHelper helper, BlockPos at, Side north, Side east, Side south, Side west) {
        Map<Direction, Side> expected = new TreeMap<>(Map.of(NORTH, north, EAST, east, SOUTH, south, WEST, west));
        Map<Direction, Side> actual = new TreeMap<>();
        WarehouseStore.SIDES.forEach((side, property) -> actual.put(side, helper.getBlockState(at).getValue(property)));
        helper.assertValueEqual(actual, expected, "the sides at " + at.toShortString());
    }

    /** A belt in, a belt out, a junction that gives and a free side, set before and after the block, and gone again. */
    private static void sides(GameTestHelper helper) {
        line(helper, AT.west(2), EAST, 2);
        warehouse(helper, AT);
        line(helper, AT.east(), EAST, 2);
        line(helper, AT.north(3), SOUTH, 2);
        helper.setBlock(AT.north(), ModBlocks.CARGO_JUNCTION.get());
        put(helper, AT, Items.COAL, 5);
        helper.runAfterDelay(3, () -> {
            assertSides(helper, AT, Side.IN, Side.OUT, Side.NONE, Side.IN);
            helper.assertBlockProperty(AT, WarehouseStore.FILLED, true);
            helper.setBlock(AT.west(), Blocks.AIR);
            helper.setBlock(AT.north(), Blocks.AIR);
            helper.setBlock(AT.east(), belt(WEST, BeltShape.STRAIGHT));
        });
        helper.runAfterDelay(6, () -> {
            assertSides(helper, AT, Side.NONE, Side.IN, Side.NONE, Side.NONE);
            helper.assertValueEqual(content(helper, AT), Map.of(Items.COAL, 5L), "the content");
            helper.succeed();
        });
    }

    private static void jam(GameTestHelper helper) {
        warehouse(helper, AT);
        put(helper, AT, Items.IRON_INGOT, FULL);
        line(helper, AT.west(3), EAST, 3);
        new Cargo(helper).limit(3).feed(AT.west(3), Items.IRON_INGOT);
        helper.runAfterDelay(100, () -> {
            helper.assertValueEqual(content(helper, AT), Map.of(Items.IRON_INGOT, FULL), "it is full");
            helper.assertValueEqual(BeltInput.after(helper.getLevel(), helper.absolutePos(AT.west())), new BeltInput(helper.absolutePos(AT), WEST, false), "whose lamps turn yellow");
            helper.succeed();
        });
    }

    private static void screen(GameTestHelper helper) {
        warehouse(helper, AT);
        put(helper, AT, Items.IRON_INGOT, 1000);
        put(helper, AT, Items.ENDER_PEARL, 20);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setPos(Vec3.atCenterOf(helper.absolutePos(AT.north())));
        WarehouseMenu menu = new WarehouseMenu(3, player.getInventory(), helper.absolutePos(AT));
        helper.assertTrue(menu.stillValid(player), "in reach");
        int iron = menu.slots.get(0).getItem().is(Items.IRON_INGOT) ? 0 : 1;
        helper.assertValueEqual(menu.count(iron), 1000L, "the count of iron");
        helper.assertValueEqual(menu.count(1 - iron), 20L, "the count of pearls");
        menu.clicked(iron, 0, ContainerInput.PICKUP, player);
        helper.assertValueEqual(menu.getCarried().getCount(), 64, "a stack in the hand");
        menu.clicked(1 - iron, 0, ContainerInput.PICKUP, player);
        helper.assertTrue(menu.getCarried().is(Items.IRON_INGOT), "a full hand takes nothing");
        menu.setCarried(ItemStack.EMPTY);
        menu.clicked(1 - iron, 0, ContainerInput.QUICK_MOVE, player);
        helper.assertValueEqual(player.getInventory().countItem(Items.ENDER_PEARL), 16, "a stack in the inventory");
        for (ContainerInput input : List.of(ContainerInput.SWAP, ContainerInput.CLONE, ContainerInput.THROW, ContainerInput.PICKUP_ALL)) {
            menu.clicked(iron, 0, input, player);
        }
        for (int slot = 0; slot < player.getInventory().getContainerSize(); slot++) {
            if (player.getInventory().getItem(slot).isEmpty()) {
                player.getInventory().setItem(slot, new ItemStack(Items.STICK, 64));
            }
        }
        menu.clicked(iron, 0, ContainerInput.QUICK_MOVE, player);
        helper.assertValueEqual(content(helper, AT), Map.of(Items.IRON_INGOT, 936L, Items.ENDER_PEARL, 4L), "what is left");
        helper.assertValueEqual(menu.count(1 - iron), 4L, "the slot stays where it was");
        helper.assertFalse(menu.clickMenuButton(player, WarehouseMenu.NEXT), "there is one page");
        helper.setBlock(AT, Blocks.AIR);
        helper.assertFalse(menu.stillValid(player), "without the block it closes");
        menu.clicked(iron, 0, ContainerInput.PICKUP, player);
        helper.assertTrue(menu.getCarried().isEmpty(), "nothing out of a block that is gone");
        helper.succeed();
    }

    private static void structure(GameTestHelper helper) {
        BlockPos origin = new BlockPos(2, 1, 2);
        TestStructures.ALL.get("warehouse").place(helper.getLevel(), helper.absolutePos(origin));
        BlockPos at = origin.offset(TestStructures.WAREHOUSE);
        helper.succeedWhen(() -> {
            Map<Item, Long> west = content(helper, at);
            Map<Item, Long> east = content(helper, at.east());
            helper.assertTrue(west.getOrDefault(Items.IRON_INGOT, 0L) >= 16 && east.getOrDefault(Items.COPPER_INGOT, 0L) >= 16, "iron and copper, got " + west + " and " + east);
            helper.assertTrue(west.size() == 1 && east.size() == 1, "each only its own");
        });
    }
}
