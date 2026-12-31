package com.skottie.justbelts.dev.gametest;

import com.skottie.justbelts.conveyor.BeltStore;
import com.skottie.justbelts.filter.FilterSlotPayload;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.skottie.justbelts.dev.TestStructures;
import com.skottie.justbelts.filter.ItemFilter;
import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.common.Parcel;
import com.skottie.justbelts.conveyor.BeltEnd;
import com.skottie.justbelts.conveyor.BeltItem;
import com.skottie.justbelts.conveyor.BeltLinks;
import com.skottie.justbelts.conveyor.BeltRoute;
import com.skottie.justbelts.conveyor.BeltShape;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.manager.ItemPalette;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.port.AmountStep;
import com.skottie.justbelts.port.CargoPortSide;
import com.skottie.justbelts.port.CargoPortBlock;
import com.skottie.justbelts.port.CargoPortItem;
import com.skottie.justbelts.port.CargoPortMenu;
import com.skottie.justbelts.port.PortRole;
import com.skottie.justbelts.port.PortSides;
import com.skottie.justbelts.port.PortStore;
import com.skottie.justbelts.registry.ModBlocks;
import com.skottie.justbelts.registry.ModItems;
import com.skottie.linecore.BeltGraph;

import net.minecraft.network.chat.Component;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.ServerExplosion;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.FurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/** Cargo ports between a belt and an item store. */
final class PortTests {
    private static final Identifier AREA = JustBelts.id(ModGameTests.emptyName(9));
    /** Chest, port, belts, port, chest. The ports have a belt in their block as well. */
    private static final BlockPos SOURCE = new BlockPos(0, 1, 4);
    private static final BlockPos OUT_PORT = SOURCE.east();
    private static final int BELT_LAST = 5;
    private static final BlockPos IN_PORT = SOURCE.east(BELT_LAST + 1);
    private static final BlockPos TARGET = SOURCE.east(BELT_LAST + 2);
    private static final int FED = 16;

    private PortTests() {
    }

    static void register() {
        ModGameTests.add("port_line_moves_everything_from_chest_to_chest", AREA, 600, PortTests::line);
        ModGameTests.add("port_waits_while_another_mod_moves_something", AREA, 600, PortTests::busy);
        ModGameTests.add("port_role_follows_its_belt", AREA, 10, PortTests::roleByBelt);
        ModGameTests.add("port_without_a_store_behind_stays_neutral", AREA, 10, PortTests::noStore);
        ModGameTests.add("port_set_again_in_place_shows_its_role", AREA, 10, PortTests::setAgain);
        ModGameTests.add("port_turned_in_place_follows_its_gate", AREA, 10, PortTests::turnedInPlace);
        ModGameTests.add("cargo_port_or_its_belt_breaks_as_aimed_at", AREA, 10, PortTests::breakAsAimedAt);
        ModGameTests.add("port_input_takes_everything_and_its_screen_has_its_face_only", AREA, 600, PortTests::plainInput);
        ModGameTests.add("port_access_fills_a_furnace_from_above", AREA, 600, PortTests::furnaceFromAbove);
        ModGameTests.add("port_access_empties_a_furnace_from_below", AREA, 600, PortTests::furnaceFromBelow);
        ModGameTests.add("port_access_none_leaves_the_port_idle", AREA, 10, PortTests::noAccess);
        ModGameTests.add("port_access_face_serves_one_port", AREA, 10, PortTests::onePortPerFace);
        ModGameTests.add("port_access_is_chosen_in_the_menu", AREA, 10, PortTests::accessMenu);
        ModGameTests.add("port_menu_follows_the_port", AREA, 10, PortTests::menuFollows);
        ModGameTests.add("port_access_new_port_on_a_taken_face_is_not_connected", AREA, 400, PortTests::newPortOnTakenFace);
        ModGameTests.add("port_access_freed_face_waits_to_be_chosen", AREA, 300, PortTests::freedFaceIsNotTaken);
        ModGameTests.add("port_input_waits_for_room_in_its_store", AREA, 600, PortTests::waitsForRoom);
        ModGameTests.add("port_gate_starts_a_belt_route", AREA, 5, PortTests::routeAtTheGate);
        ModGameTests.add("port_route_never_turns_in_the_port", AREA, 5, PortTests::noCurveInThePort);
        ModGameTests.add("port_belt_never_becomes_a_curve", AREA, 5, PortTests::beltStaysStraight);
        ModGameTests.add("port_on_a_curve_from_an_older_world_stays", AREA, 5, PortTests::oldCurveStays);
        ModGameTests.add("cargo_port_is_not_set_onto_a_curve", AREA, 5, PortTests::notOntoACurve);
        ModGameTests.add("port_route_climbs_out_of_the_port", AREA, 5, PortTests::climbOutOfThePort);
        ModGameTests.add("port_take_count_makes_packages_of_that_many", AREA, 300, PortTests::takeCount);
        ModGameTests.add("port_package_holds_no_more_than_its_item_stacks_to", AREA, 300, PortTests::takeCountOfSmallStacks);
        ModGameTests.add("port_taking_exactly_waits_for_the_whole_count", AREA, 300, PortTests::exactWaits);
        ModGameTests.add("port_taking_exactly_takes_one_kind_at_a_time", AREA, 300, PortTests::exactByKind);
        ModGameTests.add("port_taking_exactly_holds_no_more_than_a_stack", AREA, 300, PortTests::exactSmallStacks);
        ModGameTests.add("port_menu_switches_between_up_to_and_exactly", AREA, 10, PortTests::exactInput);
        ModGameTests.add("port_menu_switches_parcels", AREA, 10, PortTests::parcelInput);
        ModGameTests.add("port_sends_parcels_that_stay_the_same_items", AREA, 300, PortTests::parcels);
        ModGameTests.add("port_line_moves_packages_of_many_through_a_filter", AREA, 600, PortTests::lineOfPackages);
        ModGameTests.add("port_input_takes_what_fits_and_the_rest_waits", AREA, 600, PortTests::partOfAPackage);
        ModGameTests.add("port_line_goes_on_after_a_package_is_taken_by_hand", AREA, 900, PortTests::takenByHand);
        ModGameTests.add("port_leaves_a_store_alone_while_its_chunk_is_away", 900, PortTests::storeAway);
        ModGameTests.add("port_leaves_a_large_chest_alone_while_its_other_half_is_away", 900, PortTests::halfAway);
        ModGameTests.add("port_fills_the_other_half_of_a_large_chest_that_came_back", AREA, 100, PortTests::halfReplaced);
        ModGameTests.add("port_outputs_at_one_store_send_everything_once", AREA, 400, PortTests::twoOutputs);
        ModGameTests.add("port_take_count_is_checked_and_kept", AREA, 10, PortTests::takeCountInput);
        ModGameTests.add("port_filters_let_any_kind_they_name_through", AREA, 600, PortTests::filters);
        ModGameTests.add("port_item_filter_takes_any_components", AREA, 600, PortTests::itemFilter);
        ModGameTests.add("port_menu_sets_and_empties_filter_slots", AREA, 10, PortTests::filterRules);
        ModGameTests.add("cargo_port_is_set_only_on_a_side_of_an_inventory", AREA, 5, PortTests::portNeedsAnInventory);
        ModGameTests.add("cargo_port_drops_when_its_store_is_broken", AREA, 5, PortTests::portDropsWithItsStore);
        ModGameTests.add("cargo_port_drops_with_its_belt", AREA, 5, PortTests::portDropsWithItsBelt);
        ModGameTests.add("cargo_port_stays_when_its_store_is_swapped", AREA, 5, PortTests::portStaysOnSwappedStore);
        ModGameTests.add("cargo_port_keeps_junctions_off_its_belt", AREA, 5, PortTests::junctionStaysOff);
    }

    private static PortStore ports(GameTestHelper helper) {
        return PortStore.in(helper.getLevel());
    }

    /** Without a belt. */
    private static void port(GameTestHelper helper, BlockPos at, Direction gate) {
        helper.setBlock(at, ModBlocks.CARGO_PORT.get().defaultBlockState().setValue(CargoPortBlock.FACING, gate));
    }

