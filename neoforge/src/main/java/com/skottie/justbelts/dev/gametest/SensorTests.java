package com.skottie.justbelts.dev.gametest;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.LongStream;

import com.skottie.justbelts.common.Parcel;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.BeltShape;
import com.skottie.justbelts.conveyor.BeltStore;
import com.skottie.justbelts.dev.TestStructures;
import com.skottie.justbelts.dev.gametest.CargoJunctionTests.Cargo;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.port.CargoPortSide;
import com.skottie.justbelts.registry.ModBlocks;
import com.skottie.justbelts.registry.ModItems;
import com.skottie.linecore.BeltGraph;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.RegistryOps;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ComparatorBlock;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.ComparatorBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import static com.skottie.justbelts.dev.gametest.CargoJunctionTests.*;
import static net.minecraft.core.Direction.*;

final class SensorTests {
    private SensorTests() {
    }

    static void register() {
        ModGameTests.add("sensor_reads_one_and_a_full_stack", AREA, 400, SensorTests::reads);
        ModGameTests.add("sensor_reading_lasts_four_ticks", AREA, 200, SensorTests::fourTicks);
        ModGameTests.add("sensor_reads_the_next_package_at_once", AREA, 200, SensorTests::next);
        ModGameTests.add("sensor_stops_the_belt_and_lets_it_go", AREA, 500, SensorTests::stops);
        ModGameTests.add("sensor_reads_a_waiting_package", AREA, 400, SensorTests::waiting);
        ModGameTests.add("sensor_right_before_a_junction_and_a_void", AREA, 500, SensorTests::beforeJunctionAndVoid);
        ModGameTests.add("sensor_keeps_through_upgrade_and_reload", AREA, 300, SensorTests::upgradeAndReload);
        ModGameTests.add("sensor_drops_with_curve_port_and_junction", AREA, 20, SensorTests::drops);
        ModGameTests.add("sensor_never_stops_itself", AREA, 400, SensorTests::neverItself);
        ModGameTests.add("sensor_or_its_belt_breaks_as_aimed_at", AREA, 200, SensorTests::breaks);
        ModGameTests.add("sensor_only_fits_a_straight_belt_without_a_port", AREA, 20, SensorTests::refused);
        ModGameTests.add("sensor_catches_up_when_its_chunk_is_back", AREA, 200, SensorTests::chunkBack);
        ModGameTests.add("sensor_loads_no_chunk", AREA, 20, SensorTests::loadsNothing);
        ModGameTests.add("sensor_test_structure_reads_and_stops", LARGE, 1500, SensorTests::structure);
    }

    /** Three belts, a sensor at {@code at} and two belts, all to the east. */
    private static void line(GameTestHelper helper, BlockPos at, Block tier) {
        for (int step = -3; step <= 2; step++) {
            helper.setBlock(at.east(step), tier.defaultBlockState().setValue(BeltBlock.FACING, EAST)
                    .setValue(BeltBlock.PORT, step == 0 ? CargoPortSide.SENSOR : CargoPortSide.NONE));
        }
    }

    /** North of a sensor, facing it. Its output leads away from the belt. */
    private static void comparator(GameTestHelper helper, BlockPos sensor) {
        helper.setBlock(sensor.north().below(), Blocks.STONE);
        helper.setBlock(sensor.north(), Blocks.COMPARATOR.defaultBlockState().setValue(ComparatorBlock.FACING, SOUTH));
    }

    private static int output(GameTestHelper helper, BlockPos sensor) {
        return helper.getBlockEntity(sensor.north(), ComparatorBlockEntity.class).getOutputSignal();
    }

    /** What a comparator gets from the block. */
    private static int reading(GameTestHelper helper, BlockPos at) {
        return helper.getBlockState(at).getAnalogOutputSignal(helper.getLevel(), helper.absolutePos(at), NORTH);
    }

    private static int stack(GameTestHelper helper, Item item, int count) {
        return Parcel.of(id(helper, item), count);
    }

