package com.skottie.justbelts.conveyor;

import java.util.Map;
import java.util.Arrays;
import java.util.function.Consumer;
import java.util.function.LongConsumer;

import org.jspecify.annotations.Nullable;

import com.skottie.justbelts.common.Parcel;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.manager.EntryStore;
import com.skottie.justbelts.manager.StoreKey;
import com.skottie.justbelts.port.CargoPortSide;
import com.skottie.justbelts.port.PortStore;
import com.skottie.linecore.BeltGraph;

import it.unimi.dsi.fastutil.longs.Long2IntOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import it.unimi.dsi.fastutil.longs.LongArrayList;
import it.unimi.dsi.fastutil.longs.LongSet;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/**
 * All belts, junctions and lifts of a level, with the {@link BeltGraph} that moves the cargo. Neighbors are looked up
 * here and not in the world, so belts work across unloaded chunks. Cargo ids come from the {@link
 * com.skottie.justbelts.manager.ItemPalette}.
 */
public final class BeltStore extends EntryStore {
    /** Ends not computed yet. */
    private static final byte UNKNOWN = -1;
    /** See {@link BeltLinks#pack}. */
    private int[] belts = new int[firstCapacity()];
    /** See {@link BeltEnds#pack}. Not in the block state, but changes still trigger neighbor updates. */
    private byte[] ends = new byte[firstCapacity()];
    private final BeltGraph graph = new BeltGraph(this::lost, BeltStore::region);
    private final BeltSync sync;
    /** Facing by position. Filters and buffers are in the graph. */
    private final Long2ObjectOpenHashMap<Direction> splitters = new Long2ObjectOpenHashMap<>();
    /** Facing by position. Filters and buffers are in the graph. */
    private final Long2ObjectOpenHashMap<Direction> mergers = new Long2ObjectOpenHashMap<>();
    /** See {@link LiftLinks#pack}. */
    private final Long2IntOpenHashMap lifts = new Long2IntOpenHashMap();
    /** Bottom blocks of lifts waiting to start, stop or turn. They switch when a tray is at the gate. */
    private final LongOpenHashSet changing = new LongOpenHashSet();
    private final BeltLinks.Lookup lookup = new BeltLinks.Lookup() {
        @Override
        public int beltAt(long position) {
            int id = idAt(position);
            return id < 0 ? BeltLinks.NONE : belts[id];
        }

        @Override
        public @Nullable Direction splitterAt(long position) {
            return splitters.get(position);
        }

        @Override
        public @Nullable Direction mergerAt(long position) {
            return mergers.get(position);
        }

        @Override
        public int liftAt(long position) {
            return lifts.get(position);
        }

        @Override
        public boolean portAt(long position, Direction store) {
            int id = PortStore.of(manager).idAt(position);
            return id >= 0 && PortStore.of(manager).gate(id) == store.getOpposite();
        }
    };
    public static final StoreKey<BeltStore> KEY = new StoreKey<>("belts", BeltStore::new);

    public static BeltStore of(BeltManager manager) {
        return manager.store(KEY);
    }

    public static BeltStore in(ServerLevel level) {
        return of(BeltManager.get(level));
    }

    public BeltStore(BeltManager manager) {
        super(manager);
        sync = new BeltSync(manager);
        lifts.defaultReturnValue(BeltLinks.NONE);
        // filters ignore the stack size
        graph.setKindMask(Parcel.KIND_MASK);
        // resolved per package, the filters are not loaded yet at this point
        graph.setCargoMatcher((filter, cargo) -> manager.filters().passes(filter, cargo));
        // outputs are identified by the neighboring block, a falling ramp starts one block lower
        graph.setOutletKey((junction, first) -> BlockPos.getY(first) < BlockPos.getY(junction) ? BlockPos.offset(first, Direction.UP) : first);
    }

    public BeltGraph graph() {
        return graph;
    }

    BeltSync sync() {
        return sync;
    }

    /** Lines are split at 64x64 regions to keep the segments sent to players small. */
    private static long region(long position) {
        return (long) (BlockPos.getX(position) >> 6) << 32 | BlockPos.getZ(position) >> 6 & 0xFFFFFFFFL;
    }

    /** {@link BeltLinks#NONE} if there is no belt. */
    public int beltAt(long pos) {
        return lookup.beltAt(pos);
    }

