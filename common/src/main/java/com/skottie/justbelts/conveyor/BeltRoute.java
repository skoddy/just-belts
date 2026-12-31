package com.skottie.justbelts.conveyor;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;

import org.jspecify.annotations.Nullable;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.skottie.justbelts.port.CargoPortBlock;
import com.skottie.justbelts.registry.ModBlocks;
import com.skottie.linecore.BeltGraph;

import io.netty.buffer.ByteBuf;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Plans a belt route between two clicks, used for both the preview and placement.
 * <p>Routes are L-shaped, with ramps where needed ({@link RouteHeights}). Of the two possible L shapes, it prefers the
 * one that can be built, then fewer ramps, fewer curves, the player's {@link Bend}, and finally the longer axis first.
 */
public final class BeltRoute {
    public static final int MAX_LENGTH = 16;
    /**
     * Routes are planned further than they can be built, so the preview can show the length and the part that is too
     * far.
     */
    public static final int SHOWN_LENGTH = 64;
    /** Max height above both ends when crossing obstacles. */
    public static final int HOP = RouteHeights.HOP;

    private BeltRoute() {
    }

    /**
     * One end of a route.
     * @param direction fixed by an existing belt, port or junction
     * @param belt      the clicked belt, used for changing the tier ({@link #retier})
     */
    public record Anchor(BlockPos pos, Optional<Direction> direction, Optional<BlockPos> belt) {
        public static final Codec<Anchor> CODEC = RecordCodecBuilder.create(instance -> instance.group(
                BlockPos.CODEC.fieldOf("pos").forGetter(Anchor::pos),
                Direction.CODEC.optionalFieldOf("direction").forGetter(Anchor::direction),
                BlockPos.CODEC.optionalFieldOf("belt").forGetter(Anchor::belt)
        ).apply(instance, Anchor::new));
        public static final StreamCodec<ByteBuf, Anchor> STREAM_CODEC = StreamCodec.composite(
                BlockPos.STREAM_CODEC, Anchor::pos,
                ByteBufCodecs.optional(Direction.STREAM_CODEC), Anchor::direction,
                ByteBufCodecs.optional(BlockPos.STREAM_CODEC), Anchor::belt,
                Anchor::new);

        public Anchor(BlockPos pos, Optional<Direction> direction) {
            this(pos, direction, Optional.empty());
        }
    }

    /** {@code free} is true if a belt can be placed there. */
    public record Step(BlockPos pos, Direction facing, BeltShape shape, boolean free) {
    }

    /**
     * {@code complete}: reaches the end horizontally. {@code reaches}: also reaches its height. {@code bend}: axis of
     * the first leg, or null if there was only one possible shape.
     */
    public record Route(List<Step> steps, boolean complete, boolean reaches, Direction.@Nullable Axis bend) {
        public boolean placeable() {
            return clear() && !tooLong();
        }

        /** Buildable apart from its length. */
        public boolean clear() {
            return complete && reaches && steps.stream().allMatch(Step::free);
        }

        public boolean tooLong() {
            return !complete || steps.size() > MAX_LENGTH;
        }

        /** More than one block of height per block of distance. Needs a lift. */
        public boolean tooSteep() {
            return complete && !reaches;
        }

        /** Display text, e.g. "64+" if it was not planned to the end. */
        public String length() {
            return complete ? Integer.toString(steps.size()) : steps.size() + "+";
        }

        int blocked() {
            return (int) steps.stream().filter(step -> !step.free()).count();
        }

        int curves() {
            return (int) steps.stream().filter(step -> step.shape().isCurve()).count();
        }

        int ramps() {
            return (int) steps.stream().filter(step -> step.shape().isRamp()).count();
        }
    }

    /**
     * Player's choice for the L shape. A choice made by looking gives way to a better route, one made with the key does
     * not.
     */
    public enum Bend {
        NONE(null, false),
        X(Direction.Axis.X, false),
        Z(Direction.Axis.Z, false),
        FORCED_X(Direction.Axis.X, true),
        FORCED_Z(Direction.Axis.Z, true);

        public static final StreamCodec<ByteBuf, Bend> STREAM_CODEC =
                ByteBufCodecs.idMapper(id -> values()[Math.floorMod(id, values().length)], Bend::ordinal);

        private final Direction.@Nullable Axis first;
        private final boolean forced;

        Bend(Direction.@Nullable Axis first, boolean forced) {
            this.first = first;
            this.forced = forced;
        }

        public Direction.@Nullable Axis first() {
            return first;
        }

        public boolean forced() {
            return forced;
        }

