package com.skottie.justbelts.dev;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

import org.jspecify.annotations.Nullable;

import com.skottie.justbelts.port.PortStore;
import com.skottie.justbelts.conveyor.BeltStore;
import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.dev.creative.CreativeBlocks;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.registry.ModBlocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.loading.FMLPaths;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/**
 * Benchmark for the server tick time. Compares an empty level with one containing {@code count} belts or ports. Run
 * with {@code /justbelts-dev bench <count> <mix>} or headless with {@code ./gradlew runBench}. Results are written to
 * {@code bench-results.txt}.
 * <p>Each 9x9 tile contains either a belt loop, eight chest-to-chest lines, a loop with splitters and mergers, or a warehouse with ports
 * that order from it.
 */
public final class BeltBench {
    /** {@code <count>:<mix>}, runs only the benchmark on the GameTest server. */
    public static final String PROPERTY = "justbelts.dev.bench";
    /** Upper limit, the test ends when the benchmark is done. */
    public static final int MAX_TICKS = 5_000;

    private static final int EMPTY_TICKS = 100;
    private static final int SETTLE_TICKS = 300;
    private static final int MEASURE_TICKS = 600;
    private static final int TILE = 9;

    private static @Nullable Run active;
    private static @Nullable Layout last;
    private static long tickStart;

    private BeltBench() {
    }

    /** One tile has 24 belts, 16 ports, 27 belts with 6 junctions, or 7 ports with four orders each. */
    private enum Kind {
        BELT(24),
        PORT(16),
        /** Counts belts. */
        JUNCTION(27),
        /** Counts ports. */
        ORDERS(7);

        private final int perTile;

        Kind(int perTile) {
            this.perTile = perTile;
        }
    }

    private static final int LOOP_RADIUS = 3;
    /** Half full, so it keeps moving. */
    private static final int LOOP_CARGO = 36;
    /** Half full, a full one could stand. */
    private static final int JUNCTION_CARGO = 14;
    private static final List<Item> ORDERED = List.of(Items.IRON_INGOT, Items.COPPER_INGOT, Items.GOLD_INGOT, Items.COAL);
    private static final int[] LINE_ROWS = {-4, -3, -2, -1, 1, 2, 3, 4};

    /** Share of each kind. */
    public enum Mix {
        /** Counts belts. */
        BELTS(Map.of(Kind.BELT, 1.0)),
        /** Counts ports. */
        PORTS(Map.of(Kind.PORT, 1.0)),
        LOGISTICS(Map.of(Kind.BELT, 0.8, Kind.PORT, 0.2)),
        JUNCTIONS(Map.of(Kind.JUNCTION, 0.8, Kind.PORT, 0.2)),
        WAREHOUSES(Map.of(Kind.BELT, 0.8, Kind.PORT, 0.1, Kind.ORDERS, 0.1));

        private final Map<Kind, Double> shares;

        Mix(Map<Kind, Double> shares) {
            this.shares = new EnumMap<>(shares);
        }

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static @Nullable Mix byId(String id) {
            return Arrays.stream(values()).filter(mix -> mix.id().equals(id)).findFirst().orElse(null);
        }
    }

    public static boolean running() {
        return active != null;
    }

    /**
     * @param origin center of the first tile
     * @param report receives the result
     * @param done   called at the end
     */
    public static void start(ServerLevel level, BlockPos origin, int count, Mix mix, Consumer<String> report, Runnable done) {
        active = new Run(level, origin, count, mix, report, done);
    }

    /** Removes the structures of the last run and unloads its chunks. */
    public static boolean clear() {
        if (last == null) {
            return false;
        }
        last.clear();
        last = null;
        return true;
    }

    static void onTickStart(ServerTickEvent.Pre event) {
        tickStart = System.nanoTime();
    }

    static void onTickEnd(ServerTickEvent.Post event) {
        long nanos = System.nanoTime() - tickStart;
        if (active != null && active.tick(nanos)) {
            active = null;
        }
    }

    private static final class Layout {
        private final ServerLevel level;
        private final List<BlockPos> tiles = new ArrayList<>();
        private final Set<ChunkPos> chunks = new LinkedHashSet<>();