    @Override
    protected void grow(int size) {
        belts = Arrays.copyOf(belts, size);
        ends = Arrays.copyOf(ends, size);
    }

    /** Called when a belt block was placed or changed. */
    void placed(BlockPos pos, int belt) {
        boolean known = idAt(pos) >= 0;
        int id = addEntry(pos);
        if (!known) {
            ends[id] = (byte) BeltEnds.PLAIN.pack();
        }
        if (!known || belts[id] != belt) {
            belts[id] = belt;
            junctionChanged(pos.asLong());
        } else {
            // placing the same belt again (structures, /setblock) resets the block state, so show it again
            show(id);
        }
    }

    @Override
    public void remove(int id) {
        long position = pos[id];
        graph.removeBelt(position);
        super.remove(id);
        junctionChanged(position);
    }

    /** Relinks everything next to {@code position}. */
    private void junctionChanged(long position) {
        refreshAround(position);
        PortStore.of(manager).beltChanged(position);
    }

    void placedSplitter(BlockPos pos, Direction facing) {
        placedJunction(splitters, pos, facing, graph::addSplitter);
    }

    void removedSplitter(BlockPos pos) {
        removedJunction(splitters, pos);
    }

    void placedMerger(BlockPos pos, Direction facing) {
        placedJunction(mergers, pos, facing, graph::addMerger);
    }

    void removedMerger(BlockPos pos) {
        removedJunction(mergers, pos);
    }

    private void placedJunction(Long2ObjectOpenHashMap<Direction> junctions, BlockPos pos, Direction facing, LongConsumer addToGraph) {
        if (junctions.put(pos.asLong(), facing) == null) {
            addToGraph.accept(pos.asLong());
            junctionChanged(pos.asLong());
        }
    }

    private void removedJunction(Long2ObjectOpenHashMap<Direction> junctions, BlockPos pos) {
        if (junctions.remove(pos.asLong()) != null) {
            graph.removeSplitter(pos.asLong());
            junctionChanged(pos.asLong());
        }
    }

    /** {@link BeltLinks#NONE} if the block is not a working lift yet. */
    void placedLift(BlockPos pos, int lift) {
        long position = pos.asLong();
        if (lift == BeltLinks.NONE) {
            removedLift(pos);
            return;
        }
        int known = lifts.get(position);
        if (known != BeltLinks.NONE && LiftLinks.part(known) != LiftLinks.part(lift)) {
            graph.removeGate(position);
        }
        gate(position, LiftLinks.part(lift));
        // a block added to a running lift is out of step and restarts it (see inStep)
        int motion = known != BeltLinks.NONE ? known : lift;
        lifts.put(position, LiftLinks.withMotion(lift, LiftLinks.tier(motion), LiftLinks.running(motion)));
        refreshAround(position);
    }

    /**
     * The inlet releases packages in step with the trays. The outlet keeps the shaft moving while the belt after it is
     * briefly blocked.
     */
    private void gate(long position, LiftPart part) {
        if (part != LiftPart.SHAFT) {
            graph.addGate(position, part == LiftPart.INLET);
        }
    }

    void removedLift(BlockPos pos) {
        long position = pos.asLong();
        if (lifts.remove(position) != BeltLinks.NONE) {
            graph.removeGate(position);
            graph.removeBelt(position);
            // changing a lift drops its cargo and restarts it
            halt(BlockPos.offset(position, Direction.DOWN));
            halt(BlockPos.offset(position, Direction.UP));
            refreshAround(position);
        }
    }

    /** Stops the lift and drops its cargo. It restarts on the next tick if something feeds it. */
    private void halt(long position) {
        int lift = lifts.get(position);
        if (lift == BeltLinks.NONE) {
            return;
        }
        long bottom = bottomOf(position);
        long top = topOf(position);
        if (bottom != top) {
            apply(bottom, top, false, LiftLinks.down(lift), BeltTier.SIMPLE);
        }
    }

    private long bottomOf(long position) {
        long at = position;
        while (lifts.containsKey(BlockPos.offset(at, Direction.DOWN))) {
            at = BlockPos.offset(at, Direction.DOWN);
        }
        return at;
    }

