package com.skottie.justbelts.dev.gametest;

import com.skottie.justbelts.conveyor.BeltEnds;
import com.skottie.justbelts.conveyor.JunctionBlock;
import com.skottie.justbelts.conveyor.SplitterItem;
import com.skottie.justbelts.filter.FilterSlotPayload;
import net.minecraft.server.level.ServerPlayer;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.config.ServerConfig;
import com.skottie.justbelts.conveyor.BeltEnd;
import com.skottie.justbelts.conveyor.BeltLinks;
import com.skottie.justbelts.conveyor.BeltRoute;
import com.skottie.justbelts.conveyor.BeltShape;
import com.skottie.justbelts.conveyor.BeltStore;
import com.skottie.justbelts.conveyor.BeltTier;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.BeltItem;
import com.skottie.justbelts.conveyor.CargoLiftBlock;
import com.skottie.justbelts.conveyor.FilterSplitterMenu;
import com.skottie.justbelts.conveyor.GateLink;
import com.skottie.justbelts.conveyor.LiftPart;
import com.skottie.justbelts.conveyor.MergerBlock;
import com.skottie.justbelts.conveyor.SplitterBlock;
import com.skottie.justbelts.dev.TestStructures;
import com.skottie.justbelts.filter.ItemFilter;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.port.CargoPortSide;
import com.skottie.justbelts.registry.ModBlocks;
import com.skottie.justbelts.registry.ModDataComponents;
import com.skottie.justbelts.registry.ModItems;
import com.skottie.linecore.BeltGraph;
import com.skottie.linecore.TransportLine;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Conveyor belts, lifts, splitters and mergers in the world. The graph itself has unit tests. */
final class ConveyorTests {
    private static final Identifier AREA = JustBelts.id(ModGameTests.emptyName(9));
    /** Lifts are tall, and {@code belt_lift} extends 15 blocks to the east. */
    private static final Identifier LIFT_AREA = JustBelts.id(ModGameTests.emptyName(21));
    private static final BlockPos START = new BlockPos(1, 1, 4);
    private static final int TICKS_PER_BLOCK = TransportLine.UNITS_PER_BLOCK / BeltTier.SIMPLE.speed();

    private ConveyorTests() {
    }

    static void register() {
        ModGameTests.add("belt_carries_cargo", AREA, 100, ConveyorTests::carriesCargo);
        ModGameTests.add("belt_gives_its_item_to_a_right_click", AREA, 10, ConveyorTests::rightClickTakes);
        ModGameTests.add("belt_carries_a_living_thing_at_its_speed", AREA, 80, ConveyorTests::ride);
        ModGameTests.add("belt_curves_with_its_neighbors", AREA, 5, ConveyorTests::curves);
        ModGameTests.add("belt_side_takes_nothing", AREA, 60, ConveyorTests::sideTakesNothing);
        ModGameTests.add("belt_caps_its_free_ends", AREA, 5, ConveyorTests::caps);
        ModGameTests.add("ramp_bends_where_the_slope_ends", AREA, 5, ConveyorTests::rampBends);
        ModGameTests.add("belt_ramps_link_levels", AREA, 5, ConveyorTests::ramps);
        ModGameTests.add("falling_ramp_laid_over_another_keeps_the_lower_linked", AREA, 200, ConveyorTests::stackedRamps);
        ModGameTests.add("belt_route_keeps_existing_lines", AREA, 5, ConveyorTests::routeKeepsLines);
        ModGameTests.add("ramp_counts_its_slope", AREA, 150, ConveyorTests::rampCountsItsSlope);
        ModGameTests.add("curve_counts_its_middle_line", AREA, 100, ConveyorTests::curveCountsItsMiddleLine);
        ModGameTests.add("loading_belt_survives_a_broken_start", AREA, 40, ConveyorTests::loadingSurvivesBrokenStart);
        ModGameTests.add("belt_break_drops_cargo", AREA, 40, ConveyorTests::breakDropsCargo);
        ModGameTests.add("belt_route_with_curve_and_ramp", AREA, 5, ConveyorTests::route);
        ModGameTests.add("belt_route_stops_at_a_block", AREA, 5, ConveyorTests::blockedRoute);
        ModGameTests.add("belt_route_is_not_laid_in_a_fluid", AREA, 5, ConveyorTests::fluidRoute);
        ModGameTests.add("belt_route_is_sixteen_blocks_at_most", AREA, 5, ConveyorTests::longestRoute);
        ModGameTests.add("belt_route_takes_the_free_l", AREA, 5, ConveyorTests::routeTakesTheFreeL);
        ModGameTests.add("belt_route_follows_the_bend", AREA, 5, ConveyorTests::routeFollowsTheBend);
        ModGameTests.add("belt_route_snaps_onto_belt_ends", AREA, 5, ConveyorTests::routeSnapsOntoBeltEnds);
        ModGameTests.add("belt_route_ends_on_the_start_level", AREA, 5, ConveyorTests::routeEndsOnTheStartLevel);
        ModGameTests.add("belt_route_bridges_a_belt", AREA, 5, ConveyorTests::routeBridgesABelt);
        ModGameTests.add("belt_route_bridges_belts_side_by_side", AREA, 5, ConveyorTests::routeBridgesBeltsSideBySide);
        ModGameTests.add("belt_route_offers_no_half_bridge", AREA, 5, ConveyorTests::routeOffersNoHalfBridge);
        ModGameTests.add("belt_route_hops_over_a_block", AREA, 5, ConveyorTests::routeHopsOverABlock);
        ModGameTests.add("belt_route_comes_down_off_a_ledge_late", AREA, 5, ConveyorTests::routeComesDownOffALedge);
        ModGameTests.add("belt_route_climbs_past_an_overhang", AREA, 5, ConveyorTests::routeClimbsPastAnOverhang);
        ModGameTests.add("belt_route_stays_up_over_a_belt_on_its_way_down", AREA, 5, ConveyorTests::routeStaysUpOverABelt);
        ModGameTests.add("belt_route_climbs_round_a_curve", AREA, 5, ConveyorTests::routeClimbsRoundACurve);
        ModGameTests.add("belt_route_climbs_on_from_a_belt_end", AREA, 5, ConveyorTests::routeClimbsOnFromABeltEnd);
        ModGameTests.add("belt_route_too_steep_says_so", AREA, 5, ConveyorTests::routeTooSteep);
        ModGameTests.add("belt_route_too_long_still_shows_its_bridge", AREA, 5, ConveyorTests::routeTooLongShowsItsBridge);
        ModGameTests.add("belt_speed_follows_its_block", AREA, 100, ConveyorTests::speedFollowsTheBlock);
        ModGameTests.add("splitter_takes_from_behind_only", AREA, 5, ConveyorTests::splitterPorts);
        ModGameTests.add("splitter_replaces_a_straight_belt", AREA, 60, ConveyorTests::splitterOntoBelt);
        ModGameTests.add("splitter_stays_off_other_belts", AREA, 5, ConveyorTests::splitterRefused);
        ModGameTests.add("splitter_drops_what_it_holds", AREA, 60, ConveyorTests::splitterDropsItsBuffer);
        ModGameTests.add("splitter_halves_a_full_belt_onto_two_of_the_tier_below", AREA, 300, ConveyorTests::splitterHalvesAFullBelt);
        ModGameTests.add("filter_splitter_screen_sets_filters", AREA, 5, ConveyorTests::filterScreen);
        ModGameTests.add("merger_takes_from_behind_and_the_sides", AREA, 5, ConveyorTests::mergerPorts);
        ModGameTests.add("merger_replaces_a_level_belt", AREA, 60, ConveyorTests::mergerOntoBelt);
        ModGameTests.add("junction_gate_ignores_a_curve_bending_away", AREA, 5, ConveyorTests::curveBesideJunction);
        ModGameTests.add("loaded_belt_takes_a_splitter_or_merger_by_a_click", AREA, 5, ConveyorTests::clickOntoLoadedBelt);
        ModGameTests.add("lone_belt_points_to_the_edge_aimed_at", AREA, 5, ConveyorTests::loneBeltByAim);
        ModGameTests.add("belt_click_on_a_chest_starts_a_route", AREA, 5, ConveyorTests::beltClickOnAChest);
        ModGameTests.add("merger_drops_what_it_holds", AREA, 60, ConveyorTests::mergerDropsWhatItHolds);
        ModGameTests.add("lift_joins_the_blocks_it_touches", LIFT_AREA, 5, ConveyorTests::liftJoins);
        ModGameTests.add("lift_opens_towards_its_bottom_port", LIFT_AREA, 5, ConveyorTests::liftOpenSide);
        ModGameTests.add("lift_stops_at_its_height", LIFT_AREA, 5, ConveyorTests::liftHeight);
        ModGameTests.add("lift_parts_when_a_block_goes", LIFT_AREA, 5, ConveyorTests::liftParts);
        ModGameTests.add("lift_takes_belts_at_its_port_only", LIFT_AREA, 5, ConveyorTests::liftPorts);
        ModGameTests.add("lift_carries_up_like_a_belt", LIFT_AREA, 200, ConveyorTests::liftCarriesUp);
        ModGameTests.add("lift_carries_down_like_a_belt", LIFT_AREA, 200, ConveyorTests::liftCarriesDown);
        ModGameTests.add("lift_follows_the_belt_at_its_inlet", LIFT_AREA, 200, ConveyorTests::liftFollowsItsBelt);
        ModGameTests.add("lift_keeps_its_beat_through_a_faster_belt", LIFT_AREA, 300, ConveyorTests::liftKeepsItsBeat);
        ModGameTests.add("lift_runs_with_its_belt_only", LIFT_AREA, 200, ConveyorTests::liftRunsWithItsBelt);
        ModGameTests.add("lift_turns_with_the_belt_that_feeds_it", LIFT_AREA, 200, ConveyorTests::liftTurns);
        ModGameTests.add("lift_lamps_light_with_a_linked_belt", LIFT_AREA, 5, ConveyorTests::liftLamps);
        ModGameTests.add("lift_takes_its_way_from_the_first_link", LIFT_AREA, 100, ConveyorTests::liftWayFromFirstLink);
        ModGameTests.add("lift_lamps_with_splitters_and_mergers", LIFT_AREA, 100, ConveyorTests::liftLampsWithJunctions);
        ModGameTests.add("lift_rejoined_starts_anew", LIFT_AREA, 300, ConveyorTests::liftRejoins);
        ModGameTests.add("lift_rejoined_going_down_starts_anew", LIFT_AREA, 300, ConveyorTests::liftRejoinsDown);
        ModGameTests.add("lift_holds_at_an_open_outlet", LIFT_AREA, 300, ConveyorTests::liftHolds);
        ModGameTests.add("lift_save_keeps_every_package", LIFT_AREA, 300, ConveyorTests::liftSave);
        ModGameTests.add("lift_break_drops_cargo", LIFT_AREA, 40, ConveyorTests::liftBreakDropsCargo);
    }

    private static boolean lift(GameTestHelper helper, BlockPos at, Direction look) {
        return ModBlocks.CARGO_LIFT.get().place(helper.getLevel(), helper.absolutePos(at), look);
    }

    /** Places a lift with its first port to the west and the last one to the east. */
    private static void column(GameTestHelper helper, BlockPos start, Direction growing, int height) {
        for (int step = 0; step < height; step++) {
            helper.assertTrue(lift(helper, start.relative(growing, step), step == height - 1 ? Direction.WEST : Direction.EAST), "a block of the lift stands");
        }
    }

    private static void assertLift(GameTestHelper helper, BlockPos pos, LiftPart part, boolean down, String message) {
        BlockState state = helper.getBlockState(pos);
        helper.assertTrue(state.is(ModBlocks.CARGO_LIFT.get()), message + ": a lift block");
        helper.assertValueEqual(state.getValue(CargoLiftBlock.PART), part, message);
        helper.assertValueEqual(state.getValue(CargoLiftBlock.DOWN), down, message + " runs");
    }

    private static void assertLink(GameTestHelper helper, BlockPos pos, GateLink link, String message) {
        helper.assertValueEqual(helper.getBlockState(pos).getValue(CargoLiftBlock.LINK), link, message);
    }

    private static void liftLamps(GameTestHelper helper) {
        BlockPos bottom = START.east();
        BlockPos top = bottom.above();
        helper.setBlock(START, belt(Direction.EAST, BeltShape.STRAIGHT));
        helper.assertTrue(lift(helper, bottom, Direction.EAST), "the first block stands");
        assertLift(helper, bottom, LiftPart.SINGLE, false, "alone");
        assertLink(helper, bottom, GateLink.NONE, "a single block lights nothing, belt or not");
        assertEnds(helper, START, BeltEnd.CAP, BeltEnd.CAP, "a single block takes no belt into it");
        helper.assertTrue(lift(helper, top, Direction.WEST), "the second block stands");
        assertLift(helper, bottom, LiftPart.INLET, false, "the bottom");
        assertLink(helper, bottom, GateLink.LINKED, "the belt into the inlet lights it");
        assertEnds(helper, START, BeltEnd.CAP, BeltEnd.GATE, "the belt reaches into the inlet");
        assertLink(helper, top, GateLink.NONE, "no belt at the outlet");
        helper.setBlock(top.east(), belt(Direction.EAST, BeltShape.STRAIGHT));
        assertLink(helper, top, GateLink.LINKED, "the belt out of the outlet lights it");
        assertEnds(helper, top.east(), BeltEnd.GATE, BeltEnd.CAP, "the belt reaches into the outlet");
        helper.setBlock(START, Blocks.AIR);
        assertLink(helper, bottom, GateLink.NONE, "without its belt the inlet goes dim");
        assertLink(helper, top, GateLink.LINKED, "the outlet keeps its belt");
        helper.succeed();
    }

    /**
     * The first connection sets the direction of a lift. A belt against that direction is shown in red and does not
     * change it.
     */
    private static void liftWayFromFirstLink(GameTestHelper helper) {
        BlockPos bottom = START.east();
        BlockPos top = bottom.above();
        column(helper, bottom, Direction.UP, 2);
        helper.setBlock(top.east(), belt(Direction.WEST, BeltShape.STRAIGHT));
        BlockPos other = START.east(4);
        column(helper, other, Direction.UP, 2);
        helper.setBlock(other.west(), belt(Direction.WEST, BeltShape.STRAIGHT));
        int beat = TransportLine.ITEM_SPACING / BeltTier.SIMPLE.speed();
        helper.runAfterDelay(2, () -> {
            assertLift(helper, top, LiftPart.INLET, true, "a belt into the top makes it the inlet");
            assertLift(helper, bottom, LiftPart.OUTLET, true, "the bottom its outlet");
            assertLink(helper, top, GateLink.LINKED, "the belt lights the inlet");
            assertLink(helper, bottom, GateLink.NONE, "nothing at the outlet");
            assertLift(helper, other, LiftPart.OUTLET, true, "a belt leading away from the bottom makes it the outlet");
            assertLink(helper, other, GateLink.LINKED, "and lights it");
            helper.setBlock(START, belt(Direction.EAST, BeltShape.STRAIGHT));
        });
        helper.runAfterDelay(4, () -> {
            assertLift(helper, top, LiftPart.INLET, true, "a belt into the outlet keeps the way");
            assertLink(helper, bottom, GateLink.WRONG, "and shows red");
            assertLink(helper, top, GateLink.LINKED, "the inlet stays lit");
            helper.setBlock(START, belt(Direction.WEST, BeltShape.STRAIGHT));
        });
        helper.runAfterDelay(beat + 6, () -> {
            assertLink(helper, bottom, GateLink.LINKED, "turned to lead away, it lights");
            helper.assertValueEqual(speedAt(helper, top), BeltTier.SIMPLE.speed(), "and the lift runs down");
            helper.succeed();
        });
    }