        Layout(ServerLevel level, BlockPos origin, int tileCount) {
            this.level = level;
            int side = (int) Math.ceil(Math.sqrt(tileCount));
            for (int i = 0; i < tileCount; i++) {
                BlockPos center = origin.offset(i % side * TILE, 0, i / side * TILE);
                tiles.add(center);
                for (int dx = -TILE / 2; dx <= TILE / 2; dx += TILE - 1) {
                    for (int dz = -TILE / 2; dz <= TILE / 2; dz += TILE - 1) {
                        chunks.add(ChunkPos.containing(center.offset(dx, 0, dz)));
                    }
                }
            }
            for (ChunkPos chunk : chunks) {
                level.setChunkForced(chunk.x(), chunk.z(), true);
                level.getChunk(chunk.x(), chunk.z());
            }
        }

        void clear() {
            for (BlockPos center : tiles) {
                for (BlockPos pos : BlockPos.betweenClosed(center.offset(-TILE / 2, 0, -TILE / 2), center.offset(TILE / 2, 3, TILE / 2))) {
                    if (!level.getBlockState(pos).isAir()) {
                        level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                    }
                }
            }
            for (ChunkPos chunk : chunks) {
                level.setChunkForced(chunk.x(), chunk.z(), false);
            }
        }
    }

    /** Phases: empty level, placing, settling, measuring. */
    private static final class Run {
        private final ServerLevel level;
        private final BlockPos origin;
        private final int count;
        private final Mix mix;
        private final Consumer<String> report;
        private final Runnable done;
        private final long[] empty = new long[EMPTY_TICKS];
        private final long[] loaded = new long[MEASURE_TICKS];
        private final List<BlockPos> targets = new ArrayList<>();
        private int age;
        private int tileCount;
        private int junctions;

        Run(ServerLevel level, BlockPos origin, int count, Mix mix, Consumer<String> report, Runnable done) {
            this.level = level;
            this.origin = origin;
            this.count = count;
            this.mix = mix;
            this.report = report;
            this.done = done;
        }

        /** Returns true when finished. */
        boolean tick(long nanos) {
            int tick = age++;
            if (tick < EMPTY_TICKS) {
                empty[tick] = nanos;
            } else if (tick == EMPTY_TICKS) {
                MemoryProbe.beforePlacing();
                place();
            } else if (tick > EMPTY_TICKS + SETTLE_TICKS) {
                int measured = tick - EMPTY_TICKS - SETTLE_TICKS - 1;
                if (measured == MEASURE_TICKS) {
                    finish();
                    return true;
                }
                loaded[measured] = nanos;
            }
            return false;
        }

        private void place() {
            Map<Kind, Integer> counts = new EnumMap<>(Kind.class);
            int placed = 0;
            for (Map.Entry<Kind, Double> share : mix.shares.entrySet()) {
                counts.put(share.getKey(), (int) (count * share.getValue()));
                placed += counts.get(share.getKey());
            }
            counts.merge(mix.shares.keySet().iterator().next(), count - placed, Integer::sum);
            for (Map.Entry<Kind, Integer> entry : counts.entrySet()) {
                tileCount += (int) Math.ceil((double) entry.getValue() / entry.getKey().perTile);
            }
            Layout layout = new Layout(level, origin, tileCount);
            last = layout;
            int tile = 0;
            for (Map.Entry<Kind, Integer> entry : counts.entrySet()) {
                int left = entry.getValue();
                while (left > 0) {
                    BlockPos center = layout.tiles.get(tile++);
                    int here = switch (entry.getKey()) {
                        case BELT -> placeLoop(center, Math.min(left, Kind.BELT.perTile));
                        case PORT -> placeLines(center, Math.min(left, Kind.PORT.perTile));
                        case JUNCTION -> placeJunctions(center);
                        case ORDERS -> placeOrders(center);
                    };
                    left -= here;
                }
            }
        }