    private long topOf(long position) {
        long at = position;
        while (lifts.containsKey(BlockPos.offset(at, Direction.UP))) {
            at = BlockPos.offset(at, Direction.UP);
        }
        return at;
    }

    private void linkLift(long position, int lift) {
        LiftPart part = LiftLinks.part(lift);
        long next = part == LiftPart.OUTLET ? unlessStanding(BeltLinks.next(lookup, position, LiftLinks.asBelt(lift))) : LiftLinks.ahead(position, lift);
        long from = part == LiftPart.INLET ? input(position, lift) : LiftLinks.behind(position, lift);
        graph.setBelt(position, next, from, LiftLinks.speed(lift));
    }

    /** Stopped lifts accept nothing, so lines end in front of them. */
    private long unlessStanding(long next) {
        int lift = next == BeltGraph.NOWHERE ? BeltLinks.NONE : lifts.get(next);
        return lift != BeltLinks.NONE && !LiftLinks.running(lift) ? BeltGraph.NOWHERE : next;
    }

    private boolean takesAway(long position, int lift) {
        return BeltLinks.next(lookup, position, BeltLinks.pack(LiftLinks.port(lift), BeltShape.STRAIGHT, LiftLinks.tier(lift))) != BeltGraph.NOWHERE;
    }

    /** Block that feeds this port, which can be a ramp one block below. */
    private long input(long position, int lift) {
        Direction side = LiftLinks.port(lift);
        long port = BlockPos.offset(position, side);
        long below = BlockPos.offset(port, Direction.DOWN);
        int belt = lookup.beltAt(below);
        return belt != BeltLinks.NONE && BeltLinks.shape(belt) == BeltShape.RAMP_UP && BeltLinks.facing(belt) == side.getOpposite() ? below : port;
    }

    private boolean feeds(long position, int lift) {
        Direction side = LiftLinks.port(lift);
        long from = input(position, lift);
        int belt = lookup.beltAt(from);
        if (belt != BeltLinks.NONE) {
            // ramps from below always feed the port, belts on the same level only if they point at it
            return from != BlockPos.offset(position, side) || BeltLinks.facing(belt) == side.getOpposite() && BeltLinks.shape(belt) != BeltShape.RAMP_UP;
        }
        int outlet = lifts.get(from);
        if (outlet != BeltLinks.NONE) {
            return LiftLinks.part(outlet) == LiftPart.OUTLET && LiftLinks.port(outlet) == side.getOpposite();
        }
        Direction splitter = lookup.splitterAt(from);
        return splitter != null && splitter != side || lookup.mergerAt(from) == side.getOpposite();
    }

    /** Tier of the belt feeding this port. Splitters have none, so the lift keeps its own. */
    private BeltTier feederTier(long position, int lift) {
        long from = input(position, lift);
        int belt = lookup.beltAt(from);
        if (belt != BeltLinks.NONE) {
            return BeltLinks.tier(belt);
        }
        int outlet = lifts.get(from);
        return outlet != BeltLinks.NONE ? LiftLinks.tier(outlet) : LiftLinks.tier(lift);
    }

    /**
     * Target state of a lift. It runs if exactly one end is fed and the other one has an exit, at the speed of the
     * feeding belt. A stopped lift takes its direction from what is connected, or keeps the old one if that is
     * ambiguous.
     */
    private record Motion(boolean running, boolean down, BeltTier tier) {
    }

    private Motion wanted(long bottom, long top) {
        int first = lifts.get(bottom);
        int last = lifts.get(top);
        boolean fromBottom = feeds(bottom, first);
        boolean fromTop = feeds(top, last);
        boolean up = fromBottom && !fromTop && takesAway(top, last);
        boolean down = fromTop && !fromBottom && takesAway(bottom, first);
        if (!up && !down) {
            // ignore lifts at the port, two stopped lifts would keep flipping each other
            boolean bottomFree = !liftAtPort(bottom, first);
            boolean topFree = !liftAtPort(top, last);
            boolean saysUp = bottomFree && fromBottom || topFree && takesAway(top, last);
            boolean saysDown = topFree && fromTop || bottomFree && takesAway(bottom, first);
            return new Motion(false, saysUp != saysDown ? saysDown : LiftLinks.down(first), BeltTier.SIMPLE);
        }
        long inlet = down ? top : bottom;
        return new Motion(true, down, feederTier(inlet, lifts.get(inlet)));
    }