    /** Splitters and mergers at the ports of a lift. Matching sides are lit, mismatched ones are red on both blocks. */
    private static void liftLampsWithJunctions(GameTestHelper helper) {
        BlockPos bottom = START.east();
        BlockPos top = bottom.above();
        column(helper, bottom, Direction.UP, 2);
        helper.setBlock(START, ModBlocks.SPLITTER.get().defaultBlockState().setValue(SplitterBlock.FACING, Direction.EAST));
        helper.setBlock(top.east(), ModBlocks.MERGER.get().defaultBlockState().setValue(SplitterBlock.FACING, Direction.EAST));
        helper.runAfterDelay(2, () -> {
            assertLift(helper, bottom, LiftPart.INLET, false, "the splitter feeds the bottom");
            assertLink(helper, bottom, GateLink.JOINED, "its output lights the inlet");
            helper.assertBlockProperty(START, JunctionBlock.SIDES.get(Direction.EAST), GateLink.JOINED);
            assertLink(helper, top, GateLink.JOINED, "the merger's input lights the outlet");
            helper.assertBlockProperty(top.east(), JunctionBlock.SIDES.get(Direction.WEST), GateLink.JOINED);
            // break and place again, like a player would
            helper.setBlock(top.east(), Blocks.AIR);
            helper.setBlock(top.east(), ModBlocks.MERGER.get().defaultBlockState().setValue(SplitterBlock.FACING, Direction.WEST));
        });
        helper.runAfterDelay(5, () -> {
            assertLift(helper, bottom, LiftPart.INLET, false, "fed at both ends the way stays");
            assertLink(helper, top, GateLink.WRONG, "the merger's output at the outlet is red");
            helper.assertBlockProperty(top.east(), JunctionBlock.SIDES.get(Direction.WEST), GateLink.WRONG);
            assertLink(helper, bottom, GateLink.JOINED, "the inlet stays lit");
            // break and place again, like a player would
            helper.setBlock(START, Blocks.AIR);
            helper.setBlock(START, ModBlocks.SPLITTER.get().defaultBlockState().setValue(SplitterBlock.FACING, Direction.WEST));
        });
        int beat = TransportLine.ITEM_SPACING / BeltTier.SIMPLE.speed();
        helper.runAfterDelay(beat + 8, () -> {
            // both ends now point down, so the lift turns around
            assertLift(helper, bottom, LiftPart.OUTLET, true, "turned by both ends");
            assertLink(helper, bottom, GateLink.JOINED, "the splitter's input at the outlet");
            assertLink(helper, top, GateLink.JOINED, "the merger's output at the inlet");
            helper.succeed();
        });
    }

    private static void liftJoins(GameTestHelper helper) {
        BlockPos base = START.above(3);
        helper.assertTrue(lift(helper, base, Direction.EAST), "the first block stands");
        assertLift(helper, base, LiftPart.SINGLE, false, "alone");
        lift(helper, base.above(), Direction.EAST);
        assertLift(helper, base, LiftPart.INLET, false, "the first");
        assertLift(helper, base.above(), LiftPart.OUTLET, false, "the second");
        lift(helper, base.above(2), Direction.EAST);
        assertLift(helper, base.above(), LiftPart.SHAFT, false, "the middle");
        assertLift(helper, base.above(2), LiftPart.OUTLET, false, "the top");
        lift(helper, base.below(), Direction.EAST);
        assertLift(helper, base.below(), LiftPart.INLET, false, "a block below joins as the new bottom");
        assertLift(helper, base, LiftPart.SHAFT, false, "the old bottom");
        // closing the gap joins both lifts
        lift(helper, base.above(4), Direction.EAST);
        lift(helper, base.above(5), Direction.EAST);
        assertLift(helper, base.above(4), LiftPart.INLET, false, "a lift of its own over the gap");
        lift(helper, base.above(3), Direction.EAST);
        assertLift(helper, base.above(2), LiftPart.SHAFT, false, "the old top");
        assertLift(helper, base.above(3), LiftPart.SHAFT, false, "the block in the gap");
        assertLift(helper, base.above(4), LiftPart.SHAFT, false, "the old bottom over it");
        assertLift(helper, base.above(5), LiftPart.OUTLET, false, "the top of all of it");
        helper.succeed();
    }

    private static void assertOpenSide(GameTestHelper helper, BlockPos start, Direction growing, int height, Direction side, String message) {
        for (int step = 0; step < height; step++) {
            helper.assertValueEqual(helper.getBlockState(start.relative(growing, step)).getValue(CargoLiftBlock.FACING), side, message);
        }
    }

    /** The bottom block defines the port side. Blocks added below take over their own side. */
    private static void liftOpenSide(GameTestHelper helper) {
        lift(helper, START, Direction.EAST);
        assertOpenSide(helper, START, Direction.UP, 1, Direction.WEST, "alone towards its port");
        lift(helper, START.above(), Direction.SOUTH);
        lift(helper, START.above(2), Direction.NORTH);
        assertOpenSide(helper, START, Direction.UP, 3, Direction.WEST, "towards the bottom port, whatever the others look");
        BlockPos top = START.east(3).above(4);
        lift(helper, top, Direction.EAST);
        lift(helper, top.below(), Direction.SOUTH);
        assertOpenSide(helper, top, Direction.DOWN, 2, Direction.NORTH, "a block below turns it to its port");
        lift(helper, top.below(2), Direction.NORTH);
        assertOpenSide(helper, top, Direction.DOWN, 3, Direction.SOUTH, "and again");
        lift(helper, top.below(3), Direction.WEST);
        assertOpenSide(helper, top, Direction.DOWN, 4, Direction.EAST, "all of it");
        // the remaining part keeps its side
        helper.setBlock(top.below(), Blocks.AIR);
        assertOpenSide(helper, top.below(2), Direction.DOWN, 2, Direction.EAST, "the part below");
        assertLift(helper, top, LiftPart.SINGLE, false, "the top alone");
        helper.assertValueEqual(helper.getBlockState(top).getValue(CargoLiftBlock.PORT), Direction.WEST, "a block left alone keeps its port");
        helper.setBlock(START.above(), Blocks.AIR);
        lift(helper, START.above(), Direction.EAST);
        assertLift(helper, START.above(), LiftPart.SHAFT, false, "a block in the gap closes it");
        helper.setBlock(START, Blocks.AIR);
        assertLift(helper, START.above(), LiftPart.INLET, false, "the new bottom");
        helper.assertValueEqual(helper.getBlockState(START.above()).getValue(CargoLiftBlock.PORT), Direction.WEST, "its port lies on the open side");
        helper.succeed();
    }

    private static void liftHeight(GameTestHelper helper) {
        int height = ServerConfig.LIFT_MAX_HEIGHT.get();
        column(helper, START, Direction.UP, height);
        BlockPos top = START.above(height - 1);
        assertLift(helper, top, LiftPart.OUTLET, false, "the top");
        helper.assertFalse(lift(helper, top.above(), Direction.EAST), "no block on a full lift");
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        helper.assertFalse(ModItems.CARGO_LIFT.get().useOn(clickWith(helper, player, new ItemStack(ModItems.CARGO_LIFT.get()), top)).consumesAction(), "nor by hand");
        helper.assertBlockPresent(Blocks.AIR, top.above());
        helper.succeed();
    }

    /** Breaking a block splits a lift, placing it again joins the parts. */
    private static void liftParts(GameTestHelper helper) {
        column(helper, START, Direction.UP, 5);
        helper.setBlock(START.above(2), Blocks.AIR);
        assertLift(helper, START, LiftPart.INLET, false, "below the gap");
        assertLift(helper, START.above(), LiftPart.OUTLET, false, "under the gap");
        assertLift(helper, START.above(3), LiftPart.INLET, false, "over the gap");
        assertLift(helper, START.above(4), LiftPart.OUTLET, false, "above the gap");
        lift(helper, START.above(2), Direction.EAST);
        assertLift(helper, START.above(), LiftPart.SHAFT, false, "the old outlet");
        assertLift(helper, START.above(2), LiftPart.SHAFT, false, "the new block");
        assertLift(helper, START.above(3), LiftPart.SHAFT, false, "the old inlet");
        helper.setBlock(START.above(4), Blocks.AIR);
        assertLift(helper, START.above(3), LiftPart.OUTLET, false, "the block below the top");
        helper.setBlock(START.above(), Blocks.AIR);
        assertLift(helper, START, LiftPart.SINGLE, false, "alone at the bottom");
        assertLift(helper, START.above(2), LiftPart.INLET, false, "the lift above it");
        helper.succeed();
    }

    /** Lifts only accept belts and ramps at the inlet port, single blocks accept nothing. */
    private static void liftPorts(GameTestHelper helper) {
        BlockPos inlet = START.east(2).above(2);
        lift(helper, inlet, Direction.EAST);
        helper.setBlock(inlet.west(), belt(Direction.EAST, BeltShape.STRAIGHT));
        BeltLinks.Lookup lookup = BeltRoute.lookup(helper.getLevel());
        long at = abs(helper, inlet);
        helper.assertValueEqual(BeltLinks.next(lookup, abs(helper, inlet.west()), lookup.beltAt(abs(helper, inlet.west()))), BeltGraph.NOWHERE, "a single block takes nothing");
        lift(helper, inlet.above(), Direction.WEST);
        helper.assertValueEqual(BeltLinks.next(lookup, abs(helper, inlet.west()), lookup.beltAt(abs(helper, inlet.west()))), at, "through the port");
        helper.setBlock(inlet.north(), belt(Direction.SOUTH, BeltShape.STRAIGHT));
        helper.assertValueEqual(BeltLinks.next(lookup, abs(helper, inlet.north()), lookup.beltAt(abs(helper, inlet.north()))), BeltGraph.NOWHERE, "not from the side");
        helper.setBlock(inlet.west(), Blocks.AIR);
        helper.setBlock(inlet.west().below(), belt(Direction.EAST, BeltShape.RAMP_UP));
        helper.assertValueEqual(BeltLinks.next(lookup, abs(helper, inlet.west().below()), lookup.beltAt(abs(helper, inlet.west().below()))), at, "from a ramp");
        // the belt after the outlet turns into a curve
        helper.setBlock(inlet.above().east(), belt(Direction.SOUTH, BeltShape.STRAIGHT));
        helper.assertValueEqual(helper.getBlockState(inlet.above().east()).getValue(BeltBlock.SHAPE), BeltShape.CURVE_RIGHT, "out of the outlet");
        helper.succeed();
    }

    /** Sends a package over a belt, a four-block lift and another belt, and checks the travel time. */
    private static void liftTrip(GameTestHelper helper, BlockPos start, BlockPos end, int ticksPerBlock) {
        BeltGraph graph = belts(helper).graph();
        List<Integer> taken = new ArrayList<>();
        graph.addFeedPoint(abs(helper, start));
        graph.addTaker(abs(helper, end), taken::add);
        helper.assertTrue(graph.feed(abs(helper, start), cargoId(helper)), "the start takes cargo");
        helper.runAfterDelay(6 * ticksPerBlock, () -> helper.assertTrue(taken.isEmpty(), "still under way"));
        helper.runAfterDelay(8 * ticksPerBlock + 4, () -> {
            helper.assertValueEqual(taken, List.of(cargoId(helper)), "arrived at the end");
            helper.succeed();
        });
    }

    private static void liftCarriesUp(GameTestHelper helper) {
        straight(helper, START, Direction.EAST, 2);
        column(helper, START.east(2), Direction.UP, 4);
        straight(helper, START.east(3).above(3), Direction.EAST, 2);
        liftTrip(helper, START, START.east(4).above(3), TICKS_PER_BLOCK);
    }

    private static void liftCarriesDown(GameTestHelper helper) {
        BlockPos top = START.above(3);
        straight(helper, top, Direction.EAST, 2);
        column(helper, top.east(2), Direction.DOWN, 4);
        straight(helper, START.east(3), Direction.EAST, 2);
        liftTrip(helper, top, START.east(4), TICKS_PER_BLOCK);
    }