    private static void put(GameTestHelper helper, BlockPos at, int cargo) {
        store(helper).graph().putAt(helper.absolutePos(at).asLong(), BeltGraph.HALF_BLOCK, cargo);
    }

    private static int inBeam(GameTestHelper helper, BlockPos at) {
        return store(helper).graph().atTaker(helper.absolutePos(at).asLong());
    }

    private static int behind(GameTestHelper helper, BlockPos at) {
        int[] packages = {0};
        for (int step = 1; step <= 2; step++) {
            long pos = helper.absolutePos(at.east(step)).asLong();
            store(helper).graph().forEachCargo((cell, distance, cargo) -> packages[0] += cell == pos ? 1 : 0);
        }
        return packages[0];
    }

    private static void reads(GameTestHelper helper) {
        line(helper, AT, ModBlocks.RAPID_BELT.get());
        comparator(helper, AT);
        List<Integer> packages = List.of(stack(helper, Items.IRON_INGOT, 1), stack(helper, Items.IRON_INGOT, 32), stack(helper, Items.IRON_INGOT, 63),
                stack(helper, Items.IRON_INGOT, 64), stack(helper, Items.IRON_SWORD, 1), stack(helper, Items.ENDER_PEARL, 8));
        List<Integer> expected = List.of(1, 8, 14, 15, 15, 8);
        Set<Integer> read = new TreeSet<>();
        Set<Integer> given = new TreeSet<>();
        helper.onEachTick(() -> {
            read.add(reading(helper, AT));
            given.add(output(helper, AT));
        });
        new Cargo(helper).end(AT.east(2), "end");
        for (int step = 0; step < packages.size(); step++) {
            int number = step;
            helper.runAfterDelay(10 + 40 * step, () -> put(helper, AT.west(2), packages.get(number)));
            helper.runAfterDelay(45 + 40 * step, () -> {
                Set<Integer> both = Set.of(0, expected.get(number));
                helper.assertValueEqual(Set.copyOf(read), both, "read from package " + number);
                helper.assertValueEqual(Set.copyOf(given), both, "given by the comparator for package " + number);
                helper.assertValueEqual(reading(helper, AT) + output(helper, AT), 0, "nothing in the beam any more");
                read.clear();
                given.clear();
            });
        }
        helper.runAfterDelay(300, helper::succeed);
    }

    /** At the highest speed a package is in the beam for one tick only. */
    private static void fourTicks(GameTestHelper helper) {
        BlockPos fast = AT.north(2);
        BlockPos slow = AT.south(2);
        line(helper, fast, ModBlocks.LIGHTSPEED_BELT.get());
        line(helper, slow, ModBlocks.SIMPLE_BELT.get());
        comparator(helper, fast);
        int[] ticks = new int[4];
        int[] given = {0};
        helper.onEachTick(() -> {
            ticks[0] += reading(helper, fast) > 0 ? 1 : 0;
            ticks[1] += inBeam(helper, fast) == BeltGraph.NO_CARGO ? 0 : 1;
            ticks[2] += reading(helper, slow) > 0 ? 1 : 0;
            ticks[3] += inBeam(helper, slow) == BeltGraph.NO_CARGO ? 0 : 1;
            given[0] = Math.max(given[0], output(helper, fast));
        });
        helper.runAfterDelay(10, () -> {
            put(helper, fast.west(2), stack(helper, Items.IRON_INGOT, 64));
            put(helper, slow.west(2), stack(helper, Items.IRON_INGOT, 64));
        });
        new Cargo(helper).end(fast.east(2), "fast").end(slow.east(2), "slow");
        helper.runAfterDelay(150, () -> {
            helper.assertValueEqual(ticks[1], 1, "ticks in the fast beam");
            helper.assertValueEqual(ticks[0], 4, "ticks the fast reading lasts");
            helper.assertValueEqual(given[0], 15, "the comparator noticed it");
            helper.assertValueEqual(ticks[3], 8, "ticks in the slow beam");
            helper.assertValueEqual(ticks[2], 8, "ticks the slow reading lasts");
            helper.succeed();
        });
    }