        public static Bend of(Direction.Axis first, boolean forced) {
            return first == Direction.Axis.X ? forced ? FORCED_X : X : forced ? FORCED_Z : Z;
        }
    }

    public static BeltLinks.Lookup lookup(BlockGetter level) {
        return new BeltLinks.Lookup() {
            @Override
            public int beltAt(long position) {
                BlockState state = level.getBlockState(BlockPos.of(position));
                return state.getBlock() instanceof BeltBlock ? BeltBlock.packed(state) : BeltLinks.NONE;
            }

            @Override
            public int junctionAt(long position) {
                BlockState state = level.getBlockState(BlockPos.of(position));
                return state.getBlock() instanceof CargoJunctionBlock ? CargoJunctionBlock.packed(state) : BeltLinks.NONE;
            }

            @Override
            public boolean voidAt(long position) {
                return level.getBlockState(BlockPos.of(position)).getBlock() instanceof CargoVoidBlock;
            }

            @Override
            public boolean warehouseAt(long position) {
                return level.getBlockState(BlockPos.of(position)).is(ModBlocks.CARGO_WAREHOUSE.get());
            }

            @Override
            public int liftAt(long position) {
                BlockState state = level.getBlockState(BlockPos.of(position));
                return state.getBlock() instanceof CargoLiftBlock ? CargoLiftBlock.packed(state) : BeltLinks.NONE;
            }

            @Override
            public long otherLiftEnd(long position) {
                long bottom = liftEnd(position, Direction.DOWN);
                return bottom == position ? liftEnd(position, Direction.UP) : bottom;
            }

            private long liftEnd(long position, Direction along) {
                long end = position;
                while (level.getBlockState(BlockPos.of(BlockPos.offset(end, along))).getBlock() instanceof CargoLiftBlock) {
                    end = BlockPos.offset(end, along);
                }
                return end;
            }

            @Override
            public boolean portAt(long position, Direction store) {
                return CargoPortBlock.portAt(level.getBlockState(BlockPos.of(position))) == store.getOpposite();
            }
        };
    }

    /** Direction out of a port that has no belt yet, or null. */
    public static @Nullable Direction lonePortAt(BlockGetter level, BlockPos block) {
        BlockState state = level.getBlockState(block);
        return state.getBlock() instanceof CargoPortBlock ? state.getValue(CargoPortBlock.FACING) : null;
    }

    public static Anchor start(BlockGetter level, BlockPos clicked, Direction face) {
        Anchor start = startAt(level, clicked, face);
        return level.getBlockState(clicked).getBlock() instanceof BeltBlock
                ? new Anchor(start.pos(), start.direction(), Optional.of(clicked)) : start;
    }

    /** Snaps the start to junctions, ports, open belt ends and lift outlets. */
    private static Anchor startAt(BlockGetter level, BlockPos clicked, Direction face) {
        if (isJunctionSide(level, clicked, face)) {
            return new Anchor(clicked.relative(face), Optional.of(face));
        }
        Direction port = lonePortAt(level, clicked);
        if (port != null) {
            return new Anchor(clicked, Optional.of(port));
        }
        BeltLinks.Lookup belts = lookup(level);
        int belt = belts.beltAt(clicked.asLong());
        if (belt != BeltLinks.NONE && BeltLinks.next(belts, clicked.asLong(), belt) == BeltGraph.NOWHERE) {
            Direction facing = BeltLinks.facing(belt);
            BlockPos ahead = clicked.relative(facing);
            return new Anchor(BeltLinks.shape(belt) == BeltShape.RAMP_UP ? ahead.above() : ahead, Optional.of(facing));
        }
        int lift = belts.liftAt(clicked.asLong());
        if (lift != BeltLinks.NONE && LiftLinks.part(lift) == LiftPart.OUTLET && LiftLinks.way(lift) == face) {
            return new Anchor(clicked.relative(face), Optional.of(face));
        }
        BlockPos spot = spot(level, clicked, face);
        // clicking the ground next to a port in the same block also counts
        Direction spotPort = lonePortAt(level, spot);
        return new Anchor(spot, spotPort != null ? Optional.of(spotPort) : outletInto(level, belts, spot));
    }

    /** Direction of the only output next to {@code spot}, empty if there is none or more than one. */
    private static Optional<Direction> outletInto(BlockGetter level, BeltLinks.Lookup belts, BlockPos spot) {
        return only(way -> {
            long beside = spot.relative(way.getOpposite()).asLong();
            int belt = belts.beltAt(beside);
            int lift = belts.liftAt(beside);
            return belt != BeltLinks.NONE && BeltLinks.facing(belt) == way && !BeltLinks.shape(belt).isRamp()
                    && BeltLinks.next(belts, beside, belt) == BeltGraph.NOWHERE
                    || lift != BeltLinks.NONE && LiftLinks.part(lift) == LiftPart.OUTLET && LiftLinks.way(lift) == way
                    || BeltLinks.junctionGivesTo(belts, beside, way);
        });
    }