    private boolean liftAtPort(long position, int lift) {
        return lifts.containsKey(BlockPos.offset(position, LiftLinks.port(lift)));
    }

    /**
     * Link state for the lamps of a lift end. {@link GateLink} is wrong if the connected block runs in the other
     * direction.
     */
    private GateLink liftLink(long position, int lift) {
        LiftPart part = LiftLinks.part(lift);
        if (part != LiftPart.INLET && part != LiftPart.OUTLET) {
            return GateLink.NONE;
        }
        boolean in = feeds(position, lift);
        boolean away = takesAway(position, lift);
        boolean inlet = part == LiftPart.INLET;
        if (inlet ? in : away) {
            long port = BlockPos.offset(position, LiftLinks.port(lift));
            boolean belt = lookup.beltAt(port) != BeltLinks.NONE || lookup.beltAt(BlockPos.offset(port, Direction.DOWN)) != BeltLinks.NONE;
            return belt ? GateLink.LINKED : GateLink.JOINED;
        }
        return (inlet ? away : in) ? GateLink.WRONG : GateLink.NONE;
    }

    /** Compares the lift with what its ends need and schedules the change ({@link #settle}). */
    private void check(long position) {
        long bottom = bottomOf(position);
        long top = topOf(position);
        if (bottom == top) {
            return;
        }
        int first = lifts.get(bottom);
        Motion wanted = wanted(bottom, top);
        if (!asWanted(first, wanted) || !inTier(first, wanted) || !inStep(bottom, top, first)) {
            changing.add(bottom);
        }
    }

    private static boolean inTier(int first, Motion wanted) {
        return !wanted.running() || wanted.tier() == LiftLinks.tier(first);
    }

    /** Compares running state and direction, not the tier. */
    private static boolean asWanted(int first, Motion wanted) {
        return wanted.running() == LiftLinks.running(first) && wanted.down() == LiftLinks.down(first);
    }

    /**
     * Whether all blocks of the lift match the bottom block. After joining two lifts or adding a block they do not, and
     * the lift has to restart.
     */
    private boolean inStep(long bottom, long top, int first) {
        boolean down = LiftLinks.down(first);
        for (long at = bottom;; at = BlockPos.offset(at, Direction.UP)) {
            int here = lifts.get(at);
            LiftPart part = at == bottom ? LiftPart.bottom(down) : at == top ? LiftPart.top(down) : LiftPart.SHAFT;
            if (LiftLinks.part(here) != part || LiftLinks.down(here) != down || LiftLinks.running(here) != LiftLinks.running(first)) {
                return false;
            }
            if (at == top) {
                return true;
            }
        }
    }

    /** Applies a pending change once a tray is at the gate. Returns true when done. */
    private boolean settle(long bottom) {
        int first = lifts.get(bottom);
        if (first == BeltLinks.NONE || lifts.containsKey(BlockPos.offset(bottom, Direction.DOWN))) {
            return true;
        }
        long top = topOf(bottom);
        if (bottom == top) {
            return true;
        }
        Motion wanted = wanted(bottom, top);
        if (!inStep(bottom, top, first)) {
            // out of step: restart right away, the trays may never line up again
            apply(bottom, top, false, wanted.down(), BeltTier.SIMPLE);
            return !wanted.running();
        }
        if (asWanted(first, wanted)) {
            if (inTier(first, wanted)) {
                return true;
            }
            // the tray position has to be a multiple of the new speed, otherwise the lift could never stop in step
            if (graph.chainPhase(LiftLinks.down(first) ? top : bottom) % wanted.tier().speed() != 0) {
                return false;
            }
            apply(bottom, top, true, wanted.down(), wanted.tier());
            return true;
        }
        if (!LiftLinks.running(first) && !wanted.running()) {
            // empty and stopped, no need to wait
            apply(bottom, top, false, wanted.down(), BeltTier.SIMPLE);
            return true;
        }
        // a jammed chain always stops with a tray at the gate
        if (graph.chainPhase(LiftLinks.down(first) ? top : bottom) != 0) {
            return false;
        }
        if (LiftLinks.running(first)) {
            // turning means stopping first, the next belt then sets direction and tier
            apply(bottom, top, false, wanted.down(), BeltTier.SIMPLE);
            return !wanted.running();
        }
        apply(bottom, top, true, wanted.down(), wanted.tier());
        return true;
    }