    private static void next(GameTestHelper helper) {
        line(helper, AT, ModBlocks.LIGHTSPEED_BELT.get());
        new Cargo(helper).end(AT.east(2), "end");
        List<Integer> readings = new ArrayList<>();
        helper.onEachTick(() -> readings.add(reading(helper, AT)));
        helper.runAfterDelay(10, () -> {
            put(helper, AT.west(1), stack(helper, Items.IRON_INGOT, 64));
            put(helper, AT.west(2), stack(helper, Items.IRON_INGOT, 1));
            put(helper, AT.west(3), stack(helper, Items.IRON_INGOT, 64));
        });
        helper.runAfterDelay(60, () -> {
            List<Integer> seen = new ArrayList<>(readings);
            seen.removeIf(reading -> reading == 0);
            helper.assertValueEqual(seen, List.of(15, 15, 1, 1, 15, 15, 15, 15), "one after the other");
            int first = readings.indexOf(15);
            helper.assertValueEqual(readings.subList(first, first + seen.size()), seen, "without a gap");
            helper.succeed();
        });
    }

    private static void stops(GameTestHelper helper) {
        line(helper, AT, ModBlocks.RAPID_BELT.get());
        comparator(helper, AT);
        Cargo cargo = new Cargo(helper).feed(AT.west(3), Items.IRON_INGOT).end(AT.east(2), "end");
        int[] before = new int[2];
        helper.runAfterDelay(100, () -> {
            helper.assertBlockProperty(AT, BeltBlock.UNLINKED, false);
            helper.setBlock(AT.south(), Blocks.REDSTONE_BLOCK);
        });
        helper.runAfterDelay(200, () -> {
            helper.assertBlockProperty(AT, BeltBlock.UNLINKED, true);
            helper.assertValueEqual(behind(helper, AT), 0, "those past the beam run on");
            helper.assertTrue(inBeam(helper, AT) != BeltGraph.NO_CARGO, "one waits in the beam");
            helper.assertValueEqual(reading(helper, AT) + output(helper, AT), 2, "it is read and given");
            before[0] = cargo.fed();
            before[1] = cargo.all("end");
            helper.assertValueEqual(before[0] - before[1], 4, "one in the beam and three behind it");
        });
        helper.runAfterDelay(300, () -> {
            helper.assertValueEqual(cargo.fed(), before[0], "nothing moves up while it is stopped");
            helper.assertValueEqual(cargo.all("end"), before[1], "nothing passes while it is stopped");
            helper.assertValueEqual(output(helper, AT), 1, "still read");
            helper.setBlock(AT.south(), Blocks.AIR);
            helper.assertBlockProperty(AT, BeltBlock.UNLINKED, false);
        });
        helper.runAfterDelay(400, () -> {
            helper.assertTrue(cargo.all("end") > before[1] + 15, "goes on without the signal, got " + (cargo.all("end") - before[1]));
            // a sensor set where there already is a signal stops the belt at once
            helper.setBlock(AT.east(2).north(), Blocks.REDSTONE_BLOCK);
            build(helper, builder -> builder.click(ModItems.CARGO_SENSOR.get(), AT.east(2), UP));
            helper.assertBlockProperty(AT.east(2), BeltBlock.PORT, CargoPortSide.SENSOR);
            helper.assertBlockProperty(AT.east(2), BeltBlock.UNLINKED, true);
            helper.succeed();
        });
    }