    /** Direction of the only input next to {@code spot}, empty if there is none or more than one. */
    private static Optional<Direction> inletFrom(BeltLinks.Lookup belts, BlockPos spot) {
        return only(way -> {
            long beside = spot.relative(way).asLong();
            int belt = belts.beltAt(beside);
            int lift = belts.liftAt(beside);
            return belt != BeltLinks.NONE && BeltLinks.facing(belt) == way && BeltLinks.shape(belt) == BeltShape.STRAIGHT
                    || lift != BeltLinks.NONE && LiftLinks.part(lift) == LiftPart.INLET && LiftLinks.way(lift) == way
                    || BeltLinks.junctionTakesFrom(belts, beside, way.getOpposite()) || BeltLinks.takesAll(belts, beside);
        });
    }

    private static Optional<Direction> only(Predicate<Direction> holds) {
        Direction found = null;
        for (Direction way : Direction.Plane.HORIZONTAL) {
            if (holds.test(way)) {
                if (found != null) {
                    return Optional.empty();
                }
                found = way;
            }
        }
        return Optional.ofNullable(found);
    }

    /** Snaps the end to junctions, ports, lifts, open sides and backs of belts, and other inputs nearby. */
    public static Anchor end(BlockGetter level, BlockPos clicked, Direction face) {
        if (isJunctionSide(level, clicked, face) || isStoreBesideJunction(level, clicked, face)) {
            return new Anchor(clicked.relative(face), Optional.of(face.getOpposite()));
        }
        Direction port = lonePortAt(level, clicked);
        if (port != null) {
            return new Anchor(clicked, Optional.of(port.getOpposite()));
        }
        Block block = level.getBlockState(clicked).getBlock();
        BeltLinks.Lookup belts = lookup(level);
        if (face == Direction.UP && block instanceof BeltBlock) {
            int belt = belts.beltAt(clicked.asLong());
            Direction facing = BeltLinks.facing(belt);
            BlockPos behind = clicked.relative(facing.getOpposite());
            if (BeltLinks.shape(belt) == BeltShape.STRAIGHT && freeFor(level.getBlockState(behind))) {
                return new Anchor(behind, Optional.of(facing));
            }
        }
        boolean merges = face.getAxis().isHorizontal() && (block instanceof CargoLiftBlock || BeltLinks.takesAll(belts, clicked.asLong())
                || block instanceof BeltBlock && BeltLinks.takesNewFrom(belts, clicked.asLong(), face));
        BlockPos spot = spot(level, clicked, face);
        Direction spotPort = lonePortAt(level, spot);
        if (spotPort != null) {
            return new Anchor(spot, Optional.of(spotPort.getOpposite()));
        }
        return new Anchor(spot, merges ? Optional.of(face.getOpposite()) : inletFrom(belts, spot));
    }

    /** The clicked side of a junction decides, whatever else is beside the new belt. */
    private static boolean isJunctionSide(BlockGetter level, BlockPos clicked, Direction face) {
        return face.getAxis().isHorizontal() && level.getBlockState(clicked).getBlock() instanceof CargoJunctionBlock;
    }

    /** An end at a chest or the like, with room for one belt between it and a junction. */
    private static boolean isStoreBesideJunction(BlockGetter level, BlockPos clicked, Direction face) {
        return face.getAxis().isHorizontal() && level.getBlockState(clicked).hasBlockEntity() && freeFor(level.getBlockState(clicked.relative(face)))
                && isJunctionSide(level, clicked.relative(face, 2), face.getOpposite());
    }

    /** Clicked block if it can be replaced, otherwise the one next to the clicked face. */
    private static BlockPos spot(BlockGetter level, BlockPos clicked, Direction face) {
        return freeFor(level.getBlockState(clicked)) ? clicked : clicked.relative(face);
    }

    /** Replaceable and without fluid, including waterlogged plants. */
    public static boolean freeFor(BlockState state) {
        return state.canBeReplaced() && state.getFluidState().isEmpty();
    }