    private static void usePort(GameTestHelper helper, Player player, BlockPos clicked, Direction face) {
        player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(ModItems.CARGO_PORT.get()));
        BlockPos absolute = helper.absolutePos(clicked);
        Vec3 onFace = Vec3.atCenterOf(absolute).add(Vec3.atLowerCornerOf(face.getUnitVec3i()).scale(0.5));
        player.getItemInHand(InteractionHand.MAIN_HAND).useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(onFace, face, absolute, false)));
    }

    /** Can be placed on the side of a chest, but not on top of it or on stone. */
    private static void portNeedsAnInventory(GameTestHelper helper) {
        BlockPos stone = new BlockPos(3, 1, 2);
        BlockPos chest = new BlockPos(3, 1, 6);
        helper.setBlock(stone, Blocks.STONE);
        helper.setBlock(chest, Blocks.CHEST);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        usePort(helper, player, stone, Direction.WEST);
        helper.assertBlockNotPresent(ModBlocks.CARGO_PORT.get(), stone.west());
        usePort(helper, player, chest, Direction.UP);
        helper.assertBlockNotPresent(ModBlocks.CARGO_PORT.get(), chest.above());
        usePort(helper, player, chest, Direction.WEST);
        helper.assertBlockPresent(ModBlocks.CARGO_PORT.get(), chest.west());
        helper.assertBlockProperty(chest.west(), CargoPortBlock.FACING, Direction.WEST);
        helper.succeed();
    }

    /** A port drops with its store, but not in the same moment. A belt in the same block stays. */
    private static void portDropsWithItsStore(GameTestHelper helper) {
        BlockPos chest = new BlockPos(4, 1, 2);
        BlockPos beltChest = new BlockPos(4, 1, 6);
        helper.setBlock(chest, Blocks.CHEST);
        helper.setBlock(beltChest, Blocks.CHEST);
        port(helper, chest.west(), Direction.WEST);
        port(helper, beltChest.west(), Direction.WEST);
        belt(helper, beltChest.west(), Direction.NORTH);
        helper.assertBlockProperty(beltChest.west(), BeltBlock.PORT, CargoPortSide.towards(Direction.EAST));
        helper.setBlock(chest, Blocks.AIR);
        helper.setBlock(beltChest, Blocks.AIR);
        helper.assertItemEntityNotPresent(ModItems.CARGO_PORT.get(), chest.west(), 1.5);
        helper.assertItemEntityNotPresent(ModItems.CARGO_PORT.get(), beltChest.west(), 1.5);
        helper.runAfterDelay(2, () -> {
            helper.assertBlockNotPresent(ModBlocks.CARGO_PORT.get(), chest.west());
            helper.assertItemEntityPresent(ModItems.CARGO_PORT.get(), chest.west(), 1.5);
            helper.assertBlockPresent(ModBlocks.SIMPLE_BELT.get(), beltChest.west());
            helper.assertBlockProperty(beltChest.west(), BeltBlock.PORT, CargoPortSide.NONE);
            helper.assertItemEntityPresent(ModItems.CARGO_PORT.get(), beltChest.west(), 1.5);
            helper.assertTrue(ports(helper).filterAt(helper.absolutePos(beltChest.west())) == PortStore.NO_FILTER
                    && ports(helper).accessAt(helper.absolutePos(beltChest.west())) == PortStore.NO_ACCESS, "the port is gone from the store");
            helper.succeed();
        });
    }

    /** Whatever is no player breaks the whole block. */
    private static void portDropsWithItsBelt(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos broken = new BlockPos(4, 1, 2);
        BlockPos blownUp = new BlockPos(4, 1, 6);
        for (BlockPos chest : List.of(broken, blownUp)) {
            helper.setBlock(chest, Blocks.CHEST);
            port(helper, chest.west(), Direction.WEST);
            belt(helper, chest.west(), Direction.EAST);
        }
        level.destroyBlock(helper.absolutePos(broken.west()), true);
        helper.assertItemEntityCountIs(ModItems.CARGO_PORT.get(), broken.west(), 1.5, 1);
        helper.assertItemEntityCountIs(ModItems.SIMPLE_BELT.get(), broken.west(), 1.5, 1);
        BlockPos at = helper.absolutePos(blownUp.west());
        List<Item> dropped = new ArrayList<>();
        ServerExplosion explosion = new ServerExplosion(level, null, null, null, Vec3.atCenterOf(at), 4, false, Explosion.BlockInteraction.DESTROY);
        level.getBlockState(at).onExplosionHit(level, at, explosion, (stack, where) -> dropped.add(stack.getItem()));
        helper.assertBlockPresent(Blocks.AIR, blownUp.west());
        helper.assertValueEqual(dropped, List.of(ModItems.SIMPLE_BELT.get(), ModItems.CARGO_PORT.get()), "what an explosion leaves");
        helper.succeed();
    }

    /** Another store in the same tick, like an upgrade that takes the block out first. */
    private static void portStaysOnSwappedStore(GameTestHelper helper) {
        BlockPos chest = new BlockPos(4, 1, 2);
        BlockPos beltChest = new BlockPos(4, 1, 6);
        helper.setBlock(chest, Blocks.CHEST);
        helper.setBlock(beltChest, Blocks.CHEST);
        port(helper, chest.west(), Direction.WEST);
        port(helper, beltChest.west(), Direction.WEST);
        belt(helper, beltChest.west(), Direction.WEST);
        BlockPos output = helper.absolutePos(beltChest.west());
        ports(helper).setTake(output, FED);
        for (BlockPos store : List.of(chest, beltChest)) {
            helper.setBlock(store, Blocks.AIR);
            helper.setBlock(store, Blocks.BARREL);
        }
        helper.runAfterDelay(2, () -> {
            helper.assertBlockPresent(ModBlocks.CARGO_PORT.get(), chest.west());
            helper.assertBlockProperty(beltChest.west(), BeltBlock.PORT, CargoPortSide.towards(Direction.EAST));
            helper.assertItemEntityNotPresent(ModItems.CARGO_PORT.get(), new BlockPos(4, 1, 4), 5);
            helper.assertValueEqual(role(helper, beltChest.west()), PortRole.OUTPUT, "the port still takes items out");
            helper.assertValueEqual(ports(helper).takeAt(output), FED, "the port's setting");
            helper.succeed();
        });
    }

    /** It would replace the belt and the port with it. */
    private static void junctionStaysOff(GameTestHelper helper) {
        BlockPos chest = new BlockPos(4, 1, 4);
        BlockPos at = chest.west();
        BlockPos absolute = helper.absolutePos(at);
        helper.setBlock(chest, Blocks.CHEST);
        port(helper, at, Direction.WEST);
        belt(helper, at, Direction.WEST);
        ports(helper).setTake(absolute, FED);
        BlockState before = helper.getBlockState(at);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        ItemStack held = new ItemStack(ModItems.CARGO_JUNCTION.get());
        player.setItemInHand(InteractionHand.MAIN_HAND, held);
        boolean placed = held.useOn(new UseOnContext(player, InteractionHand.MAIN_HAND,
                new BlockHitResult(Vec3.atCenterOf(absolute), Direction.UP, absolute, false))).consumesAction();
        helper.assertFalse(placed, "it is refused");
        helper.assertValueEqual(held.getCount(), 1, "left in the hand");
        helper.assertValueEqual(helper.getBlockState(at), before, "the belt with its port");
        helper.assertValueEqual(ports(helper).takeAt(absolute), FED, "the port's setting");
        helper.succeed();
    }

    /** Keeps a port that is already in the block, like a route does. */
    private static void belt(GameTestHelper helper, BlockPos at, Direction facing) {
        belt(helper, at, facing, BeltShape.STRAIGHT);
    }

    private static void belt(GameTestHelper helper, BlockPos at, Direction facing, BeltShape shape) {
        BlockState belt = ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, facing).setValue(BeltBlock.SHAPE, shape);
        Direction port = CargoPortBlock.portAt(helper.getBlockState(at));
        helper.setBlock(at, port == null ? belt : belt.setValue(BeltBlock.PORT, CargoPortSide.towards(port.getOpposite())));
    }

    private static PortRole role(GameTestHelper helper, BlockPos at) {
        return ports(helper).roleAt(helper.absolutePos(at));
    }

    private static int count(GameTestHelper helper, BlockPos chest) {
        ChestBlockEntity entity = helper.getBlockEntity(chest, ChestBlockEntity.class);
        int count = 0;
        for (int slot = 0; slot < entity.getContainerSize(); slot++) {
            count += entity.getItem(slot).getCount();
        }
        return count;
    }

    /** {@code fed} is the amount of iron in the first chest. */
    private static void placeLine(GameTestHelper helper, int fed) {
        placeLine(helper, fed, 1);
    }

    /** Sets the package size before placing the belt, so it applies to the first package. */
    private static void placeLine(GameTestHelper helper, int fed, int take) {
        helper.setBlock(SOURCE, Blocks.CHEST);
        helper.getBlockEntity(SOURCE, ChestBlockEntity.class).setItem(0, new ItemStack(Items.IRON_INGOT, fed));
        helper.setBlock(TARGET, Blocks.CHEST);
        port(helper, OUT_PORT, Direction.EAST);
        ports(helper).setTake(helper.absolutePos(OUT_PORT), take);
        port(helper, IN_PORT, Direction.WEST);
        for (int step = 1; step <= BELT_LAST + 1; step++) {
            belt(helper, SOURCE.east(step), Direction.EAST);
        }
    }

    private static void line(GameTestHelper helper) {
        placeLine(helper, FED);
        helper.assertValueEqual(role(helper, OUT_PORT), PortRole.OUTPUT, "a belt leading away: output");
        helper.assertValueEqual(role(helper, IN_PORT), PortRole.INPUT, "a belt running in: input");
        helper.assertBlockProperty(OUT_PORT, BeltBlock.PORT, CargoPortSide.WEST);
        helper.assertBlockProperty(IN_PORT, BeltBlock.PORT, CargoPortSide.EAST);
        helper.succeedWhen(() -> {
            helper.assertValueEqual(count(helper, TARGET), FED, "everything arrived");
            helper.assertValueEqual(count(helper, SOURCE), 0, "the source is empty");
        });
    }

    /** A machine can change its block in the middle of a transaction, which the port next to it hears of at once. */
    private static void busy(GameTestHelper helper) {
        placeLine(helper, 0);
        try (Transaction transaction = Transaction.openRoot()) {
            helper.getBlockEntity(SOURCE, ChestBlockEntity.class).setItem(0, new ItemStack(Items.IRON_INGOT, FED));
            helper.getLevel().updateNeighborsAt(helper.absolutePos(SOURCE), Blocks.CHEST);
            helper.assertValueEqual(count(helper, SOURCE), FED, "nothing taken yet");
            transaction.commit();
        }
        helper.runAfterDelay(2, () -> helper.assertTrue(count(helper, SOURCE) < FED, "goes on right after"));
        helper.runAfterDelay(3, () -> helper.succeedWhen(() -> helper.assertValueEqual(count(helper, TARGET), FED, "everything arrived")));
    }

    /**
     * The belt direction decides whether a port is an input, an output or unused. Curves into the store count as
     * inputs.
     */
    private static void roleByBelt(GameTestHelper helper) {
        BlockPos chest = new BlockPos(4, 1, 4);
        BlockPos at = chest.west();
        helper.setBlock(chest, Blocks.CHEST);
        port(helper, at, Direction.WEST);
        helper.assertValueEqual(role(helper, at), PortRole.NEUTRAL, "no belt: neutral");
        belt(helper, at, Direction.EAST);
        helper.assertValueEqual(role(helper, at), PortRole.INPUT, "into the store: input");
        helper.assertValueEqual(ModGameTests.ends(helper, helper.absolutePos(at)).front(), BeltEnd.PLAIN, "the front at the port");
        belt(helper, at, Direction.WEST);
        helper.assertValueEqual(role(helper, at), PortRole.OUTPUT, "out of the store: output");
        helper.assertValueEqual(ModGameTests.ends(helper, helper.absolutePos(at)).back(), BeltEnd.PLAIN, "the back at the port");
        belt(helper, at, Direction.NORTH);
        helper.assertValueEqual(role(helper, at), PortRole.NEUTRAL, "across: neutral");
        belt(helper, at, Direction.EAST, BeltShape.CURVE_LEFT);
        helper.assertValueEqual(role(helper, at), PortRole.INPUT, "a curve into the store: input");
        port(helper, at, Direction.WEST);
        helper.assertValueEqual(role(helper, at), PortRole.NEUTRAL, "belt taken out, the port stays: neutral");
        helper.assertTrue(ports(helper).idAt(helper.absolutePos(at)) >= 0, "the port is still there");
        helper.setBlock(at, Blocks.AIR);
        helper.assertValueEqual(ports(helper).idAt(helper.absolutePos(at)), -1, "the block gone: the port too");
        helper.succeed();
    }

    /**
     * Inputs have no filter, their screen only shows the face selection. The screen closes if the role changes. A
     * filter left over from an output is ignored.
     */
    private static void plainInput(GameTestHelper helper) {
        placeLine(helper, FED);
        BeltManager manager = BeltManager.get(helper.getLevel());
        ports(helper).setFilter(helper.absolutePos(IN_PORT), manager.filters().idOf(ItemFilter.of(Items.GOLD_INGOT)));
        helper.assertTrue(BeltBlock.feedsStore(helper.getBlockState(IN_PORT)), "the port before the target is an input");
        helper.assertFalse(BeltBlock.feedsStore(helper.getBlockState(OUT_PORT)), "the port after the source is not");
        // needs a connection
        @SuppressWarnings("removal")
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        try {
            BlockPos absolute = helper.absolutePos(IN_PORT);
            player.snapTo(absolute.getX() - 0.5, absolute.getY(), absolute.getZ() + 0.5);
            CargoPortMenu input = new CargoPortMenu(1, player.getInventory(), absolute);
            helper.assertTrue(input.input(), "the input's screen knows it is one");
            helper.assertTrue(input.stillValid(player), "the input's screen stays open");
            belt(helper, IN_PORT, Direction.WEST);
            helper.assertFalse(input.stillValid(player), "a belt turned out of the store closes it");
            belt(helper, IN_PORT, Direction.EAST);
            BlockPos out = helper.absolutePos(OUT_PORT);
            player.snapTo(out.getX() + 0.5, out.getY(), out.getZ() + 1.5);
            CargoPortMenu output = new CargoPortMenu(1, player.getInventory(), out);
            helper.assertTrue(output.stillValid(player), "the output's screen stays open");
            belt(helper, OUT_PORT, Direction.WEST);
            helper.assertFalse(output.stillValid(player), "a belt turned into the store closes it");
            belt(helper, OUT_PORT, Direction.EAST);
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeedWhen(() -> helper.assertValueEqual(count(helper, TARGET), FED, "everything arrived"));
    }

    /** Raw iron only fits through the top of a furnace, the sides accept fuel. */
    private static void furnaceFromAbove(GameTestHelper helper) {
        helper.setBlock(SOURCE, Blocks.CHEST);
        helper.getBlockEntity(SOURCE, ChestBlockEntity.class).setItem(0, new ItemStack(Items.RAW_IRON, FED));
        helper.setBlock(TARGET, Blocks.FURNACE);
        port(helper, OUT_PORT, Direction.EAST);
        port(helper, IN_PORT, Direction.WEST);
        BlockPos in = helper.absolutePos(IN_PORT);
        helper.assertValueEqual(ports(helper).accessAt(in), Direction.WEST.get3DDataValue(), "the face it lies on first");
        helper.assertTrue(ports(helper).setAccess(in, Direction.UP.get3DDataValue()), "the furnace's top is taken");
        for (int step = 1; step <= BELT_LAST + 1; step++) {
            belt(helper, SOURCE.east(step), Direction.EAST);
        }
        helper.assertValueEqual(role(helper, IN_PORT), PortRole.INPUT, "an input through the top");
        helper.succeedWhen(() -> {
            FurnaceBlockEntity furnace = helper.getBlockEntity(TARGET, FurnaceBlockEntity.class);
            helper.assertValueEqual(furnace.getItem(0).getCount(), FED, "all raw iron in the furnace's input");
            helper.assertTrue(furnace.getItem(1).isEmpty(), "none as fuel");
        });
    }

    /** Results come out of the bottom of a furnace, the sides only give access to the fuel. */
    private static void furnaceFromBelow(GameTestHelper helper) {
        helper.setBlock(SOURCE, Blocks.FURNACE);
        helper.getBlockEntity(SOURCE, FurnaceBlockEntity.class).setItem(2, new ItemStack(Items.IRON_INGOT, FED));
        helper.setBlock(TARGET, Blocks.CHEST);
        port(helper, OUT_PORT, Direction.EAST);
        port(helper, IN_PORT, Direction.WEST);
        helper.assertTrue(ports(helper).setAccess(helper.absolutePos(OUT_PORT), Direction.DOWN.get3DDataValue()), "the furnace's bottom is taken");
        for (int step = 1; step <= BELT_LAST + 1; step++) {
            belt(helper, SOURCE.east(step), Direction.EAST);
        }
        helper.succeedWhen(() -> {
            helper.assertValueEqual(count(helper, TARGET), FED, "every ingot arrived");
            helper.assertTrue(helper.getBlockEntity(SOURCE, FurnaceBlockEntity.class).getItem(2).isEmpty(), "the furnace's result slot is empty");
        });
    }

    /** A port without a face does nothing. The face is saved. */
    private static void noAccess(GameTestHelper helper) {
        BlockPos chest = new BlockPos(4, 1, 4);
        BlockPos at = chest.west();
        BlockPos absolute = helper.absolutePos(at);
        helper.setBlock(chest, Blocks.CHEST);
        port(helper, at, Direction.WEST);
        belt(helper, at, Direction.EAST);
        helper.assertValueEqual(role(helper, at), PortRole.INPUT, "an input through the face it lies on");
        helper.assertTrue(ports(helper).setAccess(absolute, PortStore.NO_ACCESS), "no face is taken");
        helper.assertValueEqual(role(helper, at), PortRole.NEUTRAL, "no face: idle");
        helper.assertTrue(ports(helper).setAccess(absolute, Direction.NORTH.get3DDataValue()), "another face of the chest");
        helper.assertValueEqual(role(helper, at), PortRole.INPUT, "an input again");
        helper.assertFalse(ports(helper).setAccess(absolute, 6), "past the six faces: turned down");
        helper.assertFalse(ports(helper).setAccess(absolute, -2), "below none: turned down");
        PortStore loaded = new PortStore(BeltManager.get(helper.getLevel()));
        loaded.load(ports(helper).save());
        helper.assertValueEqual(loaded.accessAt(absolute), Direction.NORTH.get3DDataValue(), "kept through a save");
        helper.setBlock(chest, Blocks.AIR);
        helper.assertFalse(ports(helper).setAccess(absolute, Direction.UP.get3DDataValue()), "no store: no face to take");
        helper.succeed();
    }

    /** Each face can only be used by one port. Freed faces stay free until selected. */
    private static void onePortPerFace(GameTestHelper helper) {
        BlockPos chest = new BlockPos(4, 1, 4);
        BlockPos west = chest.west();
        BlockPos north = chest.north();
        BlockPos east = chest.east();
        int top = Direction.UP.get3DDataValue();
        helper.setBlock(chest, Blocks.CHEST);
        port(helper, west, Direction.WEST);
        belt(helper, west, Direction.EAST);
        port(helper, north, Direction.NORTH);
        belt(helper, north, Direction.SOUTH);
        port(helper, east, Direction.EAST);
        belt(helper, east, Direction.EAST);
        helper.assertTrue(ports(helper).setAccess(helper.absolutePos(west), top), "an input takes the top");
        helper.assertFalse(ports(helper).setAccess(helper.absolutePos(north), top), "a second input may not");
        helper.assertFalse(ports(helper).setAccess(helper.absolutePos(east), top), "nor an output");
        helper.assertFalse(ports(helper).setAccess(helper.absolutePos(east), Direction.NORTH.get3DDataValue()), "nor the north port's own face");
        helper.assertTrue(ports(helper).setAccess(helper.absolutePos(east), Direction.DOWN.get3DDataValue()), "the bottom it may");
        helper.assertTrue(ports(helper).setAccess(helper.absolutePos(north), Direction.WEST.get3DDataValue()), "the face the west port left");
        helper.setBlock(west, Blocks.AIR);
        helper.assertTrue(ports(helper).setAccess(helper.absolutePos(north), top), "the west port gone: the top is free");
        helper.assertValueEqual(role(helper, north), PortRole.INPUT, "and it puts in there");
        helper.succeed();
    }

    /** A port on a face that is already in use is unlinked until another face is selected. */
    private static void newPortOnTakenFace(GameTestHelper helper) {
        BlockPos chest = new BlockPos(4, 1, 4);
        BlockPos west = chest.west();
        BlockPos north = portOnTakenFace(helper, chest);
        helper.assertValueEqual(ports(helper).accessAt(helper.absolutePos(north)), PortStore.NO_ACCESS, "the new port reaches no face");
        helper.assertValueEqual(role(helper, north), PortRole.NEUTRAL, "its belt leads away, but it is linked to nothing");
        helper.assertTrue(unlinked(helper, north), "its lamps are off");
        helper.assertValueEqual(role(helper, west), PortRole.INPUT, "the first works on");
        helper.assertFalse(unlinked(helper, west), "its lamps are on");
        helper.assertFalse(ports(helper).setAccess(helper.absolutePos(north), Direction.NORTH.get3DDataValue()), "the north face is taken");
        helper.runAfterDelay(100, () -> {
            helper.assertValueEqual(count(helper, chest), 8, "nothing left the chest");
            helper.assertTrue(ports(helper).setAccess(helper.absolutePos(north), Direction.UP.get3DDataValue()), "the top is free");
            helper.assertValueEqual(role(helper, north), PortRole.OUTPUT, "it takes out through the top");
            helper.assertFalse(unlinked(helper, north), "its lamps are on");
            helper.succeedWhen(() -> helper.assertTrue(count(helper, chest) < 8, "items leave through the top"));
        });
    }

    /** Input in the west using the north face, and an output placed on the north side. */
    private static BlockPos portOnTakenFace(GameTestHelper helper, BlockPos chest) {
        BlockPos west = chest.west();
        BlockPos north = chest.north();
        helper.setBlock(chest, Blocks.CHEST);
        helper.getBlockEntity(chest, ChestBlockEntity.class).setItem(0, new ItemStack(Items.IRON_INGOT, 8));
        port(helper, west, Direction.WEST);
        belt(helper, west, Direction.EAST);
        helper.assertTrue(ports(helper).setAccess(helper.absolutePos(west), Direction.NORTH.get3DDataValue()), "the west input takes the north face");
        port(helper, north, Direction.NORTH);
        belt(helper, north, Direction.NORTH);
        belt(helper, north.north(), Direction.NORTH);
        return north;
    }

    private static boolean unlinked(GameTestHelper helper, BlockPos at) {
        return helper.getBlockState(at).getValue(BeltBlock.UNLINKED);
    }

    private static void freedFaceIsNotTaken(GameTestHelper helper) {
        BlockPos chest = new BlockPos(4, 1, 4);
        BlockPos north = portOnTakenFace(helper, chest);
        helper.setBlock(chest.west(), Blocks.AIR);
        helper.assertValueEqual(ports(helper).accessAt(helper.absolutePos(north)), PortStore.NO_ACCESS, "the face came free, it still reaches none");
        helper.assertTrue(unlinked(helper, north), "its lamps stay off");
        helper.assertTrue(ports(helper).setAccess(helper.absolutePos(north), Direction.NORTH.get3DDataValue()), "the face it lies on is chosen");
        helper.assertValueEqual(role(helper, north), PortRole.OUTPUT, "it takes out");
        helper.assertFalse(unlinked(helper, north), "its lamps are on");
        helper.succeedWhen(() -> helper.assertTrue(count(helper, chest) < 8, "items leave through the north face"));
    }

    /** The menu shows available faces and other ports. Clicking a face selects or clears it. */
    private static void accessMenu(GameTestHelper helper) {
        BlockPos chest = new BlockPos(4, 1, 4);
        BlockPos at = helper.absolutePos(chest.west());
        helper.setBlock(chest, Blocks.CHEST);
        port(helper, chest.west(), Direction.WEST);
        belt(helper, chest.west(), Direction.EAST);
        port(helper, chest.east(), Direction.EAST);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        CargoPortMenu menu = new CargoPortMenu(1, player.getInventory(), at);
        for (Direction face : Direction.values()) {
            helper.assertTrue(menu.opens(face.get3DDataValue()), "a chest opens on every face: " + face);
        }
        helper.assertValueEqual(menu.gate(), Direction.WEST, "the port's gate");
        helper.assertValueEqual(menu.wanted(), PortRole.INPUT, "its belt makes it an input");
        helper.assertValueEqual(menu.access(), Direction.WEST.get3DDataValue(), "the face it lies on");
        int east = menu.beside(Direction.EAST);
        helper.assertTrue(PortSides.present(east), "the other port is shown");
        helper.assertValueEqual(PortSides.role(east), PortRole.NEUTRAL, "idle without a belt");
        helper.assertValueEqual(PortSides.access(east), Direction.EAST.get3DDataValue(), "through its own face");
        helper.assertFalse(PortSides.present(menu.beside(Direction.NORTH)), "no port north");
        helper.assertTrue(menu.clickMenuButton(player, CargoPortMenu.accessButton(Direction.UP.get3DDataValue())), "the top is taken");
        helper.assertValueEqual(ports(helper).accessAt(at), Direction.UP.get3DDataValue(), "the port reaches through the top");
        helper.assertValueEqual(menu.access(), Direction.UP.get3DDataValue(), "the menu shows it");
        helper.assertTrue(menu.clickMenuButton(player, CargoPortMenu.accessButton(PortStore.NO_ACCESS)), "none is taken");
        helper.assertValueEqual(ports(helper).accessAt(at), PortStore.NO_ACCESS, "the port reaches none");
        helper.assertValueEqual(role(helper, chest.west()), PortRole.NEUTRAL, "and is idle");
        helper.succeed();
    }

    /** Breaking a belt with a port only breaks the part the player looks at. */
    private static void breakAsAimedAt(GameTestHelper helper) {
        // needs a connection, changing the view sends a packet
        @SuppressWarnings("removal")
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        try {
            player.setGameMode(GameType.SURVIVAL);
            breakAsAimedAt(helper, player);
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    private static void breakAsAimedAt(GameTestHelper helper, ServerPlayer player) {
        BlockPos chest = new BlockPos(4, 1, 4);
        BlockPos at = chest.west();
        BlockPos absolute = helper.absolutePos(at);
        helper.setBlock(chest, Blocks.CHEST);
        // the port sticks out from the store
        Vec3 portFace = Vec3.atLowerCornerOf(absolute).add(1 - CargoPortBlock.DEPTH / 16.0 - 0.01, 0.9, 0.5);
        Vec3 belt = Vec3.atLowerCornerOf(absolute).add(0.3, 0.05, 0.5);
        player.snapTo(absolute.getX() - 1.5, absolute.getY(), absolute.getZ() + 0.5);

        port(helper, at, Direction.WEST);
        belt(helper, at, Direction.WEST);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, portFace);
        player.gameMode.destroyBlock(absolute);
        helper.assertBlockProperty(at, BeltBlock.PORT, CargoPortSide.NONE);
        helper.assertTrue(BeltStore.in(helper.getLevel()).idAt(absolute) >= 0, "the belt runs on");
        helper.assertValueEqual(ports(helper).idAt(absolute), -1, "the port is gone");
        helper.assertItemEntityPresent(ModItems.CARGO_PORT.get(), at, 2);
        helper.assertItemEntityNotPresent(ModItems.SIMPLE_BELT.get(), at, 2);
        helper.killAllEntitiesOfClass(ItemEntity.class);

        port(helper, at, Direction.WEST);
        belt(helper, at, Direction.WEST);
        player.lookAt(EntityAnchorArgument.Anchor.EYES, belt);
        player.gameMode.destroyBlock(absolute);
        helper.assertBlockPresent(ModBlocks.CARGO_PORT.get(), at);
        helper.assertTrue(ports(helper).idAt(absolute) >= 0, "the port stays on its store");
        helper.assertItemEntityPresent(ModItems.SIMPLE_BELT.get(), at, 2);
        helper.assertItemEntityNotPresent(ModItems.CARGO_PORT.get(), at, 2);
    }

    /** Filter and package size are kept when the belt is removed or replaced. */
    private static void setAgain(GameTestHelper helper) {
        BlockPos chest = new BlockPos(4, 1, 4);
        BlockPos at = chest.west();
        helper.setBlock(chest, Blocks.CHEST);
        port(helper, at, Direction.WEST);
        BlockPos absolute = helper.absolutePos(at);
        int iron = BeltManager.get(helper.getLevel()).filters().idOf(ItemFilter.of(Items.IRON_INGOT));
        ports(helper).setFilter(absolute, iron);
        ports(helper).setTake(absolute, 5);
        belt(helper, at, Direction.EAST);
        helper.assertValueEqual(role(helper, at), PortRole.INPUT, "an input");
        helper.assertValueEqual(ports(helper).filterAt(absolute), iron, "the filter kept as the belt came");
        helper.setBlock(at, helper.getBlockState(at));
        helper.assertValueEqual(role(helper, at), PortRole.INPUT, "still an input after setting the belt again");
        port(helper, at, Direction.WEST);
        helper.assertValueEqual(ports(helper).filterAt(absolute), iron, "the filter kept as the belt went");
        helper.assertValueEqual(ports(helper).takeAt(absolute), 5, "the count kept");
        helper.succeed();
    }

    /** The port is replaced with one facing another way. */
    private static void turnedInPlace(GameTestHelper helper) {
        BlockPos chest = new BlockPos(4, 1, 4);
        BlockPos at = chest.west();
        helper.setBlock(chest, Blocks.CHEST);
        port(helper, at, Direction.NORTH);
        belt(helper, at, Direction.EAST);
        helper.assertValueEqual(role(helper, at), PortRole.NEUTRAL, "store side to the south: no store, and the belt runs across");
        port(helper, at, Direction.WEST);
        belt(helper, at, Direction.EAST);
        helper.assertValueEqual(role(helper, at), PortRole.INPUT, "gate turned away from the chest: input");
        helper.succeed();
    }

    private static void noStore(GameTestHelper helper) {
        BlockPos chest = new BlockPos(4, 1, 4);
        BlockPos at = chest.west();
        port(helper, at, Direction.WEST);
        belt(helper, at, Direction.EAST);
        helper.assertValueEqual(role(helper, at), PortRole.NEUTRAL, "nothing behind: neutral");
        helper.setBlock(chest, Blocks.CHEST);
        helper.assertValueEqual(role(helper, at), PortRole.INPUT, "a chest behind: input");
        helper.setBlock(chest, Blocks.STONE);
        helper.assertValueEqual(role(helper, at), PortRole.NEUTRAL, "stone has no store: neutral");
        helper.succeed();
    }

    private static void waitsForRoom(GameTestHelper helper) {
        placeLine(helper, FED);
        ChestBlockEntity target = helper.getBlockEntity(TARGET, ChestBlockEntity.class);
        for (int slot = 0; slot < target.getContainerSize(); slot++) {
            target.setItem(slot, new ItemStack(Items.STONE, 64));
        }
        helper.runAfterDelay(200, () -> {
            helper.assertValueEqual(target.countItem(Items.IRON_INGOT), 0, "no room, nothing in");
            int waiting = FED - count(helper, SOURCE);
            helper.assertTrue(waiting > 0, "packages left the source and wait on the belt");
            helper.assertTrue(ports(helper).backedUp(helper.absolutePos(OUT_PORT)), "the output waits for room on its belt");
            target.clearContent();
        });
        helper.runAfterDelay(210, () -> helper.succeedWhen(() -> helper.assertValueEqual(target.countItem(Items.IRON_INGOT), FED,
                "everything went in once there was room")));
    }

    /** Package sizes on the belts, the first one in front. */
    private static List<Integer> packagesOnBelts(GameTestHelper helper, Item item) {
        BeltManager manager = BeltManager.get(helper.getLevel());
        List<Integer> counts = new ArrayList<>();
        for (int step = BELT_LAST + 1; step >= 1; step--) {
            for (int cargo : BeltStore.of(manager).graph().cargoOn(helper.absolutePos(SOURCE.east(step)).asLong())) {
                helper.assertValueEqual(manager.items().key(cargo).item(), item, "the item on the belt");
                counts.add(Parcel.count(cargo));
            }
        }
        return counts;
    }

    /** Packages waiting at the input port. */
    private static List<Integer> packagesAtTheEnd(GameTestHelper helper) {
        long last = helper.absolutePos(IN_PORT).asLong();
        List<Integer> counts = new ArrayList<>();
        BeltStore.in(helper.getLevel()).graph().forEachCargo((pos, distance, cargo) -> {
            if (pos == last && distance <= 0) {
                counts.add(Parcel.count(cargo));
            }
        });
        return counts;
    }

    /** Chest, output port and four belts with a dead end, so the packages can be counted. */
    private static void placeOpenLine(GameTestHelper helper, int take, ItemStack... slots) {
        placeOpenLine(helper, take, false, slots);
    }

    /** {@code exactly} is set before the belts are placed, because the port starts immediately. */
    private static void placeOpenLine(GameTestHelper helper, int take, boolean exactly, ItemStack... slots) {
        helper.setBlock(SOURCE, Blocks.CHEST);
        for (int slot = 0; slot < slots.length; slot++) {
            helper.getBlockEntity(SOURCE, ChestBlockEntity.class).setItem(slot, slots[slot]);
        }
        port(helper, OUT_PORT, Direction.EAST);
        ports(helper).setTake(helper.absolutePos(OUT_PORT), take);
        ports(helper).setExact(helper.absolutePos(OUT_PORT), exactly);
        for (int step = 1; step <= BELT_LAST; step++) {
            belt(helper, SOURCE.east(step), Direction.EAST);
        }
    }

    private static void takeCount(GameTestHelper helper) {
        placeOpenLine(helper, 16, new ItemStack(Items.IRON_INGOT, 40));
        helper.succeedWhen(() -> {
            helper.assertValueEqual(count(helper, SOURCE), 0, "the source is empty");
            helper.assertValueEqual(packagesOnBelts(helper, Items.IRON_INGOT), List.of(16, 16, 8), "packages of the take count, the rest last");
        });
    }

    /** Ender pearls only stack to 16, which also limits the package size. */
    private static void takeCountOfSmallStacks(GameTestHelper helper) {
        placeOpenLine(helper, 64, new ItemStack(Items.ENDER_PEARL, 16), new ItemStack(Items.ENDER_PEARL, 16));
        helper.succeedWhen(() -> {
            helper.assertValueEqual(count(helper, SOURCE), 0, "the source is empty");
            helper.assertValueEqual(packagesOnBelts(helper, Items.ENDER_PEARL), List.of(16, 16), "no package holds more than a stack");
        });
    }

    /** In exact mode the port waits for a full package, which can come from several slots. */
    private static void exactWaits(GameTestHelper helper) {
        placeOpenLine(helper, 16, true, new ItemStack(Items.IRON_INGOT, 5), new ItemStack(Items.IRON_INGOT, 5), new ItemStack(Items.IRON_INGOT, 3));
        helper.runAfterDelay(100, () -> {
            helper.assertValueEqual(count(helper, SOURCE), 13, "too few: all stay in the store");
            helper.assertValueEqual(packagesOnBelts(helper, Items.IRON_INGOT), List.of(), "no package");
            helper.getBlockEntity(SOURCE, ChestBlockEntity.class).setItem(5, new ItemStack(Items.IRON_INGOT, 3));
        });
        helper.runAfterDelay(110, () -> helper.succeedWhen(() -> {
            helper.assertValueEqual(count(helper, SOURCE), 0, "the source is empty");
            helper.assertValueEqual(packagesOnBelts(helper, Items.IRON_INGOT), List.of(16), "one package of exactly 16");
        }));
    }

    /** Exact mode counts each item type separately. */
    private static void exactByKind(GameTestHelper helper) {
        placeOpenLine(helper, 16, true, new ItemStack(Items.IRON_INGOT, 10), new ItemStack(Items.GOLD_INGOT, 12), new ItemStack(Items.GOLD_INGOT, 8));
        helper.runAfterDelay(100, () -> {
            ChestBlockEntity source = helper.getBlockEntity(SOURCE, ChestBlockEntity.class);
            helper.assertValueEqual(source.countItem(Items.GOLD_INGOT), 4, "a package of gold went");
            helper.assertValueEqual(source.countItem(Items.IRON_INGOT), 10, "the iron waits");
            helper.assertValueEqual(packagesOnBelts(helper, Items.GOLD_INGOT), List.of(16), "one package of exactly 16");
            helper.succeed();
        });
    }

    /** Exact mode with a package size of 64 still uses 16 for ender pearls. */
    private static void exactSmallStacks(GameTestHelper helper) {
        placeOpenLine(helper, 64, true, new ItemStack(Items.ENDER_PEARL, 10), new ItemStack(Items.ENDER_PEARL, 10));
        helper.runAfterDelay(100, () -> {
            helper.assertValueEqual(count(helper, SOURCE), 4, "the 4 left wait");
            helper.assertValueEqual(packagesOnBelts(helper, Items.ENDER_PEARL), List.of(16), "a package is never more than a stack");
            helper.succeed();
        });
    }

    /** Exact mode is switched by two menu buttons. Off by default and saved. */
    private static void exactInput(GameTestHelper helper) {
        BlockPos chest = new BlockPos(4, 1, 4);
        BlockPos at = helper.absolutePos(chest.west());
        helper.setBlock(chest, Blocks.CHEST);
        port(helper, chest.west(), Direction.WEST);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        CargoPortMenu menu = new CargoPortMenu(1, player.getInventory(), at);
        helper.assertFalse(menu.exact(), "up to by default");
        helper.assertFalse(ports(helper).exactAt(at), "up to in the store");
        helper.assertTrue(menu.clickMenuButton(player, CargoPortMenu.EXACTLY), "exactly is taken");
        helper.assertTrue(ports(helper).exactAt(at), "the port takes exactly");
        helper.assertTrue(menu.exact(), "the menu shows it");
        helper.assertTrue(new CargoPortMenu(2, player.getInventory(), at).exact(), "the next menu shows it");
        helper.assertValueEqual(ports(helper).takeAt(at), 1, "the count is untouched");
        PortStore loaded = new PortStore(BeltManager.get(helper.getLevel()));
        loaded.load(ports(helper).save());
        helper.assertTrue(loaded.exactAt(at), "kept through a save");
        helper.assertTrue(menu.clickMenuButton(player, CargoPortMenu.UP_TO), "up to is taken");
        helper.assertFalse(ports(helper).exactAt(at), "back to up to");
        helper.succeed();
    }

    /** Off by default and saved. */
    private static void parcelInput(GameTestHelper helper) {
        BlockPos chest = new BlockPos(4, 1, 4);
        BlockPos at = helper.absolutePos(chest.west());
        helper.setBlock(chest, Blocks.CHEST);
        port(helper, chest.west(), Direction.WEST);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        CargoPortMenu menu = new CargoPortMenu(1, player.getInventory(), at);
        helper.assertFalse(menu.wraps(), "plain by default");
        helper.assertTrue(menu.clickMenuButton(player, CargoPortMenu.WRAPPED), "parcels are taken");
        helper.assertTrue(ports(helper).wrapsAt(at), "the port sends parcels");
        helper.assertTrue(menu.wraps() && !menu.exact() && menu.take() == 1, "the menu shows it, the rest is untouched");
        PortStore loaded = new PortStore(BeltManager.get(helper.getLevel()));
        loaded.load(ports(helper).save());
        helper.assertTrue(loaded.wrapsAt(at), "kept through a save");
        helper.assertTrue(menu.clickMenuButton(player, CargoPortMenu.PLAIN), "plain is taken");
        helper.assertFalse(ports(helper).wrapsAt(at), "back to plain");
        helper.succeed();
    }

    /** Wrapped on the belt, also what is left when the target only takes a part, and the plain items at the end. */
    private static void parcels(GameTestHelper helper) {
        placeLine(helper, 0);
        ports(helper).setTake(helper.absolutePos(OUT_PORT), 64);
        ports(helper).setWrap(helper.absolutePos(OUT_PORT), true);
        ChestBlockEntity target = helper.getBlockEntity(TARGET, ChestBlockEntity.class);
        for (int slot = 1; slot < target.getContainerSize(); slot++) {
            target.setItem(slot, new ItemStack(Items.STONE, 64));
        }
        target.setItem(0, new ItemStack(Items.IRON_INGOT, 44));
        helper.getBlockEntity(SOURCE, ChestBlockEntity.class).setItem(0, new ItemStack(Items.IRON_INGOT, 64));
        helper.runAfterDelay(200, () -> {
            helper.assertValueEqual(target.countItem(Items.IRON_INGOT), 64, "the chest took what fits");
            helper.assertValueEqual(packagesOnBelts(helper, Items.IRON_INGOT), List.of(44), "the rest waits");
            BeltStore.in(helper.getLevel()).graph().forEachCargo((pos, distance, cargo) -> {
                if (BlockPos.of(pos).closerThan(helper.absolutePos(IN_PORT), 6)) {
                    helper.assertTrue(Parcel.isWrapped(cargo), "still a parcel");
                }
            });
            target.clearContent();
        });
        helper.runAfterDelay(230, () -> helper.succeedWhen(() -> helper.assertValueEqual(target.countItem(Items.IRON_INGOT), 44, "and goes in as items")));
    }

    /** Filters compare the item type, not the count. */
    private static void lineOfPackages(GameTestHelper helper) {
        placeLine(helper, 40, 12);
        BeltManager manager = BeltManager.get(helper.getLevel());
        int iron = manager.filters().idOf(ItemFilter.of(Items.IRON_INGOT));
        ports(helper).setFilter(helper.absolutePos(OUT_PORT), iron);
        helper.succeedWhen(() -> {
            helper.assertValueEqual(count(helper, TARGET), 40, "everything arrived");
            helper.assertValueEqual(count(helper, SOURCE), 0, "the source is empty");
        });
    }

    /** If only part of a package fits, the rest waits on the belt. */
    private static void partOfAPackage(GameTestHelper helper) {
        placeLine(helper, FED, FED);
        ChestBlockEntity target = helper.getBlockEntity(TARGET, ChestBlockEntity.class);
        target.setItem(0, new ItemStack(Items.IRON_INGOT, 56));
        for (int slot = 1; slot < target.getContainerSize(); slot++) {
            target.setItem(slot, new ItemStack(Items.STONE, 64));
        }
        helper.runAfterDelay(200, () -> {
            helper.assertValueEqual(target.countItem(Items.IRON_INGOT), 64, "room for half a package: that half went in");
            helper.assertValueEqual(packagesOnBelts(helper, Items.IRON_INGOT), List.of(FED - 8), "one package left on the belts");
            helper.assertValueEqual(packagesAtTheEnd(helper), List.of(FED - 8), "the rest waits as a package at the belt's end, in the port's curtain");
            target.setItem(1, ItemStack.EMPTY);
        });
        helper.runAfterDelay(210, () -> helper.succeedWhen(() -> helper.assertValueEqual(target.countItem(Items.IRON_INGOT), 56 + FED,
                "the rest went in once it fit")));
    }

    /** The belt in the port is faster than the ones before it, so it is a line of its own. */
    private static void takenByHand(GameTestHelper helper) {
        placeLine(helper, FED);
        helper.setBlock(IN_PORT, ModBlocks.RAPID_BELT.get().withPropertiesOf(helper.getBlockState(IN_PORT)));
        ChestBlockEntity target = helper.getBlockEntity(TARGET, ChestBlockEntity.class);
        for (int slot = 0; slot < target.getContainerSize(); slot++) {
            target.setItem(slot, new ItemStack(Items.STONE, 64));
        }
        helper.runAfterDelay(300, () -> {
            BeltGraph graph = BeltStore.in(helper.getLevel()).graph();
            long last = helper.absolutePos(IN_PORT).asLong();
            int taken = 0;
            while (graph.take(last) != BeltGraph.NO_CARGO) {
                taken++;
            }
            helper.assertTrue(taken > 0, "a package waited at the port");
            target.clearContent();
            int left = FED - taken;
            helper.succeedWhen(() -> helper.assertValueEqual(target.countItem(Items.IRON_INGOT), left, "packages from behind the taken ones"));
        });
    }

    /**
     * A chunk just out of reach stays in memory with its chest for as long as another one near it is loaded, but it is
     * not saved any more.
     */
    private static void storeAway(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ChunkPos chunk = ChunkPos.containing(helper.absolutePos(BlockPos.ZERO).east(3200));
        BlockPos store = chunk.getBlockAt(8, helper.absolutePos(BlockPos.ZERO).getY() + 1, 8);
        BlockPos chest = ModGameTests.relative(helper, store);
        level.setChunkForced(chunk.x(), chunk.z(), true);
        level.setChunkForced(chunk.x() + 6, chunk.z(), true);
        helper.setBlock(chest, Blocks.CHEST);
        port(helper, chest.west(), Direction.WEST);
        for (int step = 3; step >= 1; step--) {
            belt(helper, chest.west(step), Direction.EAST);
        }
        BeltGraph graph = BeltStore.in(level).graph();
        int cargo = Parcel.of(BeltManager.get(level).items().idOf(ItemKey.of(Items.IRON_INGOT)), FED);
        Runnable send = () -> graph.putAt(store.west(3).asLong(), BeltGraph.HALF_BLOCK, cargo);
        helper.startSequence()
                .thenExecuteAfter(2, send)
                .thenWaitUntil(() -> helper.assertValueEqual(count(helper, chest), FED, "a package went in"))
                .thenExecute(() -> level.setChunkForced(chunk.x(), chunk.z(), false))
                .thenWaitUntil(() -> helper.assertFalse(level.isLoaded(store), "the chest's chunk is still loaded"))
                .thenExecute(send)
                .thenIdle(200)
                .thenExecute(() -> {
                    helper.assertFalse(level.isLoaded(store), "the chest's chunk came back by itself");
                    helper.assertValueEqual(graph.cargoOn(store.west().asLong()).length, 1, "packages that wait while the chest is away");
                    level.setChunkForced(chunk.x(), chunk.z(), true);
                })
                .thenWaitUntil(() -> helper.assertValueEqual(count(helper, chest), 2 * FED, "the second package went in once the chest was back"))
                .thenExecute(() -> {
                    for (int step = 3; step >= 0; step--) {
                        helper.setBlock(chest.west(step), Blocks.AIR);
                    }
                    level.setChunkForced(chunk.x(), chunk.z(), false);
                    level.setChunkForced(chunk.x() + 6, chunk.z(), false);
                })
                .thenSucceed();
    }

    /** The half that faces north on this side of a large chest whose other half is in the east. The other half is filled first. */
    private static BlockState half(ChestType type) {
        return Blocks.CHEST.defaultBlockState().setValue(ChestBlock.FACING, Direction.NORTH).setValue(ChestBlock.TYPE, type);
    }

    /** The port and its half are in the last loaded chunk, the other half is in the next one, which stays in memory but is not saved any more. */
    private static void halfAway(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ChunkPos center = ChunkPos.containing(helper.absolutePos(BlockPos.ZERO).south(3200));
        int next = center.x() + 3;
        BlockPos store = new ChunkPos(center.x() + 2, center.z()).getBlockAt(15, helper.absolutePos(BlockPos.ZERO).getY() + 1, 8);
        BlockPos chest = ModGameTests.relative(helper, store);
        level.setChunkForced(center.x(), center.z(), true);
        level.setChunkForced(next, center.z(), true);
        helper.setBlock(chest, half(ChestType.LEFT));
        helper.setBlock(chest.east(), half(ChestType.RIGHT));
        port(helper, chest.west(), Direction.WEST);
        for (int step = 3; step >= 1; step--) {
            belt(helper, chest.west(step), Direction.EAST);
        }
        BeltGraph graph = BeltStore.in(level).graph();
        int cargo = Parcel.of(BeltManager.get(level).items().idOf(ItemKey.of(Items.IRON_INGOT)), FED);
        Runnable send = () -> graph.putAt(store.west(3).asLong(), BeltGraph.HALF_BLOCK, cargo);
        helper.startSequence()
                .thenExecuteAfter(2, send)
                .thenWaitUntil(() -> helper.assertValueEqual(count(helper, chest.east()), FED, "a package went into the other half"))
                .thenExecute(() -> level.setChunkForced(next, center.z(), false))
                .thenWaitUntil(() -> helper.assertFalse(level.isLoaded(store.east()), "the other half's chunk is still loaded"))
                .thenExecute(send)
                .thenIdle(200)
                .thenExecute(() -> {
                    helper.assertTrue(level.isLoaded(store), "the port's half is loaded");
                    helper.assertFalse(level.isLoaded(store.east()), "the other half's chunk came back by itself");
                    helper.assertValueEqual(graph.cargoOn(store.west().asLong()).length, 1, "packages that wait while the other half is away");
                    helper.assertValueEqual(role(helper, chest.west()), PortRole.INPUT, "the port's role");
                    level.setChunkForced(next, center.z(), true);
                })
                .thenWaitUntil(() -> helper.assertValueEqual(count(helper, chest.east()), 2 * FED, "the second package went in once the other half was back"))
                .thenExecute(() -> {
                    helper.setBlock(chest.east(), Blocks.AIR);
                    for (int step = 3; step >= 0; step--) {
                        helper.setBlock(chest.west(step), Blocks.AIR);
                    }
                    level.setChunkForced(center.x(), center.z(), false);
                    level.setChunkForced(next, center.z(), false);
                })
                .thenSucceed();
    }

    /** A chunk that was out of the memory comes back with new block entities, and the port's own half hears nothing of it. */
    private static void halfReplaced(GameTestHelper helper) {
        BlockPos chest = new BlockPos(5, 1, 4);
        BlockPos other = helper.absolutePos(chest.east());
        helper.setBlock(chest, half(ChestType.LEFT));
        helper.setBlock(chest.east(), half(ChestType.RIGHT));
        port(helper, chest.west(), Direction.WEST);
        for (int step = 3; step >= 1; step--) {
            belt(helper, chest.west(step), Direction.EAST);
        }
        BeltGraph graph = BeltStore.in(helper.getLevel()).graph();
        int cargo = Parcel.of(BeltManager.get(helper.getLevel()).items().idOf(ItemKey.of(Items.IRON_INGOT)), FED);
        Runnable send = () -> graph.putAt(helper.absolutePos(chest.west(3)).asLong(), BeltGraph.HALF_BLOCK, cargo);
        helper.startSequence()
                .thenExecuteAfter(2, send)
                .thenWaitUntil(() -> helper.assertValueEqual(count(helper, chest.east()), FED, "a package went into the other half"))
                .thenExecute(() -> {
                    LevelChunk chunk = helper.getLevel().getChunkAt(other);
                    ChestBlockEntity back = new ChestBlockEntity(other, chunk.getBlockState(other));
                    back.setItem(0, new ItemStack(Items.IRON_INGOT, FED));
                    chunk.removeBlockEntity(other);
                    chunk.addAndRegisterBlockEntity(back);
                    send.run();
                })
                .thenWaitUntil(() -> helper.assertValueEqual(count(helper, chest.east()), 2 * FED, "the second package is in the half that stands there now"))
                .thenSucceed();
    }

    /** The first port hears of the room on its belt while the second one is sending. */
    private static void twoOutputs(GameTestHelper helper) {
        BlockPos chest = new BlockPos(4, 1, 4);
        List<BlockPos> outputs = List.of(chest.west(), chest.north());
        helper.setBlock(chest, Blocks.CHEST);
        ChestBlockEntity store = helper.getBlockEntity(chest, ChestBlockEntity.class);
        port(helper, outputs.getFirst(), Direction.WEST);
        port(helper, outputs.getLast(), Direction.NORTH);
        outputs.forEach(output -> ports(helper).setTake(helper.absolutePos(output), 64));
        belt(helper, outputs.getFirst(), Direction.WEST);
        for (int slot = 0; slot < 8; slot++) {
            store.setItem(slot, new ItemStack(Items.IRON_INGOT, 64));
        }
        helper.runAfterDelay(200, () -> {
            BlockPos first = helper.absolutePos(outputs.getFirst());
            helper.assertTrue(ports(helper).backedUp(first), "the first port waits for room");
            store.clearContent();
            store.setItem(0, new ItemStack(Items.IRON_INGOT, 64));
            BeltManager manager = BeltManager.get(helper.getLevel());
            BeltGraph graph = BeltStore.of(manager).graph();
            while (graph.take(first.asLong()) != BeltGraph.NO_CARGO) {
                // empties the belt
            }
            belt(helper, outputs.getLast(), Direction.NORTH);
            int total = count(helper, chest);
            for (BlockPos output : outputs) {
                for (int cargo : graph.cargoOn(helper.absolutePos(output).asLong())) {
                    total += Parcel.count(cargo);
                }
            }
            helper.assertValueEqual(total, 64, "iron in the chest and on both belts");
            helper.succeed();
        });
    }

    /** What another player sets shows in an open menu, and the menu closes when the port drops with its store. */
    private static void menuFollows(GameTestHelper helper) {
        BlockPos chest = new BlockPos(4, 1, 4);
        BlockPos at = helper.absolutePos(chest.west());
        helper.setBlock(chest, Blocks.CHEST);
        port(helper, chest.west(), Direction.WEST);
        belt(helper, chest.west(), Direction.WEST);
        Player player = helper.makeMockPlayer(GameType.CREATIVE);
        player.setPos(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5);
        CargoPortMenu menu = new CargoPortMenu(1, player.getInventory(), at);
        CargoPortMenu other = new CargoPortMenu(2, player.getInventory(), at);
        helper.assertFalse(menu.input(), "an output");
        helper.assertTrue(other.clickMenuButton(player, CargoPortMenu.takeButton(AmountStep.MOST)) && other.clickMenuButton(player, CargoPortMenu.EXACTLY), "the other menu sets it");
        menu.broadcastChanges();
        helper.assertValueEqual(menu.take(), 64, "the open menu shows the size");
        helper.assertTrue(menu.exact(), "and the mode");
        helper.assertTrue(menu.stillValid(player), "open while the port is there");
        helper.setBlock(chest, Blocks.AIR);
        helper.runAfterDelay(2, () -> {
            helper.assertBlockPresent(ModBlocks.SIMPLE_BELT.get(), chest.west());
            helper.assertFalse(menu.stillValid(player), "closed without the port");
            helper.succeed();
        });
    }

    /** The package size is sent as steps, which end at 1 and 64. Saved with the port. */
    private static void takeCountInput(GameTestHelper helper) {
        BlockPos chest = new BlockPos(4, 1, 4);
        BlockPos at = helper.absolutePos(chest.west());
        helper.setBlock(chest, Blocks.CHEST);
        port(helper, chest.west(), Direction.WEST);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        CargoPortMenu menu = new CargoPortMenu(1, player.getInventory(), at);
        helper.assertValueEqual(menu.take(), 1, "one item a package to begin with");
        for (int bad : new int[] {0, -1, 64, 1000, Integer.MIN_VALUE}) {
            helper.assertFalse(menu.clickMenuButton(player, bad), "turned down: " + bad);
            helper.assertValueEqual(ports(helper).takeAt(at), 1, "unchanged after " + bad);
        }
        helper.assertFalse(ports(helper).setTake(at, 65), "the store turns it down too");
        List<AmountStep> steps = List.of(AmountStep.LESS, AmountStep.MORE, AmountStep.STACK_MORE, AmountStep.MORE, AmountStep.STACK_LESS, AmountStep.MOST, AmountStep.MORE,
                AmountStep.LEAST, AmountStep.STACK_LESS, AmountStep.STACK_MORE, AmountStep.STACK_MORE, AmountStep.STACK_MORE);
        List<Integer> sizes = List.of(1, 2, 8, 9, 8, 64, 64, 1, 1, 8, 16, 24);
        for (int step = 0; step < steps.size(); step++) {
            helper.assertTrue(menu.clickMenuButton(player, CargoPortMenu.takeButton(steps.get(step))), "a step is taken");
            helper.assertValueEqual(menu.take(), sizes.get(step), "the size after step " + step);
        }
        helper.assertValueEqual(ports(helper).takeAt(at), 24, "the port's count");
        helper.assertValueEqual(new CargoPortMenu(2, player.getInventory(), at).take(), 24, "the next menu shows it");
        // the port has no belt, so loading a copy does not affect the level
        PortStore loaded = new PortStore(BeltManager.get(helper.getLevel()));
        loaded.load(ports(helper).save());
        helper.assertValueEqual(loaded.takeAt(at), 24, "kept through a save");
        helper.succeed();
    }

    private static void filters(GameTestHelper helper) {
        placeLine(helper, 8);
        ChestBlockEntity source = helper.getBlockEntity(SOURCE, ChestBlockEntity.class);
        source.setItem(1, new ItemStack(Items.GOLD_INGOT, 8));
        source.setItem(2, new ItemStack(Items.STONE, 8));
        ItemStack oneOff = new ItemStack(Items.STONE);
        oneOff.set(DataComponents.CUSTOM_NAME, Component.literal("Turned down by a port's filters"));
        source.setItem(3, oneOff);
        BeltManager manager = BeltManager.get(helper.getLevel());
        BlockPos out = helper.absolutePos(OUT_PORT);
        ports(helper).setFilter(out, manager.filters().idOf(ItemFilter.of(Items.IRON_INGOT, Items.GOLD_INGOT)));
        ChestBlockEntity target = helper.getBlockEntity(TARGET, ChestBlockEntity.class);
        helper.succeedWhen(() -> {
            helper.assertValueEqual(target.countItem(Items.IRON_INGOT), 8, "the first pattern's iron arrived");
            helper.assertValueEqual(target.countItem(Items.GOLD_INGOT), 8, "the second pattern's gold arrived");
            helper.assertValueEqual(source.countItem(Items.STONE), 9, "no pattern names stone: it stays, the named one too");
            helper.assertValueEqual(target.countItem(Items.STONE), 0, "no stone arrived");
            helper.assertValueEqual(manager.items().known(ItemKey.of(oneOff)), ItemPalette.EMPTY, "an item the filters turn down gets no id");
        });
    }

    /** {@link #placeLine} with a renamed iron ingot in the second slot. */
    private static ChestBlockEntity placeNamedIron(GameTestHelper helper) {
        placeLine(helper, 8);
        ChestBlockEntity source = helper.getBlockEntity(SOURCE, ChestBlockEntity.class);
        ItemStack named = new ItemStack(Items.IRON_INGOT, 8);
        named.set(DataComponents.CUSTOM_NAME, Component.literal("Named"));
        source.setItem(1, named);
        return source;
    }

    /** Filters ignore components, so renamed items match as well. */
    private static void itemFilter(GameTestHelper helper) {
        placeNamedIron(helper);
        BeltManager manager = BeltManager.get(helper.getLevel());
        ports(helper).setFilter(helper.absolutePos(OUT_PORT), manager.filters().idOf(ItemFilter.of(Items.IRON_INGOT)));
        helper.succeedWhen(() -> {
            helper.assertValueEqual(count(helper, TARGET), 16, "plain and named iron arrived");
            helper.assertValueEqual(count(helper, SOURCE), 0, "the source is empty");
        });
    }

    /** Slots can be set and cleared, duplicates are ignored, and invalid filter indices are rejected. */
    private static void filterRules(GameTestHelper helper) {
        placeLine(helper, 0);
        BlockPos at = helper.absolutePos(OUT_PORT);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BeltManager manager = BeltManager.get(helper.getLevel());
        CargoPortMenu menu = new CargoPortMenu(1, player.getInventory(), at);
        helper.assertValueEqual(menu.filters(), 1, "one filter");
        helper.assertValueEqual(menu.slots.size(), 36 + CargoPortMenu.ORDERS, "no slots for the filter, they are the window's");
        FilterSlotPayload.run(player, menu, 0, -1, ItemKey.of(Items.IRON_INGOT));
        FilterSlotPayload.run(player, menu, 0, -1, ItemKey.of(Items.IRON_INGOT));
        FilterSlotPayload.run(player, menu, 0, 1, ItemKey.of(Items.IRON_INGOT));
        helper.assertValueEqual(manager.filters().filter(ports(helper).filterAt(at)), ItemFilter.of(Items.IRON_INGOT), "the same item is there once");
        FilterSlotPayload.run(player, menu, 0, 3, ItemKey.of(Items.STONE));
        ItemFilter both = ItemFilter.of(Items.IRON_INGOT, Items.AIR, Items.AIR, Items.STONE);
        helper.assertValueEqual(manager.filters().filter(ports(helper).filterAt(at)), both, "stone in the slot it was put into");
        helper.assertValueEqual(new CargoPortMenu(2, player.getInventory(), at).shown(0), both, "a new menu shows it");
        helper.assertFalse(menu.setFilter(player, 1, both), "a filter the menu does not have is turned down");
        FilterSlotPayload.run(player, menu, 0, 0, ItemKey.of(Items.AIR));
        helper.assertValueEqual(manager.filters().filter(ports(helper).filterAt(at)), ItemFilter.of(Items.AIR, Items.AIR, Items.AIR, Items.STONE),
                "the iron is out");
        FilterSlotPayload.run(player, menu, 0, 3, ItemKey.of(Items.AIR));
        helper.assertValueEqual(ports(helper).filterAt(at), PortStore.NO_FILTER, "every slot empty leaves no filter");
        helper.succeed();
    }

    /**
     * Routes starting at a port lead away from the store, routes ending there lead into it. The new belt keeps the
     * port.
     */
    private static void routeAtTheGate(GameTestHelper helper) {
        BlockPos chest = new BlockPos(4, 1, 4);
        BlockPos at = chest.west();
        helper.setBlock(chest, Blocks.CHEST);
        port(helper, at, Direction.WEST);
        BeltRoute.Anchor start = BeltRoute.start(helper.getLevel(), helper.absolutePos(at), Direction.WEST);
        helper.assertValueEqual(start.pos(), helper.absolutePos(at), "starts in the port's block");
        helper.assertValueEqual(start.direction(), Optional.of(Direction.WEST), "leads away from the store");
        BeltRoute.Anchor end = BeltRoute.end(helper.getLevel(), helper.absolutePos(at), Direction.UP);
        helper.assertValueEqual(end.pos(), helper.absolutePos(at), "ends in the port's block");
        helper.assertValueEqual(end.direction(), Optional.of(Direction.EAST), "runs into the store");
        BlockPos from = helper.absolutePos(at.west(2).north(2));
        BeltRoute.Route route = BeltRoute.plan(helper.getLevel(), new BeltRoute.Anchor(from, Optional.empty()), end, Direction.EAST);
        helper.assertTrue(route.placeable(), "a route into the port can be laid");
        helper.assertValueEqual(route.steps().getLast().pos(), helper.absolutePos(at), "its last block is the port's");
        // clicking the ground next to the port counts as clicking the port
        helper.setBlock(at.below(), Blocks.STONE);
        helper.setBlock(at.west(2).below(), Blocks.STONE);
        BeltRoute.Anchor onGround = BeltRoute.start(helper.getLevel(), helper.absolutePos(at.below()), Direction.UP);
        helper.assertValueEqual(onGround, start, "the ground in the port's block starts as the port does");
        helper.assertValueEqual(BeltRoute.end(helper.getLevel(), helper.absolutePos(at.below()), Direction.UP), end,
                "the ground in the port's block ends as the port does");
        BeltRoute.Route away = BeltRoute.plan(helper.getLevel(), onGround,
                BeltRoute.end(helper.getLevel(), helper.absolutePos(at.west(2).below()), Direction.UP), Direction.EAST);
        helper.assertTrue(away.placeable(), "a route out of the port can be laid: " + away.steps());
        helper.assertValueEqual(away.steps().getFirst().pos(), helper.absolutePos(at), "its first block is the port's");
        helper.succeed();
    }

    private static BeltRoute.Anchor open(GameTestHelper helper, BlockPos at) {
        return new BeltRoute.Anchor(helper.absolutePos(at), Optional.empty());
    }

    private static void assertNoCurve(GameTestHelper helper, BeltRoute.Route route, String what) {
        helper.assertFalse(route.placeable(), what + " cannot be laid: " + route.steps());
        helper.assertValueEqual(BeltItem.refusal(helper.getLevel(), route), Component.translatable(CargoPortItem.NO_CURVE), what + " says why");
    }

    private static void assertStraightAt(GameTestHelper helper, BeltRoute.Route route, BeltRoute.Step inPort, String what) {
        helper.assertTrue(route.placeable(), what + " can be laid: " + route.steps());
        helper.assertTrue(BeltItem.refusal(helper.getLevel(), route) == null, what + " has nothing to say");
        helper.assertValueEqual(inPort.shape(), BeltShape.STRAIGHT, what + " is straight in the port");
    }

    /** Routes leave and enter the port straight and turn one block further, whichever leg is longer. */
    private static void noCurveInThePort(GameTestHelper helper) {
        BlockPos chest = new BlockPos(4, 1, 4);
        BlockPos at = chest.west();
        helper.setBlock(chest, Blocks.CHEST);
        port(helper, at, Direction.WEST);
        BeltRoute.Anchor start = BeltRoute.start(helper.getLevel(), helper.absolutePos(at), Direction.WEST);
        BeltRoute.Anchor end = BeltRoute.end(helper.getLevel(), helper.absolutePos(at), Direction.UP);
        for (BlockPos side : List.of(at.north(2), at.south(2))) {
            assertNoCurve(helper, BeltRoute.plan(helper.getLevel(), start, open(helper, side), Direction.NORTH), "a way out to the side");
            assertNoCurve(helper, BeltRoute.plan(helper.getLevel(), open(helper, side), end, Direction.NORTH), "a way in from the side");
        }
        for (BlockPos corner : List.of(at.west().north(3), at.west(2).north(), at.west().south(3), at.west(2).south())) {
            for (BeltRoute.Bend bend : List.of(BeltRoute.Bend.NONE, BeltRoute.Bend.X, BeltRoute.Bend.Z)) {
                BeltRoute.Route out = BeltRoute.plan(helper.getLevel(), start, open(helper, corner), Direction.NORTH, bend);
                assertStraightAt(helper, out, out.steps().getFirst(), "a way out to " + corner);
                BeltRoute.Route in = BeltRoute.plan(helper.getLevel(), open(helper, corner), end, Direction.NORTH, bend);
                assertStraightAt(helper, in, in.steps().getLast(), "a way in from " + corner);
            }
            assertNoCurve(helper, BeltRoute.plan(helper.getLevel(), start, open(helper, corner), Direction.NORTH, BeltRoute.Bend.FORCED_Z),
                    "a way out bent at the port");
        }
        // start and end at the same port: a single belt leading out
        port(helper, at, Direction.WEST);
        BeltRoute.Route single = BeltRoute.plan(helper.getLevel(), start, BeltRoute.end(helper.getLevel(), helper.absolutePos(at), Direction.UP),
                Direction.NORTH);
        helper.assertTrue(single.placeable(), "a route started and ended at the port can be laid: " + single.steps());
        helper.assertValueEqual(single.steps().getFirst().shape(), BeltShape.STRAIGHT, "a straight belt out of the port");
        helper.assertValueEqual(single.steps().getFirst().facing(), Direction.WEST, "leading away from the store");
        // a route passing by goes over the port, without room above it cannot be laid
        port(helper, at, Direction.WEST);
        BeltRoute.Route past = BeltRoute.plan(helper.getLevel(), new BeltRoute.Anchor(helper.absolutePos(at.south(2)), Optional.empty()),
                new BeltRoute.Anchor(helper.absolutePos(at.north(2)), Optional.empty()), Direction.NORTH);
        helper.assertTrue(past.placeable(), "a route along the store's side goes over the port: " + past.steps());
        helper.assertTrue(past.steps().stream().noneMatch(step -> step.pos().equals(helper.absolutePos(at))), "not through its block: " + past.steps());
        helper.setBlock(at.above(), Blocks.STONE);
        helper.setBlock(at.above(2), Blocks.STONE);
        BeltRoute.Route covered = BeltRoute.plan(helper.getLevel(), open(helper, at.south(2)), open(helper, at.north(2)), Direction.NORTH);
        helper.assertFalse(covered.placeable(), "a route along the store's side through the port cannot be laid: " + covered.steps());
        helper.succeed();
    }

    /** A belt pointing at its side does not connect. */
    private static void beltStaysStraight(GameTestHelper helper) {
        BlockPos chest = new BlockPos(4, 1, 4);
        BlockPos at = chest.west();
        helper.setBlock(chest, Blocks.CHEST);
        for (Direction facing : List.of(Direction.EAST, Direction.WEST, Direction.NORTH)) {
            helper.setBlock(at, TestStructures.portBelt(facing, Direction.EAST));
            Direction side = facing.getClockWise() == Direction.EAST ? Direction.WEST : facing.getClockWise();
            belt(helper, at.relative(side), side.getOpposite());
            helper.assertBlockProperty(at, BeltBlock.SHAPE, BeltShape.STRAIGHT);
            helper.assertFalse(BeltLinks.takesNewFrom(BeltRoute.lookup(helper.getLevel()), helper.absolutePos(at).asLong(), side),
                    "a new belt from the side does not lead in, belt facing " + facing);
            helper.setBlock(at.relative(side), Blocks.AIR);
            helper.setBlock(at, Blocks.AIR);
        }
        helper.succeed();
    }

    /** It stays a curve as long as something feeds its side. */
    private static void oldCurveStays(GameTestHelper helper) {
        BlockPos chest = new BlockPos(4, 1, 4);
        BlockPos at = chest.west();
        helper.setBlock(chest, Blocks.CHEST);
        belt(helper, at.north(), Direction.SOUTH);
        helper.setBlock(at, TestStructures.portBelt(Direction.EAST, Direction.EAST).setValue(BeltBlock.SHAPE, BeltShape.CURVE_LEFT));
        belt(helper, at.north(2), Direction.SOUTH);
        belt(helper, at.south(), Direction.NORTH);
        helper.assertBlockProperty(at, BeltBlock.SHAPE, BeltShape.CURVE_LEFT);
        helper.assertValueEqual(role(helper, at), PortRole.INPUT, "in over the curve");
        helper.setBlock(at, TestStructures.portBelt(Direction.NORTH, Direction.EAST).setValue(BeltBlock.SHAPE, BeltShape.CURVE_RIGHT));
        belt(helper, at.north(), Direction.NORTH);
        helper.assertBlockProperty(at, BeltBlock.SHAPE, BeltShape.CURVE_RIGHT);
        helper.assertValueEqual(role(helper, at), PortRole.OUTPUT, "out over the curve");
        helper.succeed();
    }

    private static void notOntoACurve(GameTestHelper helper) {
        BlockPos chest = new BlockPos(4, 1, 4);
        BlockPos at = chest.west();
        helper.setBlock(chest, Blocks.CHEST);
        belt(helper, at.north(), Direction.SOUTH);
        belt(helper, at, Direction.EAST);
        helper.assertBlockProperty(at, BeltBlock.SHAPE, BeltShape.CURVE_LEFT);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        usePort(helper, player, chest, Direction.WEST);
        helper.assertBlockProperty(at, BeltBlock.PORT, CargoPortSide.NONE);
        helper.assertValueEqual(player.getItemInHand(InteractionHand.MAIN_HAND).getCount(), 1, "the port stays in the hand");
        helper.setBlock(at.north(), Blocks.AIR);
        helper.assertBlockProperty(at, BeltBlock.SHAPE, BeltShape.STRAIGHT);
        usePort(helper, player, chest, Direction.WEST);
        helper.assertBlockProperty(at, BeltBlock.PORT, CargoPortSide.EAST);
        helper.succeed();
    }

    /** The belt in the port's block is always level, ramps start after it or end before it. */
    private static void climbOutOfThePort(GameTestHelper helper) {
        BlockPos chest = new BlockPos(5, 1, 4);
        BlockPos at = chest.west();
        helper.setBlock(chest, Blocks.CHEST);
        port(helper, at, Direction.WEST);
        BeltRoute.Anchor start = BeltRoute.start(helper.getLevel(), helper.absolutePos(at), Direction.WEST);
        BeltRoute.Route up = BeltRoute.plan(helper.getLevel(), start, new BeltRoute.Anchor(helper.absolutePos(at.west(3).above()), Optional.empty()),
                Direction.WEST);
        helper.assertTrue(up.placeable(), "a climb out of the port can be laid: " + up.steps());
        helper.assertValueEqual(up.steps().getFirst().shape(), BeltShape.STRAIGHT, "level in the port");
        BeltRoute.Anchor end = BeltRoute.end(helper.getLevel(), helper.absolutePos(at), Direction.UP);
        BeltRoute.Route down = BeltRoute.plan(helper.getLevel(), new BeltRoute.Anchor(helper.absolutePos(at.west(3).above()), Optional.empty()),
                end, Direction.EAST);
        helper.assertTrue(down.placeable(), "a descent into the port can be laid: " + down.steps());
        helper.assertValueEqual(down.steps().getLast().shape(), BeltShape.STRAIGHT, "level in the port");
        helper.succeed();
    }
}
