package com.skottie.justbelts.dev.gametest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;
import java.util.stream.Stream;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.BeltRoute;
import com.skottie.justbelts.conveyor.BeltShape;
import com.skottie.justbelts.conveyor.BeltStore;
import com.skottie.justbelts.conveyor.CargoJunctionBlock;
import com.skottie.justbelts.conveyor.CargoJunctionBlock.Rule;
import com.skottie.justbelts.conveyor.CargoJunctionBlock.Side;
import com.skottie.justbelts.dev.TestStructures;
import com.skottie.justbelts.filter.ItemFilter;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.port.CargoPortBlock;
import com.skottie.justbelts.registry.ModBlocks;
import com.skottie.justbelts.registry.ModDataComponents;
import com.skottie.justbelts.registry.ModItems;
import com.skottie.linecore.BeltGraph;
import com.skottie.linecore.JunctionRule;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import static net.minecraft.core.Direction.*;

/** The cargo junction in the world: placed by hand, joined, copied, saved, with belts, ramps and lifts. */
final class CargoJunctionTests {
    static final Identifier AREA = JustBelts.id(ModGameTests.emptyName(9));
    static final Identifier LARGE = JustBelts.id(ModGameTests.emptyName(21));
    static final BlockPos AT = new BlockPos(4, 2, 4);
    /** Until what was built is joined, one tick is enough. */
    static final int BUILT = 2;

    private CargoJunctionTests() {
    }

    static void register() {
        ModGameTests.add("lift_takes_nothing_from_a_free_side", AREA, 300, CargoJunctionTests::liftAtFreeSide);
        ModGameTests.add("junction_takes_its_sides_from_the_belts", AREA, 10, CargoJunctionTests::sidesFromBelts);
        ModGameTests.add("junction_side_goes_free_with_its_belt", AREA, 200, CargoJunctionTests::sideGoesFree);
        ModGameTests.add("junction_onto_a_belt_keeps_the_line", AREA, 400, CargoJunctionTests::ontoBelt);
        ModGameTests.add("junction_onto_a_loaded_curve_keeps_every_package", AREA, 400, CargoJunctionTests::ontoLoadedCurve);
        ModGameTests.add("junction_stays_off_ramps_and_ports", AREA, 10, CargoJunctionTests::refused);
        ModGameTests.add("junctions_side_by_side_do_not_mix", AREA, 500, CargoJunctionTests::sideBySide);
        ModGameTests.add("junction_row_works_however_it_is_built", AREA, 500, CargoJunctionTests::row);
        ModGameTests.add("junction_missing_belt_sends_nothing_elsewhere", AREA, 500, CargoJunctionTests::missingBelt);
        ModGameTests.add("junction_with_a_lift_either_way", AREA, 700, CargoJunctionTests::lifts);
        ModGameTests.add("junction_copied_and_turned_runs_the_same", AREA, 500, CargoJunctionTests::copied);
        ModGameTests.add("junction_route_starts_and_ends_at_free_sides", AREA, 10, CargoJunctionTests::routes);
        ModGameTests.add("junction_lid_means_the_nearest_free_side", AREA, 10, CargoJunctionTests::lid);
        ModGameTests.add("junction_gap_beside_a_port_follows_the_clicks", AREA, 10, CargoJunctionTests::gap);
        ModGameTests.add("junction_curve_starts_and_passes", AREA, 10, CargoJunctionTests::curves);
        ModGameTests.add("junction_set_again_fits_into_its_row", AREA, 500, CargoJunctionTests::setAgain);
        ModGameTests.add("junction_set_again_at_a_lift_keeps_its_way", AREA, 20, CargoJunctionTests::setAgainAtLift);
        ModGameTests.add("junction_route_over_a_ramp_end_is_red", AREA, 5, CargoJunctionTests::overRamp);
        ModGameTests.add("junction_saves_and_loads", AREA, 200, CargoJunctionTests::saved);
        ModGameTests.add("junction_catches_up_when_its_chunk_is_back", AREA, 60, CargoJunctionTests::chunkBack);
        ModGameTests.add("junction_filter_splits_and_goes_in_a_merger", AREA, 900, CargoJunctionTests::filter);
        ModGameTests.add("junction_filter_goes_with_its_output", AREA, 40, CargoJunctionTests::filterGoes);
        ModGameTests.add("junction_first_input_gets_the_first_output", AREA, 700, CargoJunctionTests::firstToFirst);
        ModGameTests.add("junction_stuck_package_holds_up_only_its_own_belt", AREA, 600, CargoJunctionTests::ownBeltOnly);
        ModGameTests.add("junction_basics_test_structure_runs", LARGE, 700, CargoJunctionTests::basics);
    }

    // ---- building