    /** A queue ahead keeps a package in the beam as well. */
    private static void waiting(GameTestHelper helper) {
        line(helper, AT, ModBlocks.RAPID_BELT.get());
        comparator(helper, AT);
        Cargo cargo = new Cargo(helper).feed(AT.west(3), Items.IRON_INGOT);
        helper.runAfterDelay(150, () -> {
            int fed = cargo.fed();
            helper.assertTrue(inBeam(helper, AT) != BeltGraph.NO_CARGO, "one stands in the beam");
            helper.assertBlockProperty(AT, BeltBlock.UNLINKED, false);
            List<Integer> readings = new ArrayList<>();
            helper.onEachTick(() -> readings.add(output(helper, AT)));
            helper.runAfterDelay(100, () -> {
                helper.assertValueEqual(cargo.fed(), fed, "nothing moves");
                helper.assertValueEqual(Set.copyOf(readings), Set.of(1), "read all the time");
                // taken out by hand
                helper.assertTrue(store(helper).graph().take(helper.absolutePos(AT).asLong()) != BeltGraph.NO_CARGO, "taken");
                helper.succeedWhen(() -> helper.assertTrue(cargo.fed() > fed, "the queue moves up"));
            });
        });
    }

    private static void beforeJunctionAndVoid(GameTestHelper helper) {
        BlockPos junction = AT.north(2);
        BlockPos cargoVoid = AT.south(2);
        Cargo cargo = new Cargo(helper);
        for (BlockPos at : List.of(junction, cargoVoid)) {
            line(helper, at.west(), ModBlocks.RAPID_BELT.get());
            helper.setBlock(at, Blocks.AIR);
            helper.setBlock(at, at == junction ? ModBlocks.CARGO_JUNCTION.get() : ModBlocks.CARGO_VOID.get());
            helper.assertBlockProperty(at.west(), BeltBlock.PORT, CargoPortSide.SENSOR);
            cargo.feed(at.west(4), Items.IRON_INGOT);
            helper.setBlock(at.west().south(), Blocks.REDSTONE_BLOCK);
        }
        cargo.end(junction.east(), "end");
        helper.runAfterDelay(150, () -> {
            for (BlockPos at : List.of(junction, cargoVoid)) {
                helper.assertValueEqual(inside(helper, at), 0, "nothing reaches " + at.toShortString());
                helper.assertValueEqual(reading(helper, at.west()), 1, "read before " + at.toShortString());
                helper.setBlock(at.west().south(), Blocks.AIR);
            }
            cargo.nothing("end");
            helper.assertValueEqual(cargo.fed(), 8, "packages waiting");
        });
        int[] given = {0};
        helper.onEachTick(() -> given[0] += reading(helper, junction.west()) + reading(helper, cargoVoid.west()));
        helper.runAfterDelay(400, () -> {
            helper.assertTrue(cargo.all("end") > 40, "the junction gets them, got " + cargo.all("end"));
            helper.assertTrue(cargo.fed() > 80, "the void as well, fed " + cargo.fed());
            helper.assertTrue(given[0] > 200, "both are read while they run, got " + given[0]);
            helper.succeed();
        });
    }

    private static void upgradeAndReload(GameTestHelper helper) {
        line(helper, AT, ModBlocks.RAPID_BELT.get());
        helper.setBlock(AT.south(), Blocks.REDSTONE_BLOCK);
        new Cargo(helper).feed(AT.west(3), Items.IRON_INGOT);
        ServerLevel level = helper.getLevel();
        long start = helper.absolutePos(AT.west(3)).asLong();
        long sensor = helper.absolutePos(AT).asLong();
        helper.runAfterDelay(100, () -> {
            build(helper, builder -> {
                for (BlockPos at : List.of(AT.west(3), AT.east(2))) {
                    builder.click(ModItems.LIGHTSPEED_BELT.get(), at, UP);
                }
            });
            helper.assertBlockPresent(ModBlocks.LIGHTSPEED_BELT.get(), AT);
            helper.assertBlockProperty(AT, BeltBlock.PORT, CargoPortSide.SENSOR);
            helper.assertEntityNotPresent(EntityTypes.ITEM);
        });
        helper.runAfterDelay(150, () -> {
            helper.assertBlockProperty(AT, BeltBlock.UNLINKED, true);
            helper.assertValueEqual(reading(helper, AT), 1, "still read and stopped");
            helper.assertValueEqual(behind(helper, AT), 0, "nothing passes");
            RegistryOps<Tag> ops = RegistryOps.create(NbtOps.INSTANCE, level.registryAccess());
            BeltStore loaded = BeltStore.of(BeltManager.CODEC.parse(ops, saved(level)).getOrThrow().boundTo(level));
            BeltGraph graph = loaded.graph();
            helper.assertValueEqual(loaded.sensorReading(BlockPos.of(sensor)), 1, "read right after loading");
            graph.addFeedPoint(start);
            for (int tick = 0; tick < 100; tick++) {
                graph.feed(start, id(helper, Items.IRON_INGOT));
                graph.tick();
                helper.assertTrue(graph.atTaker(sensor) != BeltGraph.NO_CARGO, "stands in the beam after loading, tick " + tick);
            }
            int[] passed = {0};
            graph.forEachCargo((pos, distance, cargo) -> passed[0] += pos == helper.absolutePos(AT.east()).asLong() ? 1 : 0);
            helper.assertValueEqual(passed[0], 0, "nothing passes after loading");
            helper.succeed();
        });
    }