    /** Sets the state of the whole lift, relinks it and updates the blocks. Cargo is dropped when it stops. */
    private void apply(long bottom, long top, boolean running, boolean down, BeltTier tier) {
        for (long at = bottom;; at = BlockPos.offset(at, Direction.UP)) {
            int here = lifts.get(at);
            LiftPart part = at == bottom ? LiftPart.bottom(down) : at == top ? LiftPart.top(down) : LiftPart.SHAFT;
            if (!running) {
                dropCargo(at);
            } else if (part != LiftLinks.part(here)) {
                graph.removeGate(at);
            }
            here = LiftLinks.withMotion(LiftLinks.withPlace(here, part, down), tier, running);
            lifts.put(at, here);
            linkLift(at, here);
            gate(at, part);
            if (at == top) {
                break;
            }
        }
        for (long at = bottom;; at = BlockPos.offset(at, Direction.UP)) {
            showLift(at, lifts.get(at));
            if (at == top) {
                break;
            }
        }
        // belts end at a stopped lift but connect to a running one
        refreshAround(bottom);
        refreshAround(top);
    }

    /** Removes and re-adds the cell, which drops everything on it. */
    private void dropCargo(long position) {
        graph.removeGate(position);
        graph.removeBelt(position);
    }

    /** Writes the lift's state to the block for rendering. */
    private void showLift(long position, int lift) {
        ServerLevel level = manager.level();
        BlockPos pos = BlockPos.of(position);
        if (level.hasChunk(pos.getX() >> 4, pos.getZ() >> 4)) {
            BlockState state = level.getBlockState(pos);
            if (state.getBlock() instanceof CargoLiftBlock && state.getValue(CargoLiftBlock.PART) != LiftPart.SINGLE) {
                LiftPart part = LiftLinks.part(lift);
                BlockState shown = state.setValue(CargoLiftBlock.PART, part).setValue(CargoLiftBlock.DOWN, LiftLinks.down(lift))
                        .setValue(CargoLiftBlock.LINK, liftLink(position, lift));
                if (shown != state) {
                    level.setBlock(pos, shown, Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    /** {@code chunk} is a packed chunk position. */
    long[] splittersIn(long chunk) {
        return inChunk(splitters.keySet(), chunk);
    }

    /** {@code chunk} is a packed chunk position. */
    private static long[] inChunk(LongSet positions, long chunk) {
        LongArrayList found = new LongArrayList();
        for (long position : positions) {
            if (ChunkPos.pack(BlockPos.of(position)) == chunk) {
                found.add(position);
            }
        }
        return found.toLongArray();
    }

    /** Updates belts next to {@code position}, including one block above and below. */
    private void refreshAround(long position) {
        for (long level : new long[] {BlockPos.offset(position, Direction.DOWN), position, BlockPos.offset(position, Direction.UP)}) {
            refresh(level);
            for (Direction side : Direction.Plane.HORIZONTAL) {
                refresh(BlockPos.offset(level, side));
            }
        }
    }

    private void refresh(long position) {
        if (splitters.containsKey(position) || mergers.containsKey(position)) {
            linkJunction(position);
            showJunction(BlockPos.of(position));
            return;
        }
        int lift = lifts.get(position);
        if (lift != BeltLinks.NONE) {
            check(position);
            linkLift(position, lifts.get(position));
            showLift(position, lifts.get(position));
            return;
        }
        int id = idAt(position);
        if (id < 0) {
            return;
        }
        int belt = belts[id];
        boolean reshaped = false;
        if (!BeltLinks.shape(belt).isRamp()) {
            BeltShape shape = BeltLinks.levelShape(lookup, position, BeltLinks.facing(belt), BeltLinks.shape(belt));
            if (shape != BeltLinks.shape(belt)) {
                belt = BeltLinks.pack(BeltLinks.facing(belt), shape, BeltLinks.tier(belt));
                belts[id] = belt;
                reshaped = true;
            }
        }
        show(id);
        if (reshaped) {
            // the back moved to another side, which affects adjacent ramps
            for (Direction side : Direction.Plane.HORIZONTAL) {
                long beside = BlockPos.offset(position, side);
                showAt(beside);
                showAt(BlockPos.offset(beside, Direction.DOWN));
            }
        }
        graph.setBelt(position, unlessStanding(BeltLinks.next(lookup, position, belt)), BeltLinks.from(lookup, position, belt), BeltLinks.tier(belt).speed(),
                BeltLinks.length(belt));
        if (reshaped) {
            // the input side changed, so everything pointing at this belt has to relink
            for (Direction side : Direction.Plane.HORIZONTAL) {
                long beside = BlockPos.offset(position, side);
                relink(beside);
                relink(BlockPos.offset(beside, Direction.DOWN));
            }
        }
    }

    /** Relinks without changing the shape. */
    private void relink(long position) {
        int lift = lifts.get(position);
        if (lift != BeltLinks.NONE) {
            linkLift(position, lift);
            return;
        }
        int id = idAt(position);
        if (id >= 0) {
            int belt = belts[id];
            show(id);
            graph.setBelt(position, unlessStanding(BeltLinks.next(lookup, position, belt)), BeltLinks.from(lookup, position, belt),
                    BeltLinks.tier(belt).speed(), BeltLinks.length(belt));
        }
    }

    /** Links this junction to other junctions directly next to it. */
    private void linkJunction(long position) {
        LongArrayList targets = new LongArrayList(3);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (BeltLinks.junctionFeedsJunction(lookup, position, side)) {
                targets.add(BlockPos.offset(position, side));
            }
        }
        graph.setLinks(position, targets.toLongArray());
    }

    /** Updates the look after a port nearby changed. */
    public void showAt(long position) {
        if (lookup.splitterAt(position) != null || lookup.mergerAt(position) != null) {
            showJunction(BlockPos.of(position));
            return;
        }
        int id = idAt(position);
        if (id >= 0) {
            show(id);
        }
    }

    /**
     * Updates the visible state of a belt. The ends are not part of the block state, so neighbors are notified manually
     * to keep observers working.
     */
    private void show(int id) {
        ServerLevel level = manager.level();
        BlockPos position = BlockPos.of(pos[id]);
        if (level.hasChunk(position.getX() >> 4, position.getZ() >> 4)) {
            BlockState state = level.getBlockState(position);
            if (state.getBlock() instanceof BeltBlock) {
                int belt = belts[id];
                BlockState shown = state.setValue(BeltBlock.SHAPE, BeltLinks.shape(belt))
                        .setValue(BeltBlock.UNLINKED, state.getValue(BeltBlock.PORT) != CargoPortSide.NONE
                                && PortStore.of(manager).unlinked(position.asLong()));
                byte looks = (byte) BeltEnds.of(lookup, position.asLong(), belt).pack();
                boolean endsChanged = ends[id] != UNKNOWN && ends[id] != looks;
                ends[id] = looks;
                if (shown != state) {
                    level.setBlock(position, shown, Block.UPDATE_CLIENTS);
                } else if (endsChanged) {
                    // same as Level#markAndNotifyBlock
                    shown.updateNeighbourShapes(level, position, Block.UPDATE_CLIENTS, Block.UPDATE_LIMIT - 1);
                }
            }
        }
    }

    /** Null if there is no belt or its ends are not computed yet. */
    public @Nullable BeltEnds endsAt(BlockPos position) {
        int id = idAt(position);
        return id < 0 || ends[id] == UNKNOWN ? null : BeltEnds.unpack(ends[id]);
    }

    /**
     * Link state for one side of a junction. Something that touches the side without having an end there, like the side
     * of a curve, counts as not connected.
     */
    private GateLink link(long position, Direction side) {
        long beside = BlockPos.offset(position, side);
        if (BeltLinks.junctionAt(lookup, beside)) {
            return BeltLinks.junctionFeedsJunction(lookup, position, side) || BeltLinks.junctionFeedsJunction(lookup, beside, side.getOpposite())
                    ? GateLink.JOINED : GateLink.WRONG;
        }
        int lift = lifts.get(beside);
        if (lift != BeltLinks.NONE && LiftLinks.port(lift) == side.getOpposite()
                && (LiftLinks.part(lift) == LiftPart.INLET || LiftLinks.part(lift) == LiftPart.OUTLET)) {
            return BeltLinks.junctionGivesTo(lookup, position, side) == (LiftLinks.part(lift) == LiftPart.INLET) ? GateLink.JOINED : GateLink.WRONG;
        }
        for (long at : new long[] {beside, BlockPos.offset(beside, Direction.DOWN)}) {
            int belt = lookup.beltAt(at);
            if (belt != BeltLinks.NONE && (BeltLinks.next(lookup, at, belt) == position || BeltLinks.from(lookup, at, belt) == position)) {
                return GateLink.LINKED;
            }
        }
        return endAtGate(beside, false, position, side) || endAtGate(BlockPos.offset(beside, Direction.DOWN), true, position, side)
                ? GateLink.WRONG : GateLink.NONE;
    }

    /** Whether the belt has an end at this gate. {@code below} means it is one block lower. */
    private boolean endAtGate(long at, boolean below, long position, Direction side) {
        int belt = lookup.beltAt(at);
        if (belt == BeltLinks.NONE) {
            return false;
        }
        boolean pointsAt = BeltLinks.facing(belt) == side.getOpposite() && (BeltLinks.shape(belt) == BeltShape.RAMP_UP) == below;
        return pointsAt || BeltLinks.from(at, belt) == position;
    }

    private void showJunction(BlockPos position) {
        ServerLevel level = manager.level();
        if (level.hasChunk(position.getX() >> 4, position.getZ() >> 4)) {
            BlockState state = level.getBlockState(position);
            if (state.getBlock() instanceof JunctionBlock) {
                BlockState shown = state;
                for (Map.Entry<Direction, EnumProperty<GateLink>> side : JunctionBlock.SIDES.entrySet()) {
                    shown = shown.setValue(side.getValue(), link(position.asLong(), side.getKey()));
                }
                if (shown != state) {
                    level.setBlock(position, shown, Block.UPDATE_CLIENTS);
                }
            }
        }
    }

    /** Neighbors may have changed while this chunk was unloaded. */
    private void showChunk(long chunk) {
        for (int id : chunks.in(chunk)) {
            show(id);
        }
        for (long lift : inChunk(lifts.keySet(), chunk)) {
            showLift(lift, lifts.get(lift));
        }
        for (long junction : inChunk(splitters.keySet(), chunk)) {
            showJunction(BlockPos.of(junction));
        }
        for (long junction : inChunk(mergers.keySet(), chunk)) {
            showJunction(BlockPos.of(junction));
        }
    }

    /** Drops the item where the belt was. */
    private void lost(long position, int distance, int cargo) {
        ServerLevel level = manager.level();
        BlockPos at = BlockPos.of(position);
        if (level.hasChunk(at.getX() >> 4, at.getZ() >> 4)) {
            Block.popResource(level, at, manager.items().stack(cargo));
        }
        manager.setDirty();
    }

    @Override
    protected void tick(ServerLevel level) {
        changing.removeIf(this::settle);
        graph.tick();
        if (graph.awakeLines() > 0) {
            manager.setDirty();
        }
        sync.tick(level);
    }

    @Override
    protected boolean standsAt(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).getBlock() instanceof BeltBlock;
    }

    @Override
    protected void chunkBack(ServerLevel level, long chunk) {
        reconcile(level, chunk, splitters.keySet(), SplitterBlock.class, this::removedSplitter);
        reconcile(level, chunk, mergers.keySet(), MergerBlock.class, this::removedMerger);
        reconcile(level, chunk, lifts.keySet(), CargoLiftBlock.class, this::removedLift);
        showChunk(chunk);
    }

    /** Removes entries whose block is gone. */
    private static void reconcile(ServerLevel level, long chunk, LongSet positions, Class<? extends Block> block,
            Consumer<BlockPos> removed) {
        for (long position : inChunk(positions, chunk)) {
            BlockPos pos = BlockPos.of(position);
            if (!block.isInstance(level.getBlockState(pos).getBlock())) {
                removed.accept(pos);
            }
        }
    }

    @Override
    protected void saveColumns(CompoundTag tag, int[] rows) {
        tag.putIntArray("belts", saved(belts, rows));
        tag.putByteArray("ends", saved(ends, rows));
        BeltGraph.Saved saved = graph.save();
        tag.putLongArray("cells", saved.pos());
        tag.putLongArray("next", saved.next());
        tag.putLongArray("from", saved.from());
        tag.putIntArray("cargo_cells", saved.cargoCells());
        tag.putIntArray("cargo_distances", saved.cargoDistances());
        tag.putIntArray("cargo", saved.cargo());
        tag.putLongArray("splitters", saved.splitters());
        tag.putIntArray("splitter_facings", Arrays.stream(saved.splitters()).mapToInt(splitter -> splitters.get(splitter).get2DDataValue()).toArray());
        tag.putLongArray("filter_splitters", saved.filterSplitters());
        tag.putLongArray("filter_outputs", saved.filterOutputs());
        tag.putIntArray("filter_cargo", saved.filterCargo());
        tag.putLongArray("buffer_splitters", saved.bufferSplitters());
        tag.putIntArray("buffer_cargo", saved.bufferCargo());
        tag.putLongArray("held_gates", saved.heldGates());
        tag.putIntArray("held_cargo", saved.heldCargo());
        tag.putLongArray("phase_gates", saved.phaseGates());
        tag.putIntArray("gate_phases", saved.gatePhases());
        tag.putLong("tick", saved.ticks());
        tag.putLongArray("mergers", saved.mergers());
        tag.putIntArray("merger_facings", Arrays.stream(saved.mergers()).mapToInt(merger -> mergers.get(merger).get2DDataValue()).toArray());
        long[] liftCells = lifts.keySet().toLongArray();
        tag.putLongArray("lift_cells", liftCells);
        tag.putIntArray("lifts", Arrays.stream(liftCells).mapToInt(lifts::get).toArray());
    }

    @Override
    protected void loadColumns(CompoundTag tag) {
        loaded(tag, "belts", belts);
        // old saves have no ends, they are computed without notifying neighbors
        Arrays.fill(ends, UNKNOWN);
        loaded(tag, "ends", ends);
        long[] savedSplitters = longs(tag, "splitters");
        loadFacings(savedSplitters, ints(tag, "splitter_facings"), splitters);
        long[] savedMergers = longs(tag, "mergers");
        loadFacings(savedMergers, ints(tag, "merger_facings"), mergers);
        long[] liftCells = longs(tag, "lift_cells");
        int[] savedLifts = ints(tag, "lifts");
        for (int row = 0; row < liftCells.length; row++) {
            lifts.put(liftCells[row], savedLifts[row]);
            gate(liftCells[row], LiftLinks.part(savedLifts[row]));
            changing.add(liftCells[row]);
        }
        graph.load(new BeltGraph.Saved(longs(tag, "cells"), longs(tag, "next"), longs(tag, "from"), ints(tag, "cargo_cells"),
                ints(tag, "cargo_distances"), ints(tag, "cargo"), savedSplitters, longs(tag, "filter_splitters"),
                longs(tag, "filter_outputs"), ints(tag, "filter_cargo"), longs(tag, "buffer_splitters"), ints(tag, "buffer_cargo"),
                longs(tag, "held_gates"), ints(tag, "held_cargo"), longs(tag, "phase_gates"), ints(tag, "gate_phases"), tag.getLongOr("tick", 0), savedMergers),
                position -> lifts.containsKey(position) ? LiftLinks.speed(lifts.get(position)) : BeltLinks.tier(lookup.beltAt(position)).speed(),
                position -> BeltLinks.length(lookup.beltAt(position)));
        // links between junctions are not saved
        for (long junction : splitters.keySet().toLongArray()) {
            linkJunction(junction);
        }
        for (long junction : mergers.keySet().toLongArray()) {
            linkJunction(junction);
        }
    }

    /** Missing facings default to north. */
    private static void loadFacings(long[] at, int[] facings, Long2ObjectOpenHashMap<Direction> junctions) {
        for (int row = 0; row < at.length; row++) {
            junctions.put(at[row], row < facings.length ? Direction.from2DDataValue(facings[row]) : Direction.NORTH);
        }
    }

    private static long[] longs(CompoundTag tag, String name) {
        return tag.getLongArray(name).orElse(new long[0]);
    }

    private static int[] ints(CompoundTag tag, String name) {
        return tag.getIntArray(name).orElse(new int[0]);
    }
}