    /**
     * Tier change along an existing line, in either direction. Null if both clicks are not on the same line or there is
     * nothing to change. In that case a new route is planned.
     */
    public static @Nullable Route retier(BlockGetter level, Anchor start, BlockPos clicked, Block belt) {
        if (start.belt().isEmpty()) {
            return null;
        }
        BeltLinks.Lookup belts = lookup(level);
        List<BlockPos> down = along(belts, start.belt().get(), clicked);
        List<BlockPos> up = along(belts, clicked, start.belt().get()).reversed();
        // on a loop both directions work, take the shorter one
        List<BlockPos> line = up.isEmpty() || !down.isEmpty() && down.size() <= up.size() ? down : up;
        if (line.stream().allMatch(pos -> level.getBlockState(pos).is(belt))) {
            return null;
        }
        List<Step> steps = line.stream().map(pos -> {
            BlockState state = level.getBlockState(pos);
            return new Step(pos, state.getValue(BeltBlock.FACING), state.getValue(BeltBlock.SHAPE), true);
        }).toList();
        return new Route(steps, true, true, null);
    }

    /**
     * Belts from {@code from} to {@code to} in travel direction. Empty if not reachable within {@link #SHOWN_LENGTH}.
     */
    private static List<BlockPos> along(BeltLinks.Lookup belts, BlockPos from, BlockPos to) {
        List<BlockPos> line = new ArrayList<>();
        long at = from.asLong();
        while (line.size() < SHOWN_LENGTH && at != BeltGraph.NOWHERE && belts.beltAt(at) != BeltLinks.NONE) {
            line.add(BlockPos.of(at));
            if (at == to.asLong()) {
                return line;
            }
            at = BeltLinks.next(belts, at, belts.beltAt(at));
        }
        return List.of();
    }

    public static Route plan(BlockGetter level, Anchor start, Anchor end, Direction look) {
        return plan(level, start, end, look, Bend.NONE);
    }

    /** @param look direction of a single belt if nothing else decides it */
    public static Route plan(BlockGetter level, Anchor start, Anchor end, Direction look, Bend bend) {
        int dx = end.pos().getX() - start.pos().getX();
        int dz = end.pos().getZ() - start.pos().getZ();
        if (dx == 0 || dz == 0) {
            return lay(level, start, end, look, moves(dx, dz, true), null);
        }
        Route alongX = lay(level, start, end, look, moves(dx, dz, true), Direction.Axis.X);
        Route alongZ = lay(level, start, end, look, moves(dx, dz, false), Direction.Axis.Z);
        if (bend.forced()) {
            return bend.first() == Direction.Axis.X ? alongX : alongZ;
        }
        Direction.Axis longer = Math.abs(dx) >= Math.abs(dz) ? Direction.Axis.X : Direction.Axis.Z;
        Comparator<Route> better = Comparator.comparing((Route route) -> !route.placeable())
                .thenComparingInt(Route::blocked)
                .thenComparingInt(Route::ramps)
                .thenComparingInt(Route::curves)
                .thenComparing(route -> route.bend() != bend.first())
                .thenComparing(route -> route.bend() != longer);
        return better.compare(alongX, alongZ) <= 0 ? alongX : alongZ;
    }