    private static void sensorBelt(GameTestHelper helper, BlockPos at) {
        helper.setBlock(at, belt(EAST, BeltShape.STRAIGHT).setValue(BeltBlock.PORT, CargoPortSide.SENSOR));
        helper.assertBlockProperty(at, BeltBlock.PORT, CargoPortSide.SENSOR);
    }

    private static CompoundTag saved(ServerLevel level) {
        return (CompoundTag) BeltManager.CODEC.encodeStart(RegistryOps.create(NbtOps.INSTANCE, level.registryAccess()), BeltManager.get(level)).getOrThrow();
    }

    private static void dropped(GameTestHelper helper, BlockPos at, String when) {
        helper.assertItemEntityCountIs(Items.REDSTONE, at, 1.5, 1);
        forgotten(helper, at, when);
        helper.killAllEntitiesOfClass(ItemEntity.class);
    }

    private static void forgotten(GameTestHelper helper, BlockPos at, String when) {
        long position = helper.absolutePos(at).asLong();
        long[] sensors = saved(helper.getLevel()).getCompoundOrEmpty("stores").getCompoundOrEmpty("belts").getLongArray("sensor_cells").orElseThrow();
        helper.assertFalse(LongStream.of(sensors).anyMatch(sensor -> sensor == position), "the store still has a sensor " + when);
    }

    /** At the edge of what is loaded, a solid block between the sensor and the next chunk. */
    private static void loadsNothing(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        ChunkPos chunk = ChunkPos.containing(helper.absolutePos(AT).east(1600));
        level.getChunk(chunk.x(), chunk.z());
        BlockPos at = chunk.getBlockAt(14, helper.absolutePos(AT).getY(), 8);
        int quiet = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
        BlockState belt = belt(NORTH, BeltShape.STRAIGHT);
        level.setBlock(at, belt.setValue(BeltBlock.PORT, CargoPortSide.SENSOR), quiet);
        level.setBlock(at.east(), Blocks.STONE.defaultBlockState(), quiet);
        helper.assertFalse(level.hasChunk(chunk.x() + 1, chunk.z()), "the next chunk is not loaded before");
        level.setBlock(at, belt, quiet);
        helper.assertFalse(level.hasChunk(chunk.x() + 1, chunk.z()), "a change of the reading loads no chunk");
        level.setBlock(at, Blocks.AIR.defaultBlockState(), quiet);
        helper.succeed();
    }