    static BlockState belt(Direction facing, BeltShape shape) {
        return ModBlocks.RAPID_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, facing).setValue(BeltBlock.SHAPE, shape);
    }

    static void line(GameTestHelper helper, BlockPos from, Direction way, int length) {
        for (int step = 0; step < length; step++) {
            helper.setBlock(from.relative(way, step), belt(way, BeltShape.STRAIGHT));
        }
    }

    /** A junction with two belts at each of these sides. */
    static void sides(GameTestHelper helper, BlockPos at, List<Direction> in, List<Direction> out) {
        helper.setBlock(at, ModBlocks.CARGO_JUNCTION.get());
        in.forEach(side -> line(helper, at.relative(side, 2), side.getOpposite(), 2));
        out.forEach(side -> line(helper, at.relative(side), side, 2));
    }

    static BeltStore store(GameTestHelper helper) {
        return BeltStore.in(helper.getLevel());
    }

    static void assertSides(GameTestHelper helper, BlockPos at, Side north, Side east, Side south, Side west) {
        Map<Direction, Side> expected = new TreeMap<>(Map.of(NORTH, north, EAST, east, SOUTH, south, WEST, west));
        Map<Direction, Side> actual = new TreeMap<>();
        CargoJunctionBlock.SIDES.forEach((side, property) -> actual.put(side, helper.getBlockState(at).getValue(property)));
        helper.assertValueEqual(actual, expected, "the sides at " + at.toShortString());
    }

    /** A player who clicks like a real one, through the game's own handling. */
    record Builder(GameTestHelper helper, ServerPlayer player) {
        void look(Direction way) {
            player.snapTo(player.getX(), player.getY(), player.getZ(), way.toYRot(), 30);
        }

        /**
         * Clicks the face of a block, {@code towards} moves the point from its middle to that edge. Sneaks where the click
         * would open a screen, but not to end a route, which it would cancel.
         */
        void click(Item item, BlockPos at, Direction face, Direction towards) {
            if (!player.getMainHandItem().is(item)) {
                player.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item, 64));
            }
            BlockPos pos = helper.absolutePos(at);
            Vec3 point = Vec3.atCenterOf(pos).add(Vec3.atLowerCornerOf(face.getUnitVec3i()).scale(0.5));
            if (towards != null) {
                point = point.add(Vec3.atLowerCornerOf(towards.getUnitVec3i()).scale(0.3));
            }
            BlockHitResult hit = new BlockHitResult(point, face, pos, false);
            BlockState state = helper.getBlockState(at);
            boolean sneaking = player.isShiftKeyDown();
            boolean screen = state.getBlock() instanceof CargoJunctionBlock || state.getBlock() instanceof CargoPortBlock || BeltBlock.hitsPort(state, pos, hit);
            player.setShiftKeyDown(sneaking || screen && !player.getMainHandItem().has(ModDataComponents.BELT_START.get()));
            player.gameMode.useItemOn(player, helper.getLevel(), player.getMainHandItem(), InteractionHand.MAIN_HAND, hit);
            player.setShiftKeyDown(sneaking);
        }

        void click(Item item, BlockPos at, Direction face) {
            click(item, at, face, null);
        }

        /** Onto the ground, which is put there, or onto the belt at this position. */
        void set(Item item, BlockPos at) {
            if (helper.getBlockState(at).isAir()) {
                if (helper.getBlockState(at.below()).isAir()) {
                    helper.setBlock(at.below(), Blocks.STONE);
                }
                click(item, at.below(), UP);
            } else {
                click(item, at, UP);
            }
        }

        void junction(BlockPos at, Direction look) {
            look(look);
            set(ModItems.CARGO_JUNCTION.get(), at);
            helper.assertTrue(helper.getBlockState(at).is(ModBlocks.CARGO_JUNCTION.get()), "a junction stands at " + at.toShortString());
        }

        /** A route between two free positions. */
        void belts(BlockPos from, BlockPos to) {
            Item belt = ModItems.RAPID_BELT.get();
            for (BlockPos at : List.of(from, to)) {
                set(belt, at);
            }
            helper.assertTrue(helper.getBlockState(to).getBlock() instanceof BeltBlock, "a belt lies at " + to.toShortString());
        }
    }

    /** The player leaves again before the test goes on. */
    static void build(GameTestHelper helper, Consumer<Builder> building) {
        @SuppressWarnings("removal")
        ServerPlayer player = helper.makeMockServerPlayerInLevel();
        try {
            player.setGameMode(GameType.CREATIVE);
            building.accept(new Builder(helper, player));
        } finally {
            helper.getLevel().getServer().getPlayerList().remove(player);
        }
    }

    // ---- cargo

    static final class Cargo {
        private final GameTestHelper helper;
        final Map<String, Map<Item, Integer>> got = new TreeMap<>();
        final List<Map.Entry<Long, Item>> feeds = new ArrayList<>();
        /** Ends that take nothing for now. */
        final Set<String> closed = new HashSet<>();
        private final Map<String, Long> ends = new HashMap<>();
        private final int[] fed = {0};
        private int limit = Integer.MAX_VALUE;

        Cargo(GameTestHelper helper) {
            this.helper = helper;
            helper.onEachTick(() -> {
                for (Map.Entry<Long, Item> feed : feeds) {
                    if (fed[0] < limit && graph().feed(feed.getKey(), id(helper, feed.getValue()))) {
                        fed[0]++;
                    }
                }
            });
        }

        private BeltGraph graph() {
            return store(helper).graph();
        }

        Cargo feed(BlockPos at, Item item) {
            long pos = helper.absolutePos(at).asLong();
            graph().addFeedPoint(pos);
            feeds.add(Map.entry(pos, item));
            return this;
        }

        Cargo end(BlockPos at, String name) {
            got.put(name, new HashMap<>());
            ends.put(name, helper.absolutePos(at).asLong());
            graph().addTaker(helper.absolutePos(at).asLong(), cargo -> {
                if (closed.contains(name)) {
                    return false;
                }
                got.get(name).merge(BeltManager.get(helper.getLevel()).items().stack(cargo).getItem(), 1, Integer::sum);
                return true;
            });
            return this;
        }

        /** All ends take again. */
        void open() {
            Set<String> opened = Set.copyOf(closed);
            closed.clear();
            opened.forEach(name -> graph().wake(ends.get(name)));
        }

        Cargo limit(int packages) {
            limit = packages;
            return this;
        }

        int fed() {
            return fed[0];
        }

        int all(String name) {
            return got.get(name).values().stream().mapToInt(Integer::intValue).sum();
        }

        int got(String name, Item item) {
            return got.get(name).getOrDefault(item, 0);
        }

        void only(String name, Item item) {
            helper.assertTrue(got.get(name).size() == 1 && got.get(name).getOrDefault(item, 0) > 5, "only " + item + " at " + name + ", got " + got);
        }

        void nothing(String name) {
            helper.assertTrue(got.get(name).isEmpty(), "nothing at " + name + ", got " + got);
        }
    }

    static int id(GameTestHelper helper, Item item) {
        return BeltManager.get(helper.getLevel()).items().idOf(ItemKey.of(item));
    }

    static void load(GameTestHelper helper, BlockPos at) {
        store(helper).graph().putAt(helper.absolutePos(at).asLong(), BeltGraph.HALF_BLOCK, id(helper, Items.IRON_INGOT));
    }

    static int inside(GameTestHelper helper, BlockPos at) {
        // applies pending changes
        store(helper).graph().lineCount();
        return store(helper).graph().buffered(helper.absolutePos(at).asLong());
    }

    // ---- tests

    /** Belts, ramps from and to below, and a belt that only passes by. */
    private static void sidesFromBelts(GameTestHelper helper) {
        helper.setBlock(AT, ModBlocks.CARGO_JUNCTION.get());
        assertSides(helper, AT, Side.NONE, Side.NONE, Side.NONE, Side.NONE);
        helper.setBlock(AT.west(), belt(EAST, BeltShape.STRAIGHT));
        helper.setBlock(AT.north(), belt(NORTH, BeltShape.STRAIGHT));
        assertSides(helper, AT, Side.OUT, Side.NONE, Side.NONE, Side.IN);
        helper.setBlock(AT.south().below(), belt(NORTH, BeltShape.RAMP_UP));
        helper.setBlock(AT.east().below(), belt(EAST, BeltShape.RAMP_DOWN));
        assertSides(helper, AT, Side.OUT, Side.OUT, Side.IN, Side.IN);
        BlockPos other = AT.above(3);
        helper.setBlock(other.south(), belt(EAST, BeltShape.STRAIGHT));
        helper.setBlock(other, ModBlocks.CARGO_JUNCTION.get());
        // coming down to it, and climbing away
        helper.setBlock(other.west(), belt(EAST, BeltShape.RAMP_DOWN));
        helper.setBlock(other.east(), belt(EAST, BeltShape.RAMP_UP));
        assertSides(helper, other, Side.NONE, Side.OUT, Side.NONE, Side.IN);
        helper.succeed();
    }

    private static void sideGoesFree(GameTestHelper helper) {
        line(helper, AT.west(3), EAST, 3);
        helper.setBlock(AT, ModBlocks.CARGO_JUNCTION.get());
        line(helper, AT.east(), EAST, 2);
        line(helper, AT.north(), NORTH, 2);
        Cargo cargo = new Cargo(helper).feed(AT.west(3), Items.IRON_INGOT).end(AT.north(2), "north").limit(20);
        assertSides(helper, AT, Side.OUT, Side.OUT, Side.NONE, Side.IN);
        helper.runAfterDelay(1, () -> {
            helper.setBlock(AT.north(), Blocks.AIR);
            assertSides(helper, AT, Side.NONE, Side.OUT, Side.NONE, Side.IN);
            helper.setBlock(AT.east(), Blocks.AIR);
            assertSides(helper, AT, Side.NONE, Side.NONE, Side.NONE, Side.IN);
        });
        helper.runAfterDelay(150, () -> {
            helper.assertValueEqual(inside(helper, AT), BeltGraph.JUNCTION_BUFFER, "packages wait inside");
            cargo.nothing("north");
            helper.setBlock(AT.west(), Blocks.AIR);
            assertSides(helper, AT, Side.NONE, Side.NONE, Side.NONE, Side.NONE);
            helper.assertValueEqual(inside(helper, AT), BeltGraph.JUNCTION_BUFFER, "they stay inside");
            helper.succeed();
        });
    }

    /** Another belt points at the side of the belt ahead, which must not turn into a curve. */
    private static void ontoBelt(GameTestHelper helper) {
        line(helper, AT.west(3), EAST, 8);
        helper.setBlock(AT.east().north(), belt(SOUTH, BeltShape.STRAIGHT));
        load(helper, AT);
        Cargo cargo = new Cargo(helper).feed(AT.west(3), Items.COBBLESTONE).end(AT.east(4), "end").limit(20);
        build(helper, builder -> builder.junction(AT, NORTH));
        assertSides(helper, AT, Side.NONE, Side.OUT, Side.NONE, Side.IN);
        helper.assertBlockProperty(AT.east(), BeltBlock.SHAPE, BeltShape.STRAIGHT);
        helper.assertValueEqual(inside(helper, AT), 1, "the belt's package is inside");
        helper.runAfterDelay(300, () -> {
            helper.assertValueEqual(cargo.all("end"), 21, "all packages at the end");
            helper.assertBlockProperty(AT, CargoJunctionBlock.RULE, Rule.BALANCE);
            helper.succeed();
        });
    }

    private static void ontoLoadedCurve(GameTestHelper helper) {
        line(helper, AT.west(3), EAST, 3);
        line(helper, AT, SOUTH, 4);
        helper.assertBlockProperty(AT, BeltBlock.SHAPE, BeltShape.CURVE_RIGHT);
        for (BlockPos at : List.of(AT.west(), AT, AT.south())) {
            load(helper, at);
        }
        Cargo cargo = new Cargo(helper).end(AT.south(3), "end");
        build(helper, builder -> {
            builder.player().setGameMode(GameType.SURVIVAL);
            builder.junction(AT, NORTH);
            helper.assertValueEqual(builder.player().getInventory().countItem(ModItems.RAPID_BELT.get()), 1, "the belt came back");
            helper.assertValueEqual(builder.player().getInventory().countItem(ModItems.CARGO_JUNCTION.get()), 63, "one junction is used");
        });
        assertSides(helper, AT, Side.NONE, Side.NONE, Side.OUT, Side.IN);
        helper.runAfterDelay(200, () -> {
            helper.assertValueEqual(cargo.all("end"), 3, "all packages at the end");
            helper.assertItemEntityNotPresent(Items.IRON_INGOT, AT, 5);
            helper.succeed();
        });
    }

    private static void refused(GameTestHelper helper) {
        BlockPos chest = AT.south(2);
        TestStructures.placeChest(helper.getLevel(), helper.absolutePos(chest), List.of());
        helper.setBlock(chest.west(), TestStructures.portBelt(EAST, EAST));
        helper.setBlock(AT, belt(EAST, BeltShape.RAMP_UP));
        build(helper, builder -> {
            for (BlockPos at : List.of(AT, chest.west())) {
                BlockState before = helper.getBlockState(at);
                builder.click(ModItems.CARGO_JUNCTION.get(), at, UP);
                helper.assertValueEqual(helper.getBlockState(at), before, "the belt stays");
                helper.assertBlockPresent(Blocks.AIR, at.above());
            }
        });
        helper.succeed();
    }

    /** Set onto two lines side by side, and before the lines. */
    private static void sideBySide(GameTestHelper helper) {
        Cargo cargo = new Cargo(helper);
        List<Item> kinds = List.of(Items.IRON_INGOT, Items.COPPER_INGOT);
        build(helper, builder -> {
            for (int line = 0; line < 2; line++) {
                BlockPos onto = new BlockPos(4, 1, 1 + line);
                line(helper, onto.west(3), EAST, 7);
                builder.junction(onto, NORTH);
                BlockPos first = new BlockPos(4, 1, 5 + line);
                builder.junction(first, EAST);
                line(helper, first.west(3), EAST, 3);
                line(helper, first.east(), EAST, 3);
                for (BlockPos junction : List.of(onto, first)) {
                    cargo.feed(junction.west(3), kinds.get(line)).end(junction.east(3), junction.getZ() + "");
                }
            }
        });
        helper.runAfterDelay(300, () -> {
            for (int z : new int[] {1, 2, 5, 6}) {
                assertSides(helper, new BlockPos(4, 1, z), Side.NONE, Side.OUT, Side.NONE, Side.IN);
                cargo.only(z + "", kinds.get((z - 1) % 4));
            }
            helper.succeed();
        });
    }

    /** Set along the line, against it, and onto its belts. */
    private static void row(GameTestHelper helper) {
        Cargo cargo = new Cargo(helper);
        List<Direction> looks = List.of(EAST, WEST);
        for (int row = 0; row < 3; row++) {
            BlockPos west = new BlockPos(3, 1, 1 + 3 * row);
            int built = row;
            build(helper, builder -> {
                if (built == 2) {
                    line(helper, west.west(2), EAST, 7);
                }
                for (int step = 0; step < 3; step++) {
                    builder.junction(west.east(step), built == 2 ? NORTH : looks.get(built));
                }
                if (built < 2) {
                    builder.belts(west.west(2), west.west());
                    builder.belts(west.east(3), west.east(4));
                }
            });
            helper.runAfterDelay(BUILT, () -> cargo.feed(west.west(2), Items.IRON_INGOT).end(west.east(4), "row " + built));
        }
        helper.runAfterDelay(300, () -> {
            for (int row = 0; row < 3; row++) {
                for (int step = 0; step < 3; step++) {
                    assertSides(helper, new BlockPos(3 + step, 1, 1 + 3 * row), Side.NONE, Side.OUT, Side.NONE, Side.IN);
                }
                cargo.only("row " + row, Items.IRON_INGOT);
            }
            helper.succeed();
        });
    }

    /** The belt into the first of two junctions is missing: the second one must not fill it from its other input. */
    private static void missingBelt(GameTestHelper helper) {
        BlockPos next = AT.east();
        build(helper, builder -> {
            builder.junction(AT, EAST);
            builder.junction(next, EAST);
            builder.belts(AT.west(3), AT.west());
            builder.belts(next.east(), next.east(3));
            builder.belts(next.south(3), next.south());
            builder.belts(AT.north(), AT.north(3));
        });
        Cargo cargo = new Cargo(helper).feed(next.south(3), Items.IRON_INGOT).end(next.east(3), "east").end(AT.north(3), "north");
        helper.runAfterDelay(BUILT, () -> {
            assertSides(helper, AT, Side.OUT, Side.OUT, Side.NONE, Side.IN);
            helper.setBlock(AT.west(), Blocks.AIR);
        });
        helper.runAfterDelay(300, () -> {
            assertSides(helper, AT, Side.OUT, Side.OUT, Side.NONE, Side.NONE);
            cargo.only("east", Items.IRON_INGOT);
            cargo.nothing("north");
            helper.succeed();
        });
    }

    /** Up and down, with a junction at each end, the lift built first or last. */
    private static void lifts(GameTestHelper helper) {
        Cargo cargo = new Cargo(helper);
        for (int row = 0; row < 4; row++) {
            boolean down = row % 2 == 1;
            boolean liftLast = row > 1;
            BlockPos low = new BlockPos(3, 1, 1 + 2 * row);
            BlockPos high = low.east(2).above(2);
            build(helper, builder -> {
                Runnable lift = () -> {
                    for (int step = 0; step < 3; step++) {
                        // the port lies towards the player
                        builder.look(step == 2 ? WEST : EAST);
                        builder.set(ModItems.CARGO_LIFT.get(), low.east().above(step));
                    }
                };
                if (!liftLast) {
                    lift.run();
                }
                builder.junction(low, EAST);
                builder.junction(high, EAST);
                if (liftLast) {
                    lift.run();
                }
                builder.belts(down ? low.west() : low.west(2), down ? low.west(2) : low.west());
                builder.belts(down ? high.east(2) : high.east(), down ? high.east() : high.east(2));
            });
            int number = row;
            helper.runAfterDelay(BUILT, () -> cargo.feed(down ? high.east(2) : low.west(2), Items.IRON_INGOT)
                    .end(down ? low.west(2) : high.east(2), "lift " + number));
        }
        helper.runAfterDelay(500, () -> {
            for (int row = 0; row < 4; row++) {
                boolean down = row % 2 == 1;
                BlockPos low = new BlockPos(3, 1, 1 + 2 * row);
                assertSides(helper, low, Side.NONE, down ? Side.IN : Side.OUT, Side.NONE, down ? Side.OUT : Side.IN);
                assertSides(helper, low.east(2).above(2), Side.NONE, down ? Side.IN : Side.OUT, Side.NONE, down ? Side.OUT : Side.IN);
                cargo.only("lift " + row, Items.IRON_INGOT);
            }
            helper.succeed();
        });
    }

    /** Two joined junctions, one with Priority, as a structure turned and mirrored. */
    private static void copied(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos from = helper.absolutePos(new BlockPos(1, 1, 1));
        BlockPos first = from.offset(1, 0, 1);
        level.setBlockAndUpdate(first, TestStructures.cargoJunction(Rule.BALANCE, WEST, EAST));
        level.setBlockAndUpdate(first.east(), TestStructures.cargoJunction(Rule.PRIORITY, WEST, NORTH).setValue(CargoJunctionBlock.SIDES.get(SOUTH), Side.OUT_SECOND));
        level.setBlockAndUpdate(first.west(), belt(EAST, BeltShape.STRAIGHT));
        level.setBlockAndUpdate(first.east().north(), belt(NORTH, BeltShape.STRAIGHT));
        level.setBlockAndUpdate(first.east().south(), belt(SOUTH, BeltShape.STRAIGHT));
        BlockPos size = new BlockPos(3, 1, 3);
        BlockPos west = ModGameTests.relative(helper, first);
        assertSides(helper, west, Side.NONE, Side.OUT, Side.NONE, Side.IN);
        assertSides(helper, west.east(), Side.OUT, Side.NONE, Side.OUT_SECOND, Side.IN);
        Cargo cargo = new Cargo(helper);
        StructureTemplate template = new StructureTemplate();
        template.fillFromWorld(level, from, size, false, List.of());
        int copy = 0;
        for (Mirror mirror : List.of(Mirror.NONE, Mirror.LEFT_RIGHT)) {
            for (Rotation rotation : Rotation.values()) {
                BlockPos middle = helper.absolutePos(new BlockPos(1 + 3 * (copy % 3), 3 + 2 * (copy / 3), 1 + 3 * (copy % 2)));
                StructurePlaceSettings settings = new StructurePlaceSettings().setRotation(rotation).setMirror(mirror).setRotationPivot(new BlockPos(1, 0, 1));
                // mirroring moves the structure, it does not turn on the pivot
                BlockPos corner = middle.subtract(StructureTemplate.calculateRelativePosition(settings, new BlockPos(1, 0, 1)));
                template.placeInWorld(level, corner, corner, settings, level.getRandom(), Block.UPDATE_ALL);
                for (BlockPos at : List.of(first, first.east())) {
                    BlockPos to = corner.offset(StructureTemplate.calculateRelativePosition(settings, at.subtract(from)));
                    helper.assertValueEqual(level.getBlockState(to), level.getBlockState(at).mirror(mirror).rotate(level, to, rotation),
                            mirror + " " + rotation + " at " + to.toShortString());
                }
                List<BlockPos> ends = Stream.of(first.west(), first.east().north(), first.east().south())
                        .map(at -> ModGameTests.relative(helper, corner.offset(StructureTemplate.calculateRelativePosition(settings, at.subtract(from))))).toList();
                cargo.feed(ends.get(0), Items.IRON_INGOT).end(ends.get(1), "first " + copy).end(ends.get(2), "second " + copy);
                copy++;
            }
        }
        helper.runAfterDelay(200, () -> {
            for (int number = 0; number < 8; number++) {
                cargo.only("first " + number, Items.IRON_INGOT);
                cargo.nothing("second " + number);
            }
            helper.succeed();
        });
    }

    /** Over every side in both directions. */
    private static void routes(GameTestHelper helper) {
        for (Direction side : Plane.HORIZONTAL) {
            for (boolean out : new boolean[] {true, false}) {
                helper.setBlock(AT, ModBlocks.CARGO_JUNCTION.get());
                BlockPos near = AT.relative(side);
                BlockPos far = AT.relative(side, 3);
                build(helper, builder -> {
                    helper.setBlock(far.below(), Blocks.STONE);
                    Item item = ModItems.RAPID_BELT.get();
                    builder.click(item, out ? AT : far.below(), out ? side : UP);
                    builder.click(item, out ? far.below() : AT, out ? UP : side);
                });
                for (int step = 1; step <= 3; step++) {
                    helper.assertValueEqual(helper.getBlockState(AT.relative(side, step)), belt(out ? side : side.getOpposite(), BeltShape.STRAIGHT),
                            "the belt " + step + " " + side + (out ? " out" : " in"));
                }
                helper.assertBlockProperty(AT, CargoJunctionBlock.SIDES.get(side), out ? Side.OUT : Side.IN);
                for (BlockPos at : List.of(far, near, AT.relative(side, 2), AT)) {
                    helper.setBlock(at, Blocks.AIR);
                }
            }
        }
        helper.succeed();
    }

    private static void lid(GameTestHelper helper) {
        helper.setBlock(AT, ModBlocks.CARGO_JUNCTION.get());
        build(helper, builder -> {
            for (Direction side : Plane.HORIZONTAL) {
                assertLid(builder, side, AT.relative(side), side);
            }
            // taken sides do not count
            helper.setBlock(AT.east(), belt(EAST, BeltShape.STRAIGHT));
            helper.setBlock(AT.north(), belt(NORTH, BeltShape.STRAIGHT));
            helper.setBlock(AT.south(), belt(SOUTH, BeltShape.STRAIGHT));
            assertLid(builder, EAST, AT.west(), WEST);
            helper.setBlock(AT.west(), belt(WEST, BeltShape.STRAIGHT));
            assertLid(builder, EAST, AT.above(), null);
        });
        helper.succeed();
    }

    private static void assertLid(Builder builder, Direction towards, BlockPos start, Direction way) {
        Item item = ModItems.RAPID_BELT.get();
        builder.player().setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item, 64));
        builder.click(item, AT, UP, towards);
        BeltRoute.Anchor anchor = builder.player().getMainHandItem().get(ModDataComponents.BELT_START.get());
        builder.helper().assertValueEqual(anchor, new BeltRoute.Anchor(builder.helper().absolutePos(start), Optional.ofNullable(way)), "the start " + towards);
    }

    /** One block between a junction and a port: the first click is where the belt comes from. */
    private static void gap(GameTestHelper helper) {
        Item item = ModItems.RAPID_BELT.get();
        for (boolean out : new boolean[] {true, false}) {
            BlockPos junction = new BlockPos(3, 1, out ? 2 : 6);
            BlockPos port = junction.east();
            helper.setBlock(junction, ModBlocks.CARGO_JUNCTION.get());
            TestStructures.placeChest(helper.getLevel(), helper.absolutePos(port.east()), List.of());
            helper.setBlock(port, ModBlocks.CARGO_PORT.get().defaultBlockState().setValue(CargoPortBlock.FACING, WEST));
            build(helper, builder -> {
                builder.click(item, out ? junction : port, out ? EAST : WEST);
                builder.click(item, out ? port : junction, out ? WEST : EAST);
            });
            helper.assertBlockProperty(port, BeltBlock.FACING, out ? EAST : WEST);
            helper.assertBlockProperty(junction, CargoJunctionBlock.SIDES.get(EAST), out ? Side.OUT : Side.IN);
        }
        // a chest without a port, and a belt beside the gap that would otherwise bend the new one
        BlockPos beside = new BlockPos(6, 4, 4);
        helper.setBlock(beside, ModBlocks.CARGO_JUNCTION.get());
        TestStructures.placeChest(helper.getLevel(), helper.absolutePos(beside.east(2)), List.of());
        helper.setBlock(beside.east().north(), belt(NORTH, BeltShape.STRAIGHT));
        build(helper, builder -> {
            builder.click(item, beside, EAST);
            builder.click(item, beside.east(2), WEST);
        });
        helper.assertValueEqual(helper.getBlockState(beside.east()), belt(EAST, BeltShape.STRAIGHT), "the belt to the chest");
        // between two junctions
        BlockPos west = new BlockPos(1, 4, 4);
        helper.setBlock(west, ModBlocks.CARGO_JUNCTION.get());
        helper.setBlock(west.east(2), ModBlocks.CARGO_JUNCTION.get());
        build(helper, builder -> {
            builder.click(item, west.east(2), WEST);
            builder.click(item, west, EAST);
        });
        helper.assertBlockProperty(west.east(), BeltBlock.FACING, WEST);
        helper.succeed();
    }

    private static void curves(GameTestHelper helper) {
        helper.setBlock(AT, ModBlocks.CARGO_JUNCTION.get());
        BlockPos curve = AT.east();
        build(helper, builder -> {
            builder.click(ModItems.RAPID_BELT.get(), AT, EAST);
            BlockPos end = curve.south(2);
            helper.setBlock(end.below(), Blocks.STONE);
            builder.click(ModItems.RAPID_BELT.get(), end.below(), UP);
        });
        helper.assertBlockProperty(curve, BeltBlock.SHAPE, BeltShape.CURVE_RIGHT);
        assertSides(helper, AT, Side.NONE, Side.OUT, Side.NONE, Side.NONE);
        helper.setBlock(AT, Blocks.AIR);
        helper.assertBlockProperty(curve, BeltBlock.SHAPE, BeltShape.CURVE_RIGHT);
        helper.setBlock(AT, ModBlocks.CARGO_JUNCTION.get());
        assertSides(helper, AT, Side.NONE, Side.OUT, Side.NONE, Side.NONE);
        // between two junctions, both broken, then set again in either order
        BlockPos other = curve.south(3);
        helper.setBlock(other, ModBlocks.CARGO_JUNCTION.get());
        helper.setBlock(curve.south(), Blocks.AIR);
        helper.setBlock(curve.south(2), Blocks.AIR);
        helper.setBlock(curve.south(), ModBlocks.CARGO_JUNCTION.get());
        for (List<BlockPos> order : List.of(List.of(AT, curve.south()), List.of(curve.south(), AT))) {
            order.forEach(at -> helper.setBlock(at, Blocks.AIR));
            order.forEach(at -> helper.setBlock(at, ModBlocks.CARGO_JUNCTION.get()));
            assertSides(helper, AT, Side.NONE, Side.OUT, Side.NONE, Side.NONE);
            assertSides(helper, curve.south(), Side.IN, Side.NONE, Side.NONE, Side.NONE);
        }
        // from the north to the west with its back to the junction
        BlockPos passing = AT.west();
        helper.setBlock(passing.north(), belt(SOUTH, BeltShape.STRAIGHT));
        helper.setBlock(passing, belt(WEST, BeltShape.CURVE_RIGHT));
        helper.assertBlockProperty(passing, BeltBlock.SHAPE, BeltShape.CURVE_RIGHT);
        assertSides(helper, AT, Side.NONE, Side.OUT, Side.NONE, Side.NONE);
        helper.setBlock(passing.north(), Blocks.AIR);
        helper.assertBlockProperty(passing, BeltBlock.SHAPE, BeltShape.CURVE_RIGHT);
        assertSides(helper, AT, Side.NONE, Side.OUT, Side.NONE, Side.NONE);
        helper.succeed();
    }

    private static void setAgain(GameTestHelper helper) {
        build(helper, builder -> {
            for (int step = -1; step <= 1; step++) {
                builder.junction(AT.east(step), EAST);
            }
            builder.belts(AT.west(3), AT.west(2));
            builder.belts(AT.east(2), AT.east(3));
        });
        Cargo cargo = new Cargo(helper).feed(AT.west(3), Items.IRON_INGOT).end(AT.east(3), "end");
        helper.runAfterDelay(BUILT, () -> {
            helper.setBlock(AT, Blocks.AIR);
            build(helper, builder -> builder.junction(AT, SOUTH));
        });
        helper.runAfterDelay(300, () -> {
            assertSides(helper, AT, Side.NONE, Side.OUT, Side.NONE, Side.IN);
            cargo.only("end", Items.IRON_INGOT);
            helper.succeed();
        });
    }

    private static void setAgainAtLift(GameTestHelper helper) {
        BlockPos low = AT.west();
        BlockPos high = AT.east().above();
        build(helper, builder -> {
            builder.look(EAST);
            builder.set(ModItems.CARGO_LIFT.get(), AT);
            builder.look(WEST);
            builder.set(ModItems.CARGO_LIFT.get(), AT.above());
            // the upper one gives
            builder.junction(high, WEST);
            builder.junction(low, WEST);
        });
        helper.runAfterDelay(BUILT, () -> {
            helper.assertBlockProperty(low, CargoJunctionBlock.SIDES.get(EAST), Side.IN);
            helper.assertBlockProperty(high, CargoJunctionBlock.SIDES.get(WEST), Side.OUT);
            helper.setBlock(low, Blocks.AIR);
            build(helper, builder -> builder.junction(low, SOUTH));
        });
        helper.runAfterDelay(2 * BUILT + 1, () -> {
            helper.assertBlockProperty(low, CargoJunctionBlock.SIDES.get(EAST), Side.IN);
            helper.assertBlockProperty(high, CargoJunctionBlock.SIDES.get(WEST), Side.OUT);
            helper.succeed();
        });
    }

    /** A level belt over the ramp's end cuts the ramp off, unless both lead away. */
    private static void overRamp(GameTestHelper helper) {
        helper.setBlock(AT, ModBlocks.CARGO_JUNCTION.get());
        helper.setBlock(AT.east().below(), belt(WEST, BeltShape.RAMP_UP));
        helper.setBlock(AT.south().below(), belt(SOUTH, BeltShape.RAMP_DOWN));
        ServerLevel level = helper.getLevel();
        for (Direction side : List.of(NORTH, EAST, SOUTH)) {
            BeltRoute.Anchor far = new BeltRoute.Anchor(helper.absolutePos(AT.relative(side, 3)), Optional.empty());
            BeltRoute.Route away = BeltRoute.plan(level, BeltRoute.start(level, helper.absolutePos(AT), side), far, side);
            BeltRoute.Route in = BeltRoute.plan(level, far, BeltRoute.end(level, helper.absolutePos(AT), side), side);
            helper.assertValueEqual(away.placeable(), side != EAST, "a route away to the " + side);
            helper.assertValueEqual(in.placeable(), side != SOUTH, "a route in from the " + side);
        }
        helper.succeed();
    }

    private static CompoundTag belts(CompoundTag saved) {
        return saved.getCompoundOrEmpty("stores").getCompoundOrEmpty("belts");
    }

    private static void saved(GameTestHelper helper) {
        BlockPos next = AT.east();
        helper.setBlock(AT, TestStructures.cargoJunction(Rule.PRIORITY, WEST, EAST));
        helper.setBlock(next, TestStructures.cargoJunction(Rule.BALANCE, WEST, EAST));
        line(helper, AT.west(3), EAST, 3);
        helper.setBlock(AT.south(), belt(NORTH, BeltShape.STRAIGHT));
        line(helper, next.east(), EAST, 1);
        store(helper).setFilter(helper.absolutePos(next), EAST, ItemFilter.of(Items.IRON_INGOT));
        helper.setBlock(AT.north(), belt(SOUTH, BeltShape.STRAIGHT));
        new Cargo(helper).feed(AT.west(3), Items.IRON_INGOT);
        helper.runAfterDelay(150, () -> {
            helper.assertValueEqual(inside(helper, next), BeltGraph.JUNCTION_BUFFER, "waiting in the second one");
            helper.assertValueEqual(inside(helper, AT), BeltGraph.JUNCTION_PLACES, "waiting in the one with three inputs, only one of them brings something");
            BeltManager manager = BeltManager.get(helper.getLevel());
            RegistryOps<Tag> ops = RegistryOps.create(NbtOps.INSTANCE, helper.getLevel().registryAccess());
            CompoundTag saved = (CompoundTag) BeltManager.CODEC.encodeStart(ops, manager).getOrThrow();
            BeltManager loaded = BeltManager.CODEC.parse(ops, saved).getOrThrow().boundTo(helper.getLevel());
            BeltStore store = BeltStore.of(loaded);
            for (BlockPos at : List.of(AT, next)) {
                helper.assertValueEqual(store.graph().buffered(helper.absolutePos(at).asLong()), inside(helper, at), "packages at " + at.toShortString());
                helper.assertValueEqual(store.graph().rule(helper.absolutePos(at).asLong()), store(helper).graph().rule(helper.absolutePos(at).asLong()), "the rule");
            }
            helper.assertValueEqual(store.filter(helper.absolutePos(next), EAST), ItemFilter.of(Items.IRON_INGOT), "the filter");
            CompoundTag again = (CompoundTag) BeltManager.CODEC.encodeStart(ops, loaded).getOrThrow();
            Map<Long, Integer> before = junctions(saved);
            helper.assertTrue(before.containsKey(helper.absolutePos(AT).asLong()), "the junction is saved");
            helper.assertValueEqual(junctions(again), before, "sides, joins and rule");

            // the loaded one runs on
            BeltGraph graph = store.graph();
            long first = helper.absolutePos(AT).asLong();
            long second = helper.absolutePos(next).asLong();
            for (int tick = 0; tick < 100; tick++) {
                graph.tick();
            }
            helper.assertValueEqual(graph.buffered(first), BeltGraph.JUNCTION_PLACES, "still no more room");
            int[] arrived = new int[1];
            graph.addJunctionTaker(second, helper.absolutePos(next.east()).asLong(), cargo -> ++arrived[0] > 0);
            for (int tick = 0; tick < 200; tick++) {
                graph.tick();
            }
            helper.assertTrue(arrived[0] > BeltGraph.JUNCTION_BUFFER + 1, "packages from the belts arrive through both, got " + arrived[0]);
            helper.assertValueEqual(graph.buffered(first) + graph.buffered(second), 0, "nothing is left inside");
            helper.succeed();
        });
    }

    static Map<Long, Integer> junctions(CompoundTag saved) {
        long[] cells = belts(saved).getLongArray("junction_cells").orElseThrow();
        int[] values = belts(saved).getIntArray("junctions").orElseThrow();
        Map<Long, Integer> junctions = new TreeMap<>();
        for (int row = 0; row < cells.length; row++) {
            junctions.put(cells[row], values[row]);
        }
        return junctions;
    }

    /** Blocks that change without telling the store, as in a chunk that was not loaded. */
    private static void chunkBack(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos stays = helper.absolutePos(AT);
        BlockPos gone = helper.absolutePos(AT.north(3));
        helper.setBlock(AT, ModBlocks.CARGO_JUNCTION.get());
        helper.setBlock(AT.west(), belt(EAST, BeltShape.STRAIGHT));
        helper.setBlock(AT.north(3), ModBlocks.CARGO_JUNCTION.get());
        helper.setBlock(AT.north(2), belt(NORTH, BeltShape.STRAIGHT));
        level.setBlock(stays, ModBlocks.CARGO_JUNCTION.get().defaultBlockState(), Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
        level.setBlock(gone, Blocks.AIR.defaultBlockState(), Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
        assertSides(helper, AT, Side.NONE, Side.NONE, Side.NONE, Side.NONE);
        for (BlockPos at : List.of(stays, gone)) {
            BeltManager.onChunkLoad(level, ChunkPos.containing(at));
        }
        helper.runAfterDelay(BUILT, () -> {
            assertSides(helper, AT, Side.NONE, Side.NONE, Side.NONE, Side.IN);
            load(helper, AT.north(2));
        });
        helper.runAfterDelay(40, () -> {
            helper.assertValueEqual(store(helper).graph().cargoOn(helper.absolutePos(AT.north(2)).asLong()).length, 1, "packages before the one that is gone");
            helper.setBlock(AT.north(3), ModBlocks.CARGO_JUNCTION.get());
            assertSides(helper, AT.north(3), Side.NONE, Side.NONE, Side.IN, Side.NONE);
            helper.succeed();
        });
    }

    private static void filter(GameTestHelper helper) {
        line(helper, AT.west(3), EAST, 3);
        line(helper, AT.east(), EAST, 3);
        line(helper, AT.north(), NORTH, 3);
        helper.setBlock(AT, ModBlocks.CARGO_JUNCTION.get());
        BlockPos junction = helper.absolutePos(AT);
        store(helper).setFilter(junction, EAST, ItemFilter.of(Items.IRON_INGOT));
        Cargo cargo = new Cargo(helper).feed(AT.west(3), Items.IRON_INGOT).end(AT.east(3), "east").end(AT.north(3), "north");
        Cargo copper = new Cargo(helper);
        helper.runAfterDelay(200, () -> {
            cargo.only("east", Items.IRON_INGOT);
            cargo.nothing("north");
            cargo.feeds.clear();
            copper.feed(AT.west(3), Items.COPPER_INGOT);
        });
        helper.runAfterDelay(400, () -> {
            cargo.only("north", Items.COPPER_INGOT);
            cargo.only("east", Items.IRON_INGOT);
            // a merger: the only output takes everything
            for (int step = 1; step <= 3; step++) {
                helper.setBlock(AT.north(step), Blocks.AIR);
            }
            line(helper, AT.north(3), SOUTH, 3);
            line(helper, AT.south(3), NORTH, 3);
            assertSides(helper, AT, Side.IN, Side.OUT, Side.IN, Side.IN);
        });
        helper.runAfterDelay(700, () -> {
            helper.assertTrue(cargo.got.get("east").getOrDefault(Items.COPPER_INGOT, 0) > 5, "the filter does not count, got " + cargo.got);
            assertFilter(helper, EAST, ItemFilter.NONE, "a merger has none");
            helper.succeed();
        });
    }

    private static void assertFilter(GameTestHelper helper, Direction side, ItemFilter expected, String what) {
        helper.assertValueEqual(store(helper).filter(helper.absolutePos(AT), side), expected, "the filter in the " + side + ", " + what);
    }

    /** It stays while the side is an output, also when the belt there is upgraded, replaced or makes way for a junction. */
    private static void filterGoes(GameTestHelper helper) {
        ItemFilter iron = ItemFilter.of(Items.IRON_INGOT);
        ItemFilter copper = ItemFilter.of(Items.COPPER_INGOT);
        sides(helper, AT, List.of(WEST), List.of(EAST, NORTH));
        BlockPos pos = helper.absolutePos(AT);
        store(helper).setFilter(pos, EAST, iron);
        store(helper).setFilter(pos, NORTH, copper);
        build(helper, builder -> {
            for (BlockPos end : List.of(AT.east(), AT.east(2))) {
                builder.click(ModItems.LIGHTSPEED_BELT.get(), end, UP);
            }
            builder.junction(AT.north(), NORTH);
        });
        helper.assertBlockPresent(ModBlocks.LIGHTSPEED_BELT.get(), AT.east());
        helper.runAfterDelay(BUILT, () -> {
            assertSides(helper, AT, Side.OUT, Side.OUT, Side.NONE, Side.IN);
            assertFilter(helper, EAST, iron, "kept by an upgraded belt");
            assertFilter(helper, NORTH, copper, "kept by a junction on the belt");
            helper.setBlock(AT.east(), Blocks.AIR);
            assertSides(helper, AT, Side.OUT, Side.NONE, Side.NONE, Side.IN);
            line(helper, AT.east(), EAST, 1);
        });
        helper.runAfterDelay(2 * BUILT, () -> {
            assertFilter(helper, EAST, iron, "kept by a belt replaced within a tick");
            helper.setBlock(AT.east(), Blocks.AIR);
        });
        helper.runAfterDelay(3 * BUILT, () -> {
            assertFilter(helper, EAST, ItemFilter.NONE, "without a belt");
            assertFilter(helper, NORTH, copper, "where nothing changed");
            line(helper, AT.east(), EAST, 1);
        });
        helper.runAfterDelay(4 * BUILT, () -> {
            assertSides(helper, AT, Side.OUT, Side.OUT, Side.NONE, Side.IN);
            assertFilter(helper, EAST, ItemFilter.NONE, "with a new belt");
            store(helper).setRule(pos, JunctionRule.CROSSING);
        });
        helper.runAfterDelay(5 * BUILT, () -> {
            assertFilter(helper, NORTH, ItemFilter.NONE, "in a crossing");
            helper.succeed();
        });
    }

    /** Redstone from the west, lamps from the south, out to the north and the east. */
    private static Cargo twoLines(GameTestHelper helper) {
        line(helper, AT.west(3), EAST, 3);
        line(helper, AT.south(3), NORTH, 3);
        line(helper, AT.east(), EAST, 3);
        line(helper, AT.north(), NORTH, 3);
        helper.setBlock(AT, ModBlocks.CARGO_JUNCTION.get());
        return new Cargo(helper).feed(AT.west(3), Items.REDSTONE).feed(AT.south(3), Items.REDSTONE_LAMP).end(AT.east(3), "east").end(AT.north(3), "north");
    }

    /** With Priority, also after the first output was cut off for a while. */
    private static void firstToFirst(GameTestHelper helper) {
        Cargo cargo = twoLines(helper);
        BlockPos junction = helper.absolutePos(AT);
        store(helper).setRule(junction, JunctionRule.PRIORITY);
        store(helper).setFirst(junction, SOUTH);
        store(helper).setFirst(junction, EAST);
        Runnable sorted = () -> {
            cargo.only("east", Items.REDSTONE_LAMP);
            cargo.only("north", Items.REDSTONE);
        };
        Runnable forget = () -> cargo.got.values().forEach(Map::clear);
        helper.runAfterDelay(100, forget);
        helper.runAfterDelay(250, sorted);
        helper.runAfterDelay(251, () -> helper.setBlock(AT.east(), Blocks.AIR));
        helper.runAfterDelay(400, () -> line(helper, AT.east(), EAST, 1));
        helper.runAfterDelay(500, forget);
        helper.runAfterDelay(650, () -> {
            sorted.run();
            helper.succeed();
        });
    }

    private static void ownBeltOnly(GameTestHelper helper) {
        Cargo cargo = twoLines(helper);
        BlockPos junction = helper.absolutePos(AT);
        store(helper).setRule(junction, JunctionRule.BALANCE);
        store(helper).setFilter(junction, EAST, ItemFilter.of(Items.REDSTONE_LAMP));
        store(helper).setFilter(junction, NORTH, ItemFilter.of(Items.REDSTONE));
        cargo.closed.add("east");
        Runnable forget = () -> cargo.got.values().forEach(Map::clear);
        helper.runAfterDelay(150, forget);
        helper.runAfterDelay(300, () -> {
            cargo.only("north", Items.REDSTONE);
            cargo.nothing("east");
            store(helper).setRule(junction, JunctionRule.PRIORITY);
            store(helper).setFirst(junction, WEST);
            forget.run();
        });
        helper.runAfterDelay(450, () -> {
            cargo.only("north", Items.REDSTONE);
            cargo.nothing("east");
            cargo.open();
        });
        helper.runAfterDelay(590, () -> {
            cargo.only("east", Items.REDSTONE_LAMP);
            helper.succeed();
        });
    }

    private static void basics(GameTestHelper helper) {
        BlockPos origin = new BlockPos(0, 1, 0);
        TestStructures.ALL.get("junction_basics").place(helper.getLevel(), helper.absolutePos(origin));
        List<BlockPos> at = TestStructures.JUNCTION_BASICS.stream().map(origin::offset).toList();
        assertSides(helper, at.get(0), Side.OUT, Side.OUT, Side.OUT, Side.IN);
        assertSides(helper, at.get(1), Side.IN, Side.OUT, Side.IN, Side.IN);
        assertSides(helper, at.get(2), Side.IN, Side.OUT, Side.OUT, Side.IN);
        assertSides(helper, at.get(3), Side.IN, Side.OUT, Side.NONE, Side.IN);
        assertSides(helper, at.get(4), Side.OUT, Side.OUT, Side.OUT, Side.IN);
        Cargo cargo = new Cargo(helper);
        cargo.end(at.get(1).east(3), "merger").end(at.get(2).east(3), "crossing east").end(at.get(2).south(3), "crossing south");
        for (Direction way : List.of(NORTH, EAST, SOUTH)) {
            cargo.end(at.get(0).relative(way, 3), "splitter " + way).end(at.get(4).relative(way, 3), "row " + way);
        }
        // kinds the structure does not load itself, once its own packages are through
        helper.runAfterDelay(200, () -> {
            for (BlockPos junction : at.subList(0, 4)) {
                cargo.feed(junction.west(3), Items.GOLD_INGOT);
            }
            for (BlockPos junction : at.subList(1, 4)) {
                cargo.feed(junction.north(3), Items.DIAMOND);
            }
            cargo.feed(at.get(1).south(3), Items.EMERALD);
        });
        helper.runAfterDelay(650, () -> {
            for (String name : List.of("splitter ", "row ")) {
                int north = cargo.all(name + NORTH);
                helper.assertTrue(north > 5 && Math.abs(north - cargo.all(name + EAST)) <= 1 && Math.abs(north - cargo.all(name + SOUTH)) <= 1,
                        "equal shares, got " + cargo.got);
            }
            List<Integer> merged = Stream.of(Items.GOLD_INGOT, Items.DIAMOND, Items.EMERALD).map(item -> cargo.got("merger", item)).toList();
            helper.assertTrue(merged.get(0) > 5 && Collections.max(merged) - Collections.min(merged) <= 1, "equal turns, got " + merged);
            helper.assertTrue(cargo.got("crossing east", Items.GOLD_INGOT) > 5 && cargo.got("crossing south", Items.DIAMOND) > 5
                    && cargo.got("crossing east", Items.DIAMOND) == 0 && cargo.got("crossing south", Items.GOLD_INGOT) == 0, "lanes apart, got " + cargo.got);
            helper.succeed();
        });
    }

    /** A lift with nothing at its upper end stands, so the junction keeps its packages. */
    private static void liftAtFreeSide(GameTestHelper helper) {
        helper.setBlock(AT, ModBlocks.CARGO_JUNCTION.get());
        line(helper, AT.south(3), NORTH, 3);
        BlockPos lift = AT.west();
        ModBlocks.CARGO_LIFT.get().place(helper.getLevel(), helper.absolutePos(lift), WEST);
        ModBlocks.CARGO_LIFT.get().place(helper.getLevel(), helper.absolutePos(lift.above()), EAST);
        assertSides(helper, AT, Side.NONE, Side.NONE, Side.IN, Side.NONE);
        new Cargo(helper).feed(AT.south(3), Items.IRON_INGOT);
        helper.runAfterDelay(200, () -> {
            helper.assertValueEqual(inside(helper, AT), BeltGraph.JUNCTION_BUFFER, "the junction is full");
            helper.assertValueEqual(store(helper).graph().cargoOn(helper.absolutePos(lift).asLong()).length, 0, "packages in the lift");
            helper.succeed();
        });
    }
}