        private int placeLoop(BlockPos center, int blocks) {
            for (int step = 0; step < blocks; step++) {
                BlockPos pos = center.offset(ringX(step), 0, ringZ(step));
                level.setBlockAndUpdate(pos, ModBlocks.SIMPLE_BELT.get().defaultBlockState()
                        .setValue(BeltBlock.FACING, ringFacing(center, pos)));
            }
            feedLoop(center.offset(-LOOP_RADIUS, 0, -LOOP_RADIUS), LOOP_CARGO);
            return blocks;
        }

        /**
         * A loop with two shortcuts that meet in the middle, always a whole tile:
         * <pre>
         * > > > S > > v
         * ^     v     v
         * ^     v     v
         * ^     M < < S
         * M < < S     v
         * ^     v     v
         * ^ < < M < < <
         * </pre>
         */
        private int placeJunctions(BlockPos center) {
            for (int step = 0; step < 8 * LOOP_RADIUS; step++) {
                BlockPos pos = center.offset(ringX(step), 0, ringZ(step));
                belt(pos, ringFacing(center, pos));
            }
            belt(center.north(2), Direction.SOUTH);
            belt(center.north(), Direction.SOUTH);
            belt(center.east(2), Direction.WEST);
            belt(center.east(), Direction.WEST);
            belt(center.south(2), Direction.SOUTH);
            belt(center.south().west(), Direction.WEST);
            belt(center.south().west(2), Direction.WEST);
            junction(center.north(3), TestStructures.splitter(Direction.EAST));
            junction(center.east(3), TestStructures.splitter(Direction.SOUTH));
            junction(center, TestStructures.merger(Direction.SOUTH));
            junction(center.south(), TestStructures.splitter(Direction.SOUTH));
            junction(center.south().west(3), TestStructures.merger(Direction.NORTH));
            junction(center.south(3), TestStructures.merger(Direction.WEST));
            feedLoop(center.offset(-LOOP_RADIUS, 0, -LOOP_RADIUS), JUNCTION_CARGO);
            return Kind.JUNCTION.perTile;
        }

        /**
         * A warehouse in the west and three splitters in a row, with a port at each of their outputs and at the end. What comes into the
         * voids behind them is gone at once, so all of them order without a break.
         */
        private int placeOrders(BlockPos center) {
            BlockPos warehouse = center.west(4);
            level.setBlockAndUpdate(warehouse, ModBlocks.CARGO_WAREHOUSE.get().defaultBlockState());
            for (int step = 1; step <= 6; step++) {
                belt(warehouse.east(step), Direction.EAST);
            }
            List<BlockPos> ports = new ArrayList<>();
            for (int step = 2; step <= 6; step += 2) {
                BlockPos junction = warehouse.east(step);
                junction(junction, ModBlocks.CARGO_JUNCTION.get().defaultBlockState());
                for (Direction side : List.of(Direction.NORTH, Direction.SOUTH)) {
                    belt(junction.relative(side), side);
                    ports.add(orderPort(junction.relative(side, 2), side));
                }
            }
            ports.add(orderPort(warehouse.east(7), Direction.EAST));
            for (Item item : ORDERED) {
                TestStructures.fill(level, warehouse, item, 10_000);
                ports.forEach(port -> TestStructures.order(level, port, ORDERED.indexOf(item), item, 64));
            }
            return Kind.ORDERS.perTile;
        }

        private BlockPos orderPort(BlockPos port, Direction way) {
            level.setBlockAndUpdate(port.relative(way), CreativeBlocks.VOID.get().defaultBlockState());
            TestStructures.placePort(level, port, way.getOpposite(), false);
            return port;
        }

        private void belt(BlockPos pos, Direction facing) {
            level.setBlockAndUpdate(pos, ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, facing));
        }

        private void junction(BlockPos pos, BlockState junction) {
            level.setBlockAndUpdate(pos, junction);
            junctions++;
        }