    private static void drops(GameTestHelper helper) {
        BlockPos at = AT;
        sensorBelt(helper, at);
        helper.setBlock(at.south(), belt(NORTH, BeltShape.STRAIGHT));
        helper.assertBlockProperty(at, BeltBlock.SHAPE, BeltShape.CURVE_RIGHT);
        helper.assertBlockProperty(at, BeltBlock.PORT, CargoPortSide.NONE);
        dropped(helper, at, "on a curve");
        helper.setBlock(at.south(), Blocks.AIR);

        helper.setBlock(at, Blocks.AIR);
        sensorBelt(helper, at);
        helper.setBlock(at, helper.getBlockState(at).setValue(BeltBlock.SHAPE, BeltShape.RAMP_UP));
        helper.assertBlockProperty(at, BeltBlock.PORT, CargoPortSide.NONE);
        dropped(helper, at, "on a ramp");

        helper.setBlock(at, Blocks.AIR);
        sensorBelt(helper, at);
        helper.setBlock(at.east(), Blocks.CHEST);
        build(helper, builder -> {
            builder.player().setGameMode(GameType.SURVIVAL);
            // otherwise the chest opens
            builder.player().setShiftKeyDown(true);
            builder.click(ModItems.CARGO_PORT.get(), at.east(), WEST);
        });
        helper.assertBlockProperty(at, BeltBlock.PORT, CargoPortSide.EAST);
        dropped(helper, at, "with a port");
        helper.setBlock(at.east(), Blocks.AIR);

        helper.setBlock(at, Blocks.AIR);
        helper.killAllEntitiesOfClass(ItemEntity.class);
        sensorBelt(helper, at);
        build(helper, builder -> {
            builder.player().setGameMode(GameType.SURVIVAL);
            builder.junction(at, EAST);
        });
        dropped(helper, at, "with a junction");

        helper.setBlock(at, Blocks.AIR);
        sensorBelt(helper, at);
        helper.setBlock(at, ModBlocks.CARGO_VOID.get());
        // a command drops nothing
        helper.assertItemEntityNotPresent(Items.REDSTONE, at, 2);
        forgotten(helper, at, "with a void");

        helper.setBlock(at, Blocks.AIR);
        helper.killAllEntitiesOfClass(ItemEntity.class);
        sensorBelt(helper, at);
        // in creative
        build(helper, builder -> builder.junction(at, EAST));
        helper.assertItemEntityNotPresent(Items.REDSTONE, at, 2);
        forgotten(helper, at, "with a junction in creative");

        helper.setBlock(at, Blocks.AIR);
        sensorBelt(helper, at);
        helper.getLevel().destroyBlock(helper.absolutePos(at), true);
        helper.assertItemEntityCountIs(ModItems.RAPID_BELT.get(), at, 1.5, 1);
        dropped(helper, at, "without a belt");
        helper.succeed();
    }

    /** Whatever stands around it, a passing package gives no signal that reaches the belt. */
    private static void neverItself(GameTestHelper helper) {
        line(helper, AT, ModBlocks.RAPID_BELT.get());
        comparator(helper, AT);
        // a second comparator reads it through a solid block
        helper.setBlock(AT.south(), Blocks.STONE);
        helper.setBlock(AT.south(2).below(), Blocks.STONE);
        helper.setBlock(AT.south(2), Blocks.COMPARATOR.defaultBlockState().setValue(ComparatorBlock.FACING, NORTH));
        helper.setBlock(AT.above(), Blocks.REDSTONE_LAMP);
        Cargo cargo = new Cargo(helper).feed(AT.west(3), Items.IRON_INGOT).end(AT.east(2), "end");
        int[] given = new int[2];
        helper.onEachTick(() -> {
            helper.assertBlockProperty(AT, BeltBlock.UNLINKED, false);
            for (Direction side : Direction.values()) {
                helper.assertValueEqual(helper.getLevel().getSignal(helper.absolutePos(AT), side), 0, "signal of the belt");
            }
            given[0] = Math.max(given[0], output(helper, AT));
            given[1] = Math.max(given[1], helper.getBlockEntity(AT.south(2), ComparatorBlockEntity.class).getOutputSignal());
        });
        helper.runAfterDelay(300, () -> {
            helper.assertValueEqual(given[0], 1, "read beside the belt");
            helper.assertValueEqual(given[1], 1, "read through the block");
            helper.assertTrue(cargo.all("end") > 60, "runs on, got " + cargo.all("end"));
            helper.succeed();
        });
    }