    private static BlockState rapid() {
        return ModBlocks.RAPID_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.EAST);
    }

    /** The speed of the lift depends on the belt at its inlet. */
    private static void liftFollowsItsBelt(GameTestHelper helper) {
        BlockPos[] line = {START, START.east(), START.east(3).above(3), START.east(4).above(3)};
        for (BlockPos pos : line) {
            helper.setBlock(pos, rapid());
        }
        column(helper, START.east(2), Direction.UP, 4);
        int fast = TransportLine.UNITS_PER_BLOCK / BeltTier.RAPID.speed();
        BeltGraph graph = belts(helper).graph();
        List<Integer> taken = new ArrayList<>();
        graph.addFeedPoint(abs(helper, START));
        graph.addTaker(abs(helper, line[3]), taken::add);
        graph.feed(abs(helper, START), cargoId(helper));
        helper.runAfterDelay(8 * fast + 4, () -> {
            helper.assertValueEqual(taken.size(), 1, "up at the fast belt's speed");
            helper.setBlock(START, belt(Direction.EAST, BeltShape.STRAIGHT));
            helper.setBlock(START.east(), belt(Direction.EAST, BeltShape.STRAIGHT));
        });
        // 1.5 blocks of slow belt, 4 blocks of lift, 1.5 blocks of fast belt
        helper.runAfterDelay(8 * fast + 6, () -> graph.feed(abs(helper, START), cargoId(helper)));
        helper.runAfterDelay(8 * fast + 6 + 5 * TICKS_PER_BLOCK, () -> helper.assertValueEqual(taken.size(), 1, "the lift went slow too"));
        helper.runAfterDelay(8 * fast + 6 + 8 * TICKS_PER_BLOCK, () -> {
            helper.assertValueEqual(taken.size(), 2, "and arrives");
            helper.succeed();
        });
    }

    /**
     * Changing the belts before an empty running lift must not leave its chain out of step with the new speed,
     * otherwise it never accepts a package again.
     */
    private static void liftKeepsItsBeat(GameTestHelper helper) {
        BeltGraph graph = belts(helper).graph();
        List<List<Integer>> taken = List.of(new ArrayList<>(), new ArrayList<>());
        for (int row = 0; row < taken.size(); row++) {
            BlockPos start = START.south(4 * row);
            BlockPos end = start.east(4).above(3);
            straight(helper, start, Direction.EAST, 2);
            column(helper, start.east(2), Direction.UP, 4);
            straight(helper, end.west(), Direction.EAST, 2);
            graph.addFeedPoint(abs(helper, start));
            graph.addTaker(abs(helper, end), taken.get(row)::add);
            helper.runAfterDelay(2 * TICKS_PER_BLOCK + row, () -> {
                BlockState swift = ModBlocks.SWIFT_BELT.get().withPropertiesOf(helper.getBlockState(start));
                helper.setBlock(start, swift);
                helper.setBlock(start.east(), swift);
            });
            helper.runAfterDelay(3 * TICKS_PER_BLOCK, () -> graph.feed(abs(helper, start), cargoId(helper)));
        }
        helper.runAfterDelay(4 * TICKS_PER_BLOCK, () -> helper.assertValueEqual(speedAt(helper, START.east(2).above()), BeltTier.SWIFT.speed(),
                "the lift runs at the faster belt's speed"));
        helper.runAfterDelay(15 * TICKS_PER_BLOCK, () -> {
            helper.assertValueEqual(taken.stream().map(List::size).toList(), List.of(1, 1), "packages at the top");
            helper.succeed();
        });
    }

    private static int speedAt(GameTestHelper helper, BlockPos pos) {
        BeltGraph graph = belts(helper).graph();
        long cell = abs(helper, pos);
        int[] speed = {-1};
        graph.forEachSegment((segment, cells) -> {
            for (long at : cells) {
                if (at == cell) {
                    speed[0] = graph.segment(segment).speed();
                }
            }
        });
        return speed[0];
    }

    /** A lift needs a belt at both ends to run. If it stops, its cargo drops, and new packages wait on the belt. */
    private static void liftRunsWithItsBelt(GameTestHelper helper) {
        BlockPos inlet = START.east();
        BlockPos outlet = inlet.above(2);
        column(helper, inlet, Direction.UP, 3);
        long[] cells = {abs(helper, inlet), abs(helper, inlet.above()), abs(helper, outlet)};
        int beat = TransportLine.ITEM_SPACING / BeltTier.SIMPLE.speed();
        BeltGraph graph = belts(helper).graph();
        helper.setBlock(START, belt(Direction.EAST, BeltShape.STRAIGHT));
        graph.addFeedPoint(abs(helper, START));
        graph.feed(abs(helper, START), cargoId(helper));
        helper.runAfterDelay(beat + 1, () -> {
            helper.assertValueEqual(speedAt(helper, inlet), 0, "a belt at the inlet alone, it stands");
            helper.assertValueEqual(packages(graph, cells), 0, "and takes nothing");
            helper.assertValueEqual(packages(graph, new long[] {abs(helper, START)}), 1, "the package waits on the belt");
            helper.setBlock(outlet.east(), belt(Direction.EAST, BeltShape.STRAIGHT));
        });
        helper.runAfterDelay(2 * beat + 2, () -> {
            helper.assertValueEqual(speedAt(helper, inlet.above()), BeltTier.SIMPLE.speed(), "with a belt at either end it runs");
            helper.assertValueEqual(packages(graph, cells), 1, "and takes the package");
            helper.setBlock(outlet.east(), Blocks.AIR);
        });
        helper.runAfterDelay(3 * beat + 4, () -> {
            helper.assertValueEqual(speedAt(helper, inlet.above()), 0, "without the belt at the outlet it stands again");
            helper.assertItemEntityPresent(Items.IRON_INGOT, inlet.above(), 3);
            helper.assertValueEqual(packages(graph, cells), 0, "nothing on it");
            helper.setBlock(outlet.east(), belt(Direction.EAST, BeltShape.STRAIGHT));
            helper.setBlock(START, Blocks.AIR);
        });
        helper.runAfterDelay(4 * beat + 6, () -> {
            helper.assertValueEqual(speedAt(helper, inlet.above()), 0, "without the belt at the inlet too");
            helper.succeed();
        });
    }

    /** Belts into both ends stop the lift and drop its cargo. Removing one of them starts it again. */
    private static void liftTurns(GameTestHelper helper) {
        BlockPos bottom = START.east();
        BlockPos top = bottom.above(2);
        column(helper, bottom, Direction.UP, 3);
        int beat = TransportLine.ITEM_SPACING / BeltTier.SIMPLE.speed();
        helper.setBlock(START, belt(Direction.WEST, BeltShape.STRAIGHT));
        helper.setBlock(top.east(), belt(Direction.WEST, BeltShape.STRAIGHT));
        helper.runAfterDelay(beat + 1, () -> {
            assertLift(helper, top, LiftPart.INLET, true, "fed at the top it runs down");
            assertLift(helper, bottom, LiftPart.OUTLET, true, "the bottom is its outlet");
            helper.assertValueEqual(speedAt(helper, top), BeltTier.SIMPLE.speed(), "and it runs");
            belts(helper).graph().putAt(abs(helper, bottom.above()), BeltGraph.HALF_BLOCK, cargoId(helper));
            helper.setBlock(START, belt(Direction.EAST, BeltShape.STRAIGHT));
        });
        helper.runAfterDelay(2 * beat + 2, () -> {
            helper.assertValueEqual(speedAt(helper, top), 0, "fed at both ends it stands");
            helper.assertItemEntityPresent(Items.IRON_INGOT, bottom.above(), 3);
            helper.setBlock(top.east(), belt(Direction.EAST, BeltShape.STRAIGHT));
        });
        helper.runAfterDelay(3 * beat + 3, () -> {
            assertLift(helper, bottom, LiftPart.INLET, false, "fed at the bottom only it runs up");
            assertLift(helper, top, LiftPart.OUTLET, false, "the top is its outlet");
            helper.assertValueEqual(speedAt(helper, bottom), BeltTier.SIMPLE.speed(), "and it runs");
            helper.succeed();
        });
    }

    /** Rejoining two lifts drops their cargo and starts the new one from scratch. */
    private static void liftRejoins(GameTestHelper helper) {
        straight(helper, START, Direction.EAST, 2);
        column(helper, START.east(2), Direction.UP, 5);
        straight(helper, START.east(3).above(4), Direction.EAST, 2);
        BeltGraph graph = belts(helper).graph();
        List<Integer> taken = new ArrayList<>();
        graph.addFeedPoint(abs(helper, START));
        graph.addTaker(abs(helper, START.east(4).above(4)), taken::add);
        BlockPos middle = START.east(2).above(2);
        // gives the lower part an outlet once the gap exists
        helper.setBlock(middle.below().west(), belt(Direction.WEST, BeltShape.STRAIGHT));
        long[] lower = {abs(helper, middle.below(2)), abs(helper, middle.below()), abs(helper, middle.below().west())};
        long[] cells = new long[5];
        for (int height = 0; height < 5; height++) {
            cells[height] = abs(helper, START.east(2).above(height));
        }
        helper.runAfterDelay(TICKS_PER_BLOCK, () -> helper.setBlock(middle, Blocks.AIR));
        // enough to fill the lower part's outlet and the belt behind it
        for (int cargo = 1; cargo <= 3; cargo++) {
            helper.runAfterDelay(cargo * TICKS_PER_BLOCK + 2, () -> helper.assertTrue(graph.feed(abs(helper, START), cargoId(helper)), "the start takes cargo"));
        }
        helper.runAfterDelay(7 * TICKS_PER_BLOCK, () -> {
            helper.assertValueEqual(packages(graph, lower), 3, "held in the lower part and at its belt's end");
            lift(helper, middle, Direction.EAST);
        });
        helper.runAfterDelay(8 * TICKS_PER_BLOCK + 2, () -> {
            helper.assertItemEntityPresent(Items.IRON_INGOT, middle.below(), 3);
            helper.assertValueEqual(packages(graph, cells), 0, "nothing left on it");
            for (int height = 0; height < 5; height++) {
                helper.assertValueEqual(speedAt(helper, START.east(2).above(height)), BeltTier.SIMPLE.speed(), "block " + height + " runs on as one lift");
            }
            graph.feed(abs(helper, START), cargoId(helper));
        });
        helper.runAfterDelay(17 * TICKS_PER_BLOCK + 2, () -> {
            helper.assertValueEqual(taken, List.of(cargoId(helper)), "and it carries to the top");
            helper.succeed();
        });
    }

    /** Same for a lift going down, where the part with the inlet keeps running. */
    private static void liftRejoinsDown(GameTestHelper helper) {
        BlockPos top = START.above(4);
        straight(helper, top, Direction.EAST, 2);
        column(helper, top.east(2), Direction.DOWN, 5);
        straight(helper, START.east(3), Direction.EAST, 2);
        BeltGraph graph = belts(helper).graph();
        List<Integer> taken = new ArrayList<>();
        graph.addFeedPoint(abs(helper, top));
        graph.addTaker(abs(helper, START.east(4)), taken::add);
        BlockPos inlet = top.east(2);
        BlockPos below = inlet.below();
        long[] cells = new long[5];
        for (int height = 0; height < 5; height++) {
            cells[height] = abs(helper, inlet.below(height));
        }
        helper.runAfterDelay(TICKS_PER_BLOCK, () -> helper.assertTrue(graph.feed(abs(helper, top), cargoId(helper)), "the start takes cargo"));
        helper.runAfterDelay(5 * TICKS_PER_BLOCK, () -> {
            helper.assertValueEqual(packages(graph, cells), 1, "riding down");
            helper.setBlock(below, Blocks.AIR);
        });
        helper.runAfterDelay(5 * TICKS_PER_BLOCK + 2, () -> {
            helper.assertItemEntityPresent(Items.IRON_INGOT, inlet, 3);
            helper.assertValueEqual(packages(graph, cells), 0, "nothing on it after the block went");
            lift(helper, below, Direction.EAST);
        });
        helper.runAfterDelay(6 * TICKS_PER_BLOCK + 4, () -> {
            assertLift(helper, inlet, LiftPart.INLET, true, "the inlet again");
            helper.assertValueEqual(helper.getBlockState(inlet).getValue(CargoLiftBlock.PORT), Direction.WEST, "with its port at its belt");
            helper.assertValueEqual(speedAt(helper, inlet), BeltTier.SIMPLE.speed(), "and it runs");
            graph.feed(abs(helper, top), cargoId(helper));
        });
        helper.runAfterDelay(15 * TICKS_PER_BLOCK + 4, () -> {
            helper.assertValueEqual(taken, List.of(cargoId(helper)), "and it takes and carries again");
            helper.succeed();
        });
    }

    /** If the belt after the outlet is a dead end, the lift fills up without losing anything. */
    private static void liftHolds(GameTestHelper helper) {
        straight(helper, START, Direction.EAST, 3);
        column(helper, START.east(3), Direction.UP, 3);
        BlockPos beyond = START.east(4).above(2);
        helper.setBlock(beyond, belt(Direction.EAST, BeltShape.STRAIGHT));
        BeltGraph graph = belts(helper).graph();
        graph.addFeedPoint(abs(helper, START));
        for (int cargo = 0; cargo < 5; cargo++) {
            // far enough apart to always find space at the gate
            helper.runAfterDelay(cargo * 2L * TICKS_PER_BLOCK, () -> helper.assertTrue(graph.feed(abs(helper, START), cargoId(helper)), "room at the start"));
        }
        helper.runAfterDelay(200, () -> {
            int[] inLift = new int[1];
            int[] total = new int[1];
            graph.forEachCargo((pos, distance, cargo) -> {
                for (int block = 0; block < 3; block++) {
                    if (pos == abs(helper, START.east(block))) {
                        total[0]++;
                    }
                    if (pos == abs(helper, START.east(3).above(block))) {
                        total[0]++;
                        inLift[0]++;
                    }
                }
                if (pos == abs(helper, beyond)) {
                    total[0]++;
                }
            });
            // each gate can hold one package
            int atTheGates = (graph.holds(abs(helper, START.east(3))) ? 1 : 0) + (graph.holds(abs(helper, START.east(3).above(2))) ? 1 : 0);
            helper.assertValueEqual(total[0] + atTheGates, 5, "all of it");
            // one waits on the belt, the rest in the lift
            helper.assertTrue(inLift[0] + atTheGates >= 2, "backed up into the lift");
            helper.succeed();
        });
    }

    /** Saves and loads a full lift at every tick of a beat. */
    private static void liftSave(GameTestHelper helper) {
        straight(helper, START, Direction.EAST, 3);
        column(helper, START.east(3), Direction.UP, 5);
        straight(helper, START.east(4).above(4), Direction.EAST, 4);
        BeltGraph graph = belts(helper).graph();
        graph.addFeedPoint(abs(helper, START));
        for (int cargo = 0; cargo < 12; cargo++) {
            helper.runAfterDelay((cargo + 1L) * TICKS_PER_BLOCK, () -> graph.feed(abs(helper, START), cargoId(helper)));
        }
        long[] cells = new long[12];
        for (int block = 0; block < 3; block++) {
            cells[block] = abs(helper, START.east(block));
        }
        for (int height = 0; height < 5; height++) {
            cells[3 + height] = abs(helper, START.east(3).above(height));
        }
        for (int block = 0; block < 4; block++) {
            cells[8 + block] = abs(helper, START.east(4 + block).above(4));
        }
        for (int tick = 0; tick < 2 * TICKS_PER_BLOCK; tick++) {
            helper.runAfterDelay(11L * TICKS_PER_BLOCK + tick, () -> {
                int before = packages(graph, cells);
                BeltStore loaded = new BeltStore(BeltManager.get(helper.getLevel()));
                loaded.load(belts(helper).save());
                helper.assertValueEqual(packages(loaded.graph(), cells), before, "packages after a save at tick " + graph.tickCount());
            });
        }
        helper.runAfterDelay(13L * TICKS_PER_BLOCK + 1, helper::succeed);
    }

    private static int packages(BeltGraph graph, long[] cells) {
        int[] count = new int[1];
        graph.forEachCargo((pos, distance, cargo) -> {
            for (long cell : cells) {
                if (pos == cell) {
                    count[0]++;
                }
            }
        });
        for (long cell : cells) {
            if (graph.holds(cell)) {
                count[0]++;
            }
        }
        return count[0];
    }

    /** Breaking a block drops the cargo of all parts. */
    private static void liftBreakDropsCargo(GameTestHelper helper) {
        helper.setBlock(START.west(), belt(Direction.EAST, BeltShape.STRAIGHT));
        column(helper, START, Direction.UP, 5);
        BlockPos shaft = START.above(2);
        BeltGraph graph = belts(helper).graph();
        helper.runAfterDelay(2, () -> {
            for (int height = 0; height < 5; height += 2) {
                graph.putAt(abs(helper, START.above(height)), BeltGraph.HALF_BLOCK, cargoId(helper));
            }
            helper.setBlock(shaft, Blocks.AIR);
        });
        helper.runAfterDelay(5, () -> {
            helper.assertItemEntityCountIs(Items.IRON_INGOT, shaft, 3, 3);
            long[] cells = new long[5];
            for (int height = 0; height < 5; height++) {
                cells[height] = abs(helper, START.above(height));
            }
            helper.assertValueEqual(packages(graph, cells), 0, "nothing left on either part");
            helper.setBlock(START.above(), Blocks.AIR);
            BeltLinks.Lookup lookup = BeltRoute.lookup(helper.getLevel());
            helper.assertValueEqual(lookup.liftAt(abs(helper, START)), BeltLinks.NONE, "a single block does nothing");
            helper.succeed();
        });
    }

    private static BlockState splitter(Block block, Direction facing) {
        return block.defaultBlockState().setValue(SplitterBlock.FACING, facing);
    }

    /** Number of belts checked by {@link #onOutput}. */
    private static final int OUTPUT_LENGTH = 4;

    /** Counts cargo of one kind on an output belt. */
    private static int onOutput(GameTestHelper helper, BlockPos splitter, Direction side, int kind) {
        int[] count = new int[1];
        belts(helper).graph().forEachCargo((pos, distance, cargo) -> {
            for (int step = 1; step <= OUTPUT_LENGTH; step++) {
                if (pos == splitter.relative(side, step).asLong() && cargo == kind) {
                    count[0]++;
                }
            }
        });
        return count[0];
    }

    private static void splitterPorts(GameTestHelper helper) {
        BlockPos at = START.east(2);
        helper.setBlock(at, splitter(ModBlocks.SPLITTER.get(), Direction.EAST));
        helper.setBlock(at.west(), belt(Direction.EAST, BeltShape.STRAIGHT));
        helper.setBlock(at.east(), belt(Direction.WEST, BeltShape.STRAIGHT));
        helper.setBlock(at.north(), belt(Direction.SOUTH, BeltShape.STRAIGHT));
        helper.setBlock(at.south(), belt(Direction.SOUTH, BeltShape.STRAIGHT));
        BeltLinks.Lookup lookup = BeltRoute.lookup(helper.getLevel());
        long splitter = abs(helper, at);
        helper.assertValueEqual(BeltLinks.next(lookup, abs(helper, at.west()), lookup.beltAt(abs(helper, at.west()))), splitter, "from behind");
        helper.assertValueEqual(BeltLinks.next(lookup, abs(helper, at.east()), lookup.beltAt(abs(helper, at.east()))), BeltGraph.NOWHERE, "from ahead");
        helper.assertValueEqual(BeltLinks.next(lookup, abs(helper, at.north()), lookup.beltAt(abs(helper, at.north()))), BeltGraph.NOWHERE, "from the side");
        helper.assertValueEqual(BeltLinks.from(lookup, abs(helper, at.south()), lookup.beltAt(abs(helper, at.south()))), splitter, "out of an output");
        helper.setBlock(at.west(), belt(Direction.WEST, BeltShape.STRAIGHT));
        helper.assertValueEqual(BeltLinks.from(lookup, abs(helper, at.west()), lookup.beltAt(abs(helper, at.west()))), BeltGraph.NOWHERE, "not out of the input");
        // a belt from the side must not turn the output into a curve
        helper.setBlock(at.south().east(), belt(Direction.WEST, BeltShape.STRAIGHT));
        helper.assertValueEqual(helper.getBlockState(at.south()).getValue(BeltBlock.SHAPE), BeltShape.STRAIGHT, "an output stays straight");
        helper.succeed();
    }

    private static UseOnContext clickWith(GameTestHelper helper, Player player, ItemStack stack, BlockPos relative) {
        player.setItemInHand(InteractionHand.MAIN_HAND, stack);
        BlockPos at = helper.absolutePos(relative);
        return new UseOnContext(player, InteractionHand.MAIN_HAND, new BlockHitResult(Vec3.atCenterOf(at), Direction.UP, at, false));
    }

    /** An empty hand takes the item from the clicked block only. */
    private static void rightClickTakes(GameTestHelper helper) {
        straight(helper, START, Direction.EAST, 4);
        BlockPos at = START.east(1);
        belts(helper).graph().putAt(abs(helper, at), BeltGraph.HALF_BLOCK, cargoId(helper));
        belts(helper).graph().putAt(abs(helper, START.east(2)), BeltGraph.HALF_BLOCK, cargoId(helper));
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos absolute = helper.absolutePos(at);
        helper.getBlockState(at).useWithoutItem(helper.getLevel(), player, new BlockHitResult(Vec3.atCenterOf(absolute), Direction.UP, absolute, false));
        helper.assertValueEqual(player.getInventory().countItem(Items.IRON_INGOT), 1, "the ingot in the inventory");
        long beside = abs(helper, START.east(2));
        int[] left = new int[1];
        belts(helper).graph().forEachCargo((pos, distance, cargo) -> left[0] += pos == beside ? 1 : 0);
        helper.assertValueEqual(left[0], 1, "the other ingot still on the belt");
        helper.getBlockState(at).useWithoutItem(helper.getLevel(), player, new BlockHitResult(Vec3.atCenterOf(absolute), Direction.UP, absolute, false));
        helper.assertValueEqual(player.getInventory().countItem(Items.IRON_INGOT), 1, "nothing more on that block");
        helper.succeed();
    }

    /** Placing a splitter on a belt replaces it, keeps its direction and returns the belt. */
    private static void splitterOntoBelt(GameTestHelper helper) {
        straight(helper, START, Direction.EAST, 5);
        BlockPos at = START.east(2);
        belts(helper).graph().putAt(abs(helper, at), BeltGraph.HALF_BLOCK, cargoId(helper));
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        ModItems.SPLITTER.get().useOn(clickWith(helper, player, new ItemStack(ModItems.SPLITTER.get()), at));
        helper.assertTrue(helper.getBlockState(at).is(ModBlocks.SPLITTER.get()), "the splitter stands");
        helper.assertValueEqual(helper.getBlockState(at).getValue(SplitterBlock.FACING), Direction.EAST, "it runs the belt's way");
        helper.assertValueEqual(player.getInventory().countItem(ModItems.SPLITTER.get()), 0, "the splitter left the inventory");
        helper.assertValueEqual(player.getInventory().countItem(ModItems.SIMPLE_BELT.get()), 1, "the belt came back");
        helper.assertValueEqual(belts(helper).graph().lineCount() > 0 ? belts(helper).graph().buffered(abs(helper, at)) : -1, 1, "the cargo went in");
        helper.runAfterDelay(2 * TICKS_PER_BLOCK, () -> {
            helper.assertValueEqual(belts(helper).graph().buffered(abs(helper, at)), 0, "the cargo went on");
            helper.assertValueEqual(onOutput(helper, helper.absolutePos(at), Direction.EAST, cargoId(helper)), 1, "onto the belt ahead");
            helper.assertItemEntityNotPresent(Items.IRON_INGOT, at, 3);
            helper.succeed();
        });
    }

    /**
     * Placing a splitter or merger on a loaded belt moves the cargo into its buffer instead of the inventory. Only an
     * empty hand takes cargo.
     */
    private static void clickOntoLoadedBelt(GameTestHelper helper) {
        // needs a connection, placing blocks sends packets
        @SuppressWarnings("removal")
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        try {
            clickOntoLoadedBelt(helper, player);
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    private static void clickOntoLoadedBelt(GameTestHelper helper, ServerPlayer player) {
        List<ItemStack> held = List.of(new ItemStack(ModItems.SPLITTER.get()), new ItemStack(ModItems.MERGER.get()), new ItemStack(Items.COBBLESTONE),
                ItemStack.EMPTY);
        for (int row = 0; row < held.size(); row++) {
            BlockPos start = START.south(2 * row);
            straight(helper, start, Direction.EAST, 4);
            BlockPos at = start.east(2);
            belts(helper).graph().putAt(abs(helper, at), BeltGraph.HALF_BLOCK, cargoId(helper));
            ItemStack stack = held.get(row).copy();
            String name = stack.isEmpty() ? "empty hand" : stack.getItem().toString();
            player.setItemInHand(InteractionHand.MAIN_HAND, stack);
            BlockPos absolute = helper.absolutePos(at);
            player.gameMode.useItemOn(player, helper.getLevel(), stack, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(absolute), Direction.UP, absolute, false));
            int taken = player.getInventory().countItem(Items.IRON_INGOT);
            if (stack.isEmpty()) {
                helper.assertValueEqual(taken, 1, name + ": takes the item");
                player.getInventory().clearContent();
                continue;
            }
            helper.assertValueEqual(taken, 0, name + ": the item stays");
            if (stack.getItem() instanceof SplitterItem) {
                helper.assertFalse(helper.getBlockState(at).is(ModBlocks.SIMPLE_BELT.get()), name + ": stands in the belt's place");
                // lineCount applies pending changes, buffered does not
                belts(helper).graph().lineCount();
                helper.assertValueEqual(belts(helper).graph().buffered(abs(helper, at)), 1, name + ": the cargo went in");
            } else {
                helper.assertTrue(helper.getBlockState(at).is(ModBlocks.SIMPLE_BELT.get()), name + ": the belt stays");
            }
            player.getInventory().clearContent();
        }
    }

    /**
     * A single belt points to the edge closest to the click, or in the player's view direction when clicking the
     * center.
     */
    private static void loneBeltByAim(GameTestHelper helper) {
        // needs a connection, placing blocks sends packets
        @SuppressWarnings("removal")
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        try {
            loneBeltByAim(helper, player);
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    private static void loneBeltByAim(GameTestHelper helper, ServerPlayer player) {
        ItemStack belts = new ItemStack(ModItems.SIMPLE_BELT.get(), 64);
        player.setItemInHand(InteractionHand.MAIN_HAND, belts);
        player.snapTo(player.getX(), player.getY(), player.getZ(), Direction.EAST.toYRot(), 30);
        List<Direction> edges = List.of(Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST);
        for (int row = 0; row <= edges.size(); row++) {
            // spaced apart so they do not connect
            BlockPos at = new BlockPos(1 + 2 * (row % 3), 1, 2 + 3 * (row / 3));
            BlockPos ground = helper.absolutePos(at.below());
            helper.setBlock(at.below(), Blocks.STONE);
            Direction edge = row < edges.size() ? edges.get(row) : null;
            Vec3 top = Vec3.atCenterOf(ground).add(0, 0.5, 0);
            Vec3 point = edge == null ? top : top.add(Vec3.atLowerCornerOf(edge.getUnitVec3i()).scale(0.35)).add(0, 0, 0.1);
            BlockHitResult hit = new BlockHitResult(point, Direction.UP, ground, false);
            player.gameMode.useItemOn(player, helper.getLevel(), belts, InteractionHand.MAIN_HAND, hit);
            player.gameMode.useItemOn(player, helper.getLevel(), belts, InteractionHand.MAIN_HAND, hit);
            Direction expected = edge == null ? Direction.EAST : edge;
            helper.assertBlockProperty(at, BeltBlock.FACING, expected);
        }
    }

    /**
     * Clicking a chest with belts starts a route and does not open the chest ({@code ConveyorInteraction}). Fabric has
     * the same test for its mixins.
     */
    private static void beltClickOnAChest(GameTestHelper helper) {
        @SuppressWarnings("removal")
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        try {
            player.setGameMode(GameType.SURVIVAL);
            BlockPos chest = new BlockPos(4, 1, 4);
            helper.setBlock(chest, Blocks.CHEST);
            ItemStack belts = new ItemStack(ModItems.SIMPLE_BELT.get(), 8);
            player.setItemInHand(InteractionHand.MAIN_HAND, belts);
            BlockPos absolute = helper.absolutePos(chest);
            player.gameMode.useItemOn(player, helper.getLevel(), belts, InteractionHand.MAIN_HAND,
                    new BlockHitResult(Vec3.atCenterOf(absolute).add(0, 0.5, 0), Direction.UP, absolute, false));
            helper.assertTrue(belts.has(ModDataComponents.BELT_START.get()), "the belts took the chest as their start");
            helper.assertTrue(player.containerMenu == player.inventoryMenu, "the chest's screen stays shut");
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
        helper.succeed();
    }

    private static void splitterRefused(GameTestHelper helper) {
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos ramp = START.east();
        helper.setBlock(START, belt(Direction.EAST, BeltShape.STRAIGHT));
        helper.setBlock(ramp, belt(Direction.EAST, BeltShape.RAMP_UP));
        helper.assertFalse(ModItems.SPLITTER.get().useOn(clickWith(helper, player, new ItemStack(ModItems.SPLITTER.get()), ramp)).consumesAction(), "no ramps");
        helper.assertTrue(helper.getBlockState(ramp).is(ModBlocks.SIMPLE_BELT.get()), "the ramp stays");
        BlockPos curve = START.south(3).east();
        helper.setBlock(curve, belt(Direction.SOUTH, BeltShape.STRAIGHT));
        helper.setBlock(curve.west(), belt(Direction.EAST, BeltShape.STRAIGHT));
        helper.assertFalse(ModItems.SPLITTER.get().useOn(clickWith(helper, player, new ItemStack(ModItems.SPLITTER.get()), curve)).consumesAction(), "no curves");
        helper.assertTrue(helper.getBlockState(curve).is(ModBlocks.SIMPLE_BELT.get()), "the curve stays");
        // a belt pointing at the side of another one does not affect the splitter
        straight(helper, START.north(3), Direction.EAST, 3);
        BlockPos beside = START.north(3).east();
        helper.setBlock(beside.north(), belt(Direction.SOUTH, BeltShape.STRAIGHT));
        helper.assertTrue(ModItems.SPLITTER.get().useOn(clickWith(helper, player, new ItemStack(ModItems.SPLITTER.get()), beside)).consumesAction(),
                "a belt pointing at its side");
        helper.succeed();
    }

    private static void splitterDropsItsBuffer(GameTestHelper helper) {
        BlockPos at = START.east();
        helper.setBlock(START, belt(Direction.EAST, BeltShape.STRAIGHT));
        helper.setBlock(at, splitter(ModBlocks.SPLITTER.get(), Direction.EAST));
        BeltGraph graph = belts(helper).graph();
        graph.addFeedPoint(abs(helper, START));
        graph.feed(abs(helper, START), cargoId(helper));
        helper.runAfterDelay(TICKS_PER_BLOCK + 2, () -> {
            helper.assertValueEqual(graph.buffered(abs(helper, at)), 1, "held for want of an output");
            helper.setBlock(at, Blocks.AIR);
        });
        helper.runAfterDelay(TICKS_PER_BLOCK + 5, () -> {
            helper.assertItemEntityPresent(Items.IRON_INGOT, at, 2);
            helper.succeed();
        });
    }

    /** A full tier 2 belt fills two tier 1 belts. */
    private static void splitterHalvesAFullBelt(GameTestHelper helper) {
        BlockPos at = START.east(2);
        BlockState fast = ModBlocks.SWIFT_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.EAST)
                .setValue(BeltBlock.SHAPE, BeltShape.STRAIGHT);
        helper.setBlock(START, fast);
        helper.setBlock(START.east(), fast);
        helper.setBlock(at, splitter(ModBlocks.SPLITTER.get(), Direction.EAST));
        straight(helper, at.north(), Direction.NORTH, 3);
        straight(helper, at.south(), Direction.SOUTH, 3);
        BeltGraph graph = belts(helper).graph();
        long first = abs(helper, START);
        int cargo = cargoId(helper);
        // ten packages on tier 1 take as long as twenty on tier 2
        int settled = 100;
        int beat = TransportLine.ITEM_SPACING / BeltTier.SIMPLE.speed();
        int measured = 10 * beat;
        int[] tick = new int[1];
        int[] fed = new int[1];
        int[] north = new int[1];
        int[] south = new int[1];
        graph.addFeedPoint(first);
        graph.addTaker(abs(helper, at.north(3)), taken -> {
            north[0] += tick[0] >= settled ? 1 : 0;
            return true;
        });
        graph.addTaker(abs(helper, at.south(3)), taken -> {
            south[0] += tick[0] >= settled ? 1 : 0;
            return true;
        });
        helper.onEachTick(() -> {
            if (graph.feed(first, cargo) && tick[0] >= settled) {
                fed[0]++;
            }
            tick[0]++;
        });
        helper.runAfterDelay(settled + measured, () -> {
            helper.assertValueEqual(fed[0], measured * BeltTier.SWIFT.speed() / TransportLine.ITEM_SPACING, "the tier 2 belt took a package on every beat");
            helper.assertValueEqual(north[0], measured / beat, "the north belt ran full");
            helper.assertValueEqual(south[0], measured / beat, "the south belt ran full");
            helper.assertValueEqual(graph.buffered(abs(helper, at)), 0, "nothing waits in the splitter");
            helper.succeed();
        });
    }

    /** Counts the sides with the given link state. */
    private static int sides(BlockState state, GateLink link) {
        return (int) JunctionBlock.SIDES.values().stream().filter(side -> state.getValue(side) == link).count();
    }

    private static BlockState merger(Direction facing) {
        return ModBlocks.MERGER.get().defaultBlockState().setValue(MergerBlock.FACING, facing);
    }

    private static void mergerPorts(GameTestHelper helper) {
        BlockPos at = START.east(2);
        helper.setBlock(at, merger(Direction.EAST));
        helper.assertValueEqual(sides(helper.getBlockState(at), GateLink.NONE), 4, "alone no belt stands at any side");
        helper.setBlock(at.west(), belt(Direction.EAST, BeltShape.STRAIGHT));
        helper.assertValueEqual(sides(helper.getBlockState(at), GateLink.LINKED), 1, "a belt in links its side");
        helper.setBlock(at.north(), belt(Direction.SOUTH, BeltShape.STRAIGHT));
        helper.setBlock(at.south(), belt(Direction.NORTH, BeltShape.STRAIGHT));
        helper.setBlock(at.east(), belt(Direction.WEST, BeltShape.STRAIGHT));
        helper.assertValueEqual(sides(helper.getBlockState(at), GateLink.LINKED), 3, "the three belts running in link their sides");
        helper.assertValueEqual(sides(helper.getBlockState(at), GateLink.WRONG), 1, "the belt running into the output is set the wrong way");
        BeltLinks.Lookup lookup = BeltRoute.lookup(helper.getLevel());
        long merger = abs(helper, at);
        helper.assertValueEqual(BeltLinks.next(lookup, abs(helper, at.west()), lookup.beltAt(abs(helper, at.west()))), merger, "from behind");
        helper.assertValueEqual(BeltLinks.next(lookup, abs(helper, at.north()), lookup.beltAt(abs(helper, at.north()))), merger, "from the left");
        helper.assertValueEqual(BeltLinks.next(lookup, abs(helper, at.south()), lookup.beltAt(abs(helper, at.south()))), merger, "from the right");
        helper.assertValueEqual(BeltLinks.next(lookup, abs(helper, at.east()), lookup.beltAt(abs(helper, at.east()))), BeltGraph.NOWHERE, "from ahead");
        helper.setBlock(at.east(), belt(Direction.EAST, BeltShape.STRAIGHT));
        helper.assertValueEqual(BeltLinks.from(lookup, abs(helper, at.east()), lookup.beltAt(abs(helper, at.east()))), merger, "out ahead");
        helper.assertValueEqual(sides(helper.getBlockState(at), GateLink.LINKED), 4, "turned to lead out, it links too");
        helper.setBlock(at.north(), belt(Direction.NORTH, BeltShape.STRAIGHT));
        helper.assertValueEqual(BeltLinks.from(lookup, abs(helper, at.north()), lookup.beltAt(abs(helper, at.north()))), BeltGraph.NOWHERE, "not out of a side");
        for (BlockPos beside : List.of(at.west(), at.north(), at.south(), at.east())) {
            helper.setBlock(beside, Blocks.AIR);
        }
        helper.assertValueEqual(sides(helper.getBlockState(at), GateLink.NONE), 4, "without belts it is alone again");
        helper.succeed();
    }

    /**
     * Curves and ramps next to a splitter or merger only link if they actually lead into or out of it. Curves pointing
     * away are ignored, wrong directions are shown in red.
     */
    private static void curveBesideJunction(GameTestHelper helper) {
        BlockPos splitter = START.east(2);
        BlockPos merger = START.east(5);
        helper.setBlock(splitter, ModBlocks.SPLITTER.get().defaultBlockState().setValue(SplitterBlock.FACING, Direction.NORTH));
        helper.setBlock(merger, merger(Direction.EAST));
        for (BlockPos at : List.of(splitter, merger)) {
            BlockPos curve = at.south();
            helper.setBlock(curve, belt(Direction.SOUTH, BeltShape.STRAIGHT));
            helper.setBlock(curve.west(), belt(Direction.EAST, BeltShape.STRAIGHT));
            helper.assertValueEqual(helper.getBlockState(curve).getValue(BeltBlock.SHAPE), BeltShape.CURVE_RIGHT, "the belt bends away");
            helper.assertBlockProperty(at, JunctionBlock.SIDES.get(Direction.SOUTH), GateLink.NONE);
        }
        BlockPos into = splitter.north();
        helper.setBlock(into, belt(Direction.SOUTH, BeltShape.STRAIGHT));
        helper.setBlock(into.west(), belt(Direction.EAST, BeltShape.STRAIGHT));
        helper.assertValueEqual(helper.getBlockState(into).getValue(BeltBlock.SHAPE), BeltShape.CURVE_RIGHT, "the belt bends in");
        helper.assertBlockProperty(splitter, JunctionBlock.SIDES.get(Direction.NORTH), GateLink.WRONG);
        // ramps one block below: leading away from the input, into the input, into an output
        BlockPos below = splitter.south().below();
        helper.setBlock(splitter.south(), Blocks.AIR);
        helper.setBlock(splitter.south().west(), Blocks.AIR);
        helper.setBlock(below, belt(Direction.SOUTH, BeltShape.RAMP_DOWN));
        helper.assertBlockProperty(splitter, JunctionBlock.SIDES.get(Direction.SOUTH), GateLink.WRONG);
        helper.setBlock(below, belt(Direction.NORTH, BeltShape.RAMP_UP));
        helper.assertBlockProperty(splitter, JunctionBlock.SIDES.get(Direction.SOUTH), GateLink.LINKED);
        helper.setBlock(below, belt(Direction.EAST, BeltShape.RAMP_UP));
        helper.assertBlockProperty(splitter, JunctionBlock.SIDES.get(Direction.SOUTH), GateLink.NONE);
        helper.setBlock(splitter.east().below(), belt(Direction.WEST, BeltShape.RAMP_UP));
        helper.assertBlockProperty(splitter, JunctionBlock.SIDES.get(Direction.EAST), GateLink.WRONG);
        helper.succeed();
    }

    /**
     * Placing a merger on a belt or curve replaces it, keeps its direction and returns the belt. Not possible on ramps.
     */
    private static void mergerOntoBelt(GameTestHelper helper) {
        straight(helper, START, Direction.EAST, 5);
        BlockPos at = START.east(2);
        helper.setBlock(at.north(), belt(Direction.SOUTH, BeltShape.STRAIGHT));
        belts(helper).graph().putAt(abs(helper, at), BeltGraph.HALF_BLOCK, cargoId(helper));
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        helper.assertTrue(ModItems.MERGER.get().useOn(clickWith(helper, player, new ItemStack(ModItems.MERGER.get()), at)).consumesAction(), "on a join");
        helper.assertTrue(helper.getBlockState(at).is(ModBlocks.MERGER.get()), "the merger stands");
        helper.assertValueEqual(helper.getBlockState(at).getValue(MergerBlock.FACING), Direction.EAST, "it runs the belt's way");
        helper.assertValueEqual(player.getInventory().countItem(ModItems.SIMPLE_BELT.get()), 1, "the belt came back");
        BeltLinks.Lookup lookup = BeltRoute.lookup(helper.getLevel());
        helper.assertValueEqual(BeltLinks.next(lookup, abs(helper, at.north()), lookup.beltAt(abs(helper, at.north()))), abs(helper, at), "the side belt runs in");

        BlockPos curve = START.south(3).east();
        helper.setBlock(curve, belt(Direction.SOUTH, BeltShape.STRAIGHT));
        helper.setBlock(curve.west(), belt(Direction.EAST, BeltShape.STRAIGHT));
        helper.assertTrue(ModItems.MERGER.get().useOn(clickWith(helper, player, new ItemStack(ModItems.MERGER.get()), curve)).consumesAction(), "on a curve");
        helper.assertValueEqual(helper.getBlockState(curve).getValue(MergerBlock.FACING), Direction.SOUTH, "it runs the curve's way");

        BlockPos ramp = START.north(3).east();
        helper.setBlock(ramp.west(), belt(Direction.EAST, BeltShape.STRAIGHT));
        helper.setBlock(ramp, belt(Direction.EAST, BeltShape.RAMP_UP));
        helper.assertFalse(ModItems.MERGER.get().useOn(clickWith(helper, player, new ItemStack(ModItems.MERGER.get()), ramp)).consumesAction(), "no ramps");
        helper.assertTrue(helper.getBlockState(ramp).is(ModBlocks.SIMPLE_BELT.get()), "the ramp stays");
        helper.runAfterDelay(2 * TICKS_PER_BLOCK, () -> {
            helper.assertValueEqual(belts(helper).graph().buffered(abs(helper, at)), 0, "the cargo went on");
            helper.assertValueEqual(onOutput(helper, helper.absolutePos(at), Direction.EAST, cargoId(helper)), 1, "onto the belt ahead");
            helper.assertItemEntityNotPresent(Items.IRON_INGOT, at, 3);
            helper.succeed();
        });
    }

    private static void mergerDropsWhatItHolds(GameTestHelper helper) {
        BlockPos at = START.east();
        helper.setBlock(START, belt(Direction.EAST, BeltShape.STRAIGHT));
        helper.setBlock(at, merger(Direction.EAST));
        BeltGraph graph = belts(helper).graph();
        graph.addFeedPoint(abs(helper, START));
        graph.feed(abs(helper, START), cargoId(helper));
        helper.runAfterDelay(TICKS_PER_BLOCK + 2, () -> {
            helper.assertValueEqual(graph.buffered(abs(helper, at)), BeltGraph.MERGER_BUFFER, "held for want of an output");
            helper.setBlock(at, Blocks.AIR);
        });
        helper.runAfterDelay(TICKS_PER_BLOCK + 5, () -> {
            helper.assertItemEntityPresent(Items.IRON_INGOT, at, 2);
            helper.succeed();
        });
    }

    /** Four slots per output, stored as one filter id in the graph. */
    private static void filterScreen(GameTestHelper helper) {
        BlockPos at = START.east(2);
        helper.setBlock(at, splitter(ModBlocks.FILTER_SPLITTER.get(), Direction.EAST));
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        BlockPos splitter = helper.absolutePos(at);
        BeltManager manager = BeltManager.get(helper.getLevel());
        FilterSplitterMenu menu = new FilterSplitterMenu(1, player.getInventory(), splitter);
        helper.assertValueEqual(menu.slots.size(), 36, "no slots but the player's: the filters' slots are the window's");
        FilterSlotPayload.run(player, menu, 0, 0, Items.IRON_INGOT);
        FilterSlotPayload.run(player, menu, 2, -1, Items.WATER_BUCKET);
        ItemFilter iron = ItemFilter.of(Items.IRON_INGOT);
        ItemFilter bucket = ItemFilter.of(Items.WATER_BUCKET);
        var filters = BeltStore.of(manager).graph().filters(splitter.asLong());
        helper.assertValueEqual(filters.get(splitter.north().asLong()), manager.filters().idOf(iron), "left of east");
        helper.assertValueEqual(filters.get(splitter.south().asLong()), manager.filters().idOf(bucket),
                "a bucket filters buckets: no fluid rides on a belt");
        FilterSplitterMenu again = new FilterSplitterMenu(2, player.getInventory(), splitter);
        helper.assertValueEqual(again.shown(0), iron, "a new window shows the filter");
        helper.assertTrue(again.shown(1).isNone(), "the front has none");
        helper.assertValueEqual(again.shown(2), bucket, "and the bucket");
        FilterSlotPayload.run(player, again, 0, 2, Items.GOLD_INGOT);
        FilterSlotPayload.run(player, again, 0, 3, Items.GOLD_INGOT);
        FilterSlotPayload.run(player, again, 0, -1, Items.IRON_INGOT);
        int left = BeltStore.of(manager).graph().filters(splitter.asLong()).get(splitter.north().asLong());
        int gold = manager.items().idOf(ItemKey.of(Items.GOLD_INGOT));
        helper.assertTrue(manager.filters().passes(left, cargoId(helper)) && manager.filters().passes(left, gold),
                "left lets through the iron and the gold");
        helper.assertFalse(manager.filters().passes(left, manager.items().idOf(ItemKey.of(Items.STONE))), "and nothing else");
        FilterSplitterMenu third = new FilterSplitterMenu(3, player.getInventory(), splitter);
        ItemFilter both = new ItemFilter(List.of(Items.IRON_INGOT, Items.AIR, Items.GOLD_INGOT, Items.AIR));
        helper.assertValueEqual(third.shown(0), both, "the gold in the slot it was put into, an item already there not again");
        FilterSlotPayload.run(player, third, 0, 0, Items.AIR);
        helper.assertValueEqual(third.shown(0), new ItemFilter(List.of(Items.AIR, Items.AIR, Items.GOLD_INGOT, Items.AIR)), "the iron is out");
        helper.assertValueEqual(manager.filters().filter(BeltStore.of(manager).graph().filters(splitter.asLong()).get(splitter.north().asLong())),
                third.shown(0), "in the graph too");
        helper.assertFalse(third.setFilter(player, FilterSplitterMenu.OUTPUTS, both), "a filter it does not have is turned down");
        helper.assertFalse(third.setFilter(player, -1, both), "and one before the first");
        FilterSlotPayload.run(player, third, 0, 2, Items.AIR);
        helper.assertValueEqual(BeltStore.of(manager).graph().filters(splitter.asLong()).size(), 1, "an empty filter clears the output: the right one is left");
        FilterSlotPayload.run(player, third, 2, 0, Items.AIR);
        helper.assertValueEqual(BeltStore.of(manager).graph().filters(splitter.asLong()).size(), 0, "and then that one");
        helper.succeed();
    }

    private static BlockState belt(Direction facing, BeltShape shape) {
        return ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, facing).setValue(BeltBlock.SHAPE, shape);
    }

    private static void straight(GameTestHelper helper, BlockPos from, Direction facing, int length) {
        for (int step = 0; step < length; step++) {
            helper.setBlock(from.relative(facing, step), belt(facing, BeltShape.STRAIGHT));
        }
    }

    private static BeltStore belts(GameTestHelper helper) {
        return BeltStore.in(helper.getLevel());
    }

    private static int cargoId(GameTestHelper helper) {
        return BeltManager.get(helper.getLevel()).items().idOf(ItemKey.of(Items.IRON_INGOT));
    }

    private static long abs(GameTestHelper helper, BlockPos relative) {
        return helper.absolutePos(relative).asLong();
    }

    private static void carriesCargo(GameTestHelper helper) {
        straight(helper, START, Direction.EAST, 4);
        BeltGraph graph = belts(helper).graph();
        long first = abs(helper, START);
        List<Integer> taken = new ArrayList<>();
        graph.addFeedPoint(first);
        graph.addTaker(abs(helper, START.east(3)), taken::add);
        int cargo = cargoId(helper);
        helper.assertTrue(graph.feed(first, cargo), "the start takes cargo");
        // three blocks from the first to the last belt
        helper.runAfterDelay(2 * TICKS_PER_BLOCK, () -> helper.assertTrue(taken.isEmpty(), "still under way"));
        helper.runAfterDelay(4 * TICKS_PER_BLOCK + 4, () -> {
            helper.assertValueEqual(taken, List.of(cargo), "arrived at the end");
            helper.succeed();
        });
    }

    /** Entities on a belt settle within a few ticks and then move at belt speed. */
    private static void ride(GameTestHelper helper) {
        straight(helper, START, Direction.EAST, 7);
        ArmorStand rider = helper.spawn(EntityTypes.ARMOR_STAND, Vec3.atLowerCornerOf(START).add(0.5, BeltBlock.SURFACE, 0.5));
        int settle = 15;
        int measured = TICKS_PER_BLOCK * 3;
        double[] from = new double[1];
        helper.runAfterDelay(settle, () -> from[0] = rider.getX());
        helper.runAfterDelay(settle + measured, () -> {
            double way = rider.getX() - from[0];
            helper.assertTrue(Math.abs(way - 3) < 0.05, "three blocks in the ticks of three blocks, went " + way);
            helper.succeed();
        });
    }

    private static void curves(GameTestHelper helper) {
        BlockPos into = START.east();
        helper.setBlock(into, belt(Direction.SOUTH, BeltShape.STRAIGHT));
        helper.setBlock(START, belt(Direction.EAST, BeltShape.STRAIGHT));
        helper.assertValueEqual(helper.getBlockState(into).getValue(BeltBlock.SHAPE), BeltShape.CURVE_RIGHT, "a belt from the west bends it");
        helper.setBlock(into.north(), belt(Direction.SOUTH, BeltShape.STRAIGHT));
        helper.assertValueEqual(helper.getBlockState(into).getValue(BeltBlock.SHAPE), BeltShape.CURVE_RIGHT,
                "one from behind leaves the curve and ends at it");
        helper.setBlock(START, Blocks.AIR);
        helper.assertValueEqual(helper.getBlockState(into).getValue(BeltBlock.SHAPE), BeltShape.STRAIGHT, "without its side it goes straight through");
        helper.setBlock(START, belt(Direction.EAST, BeltShape.STRAIGHT));
        helper.assertValueEqual(helper.getBlockState(into).getValue(BeltBlock.SHAPE), BeltShape.STRAIGHT, "and stays so");
        helper.setBlock(into.north(), Blocks.AIR);
        helper.assertValueEqual(helper.getBlockState(into).getValue(BeltBlock.SHAPE), BeltShape.CURVE_RIGHT, "it bends again");
        helper.succeed();
    }

    /** Ramp ends depend on the neighbor: straight, curved towards a level belt or an opposite ramp, or open. */
    private static void rampBends(GameTestHelper helper) {
        BlockPos lower = START.east();
        BlockPos upper = lower.east().above();
        helper.setBlock(lower, belt(Direction.EAST, BeltShape.RAMP_UP));
        assertEnds(helper, lower, BeltEnd.CAP, BeltEnd.CAP, "a ramp alone bends within its block and wears caps");
        helper.setBlock(START, belt(Direction.EAST, BeltShape.STRAIGHT));
        helper.setBlock(upper, belt(Direction.EAST, BeltShape.STRAIGHT));
        assertEnds(helper, lower, BeltEnd.LEVEL, BeltEnd.LEVEL, "between level belts it shares its arcs with them");
        assertEnds(helper, START, BeltEnd.CAP, BeltEnd.UP, "the belt before it rises to it");
        assertEnds(helper, upper, BeltEnd.DOWN, BeltEnd.CAP, "the belt after it dips to it");
        helper.setBlock(upper, belt(Direction.EAST, BeltShape.RAMP_UP));
        assertEnds(helper, lower, BeltEnd.LEVEL, BeltEnd.PLAIN, "a ramp above takes the slope on");
        assertEnds(helper, upper, BeltEnd.PLAIN, BeltEnd.CAP, "and has it from the ramp below");
        helper.setBlock(upper, belt(Direction.EAST, BeltShape.RAMP_DOWN));
        assertEnds(helper, lower, BeltEnd.LEVEL, BeltEnd.CAP, "a ramp a block up that falls does not");
        helper.setBlock(upper, Blocks.AIR);
        helper.setBlock(lower.east(), belt(Direction.EAST, BeltShape.RAMP_DOWN));
        assertEnds(helper, lower, BeltEnd.LEVEL, BeltEnd.TURN, "over a hill the slope turns");
        assertEnds(helper, lower.east(), BeltEnd.TURN, BeltEnd.CAP, "the falling ramp as well");
        // two ramps down
        BlockPos top = START.south(2).above();
        helper.setBlock(top, belt(Direction.EAST, BeltShape.STRAIGHT));
        helper.setBlock(top.east().below(), belt(Direction.EAST, BeltShape.RAMP_DOWN));
        helper.setBlock(top.east(2).below(2), belt(Direction.EAST, BeltShape.RAMP_DOWN));
        assertEnds(helper, top, BeltEnd.CAP, BeltEnd.DOWN, "a level belt dips to a slope down");
        assertEnds(helper, top.east().below(), BeltEnd.LEVEL, BeltEnd.PLAIN, "a falling ramp hands the slope on");
        assertEnds(helper, top.east(2).below(2), BeltEnd.PLAIN, BeltEnd.CAP, "the one below ends it");
        helper.setBlock(top.east(2).below(3), Blocks.STONE);
        helper.setBlock(top.east(3).below(2), belt(Direction.NORTH, BeltShape.STRAIGHT));
        assertEnds(helper, top.east(2).below(2), BeltEnd.PLAIN, BeltEnd.LEVEL, "into a curve it shares its arc with the curve");
        helper.assertValueEqual(ModGameTests.ends(helper, helper.absolutePos(top.east(3).below(2))).back(), BeltEnd.UP, "which rises to it");
        helper.setBlock(top.east(3).below(2), belt(Direction.NORTH, BeltShape.STRAIGHT));
        helper.setBlock(top.east(3).below(2).south(), belt(Direction.NORTH, BeltShape.STRAIGHT));
        assertEnds(helper, top.east(2).below(2), BeltEnd.PLAIN, BeltEnd.LEVEL, "a belt behind the curve leaves it as it is");
        helper.setBlock(top.east(3).below(2), Blocks.AIR);
        helper.setBlock(top.east(3).below(2), belt(Direction.NORTH, BeltShape.STRAIGHT));
        assertEnds(helper, top.east(2).below(2), BeltEnd.PLAIN, BeltEnd.CAP, "a straight belt takes nothing from its side: the ramp ends there");
        helper.setBlock(top.east().below(), Blocks.AIR);
        assertEnds(helper, top.east(2).below(2), BeltEnd.CAP, BeltEnd.CAP, "alone again it is free at both ends");
        helper.succeed();
    }

    private static void assertEnds(GameTestHelper helper, BlockPos pos, BeltEnd back, BeltEnd front, String message) {
        BeltEnds ends = ModGameTests.ends(helper, helper.absolutePos(pos));
        helper.assertValueEqual(ends.back(), back, message + " (back)");
        helper.assertValueEqual(ends.front(), front, message + " (front)");
    }

    /** Free ends have caps, ends at a cargo port do not. */
    private static void caps(GameTestHelper helper) {
        helper.setBlock(START, belt(Direction.EAST, BeltShape.STRAIGHT));
        assertEnds(helper, START, BeltEnd.CAP, BeltEnd.CAP, "a belt alone");
        straight(helper, START, Direction.EAST, 3);
        assertEnds(helper, START, BeltEnd.CAP, BeltEnd.PLAIN, "the line's first belt");
        assertEnds(helper, START.east(), BeltEnd.PLAIN, BeltEnd.PLAIN, "a belt within the line");
        assertEnds(helper, START.east(2), BeltEnd.PLAIN, BeltEnd.CAP, "the line's last belt");
        helper.setBlock(START, helper.getBlockState(START).setValue(BeltBlock.PORT, CargoPortSide.WEST));
        assertEnds(helper, START, BeltEnd.PLAIN, BeltEnd.PLAIN, "a port behind, in the belt's block");
        helper.setBlock(START, belt(Direction.EAST, BeltShape.STRAIGHT));
        assertEnds(helper, START, BeltEnd.CAP, BeltEnd.PLAIN, "the port went");
        helper.setBlock(START.east(2), helper.getBlockState(START.east(2)).setValue(BeltBlock.PORT, CargoPortSide.EAST));
        assertEnds(helper, START.east(2), BeltEnd.PLAIN, BeltEnd.PLAIN, "a port ahead");
        helper.setBlock(START.east(2), belt(Direction.EAST, BeltShape.STRAIGHT));
        // a belt across the end is connected, one from the side forms a curve
        helper.setBlock(START.east(3), belt(Direction.SOUTH, BeltShape.STRAIGHT));
        assertEnds(helper, START.east(2), BeltEnd.PLAIN, BeltEnd.PLAIN, "a belt across the end takes from it");
        helper.assertValueEqual(helper.getBlockState(START.east(3)).getValue(BeltBlock.SHAPE), BeltShape.CURVE_RIGHT, "the belt across is a curve");
        assertEnds(helper, START.east(3), BeltEnd.PLAIN, BeltEnd.CAP, "a curve at the line's end");
        helper.setBlock(START.east(2).below(), Blocks.AIR);
        helper.setBlock(START.east(3), belt(Direction.EAST, BeltShape.RAMP_UP));
        assertEnds(helper, START.east(3), BeltEnd.LEVEL, BeltEnd.CAP, "a ramp's free end wears caps a block up");
        assertEnds(helper, START.east(2), BeltEnd.PLAIN, BeltEnd.UP, "and the belt before it none at its front");
        helper.succeed();
    }

    /**
     * Belts do not accept cargo from the side unless they are a curve. Existing curves stay as they are when other
     * belts are added.
     */
    private static void sideTakesNothing(GameTestHelper helper) {
        straight(helper, START, Direction.EAST, 5);
        BlockPos at = START.east(2);
        helper.setBlock(at.north(), belt(Direction.SOUTH, BeltShape.STRAIGHT));
        assertShape(helper, at, BeltShape.STRAIGHT, "a line stays straight");
        assertEnds(helper, at.north(), BeltEnd.CAP, BeltEnd.CAP, "the belt at its side ends there");
        helper.setBlock(at.south().below(), belt(Direction.NORTH, BeltShape.RAMP_UP));
        assertShape(helper, at, BeltShape.STRAIGHT, "a ramp coming up at its side does not bend it");
        helper.setBlock(at.south().below(), Blocks.AIR);
        // a single belt turns towards the first belt leading into it
        BlockPos alone = START.south(3).east(2);
        helper.setBlock(alone, belt(Direction.EAST, BeltShape.STRAIGHT));
        helper.setBlock(alone.north(), belt(Direction.SOUTH, BeltShape.STRAIGHT));
        assertShape(helper, alone, BeltShape.CURVE_LEFT, "a belt alone turns to the left one");
        helper.setBlock(alone.south(), belt(Direction.NORTH, BeltShape.STRAIGHT));
        assertShape(helper, alone, BeltShape.CURVE_LEFT, "a second side leaves the curve");
        assertEnds(helper, alone.south(), BeltEnd.CAP, BeltEnd.CAP, "and ends at it");
        helper.setBlock(alone.west(), belt(Direction.EAST, BeltShape.STRAIGHT));
        assertShape(helper, alone, BeltShape.CURVE_LEFT, "so does a belt behind");
        // cargo stays on belts that end at a side
        BeltGraph graph = belts(helper).graph();
        long side = abs(helper, at.north());
        long second = abs(helper, alone.south());
        graph.putAt(side, TransportLine.UNITS_PER_BLOCK, cargoId(helper));
        graph.putAt(second, TransportLine.UNITS_PER_BLOCK, cargoId(helper));
        helper.runAfterDelay(TICKS_PER_BLOCK * 2, () -> {
            helper.assertValueEqual(graph.cargoOn(side).length, 1, "the package at the line's side stays on its belt");
            helper.assertValueEqual(graph.cargoOn(second).length, 1, "the package at the curve's other side stays on its belt");
            helper.assertValueEqual(graph.cargoOn(abs(helper, at)).length, 0, "the line got nothing");
            // now the curve is fed from behind
            helper.setBlock(alone.north(), Blocks.AIR);
            assertShape(helper, alone, BeltShape.STRAIGHT, "without its side the curve is straight");
            assertEnds(helper, alone.west(), BeltEnd.CAP, BeltEnd.PLAIN, "and the belt behind runs into it");
            helper.succeed();
        });
    }

    private static void assertShape(GameTestHelper helper, BlockPos pos, BeltShape shape, String message) {
        helper.assertValueEqual(helper.getBlockState(pos).getValue(BeltBlock.SHAPE), shape, message);
    }

    private static void ramps(GameTestHelper helper) {
        BeltStore belts = belts(helper);
        helper.setBlock(START, belt(Direction.EAST, BeltShape.STRAIGHT));
        helper.setBlock(START.east(), belt(Direction.EAST, BeltShape.RAMP_UP));
        helper.setBlock(START.east(2).above(), belt(Direction.EAST, BeltShape.STRAIGHT));
        helper.setBlock(START.east(3), belt(Direction.EAST, BeltShape.RAMP_DOWN));
        helper.setBlock(START.east(4), belt(Direction.EAST, BeltShape.STRAIGHT));
        BeltLinks.Lookup lookup = belts::beltAt;
        long[] route = {abs(helper, START), abs(helper, START.east()), abs(helper, START.east(2).above()), abs(helper, START.east(3)),
                abs(helper, START.east(4))};
        for (int i = 0; i + 1 < route.length; i++) {
            helper.assertValueEqual(BeltLinks.next(lookup, route[i], lookup.beltAt(route[i])), route[i + 1], "link " + i);
        }
        helper.succeed();
    }

    /** A ramp placed above another one must not break the lower line. */
    private static void routeKeepsLines(GameTestHelper helper) {
        BlockPos lower = START.above();
        helper.setBlock(lower, belt(Direction.EAST, BeltShape.STRAIGHT));
        helper.setBlock(lower.east().below(), belt(Direction.EAST, BeltShape.RAMP_DOWN));
        helper.setBlock(lower.east(2).below(), belt(Direction.EAST, BeltShape.STRAIGHT));
        BlockPos ahead = helper.absolutePos(lower.east());
        BeltRoute.Route level = BeltRoute.plan(helper.getLevel(), new BeltRoute.Anchor(ahead, Optional.empty()),
                new BeltRoute.Anchor(ahead.south(2), Optional.empty()), Direction.SOUTH);
        helper.assertFalse(level.placeable(), "a belt ahead of the one falling down the ramp would cut the ramp off");
        helper.assertFalse(level.steps().getFirst().free(), "the preview shows the block that cuts it off");
        BlockPos over = helper.absolutePos(lower.above());
        BeltRoute.Route ramp = BeltRoute.plan(helper.getLevel(), new BeltRoute.Anchor(over, Optional.of(Direction.EAST)),
                new BeltRoute.Anchor(ahead, Optional.empty()), Direction.EAST);
        helper.assertTrue(ramp.placeable(), "a falling ramp over the one below leaves it its way");
        BlockPos end = helper.absolutePos(lower.east(2).below());
        BeltRoute.Route on = BeltRoute.plan(helper.getLevel(), BeltRoute.start(helper.getLevel(), end, Direction.UP),
                new BeltRoute.Anchor(end.east(2), Optional.empty()), Direction.EAST);
        helper.assertTrue(on.placeable(), "a belt with an open end may still be continued");
        helper.succeed();
    }

    private static void stackedRamps(GameTestHelper helper) {
        BlockPos lower = START.above();
        helper.setBlock(lower, belt(Direction.EAST, BeltShape.STRAIGHT));
        helper.setBlock(lower.east().below(), belt(Direction.EAST, BeltShape.RAMP_DOWN));
        helper.setBlock(lower.east(2).below(), belt(Direction.EAST, BeltShape.STRAIGHT));
        helper.setBlock(lower.east(3).below(), belt(Direction.EAST, BeltShape.STRAIGHT));
        BlockPos upper = lower.above();
        helper.setBlock(upper, belt(Direction.EAST, BeltShape.STRAIGHT));
        helper.setBlock(upper.east().below(), belt(Direction.EAST, BeltShape.RAMP_DOWN));
        helper.setBlock(upper.east(2).below(), belt(Direction.EAST, BeltShape.STRAIGHT));
        BeltStore belts = belts(helper);
        BeltLinks.Lookup lookup = belts::beltAt;
        long[] lowerRoute = {abs(helper, lower), abs(helper, lower.east().below()), abs(helper, lower.east(2).below()),
                abs(helper, lower.east(3).below())};
        for (int i = 0; i + 1 < lowerRoute.length; i++) {
            helper.assertValueEqual(BeltLinks.next(lookup, lowerRoute[i], lookup.beltAt(lowerRoute[i])), lowerRoute[i + 1], "lower link " + i);
        }
        long upperStart = abs(helper, upper);
        helper.assertValueEqual(BeltLinks.next(lookup, upperStart, lookup.beltAt(upperStart)), abs(helper, upper.east().below()), "upper link");
        helper.assertValueEqual(BeltLinks.front(lookup, lowerRoute[0], lookup.beltAt(lowerRoute[0])), BeltEnd.DOWN,
                "the lower level belt dips to its ramp, no cap");
        BeltGraph graph = belts.graph();
        graph.putAt(lowerRoute[0], TransportLine.UNITS_PER_BLOCK / 2, cargoId(helper));
        helper.succeedWhen(() -> helper.assertValueEqual(graph.cargoOn(lowerRoute[3]).length, 1, "the package came down the lower ramp"));
    }

    /**
     * Ramps are longer than a block ({@code BeltLinks.RAMP_LENGTH}). Packages keep their spacing and need more time for
     * a hill.
     */
    private static void rampCountsItsSlope(GameTestHelper helper) {
        helper.setBlock(START, belt(Direction.EAST, BeltShape.STRAIGHT));
        helper.setBlock(START.east(), belt(Direction.EAST, BeltShape.RAMP_UP));
        helper.setBlock(START.east(2).above(), belt(Direction.EAST, BeltShape.STRAIGHT));
        helper.setBlock(START.east(3), belt(Direction.EAST, BeltShape.RAMP_DOWN));
        helper.setBlock(START.east(4), belt(Direction.EAST, BeltShape.STRAIGHT));
        helper.setBlock(START.east(5), belt(Direction.EAST, BeltShape.STRAIGHT));
        BeltGraph graph = belts(helper).graph();
        long[] route = {abs(helper, START), abs(helper, START.east()), abs(helper, START.east(2).above()), abs(helper, START.east(3)),
                abs(helper, START.east(4)), abs(helper, START.east(5))};
        int block = TransportLine.UNITS_PER_BLOCK;
        // end of each block along the route
        int[] ends = {block, block + BeltLinks.RAMP_LENGTH, 2 * block + BeltLinks.RAMP_LENGTH, 2 * block + 2 * BeltLinks.RAMP_LENGTH,
                3 * block + 2 * BeltLinks.RAMP_LENGTH, 4 * block + 2 * BeltLinks.RAMP_LENGTH};
        graph.putAt(route[0], block, cargoId(helper));
        helper.runAfterDelay(TICKS_PER_BLOCK, () -> graph.putAt(route[0], block, cargoId(helper)));
        // with normal block lengths the first package would already be past the hill
        int byBlocks = 4 * TICKS_PER_BLOCK + 2;
        helper.runAfterDelay(byBlocks, () -> {
            helper.assertValueEqual(graph.cargoOn(route[3]).length, 1, "the first is still on the falling ramp");
            List<Integer> places = new ArrayList<>();
            graph.forEachCargo((pos, distance, cargo) -> {
                for (int cell = 0; cell < route.length; cell++) {
                    if (route[cell] == pos) {
                        places.add(ends[cell] - distance);
                    }
                }
            });
            helper.assertValueEqual(places.size(), 2, "both ride");
            // up to one step off, because it was fed between two ticks
            helper.assertTrue(Math.abs(Math.abs(places.get(0) - places.get(1)) - TransportLine.ITEM_SPACING) <= BeltTier.SIMPLE.speed(),
                    "a spacing apart along the way, one on a slope: " + places);
        });
        helper.runAfterDelay((2 * block + 2 * BeltLinks.RAMP_LENGTH) / BeltTier.SIMPLE.speed() + 2, () -> {
            helper.assertValueEqual(graph.cargoOn(route[4]).length, 1, "the first is past the hill");
            helper.succeed();
        });
    }

    /** Curves are shorter than a block ({@code BeltLinks.CURVE_LENGTH}), about three quarters. */
    private static void curveCountsItsMiddleLine(GameTestHelper helper) {
        BlockPos curve = START.east();
        helper.setBlock(curve, belt(Direction.SOUTH, BeltShape.STRAIGHT));
        helper.setBlock(START, belt(Direction.EAST, BeltShape.STRAIGHT));
        helper.setBlock(curve.south(), belt(Direction.SOUTH, BeltShape.STRAIGHT));
        helper.setBlock(curve.south(2), belt(Direction.SOUTH, BeltShape.STRAIGHT));
        helper.assertValueEqual(helper.getBlockState(curve).getValue(BeltBlock.SHAPE), BeltShape.CURVE_RIGHT, "the belt bends");
        BeltGraph graph = belts(helper).graph();
        long[] route = {abs(helper, START), abs(helper, curve), abs(helper, curve.south())};
        int block = TransportLine.UNITS_PER_BLOCK;
        graph.putAt(route[0], block, cargoId(helper));
        int through = (block + BeltLinks.CURVE_LENGTH) / BeltTier.SIMPLE.speed();
        helper.runAfterDelay(through - 2, () -> helper.assertValueEqual(graph.cargoOn(route[1]).length, 1, "still in the curve"));
        // with a normal block length it would still be on the curve
        helper.runAfterDelay(through + 2, () -> {
            helper.assertValueEqual(graph.cargoOn(route[2]).length, 1, "through the curve in three quarters of a block's time");
            helper.succeed();
        });
    }

    /** Breaking the first belt while {@code TestStructures.loadBelt} fills it used to cause a stack overflow. */
    private static void loadingSurvivesBrokenStart(GameTestHelper helper) {
        straight(helper, START, Direction.EAST, 3);
        TestStructures.loadBelt(helper.getLevel(), helper.absolutePos(START), 4);
        helper.runAfterDelay(2, () -> helper.setBlock(START, Blocks.AIR));
        helper.runAfterDelay(TICKS_PER_BLOCK * 2, helper::succeed);
    }

    private static void breakDropsCargo(GameTestHelper helper) {
        straight(helper, START, Direction.EAST, 2);
        BeltGraph graph = belts(helper).graph();
        graph.addFeedPoint(abs(helper, START));
        graph.feed(abs(helper, START), cargoId(helper));
        helper.runAfterDelay(TICKS_PER_BLOCK + 2, () -> helper.setBlock(START.east(), Blocks.AIR));
        helper.runAfterDelay(TICKS_PER_BLOCK + 5, () -> {
            helper.assertItemEntityPresent(Items.IRON_INGOT, START.east(), 2);
            helper.succeed();
        });
    }

    private static void route(GameTestHelper helper) {
        BlockPos start = helper.absolutePos(START);
        BeltRoute.Route route = BeltRoute.plan(helper.getLevel(), new BeltRoute.Anchor(start, Optional.empty()),
                new BeltRoute.Anchor(start.east(4).above().south(2), Optional.empty()), Direction.NORTH);
        helper.assertTrue(route.placeable(), "free ground");
        helper.assertValueEqual(route.steps().size(), 7, "steps");
        helper.assertValueEqual(route.steps().getFirst().shape(), BeltShape.RAMP_UP, "climbs first");
        helper.assertValueEqual(route.steps().get(4).shape(), BeltShape.CURVE_RIGHT, "turns south");
        helper.assertValueEqual(route.steps().getLast().pos(), start.east(4).above().south(2), "ends at the click");
        helper.succeed();
    }

    private static void blockedRoute(GameTestHelper helper) {
        for (int y = 0; y <= BeltRoute.HOP; y++) {
            helper.setBlock(START.east(2).above(y), Blocks.STONE);
        }
        BlockPos start = helper.absolutePos(START);
        BeltRoute.Route route = BeltRoute.plan(helper.getLevel(), new BeltRoute.Anchor(start, Optional.empty()),
                new BeltRoute.Anchor(start.east(4), Optional.empty()), Direction.NORTH);
        helper.assertFalse(route.placeable(), "the stone is in the way");
        helper.assertFalse(route.steps().get(2).free(), "that step shows it");
        helper.succeed();
    }

    /** Routes go over water and lava or are blocked by them. Clicking water targets its surface. */
    private static void fluidRoute(GameTestHelper helper) {
        helper.setBlock(START.east(2), Blocks.WATER);
        helper.setBlock(START.east(3), Blocks.LAVA);
        BeltRoute.Route over = routeEast(helper, 5);
        helper.assertTrue(over.placeable(), "the route hops over the fluids: " + over.steps());
        assertStep(helper, over.steps().get(2), START.east(2).above(), BeltShape.STRAIGHT, "over the water");
        assertStep(helper, over.steps().get(3), START.east(3).above(), BeltShape.STRAIGHT, "over the lava");
        BeltRoute.Route route = routeEast(helper, 3);
        helper.assertFalse(route.placeable(), "ending in the lava");
        helper.assertFalse(route.steps().getLast().free(), "the last step shows it");
        BlockPos water = helper.absolutePos(START.east(2));
        helper.assertValueEqual(BeltRoute.end(helper.getLevel(), water, Direction.UP).pos(), water.above(), "a click on the water ends above it");
        helper.assertFalse(BeltRoute.freeFor(Blocks.WATER.defaultBlockState()), "water is no room");
        helper.assertTrue(BeltRoute.freeFor(Blocks.AIR.defaultBlockState()), "air is");
        helper.succeed();
    }

    /** The limit is 16 blocks. Longer routes are still calculated to show which part is too far. */
    private static void longestRoute(GameTestHelper helper) {
        helper.assertValueEqual(BeltRoute.MAX_LENGTH, 16, "the longest route");
        BeltRoute.Route sixteen = routeEast(helper, BeltRoute.MAX_LENGTH - 1);
        helper.assertTrue(sixteen.complete() && !sixteen.tooLong(), "sixteen blocks are not too long");
        BeltRoute.Route seventeen = routeEast(helper, BeltRoute.MAX_LENGTH);
        helper.assertTrue(seventeen.complete() && seventeen.tooLong(), "seventeen are worked out and too long");
        helper.assertValueEqual(seventeen.steps().size(), 17, "all of them");
        helper.assertValueEqual(seventeen.length(), "17", "its length for the message");
        helper.assertFalse(seventeen.placeable(), "so they are not laid");
        BeltRoute.Route far = routeEast(helper, BeltRoute.SHOWN_LENGTH + 10);
        helper.assertTrue(!far.complete() && far.tooLong() && far.length().endsWith("+"), "one too far to work out says more");
        helper.succeed();
    }

    /** Three belts running south, {@code x} blocks east of START. */
    private static void crossingLine(GameTestHelper helper, int x) {
        for (int z = -1; z <= 1; z++) {
            helper.setBlock(START.east(x).south(z), belt(Direction.SOUTH, BeltShape.STRAIGHT));
        }
    }

    private static BeltRoute.Route routeEast(GameTestHelper helper, int length) {
        BlockPos start = helper.absolutePos(START);
        return BeltRoute.plan(helper.getLevel(), new BeltRoute.Anchor(start, Optional.empty()),
                new BeltRoute.Anchor(start.east(length), Optional.empty()), Direction.NORTH);
    }

    private static void assertStep(GameTestHelper helper, BeltRoute.Step step, BlockPos relative, BeltShape shape, String message) {
        helper.assertValueEqual(step.pos(), helper.absolutePos(relative), message + ": where");
        helper.assertValueEqual(step.shape(), shape, message + ": shape");
    }

    /** A route crossing a belt goes over it with a ramp on each side. */
    private static void routeBridgesABelt(GameTestHelper helper) {
        crossingLine(helper, 2);
        BeltRoute.Route route = routeEast(helper, 4);
        helper.assertTrue(route.placeable(), "the bridge can be laid");
        List<BeltRoute.Step> steps = route.steps();
        helper.assertValueEqual(steps.size(), 5, "steps");
        assertStep(helper, steps.get(1), START.east(), BeltShape.RAMP_UP, "up before the belt");
        assertStep(helper, steps.get(2), START.east(2).above(), BeltShape.STRAIGHT, "over it");
        assertStep(helper, steps.get(3), START.east(3), BeltShape.RAMP_DOWN, "down after it");
        assertStep(helper, steps.get(4), START.east(4), BeltShape.STRAIGHT, "on at the end");
        for (BeltRoute.Step step : steps) {
            helper.setBlock(ModGameTests.relative(helper, step.pos()), belt(step.facing(), step.shape()));
        }
        BeltLinks.Lookup lookup = belts(helper)::beltAt;
        for (int i = 0; i + 1 < steps.size(); i++) {
            long from = steps.get(i).pos().asLong();
            helper.assertValueEqual(BeltLinks.next(lookup, from, lookup.beltAt(from)), steps.get(i + 1).pos().asLong(), "bridge link " + i);
        }
        long under = abs(helper, START.east(2));
        helper.assertValueEqual(BeltLinks.next(lookup, under, lookup.beltAt(under)), abs(helper, START.east(2).south()),
                "the line under the bridge runs on");
        helper.succeed();
    }

    private static void routeBridgesBeltsSideBySide(GameTestHelper helper) {
        crossingLine(helper, 2);
        crossingLine(helper, 3);
        BeltRoute.Route route = routeEast(helper, 5);
        helper.assertTrue(route.placeable(), "the bridge can be laid");
        List<BeltRoute.Step> steps = route.steps();
        assertStep(helper, steps.get(1), START.east(), BeltShape.RAMP_UP, "up before the belts");
        assertStep(helper, steps.get(2), START.east(2).above(), BeltShape.STRAIGHT, "over the first");
        assertStep(helper, steps.get(3), START.east(3).above(), BeltShape.STRAIGHT, "over the second");
        assertStep(helper, steps.get(4), START.east(4), BeltShape.RAMP_DOWN, "down after them");
        helper.succeed();
    }

    /** If there is no space for the whole bridge, the route is blocked by the belt instead. */
    private static void routeOffersNoHalfBridge(GameTestHelper helper) {
        crossingLine(helper, 2);
        BeltRoute.Route tooShort = routeEast(helper, 2);
        helper.assertFalse(tooShort.placeable(), "ending on the belt");
        for (int y = 1; y <= BeltRoute.HOP; y++) {
            helper.setBlock(START.east(2).above(y), Blocks.STONE);
        }
        BeltRoute.Route route = routeEast(helper, 4);
        helper.assertFalse(route.placeable(), "the stone stands where the bridge would");
        assertStep(helper, route.steps().get(2), START.east(2), BeltShape.STRAIGHT, "the route shows the belt in its way");
        helper.assertFalse(route.steps().get(2).free(), "blocked there");
        helper.assertValueEqual(route.steps().get(1).shape(), BeltShape.STRAIGHT, "no ramp up to half a bridge");
        helper.succeed();
    }

    /** Places the route and checks that all belts are connected. */
    private static void assertLinked(GameTestHelper helper, BeltRoute.Route route) {
        List<BeltRoute.Step> steps = route.steps();
        for (BeltRoute.Step step : steps) {
            helper.setBlock(ModGameTests.relative(helper, step.pos()), belt(step.facing(), step.shape()));
        }
        BeltLinks.Lookup lookup = belts(helper)::beltAt;
        for (int i = 0; i + 1 < steps.size(); i++) {
            long from = steps.get(i).pos().asLong();
            helper.assertValueEqual(BeltLinks.next(lookup, from, lookup.beltAt(from)), steps.get(i + 1).pos().asLong(),
                    "link " + i + " of " + steps);
        }
    }

    private static BeltRoute.Route routeTo(GameTestHelper helper, BlockPos from, BlockPos to) {
        return BeltRoute.plan(helper.getLevel(), new BeltRoute.Anchor(helper.absolutePos(from), Optional.empty()),
                new BeltRoute.Anchor(helper.absolutePos(to), Optional.empty()), Direction.NORTH);
    }

    private static void routeHopsOverABlock(GameTestHelper helper) {
        helper.setBlock(START.east(2), Blocks.STONE);
        BeltRoute.Route route = routeEast(helper, 4);
        helper.assertTrue(route.placeable(), "the hop can be laid: " + route.steps());
        assertStep(helper, route.steps().get(1), START.east(), BeltShape.RAMP_UP, "up before the stone");
        assertStep(helper, route.steps().get(2), START.east(2).above(), BeltShape.STRAIGHT, "over it");
        assertStep(helper, route.steps().get(3), START.east(3), BeltShape.RAMP_DOWN, "down after it");
        assertLinked(helper, route);
        helper.succeed();
    }

    private static void routeComesDownOffALedge(GameTestHelper helper) {
        for (int x = 0; x <= 2; x++) {
            helper.setBlock(START.east(x), Blocks.STONE);
        }
        BeltRoute.Route route = routeTo(helper, START.above(), START.east(5));
        helper.assertTrue(route.placeable(), "off the ledge: " + route.steps());
        for (int i = 0; i <= 2; i++) {
            helper.assertValueEqual(route.steps().get(i).pos().getY(), helper.absolutePos(START.above()).getY(), "on the ledge " + i);
        }
        assertStep(helper, route.steps().getLast(), START.east(5), BeltShape.RAMP_DOWN, "down at the end");
        assertLinked(helper, route);
        helper.succeed();
    }

    private static void routeClimbsPastAnOverhang(GameTestHelper helper) {
        helper.setBlock(START.east().above(), Blocks.STONE);
        BeltRoute.Route route = routeTo(helper, START, START.east(4).above());
        helper.assertTrue(route.placeable(), "past the overhang: " + route.steps());
        assertStep(helper, route.steps().get(0), START, BeltShape.STRAIGHT, "level under the overhang");
        assertStep(helper, route.steps().get(1), START.east(), BeltShape.RAMP_UP, "up past it");
        assertLinked(helper, route);
        helper.succeed();
    }

    private static void routeStaysUpOverABelt(GameTestHelper helper) {
        crossingLine(helper, 2);
        BeltRoute.Route route = routeTo(helper, START.above(), START.east(4));
        helper.assertTrue(route.placeable(), "over the belt and down: " + route.steps());
        assertStep(helper, route.steps().get(2), START.east(2).above(), BeltShape.STRAIGHT, "over the belt");
        long under = abs(helper, START.east(2));
        assertLinked(helper, route);
        BeltLinks.Lookup lookup = belts(helper)::beltAt;
        helper.assertValueEqual(BeltLinks.next(lookup, under, lookup.beltAt(under)), abs(helper, START.east(2).south()),
                "the line below runs on");
        helper.succeed();
    }

    /** Climbs three blocks around a corner. The curve itself is level. */
    private static void routeClimbsRoundACurve(GameTestHelper helper) {
        BeltRoute.Route route = routeTo(helper, START, START.east(3).south(3).above(3));
        helper.assertTrue(route.placeable(), "round the corner: " + route.steps());
        helper.assertTrue(route.steps().stream().filter(step -> step.shape().isCurve()).count() == 1, "one curve");
        assertLinked(helper, route);
        helper.succeed();
    }

    /** The curve takes up one block of the climb. */
    private static void routeClimbsOnFromABeltEnd(GameTestHelper helper) {
        helper.setBlock(START, belt(Direction.EAST, BeltShape.STRAIGHT));
        BeltRoute.Anchor start = BeltRoute.start(helper.getLevel(), helper.absolutePos(START), Direction.UP);
        helper.assertValueEqual(start.pos(), helper.absolutePos(START.east()), "goes on ahead of the belt");
        BlockPos high = helper.absolutePos(START.east().south(4).above(3));
        BeltRoute.Route route = BeltRoute.plan(helper.getLevel(), start, new BeltRoute.Anchor(high, Optional.empty()), Direction.SOUTH);
        helper.assertTrue(route.placeable(), "three up on the four blocks after the turn: " + route.steps());
        helper.assertValueEqual(route.steps().getFirst().shape(), BeltShape.CURVE_RIGHT, "turns where the belt ended");
        assertLinked(helper, route);
        BeltRoute.Route steep = BeltRoute.plan(helper.getLevel(), start, new BeltRoute.Anchor(high.above(), Optional.empty()), Direction.SOUTH);
        helper.assertTrue(steep.tooSteep(), "four up is one too many");
        helper.succeed();
    }

    /** The message has to be "too steep", not "too long". */
    private static void routeTooSteep(GameTestHelper helper) {
        BeltRoute.Route steep = routeTo(helper, START, START.east(2).above(3));
        helper.assertFalse(steep.placeable(), "three up on two across");
        helper.assertTrue(steep.tooSteep() && !steep.tooLong(), "too steep, not too long");
        BeltRoute.Route straightUp = routeTo(helper, START, START.above(2));
        helper.assertTrue(straightUp.tooSteep() && !straightUp.placeable(), "straight up is a lift's job");
        BeltRoute.Route fits = routeTo(helper, START, START.east(3).above(3));
        helper.assertTrue(fits.placeable() && !fits.tooSteep(), "three up on three across fits");
        helper.succeed();
    }

    private static void routeTooLongShowsItsBridge(GameTestHelper helper) {
        crossingLine(helper, 2);
        BeltRoute.Route route = routeEast(helper, BeltRoute.MAX_LENGTH + 1);
        helper.assertTrue(route.tooLong(), "too long");
        assertStep(helper, route.steps().get(2), START.east(2).above(), BeltShape.STRAIGHT, "over the belt");
        helper.assertTrue(route.steps().subList(0, 5).stream().allMatch(BeltRoute.Step::free), "the bridge is free");
        helper.succeed();
    }

    private static void routeTakesTheFreeL(GameTestHelper helper) {
        helper.setBlock(START.east(2), Blocks.STONE);
        BlockPos start = helper.absolutePos(START);
        BeltRoute.Route route = BeltRoute.plan(helper.getLevel(), new BeltRoute.Anchor(start, Optional.empty()),
                new BeltRoute.Anchor(start.east(4).south(2), Optional.empty()), Direction.NORTH);
        helper.assertTrue(route.placeable(), "around the stone");
        helper.assertValueEqual(route.bend(), Direction.Axis.Z, "south first");
        helper.succeed();
    }

    /**
     * The preferred direction is used if it is free, a forced one always. Without a preference, the longer axis goes
     * first.
     */
    private static void routeFollowsTheBend(GameTestHelper helper) {
        BlockPos start = helper.absolutePos(START);
        BeltRoute.Anchor from = new BeltRoute.Anchor(start, Optional.empty());
        BeltRoute.Anchor to = new BeltRoute.Anchor(start.east(4).south(2), Optional.empty());
        helper.assertValueEqual(BeltRoute.plan(helper.getLevel(), from, to, Direction.NORTH).bend(), Direction.Axis.X, "longer axis");
        helper.assertValueEqual(BeltRoute.plan(helper.getLevel(), from, to, Direction.NORTH, BeltRoute.Bend.Z).bend(), Direction.Axis.Z, "wished");
        for (int y = 0; y <= BeltRoute.HOP; y++) {
            helper.setBlock(START.south().above(y), Blocks.STONE);
        }
        helper.assertValueEqual(BeltRoute.plan(helper.getLevel(), from, to, Direction.NORTH, BeltRoute.Bend.Z).bend(), Direction.Axis.X,
                "a wish gives way to a free L");
        BeltRoute.Route forced = BeltRoute.plan(helper.getLevel(), from, to, Direction.NORTH, BeltRoute.Bend.FORCED_Z);
        helper.assertValueEqual(forced.bend(), Direction.Axis.Z, "forced");
        helper.assertFalse(forced.placeable(), "forced into the stone");
        helper.succeed();
    }

    private static void routeSnapsOntoBeltEnds(GameTestHelper helper) {
        helper.setBlock(START, belt(Direction.EAST, BeltShape.STRAIGHT));
        BlockPos head = helper.absolutePos(START);
        BeltRoute.Anchor start = BeltRoute.start(helper.getLevel(), head.east(), Direction.UP);
        helper.assertValueEqual(start.pos(), head.east(), "start ahead of the belt");
        helper.assertValueEqual(start.direction(), Optional.of(Direction.EAST), "goes on the belt's way");

        BlockPos tail = helper.absolutePos(START.south(3).east(4));
        helper.setBlock(START.south(3).east(4), belt(Direction.EAST, BeltShape.STRAIGHT));
        BeltRoute.Anchor beside = BeltRoute.end(helper.getLevel(), tail.west(), Direction.UP);
        helper.assertValueEqual(beside.direction(), Optional.of(Direction.EAST), "next to the back");
        BeltRoute.Anchor onTop = BeltRoute.end(helper.getLevel(), tail, Direction.UP);
        helper.assertValueEqual(onTop.pos(), tail.west(), "on top: the block behind");
        helper.assertValueEqual(onTop.direction(), Optional.of(Direction.EAST), "on top: into the back");
        BeltRoute.Route route = BeltRoute.plan(helper.getLevel(), start, onTop, Direction.NORTH);
        helper.assertTrue(route.placeable(), "free ground");
        helper.assertValueEqual(route.steps().getLast().facing(), Direction.EAST, "runs into the belt");
        helper.succeed();
    }

    /** Without a block in view, the click targets the height of the start. */
    private static void routeEndsOnTheStartLevel(GameTestHelper helper) {
        Vec3 eye = new Vec3(0.5, 1.62, 0.5);
        Vec3 up = new Vec3(0, 1, -1).normalize();
        helper.assertValueEqual(BeltItem.onLevel(eye, up, 5), new BlockPos(0, 5, -3), "up and north");
        helper.assertValueEqual(BeltItem.onLevel(eye, new Vec3(1, -1, 0).normalize(), 0), new BlockPos(2, 0, 0), "down and east");
        helper.assertTrue(BeltItem.onLevel(eye, up, 0) == null, "away from the level");
        helper.assertTrue(BeltItem.onLevel(eye, new Vec3(0, 0.01, -1).normalize(), 5) == null, "beyond reach");
        helper.succeed();
    }

    // 22.5 + 8 + 22.5 ticks
    private static void speedFollowsTheBlock(GameTestHelper helper) {
        straight(helper, START, Direction.EAST, 8);
        for (int step = 2; step < 6; step++) {
            helper.setBlock(START.east(step), ModBlocks.LIGHTSPEED_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.EAST));
        }
        BeltGraph graph = belts(helper).graph();
        long first = abs(helper, START);
        List<Integer> taken = new ArrayList<>();
        graph.addFeedPoint(first);
        graph.addTaker(abs(helper, START.east(7)), taken::add);
        helper.assertTrue(graph.feed(first, cargoId(helper)), "the start takes cargo");
        helper.runAfterDelay(50, () -> helper.assertTrue(taken.isEmpty(), "still under way"));
        helper.runAfterDelay(56, () -> {
            helper.assertValueEqual(taken.size(), 1, "arrived at the end");
            helper.succeed();
        });
    }

}