        private int placeLines(BlockPos center, int ports) {
            int lines = (ports + 1) / 2;
            for (int line = 0; line < lines; line++) {
                BlockPos start = center.offset(-4, 0, LINE_ROWS[line]);
                List<ItemStack> full = new ArrayList<>();
                for (int slot = 0; slot < 27; slot++) {
                    full.add(new ItemStack(Items.COBBLESTONE, 64));
                }
                TestStructures.placeChest(level, start, full);
                TestStructures.placeChest(level, start.east(8), List.of());
                targets.add(start.east(8));
                for (int step = 2; step <= 6; step++) {
                    level.setBlockAndUpdate(start.east(step), ModBlocks.SIMPLE_BELT.get().defaultBlockState()
                            .setValue(BeltBlock.FACING, Direction.EAST));
                }
                TestStructures.placePort(level, start.east(), Direction.EAST, true);
                TestStructures.placePort(level, start.east(7), Direction.WEST, false);
            }
            return lines * 2;
        }

        private static int ringX(int step) {
            int side = 2 * LOOP_RADIUS;
            int along = step % side;
            return switch (step / side) {
                case 0 -> -LOOP_RADIUS + along;
                case 1 -> LOOP_RADIUS;
                case 2 -> LOOP_RADIUS - along;
                default -> -LOOP_RADIUS;
            };
        }

        private static int ringZ(int step) {
            int side = 2 * LOOP_RADIUS;
            int along = step % side;
            return switch (step / side) {
                case 0 -> -LOOP_RADIUS;
                case 1 -> -LOOP_RADIUS + along;
                case 2 -> LOOP_RADIUS;
                default -> LOOP_RADIUS - along;
            };
        }

        private static Direction ringFacing(BlockPos center, BlockPos pos) {
            int dx = pos.getX() - center.getX();
            int dz = pos.getZ() - center.getZ();
            if (dz == -LOOP_RADIUS && dx < LOOP_RADIUS) {
                return Direction.EAST;
            }
            if (dx == LOOP_RADIUS && dz < LOOP_RADIUS) {
                return Direction.SOUTH;
            }
            if (dz == LOOP_RADIUS && dx > -LOOP_RADIUS) {
                return Direction.WEST;
            }
            return Direction.NORTH;
        }

        private void feedLoop(BlockPos start, int cargo) {
            BeltManager manager = BeltManager.get(level);
            BeltStore.of(manager).graph().addFeedPoint(start.asLong());
            // stops if the loop is cleared while filling
            TestStructures.feedBelt(manager, start.asLong(),
                    new ArrayDeque<>(Collections.nCopies(cargo, manager.items().idOf(ItemKey.of(Items.COBBLESTONE)))));
        }

        private void finish() {
            MemoryProbe.afterPlacing(count);
            int arrived = 0;
            for (BlockPos target : targets) {
                arrived += Math.max(0, TestStructures.count(level, target));
            }
            BeltManager manager = BeltManager.get(level);
            String result = String.format(Locale.ROOT, "%s %s: %d belts, %d ports, %d junctions, %d tiles, %d chunks, %d items arrived, %d lines awake | empty %.2f ms | loaded avg %.2f ms, p50 %.2f, p95 %.2f, max %.2f",
                    DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm").format(LocalDateTime.now()), mix.id(), BeltStore.of(manager).count(),
                    PortStore.of(manager).count(), junctions, tileCount, last == null ? 0 : last.chunks.size(), arrived, BeltStore.of(manager).graph().awakeLines(),
                    average(empty), average(loaded), percentile(loaded, 0.50), percentile(loaded, 0.95), percentile(loaded, 1));
            report.accept(result);
            JustBelts.LOGGER.info("[bench] {}", result);
            try {
                Files.writeString(FMLPaths.GAMEDIR.get().resolve(Path.of("bench-results.txt")), result + System.lineSeparator(),
                        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            } catch (IOException exception) {
                JustBelts.LOGGER.error("Could not write the benchmark result", exception);
            }
            done.run();
        }

        private static double average(long[] nanos) {
            return Arrays.stream(nanos).average().orElse(0) / 1_000_000;
        }

        private static double percentile(long[] nanos, double share) {
            long[] sorted = nanos.clone();
            Arrays.sort(sorted);
            return sorted[Math.min(sorted.length - 1, (int) (sorted.length * share))] / 1_000_000.0;
        }
    }
}