    private static void breaks(GameTestHelper helper) {
        line(helper, AT, ModBlocks.RAPID_BELT.get());
        helper.setBlock(AT.south(), Blocks.REDSTONE_BLOCK);
        Cargo cargo = new Cargo(helper).feed(AT.west(3), Items.IRON_INGOT).end(AT.east(2), "end");
        BlockPos absolute = helper.absolutePos(AT);
        helper.runAfterDelay(80, () -> {
            cargo.nothing("end");
            build(helper, builder -> {
                builder.player().setGameMode(GameType.SURVIVAL);
                builder.player().snapTo(absolute.getX() + 0.5, absolute.getY(), absolute.getZ() - 1.5);
                // the mark in the northern rail
                builder.player().lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atLowerCornerOf(absolute).add(0.5, 3.5 / 16.0, 3 / 16.0));
                builder.player().gameMode.destroyBlock(absolute);
            });
            helper.assertBlockProperty(AT, BeltBlock.PORT, CargoPortSide.NONE);
            helper.assertBlockProperty(AT, BeltBlock.UNLINKED, false);
            helper.assertItemEntityNotPresent(ModItems.RAPID_BELT.get(), AT, 2);
            dropped(helper, AT, "without a sensor");
        });
        helper.runAfterDelay(150, () -> {
            helper.assertTrue(cargo.all("end") > 10, "the belt runs on without it, got " + cargo.all("end"));
            BlockPos other = AT.north(3);
            sensorBelt(helper, other);
            BlockPos beside = helper.absolutePos(other);
            build(helper, builder -> {
                builder.player().setGameMode(GameType.SURVIVAL);
                builder.player().snapTo(beside.getX() + 0.5, beside.getY(), beside.getZ() + 2.5);
                builder.player().lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atLowerCornerOf(beside).add(0.9, 4 / 16.0, 13 / 16.0));
                builder.player().gameMode.destroyBlock(beside);
            });
            helper.assertBlockPresent(Blocks.AIR, other);
            helper.assertItemEntityCountIs(ModItems.RAPID_BELT.get(), other, 2, 1);
            helper.assertItemEntityCountIs(Items.REDSTONE, other, 2, 1);
            helper.succeed();
        });
    }

    private static void refused(GameTestHelper helper) {
        BlockPos chest = AT.south(2);
        TestStructures.placeChest(helper.getLevel(), helper.absolutePos(chest), List.of());
        helper.setBlock(chest.west(), TestStructures.portBelt(EAST, EAST));
        helper.setBlock(AT, belt(EAST, BeltShape.RAMP_UP));
        BlockPos curve = AT.north(3);
        helper.setBlock(curve.south(), belt(NORTH, BeltShape.STRAIGHT));
        helper.setBlock(curve, belt(EAST, BeltShape.STRAIGHT));
        helper.assertBlockProperty(curve, BeltBlock.SHAPE, BeltShape.CURVE_RIGHT);
        BlockPos free = AT.west(3);
        helper.setBlock(free, belt(EAST, BeltShape.STRAIGHT));
        helper.setBlock(free.north().below(), Blocks.STONE);
        build(helper, builder -> {
            builder.player().setGameMode(GameType.SURVIVAL);
            // dust, and the item from older worlds
            for (Item sensor : List.of(Items.REDSTONE, ModItems.CARGO_SENSOR.get())) {
                for (BlockPos at : List.of(AT, chest.west(), curve, chest)) {
                    BlockState before = helper.getBlockState(at);
                    builder.click(sensor, at, at == chest ? EAST : UP);
                    helper.assertValueEqual(helper.getBlockState(at), before, "nothing changes at " + at.toShortString());
                    helper.assertValueEqual(builder.player().getMainHandItem().getCount(), 64, "in the hand");
                    builder.player().closeContainer();
                }
                helper.setBlock(free, belt(EAST, BeltShape.STRAIGHT));
                for (int click = 0; click < 2; click++) {
                    builder.click(sensor, free, click == 0 ? UP : NORTH);
                    helper.assertBlockProperty(free, BeltBlock.PORT, CargoPortSide.SENSOR);
                    helper.assertValueEqual(builder.player().getMainHandItem().getCount(), 63, "one used");
                    helper.assertBlockPresent(Blocks.AIR, free.north());
                }
            }
            helper.setBlock(free, belt(EAST, BeltShape.STRAIGHT));
            builder.player().setShiftKeyDown(true);
            builder.click(Items.REDSTONE, free, NORTH);
            helper.assertBlockProperty(free, BeltBlock.PORT, CargoPortSide.NONE);
            helper.assertBlockPresent(Blocks.REDSTONE_WIRE, free.north());
        });
        helper.succeed();
    }

    /** Blocks that change without telling the store or the comparator, as in a chunk that was not loaded. */
    private static void chunkBack(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        line(helper, AT, ModBlocks.RAPID_BELT.get());
        helper.setBlock(AT.south(), Blocks.REDSTONE_BLOCK);
        BlockPos gone = AT.south(3);
        line(helper, gone, ModBlocks.RAPID_BELT.get());
        helper.setBlock(gone.south(), Blocks.REDSTONE_BLOCK);
        Cargo cargo = new Cargo(helper).feed(AT.west(3), Items.IRON_INGOT).feed(gone.west(3), Items.IRON_INGOT).end(gone.east(2), "gone");
        helper.runAfterDelay(80, () -> {
            helper.setBlock(AT.north().below(), Blocks.STONE);
            level.setBlock(helper.absolutePos(AT.north()), Blocks.COMPARATOR.defaultBlockState().setValue(ComparatorBlock.FACING, SOUTH),
                    Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
            level.setBlock(helper.absolutePos(gone), belt(EAST, BeltShape.STRAIGHT), Block.UPDATE_SKIP_ALL_SIDEEFFECTS);
            helper.assertValueEqual(output(helper, AT), 0, "the comparator knows nothing yet");
            cargo.nothing("gone");
            for (BlockPos at : List.of(AT, gone)) {
                BeltManager.onChunkLoad(level, ChunkPos.containing(helper.absolutePos(at)));
            }
        });
        helper.runAfterDelay(150, () -> {
            helper.assertValueEqual(output(helper, AT), 1, "the comparator caught up");
            helper.assertBlockProperty(AT, BeltBlock.UNLINKED, true);
            helper.assertTrue(cargo.all("gone") > 5, "a belt without a sensor runs on, got " + cargo.all("gone"));
            helper.succeed();
        });
    }

    private static void structure(GameTestHelper helper) {
        BlockPos origin = new BlockPos(0, 1, 0);
        TestStructures.ALL.get("sensor").place(helper.getLevel(), helper.absolutePos(origin));
        BlockPos reads = origin.offset(TestStructures.SENSOR_READS);
        BlockPos stopped = origin.offset(TestStructures.SENSOR_STOPPED);
        List<Integer> given = new ArrayList<>();
        helper.onEachTick(() -> given.add(output(helper, reads)));
        helper.succeedWhen(() -> {
            helper.assertValueEqual(helper.getBlockEntity(reads.east(TestStructures.RULES_CHEST), ChestBlockEntity.class).countItem(Items.IRON_INGOT),
                    TestStructures.RULES_FEED, "all arrive");
            helper.assertTrue(Collections.max(given) > 0, "the comparator read them");
            helper.assertValueEqual(output(helper, reads), 0, "nothing left to read");
            helper.assertTrue(output(helper, stopped) > 0, "one stands in the stopped beam");
            helper.assertBlockProperty(stopped, BeltBlock.UNLINKED, true);
            helper.assertTrue(helper.getBlockEntity(stopped.east(TestStructures.RULES_CHEST), ChestBlockEntity.class).isEmpty(), "nothing passes it");
        });
    }
}