    private static Route lay(BlockGetter level, Anchor start, Anchor end, Direction look, List<Direction> moves, Direction.@Nullable Axis bend) {
        boolean complete = moves.size() < SHOWN_LENGTH;
        if (!complete) {
            moves = moves.subList(0, SHOWN_LENGTH - 1);
        }
        int count = moves.size() + 1;
        Direction[] ins = new Direction[count];
        Direction[] outs = new Direction[count];
        BlockPos[] ground = new BlockPos[count];
        boolean[] straight = new boolean[count];
        BlockPos pos = start.pos();
        for (int i = 0; i < count; i++) {
            ins[i] = i == 0 ? start.direction().orElse(null) : moves.get(i - 1);
            outs[i] = outgoing(moves, i, ins[i], end, look);
            straight[i] = ins[i] == null || ins[i] == outs[i];
            ground[i] = pos;
            if (i < moves.size()) {
                pos = pos.relative(moves.get(i));
            }
        }
        Map<Long, BlockState> states = new HashMap<>();
        RouteHeights.Profile profile = RouteHeights.plan(straight, start.pos().getY(), end.pos().getY(), (i, y, kind) -> {
            BlockPos at = ground[i].atY(y);
            BeltShape shape = shape(kind, ins[i], outs[i]);
            boolean room = freeFor(states.computeIfAbsent(at.asLong(), key -> level.getBlockState(at)))
                    || fitsPort(level, at, outs[i], shape);
            return !room || turnsBack(ins[i], outs[i]);
        });
        List<Step> steps = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            BlockPos at = ground[i].atY(profile.heights()[i]);
            BeltShape shape = shape(profile.kinds()[i], ins[i], outs[i]);
            boolean room = freeFor(level.getBlockState(at)) || fitsPort(level, at, outs[i], shape);
            steps.add(new Step(at, outs[i], shape, room && !turnsBack(ins[i], outs[i])));
        }
        return new Route(keepLines(level, steps), complete, profile.reaches(), bend);
    }

    private static BeltShape shape(RouteHeights.Kind kind, @Nullable Direction in, Direction out) {
        return switch (kind) {
            case UP -> BeltShape.RAMP_UP;
            case DOWN -> BeltShape.RAMP_DOWN;
            case LEVEL -> in == null || in == out ? BeltShape.STRAIGHT : out == in.getClockWise() ? BeltShape.CURVE_RIGHT : BeltShape.CURVE_LEFT;
        };
    }

    private static boolean turnsBack(@Nullable Direction in, Direction out) {
        return in != null && out == in.getOpposite();
    }

    /** Whether a belt fits into the port's block: level, and straight into or out of its store. */
    private static boolean fitsPort(BlockGetter level, BlockPos pos, Direction out, BeltShape shape) {
        Direction gate = lonePortAt(level, pos);
        return gate != null && shape == BeltShape.STRAIGHT && out.getAxis() == gate.getAxis();
    }

    /** Whether the route would turn in a port's block. */
    public static boolean curvesAtPort(BlockGetter level, Route route) {
        return route.steps().stream().anyMatch(step -> step.shape().isCurve() && lonePortAt(level, step.pos()) != null);
    }

    /** Marks steps as blocked if they would redirect an existing belt ({@link BeltLinks#takesOver}). */
    private static List<Step> keepLines(BlockGetter level, List<Step> steps) {
        BeltLinks.Lookup before = lookup(level);
        Map<Long, Integer> laid = new HashMap<>();
        for (Step step : steps) {
            laid.put(step.pos().asLong(), BeltLinks.pack(step.facing(), step.shape()));
        }
        BeltLinks.Lookup after = withBelts(before, laid, true);
        return steps.stream().map(step -> step.free() && BeltLinks.takesOver(before, after, step.pos().asLong())
                ? new Step(step.pos(), step.facing(), step.shape(), false) : step).toList();
    }

    /**
     * Overlays the planned belts on {@code world}. With {@code replaces}, they hide junctions, cargo voids and lifts in the
     * same block. Ports are not included.
     */
    public static BeltLinks.Lookup withBelts(BeltLinks.Lookup world, Map<Long, Integer> laid, boolean replaces) {
        return new BeltLinks.Lookup() {
            @Override
            public int beltAt(long position) {
                Integer belt = laid.get(position);
                return belt != null ? belt : world.beltAt(position);
            }

            @Override
            public int junctionAt(long position) {
                return replaces && laid.containsKey(position) ? BeltLinks.NONE : world.junctionAt(position);
            }

            @Override
            public boolean voidAt(long position) {
                return !(replaces && laid.containsKey(position)) && world.voidAt(position);
            }

            @Override
            public boolean warehouseAt(long position) {
                return !(replaces && laid.containsKey(position)) && world.warehouseAt(position);
            }

            @Override
            public int liftAt(long position) {
                return replaces && laid.containsKey(position) ? BeltLinks.NONE : world.liftAt(position);
            }

            @Override
            public long otherLiftEnd(long position) {
                return world.otherLiftEnd(position);
            }
        };
    }

    private static Direction outgoing(List<Direction> moves, int index, @Nullable Direction in, Anchor end, Direction look) {
        if (index < moves.size()) {
            return moves.get(index);
        }
        Direction wanted = end.direction().orElse(in != null ? in : look);
        // never turn back on itself
        return in != null && wanted == in.getOpposite() ? in : wanted;
    }

    /** Horizontal moves, one axis after the other. */
    private static List<Direction> moves(int dx, int dz, boolean xFirst) {
        Direction alongX = dx > 0 ? Direction.EAST : Direction.WEST;
        Direction alongZ = dz > 0 ? Direction.SOUTH : Direction.NORTH;
        List<Direction> moves = new ArrayList<>();
        addMoves(moves, xFirst ? alongX : alongZ, Math.abs(xFirst ? dx : dz));
        addMoves(moves, xFirst ? alongZ : alongX, Math.abs(xFirst ? dz : dx));
        return moves;
    }

    private static void addMoves(List<Direction> moves, Direction direction, int count) {
        for (int i = 0; i < count && moves.size() <= SHOWN_LENGTH; i++) {
            moves.add(direction);
        }
    }
}
