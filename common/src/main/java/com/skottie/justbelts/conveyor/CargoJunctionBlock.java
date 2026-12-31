package com.skottie.justbelts.conveyor;

import java.util.EnumMap;
import java.util.Locale;
import java.util.Map;

import org.jspecify.annotations.Nullable;

import com.mojang.serialization.MapCodec;
import com.skottie.justbelts.filter.FilterKeys;
import com.skottie.justbelts.platform.StateChangeAware;
import com.skottie.linecore.JunctionRule;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Splits, merges, balances and crosses lines. It has no front: what stands at a side decides what the side does, see {@link
 * JunctionLinks}. The state shows what {@link BeltStore} worked out. A state set by anyone else says how the block is joined to
 * junctions beside it, so copies behave like the original.
 */
public class CargoJunctionBlock extends Block implements StateChangeAware, JunctionSides {
    public static final MapCodec<CargoJunctionBlock> CODEC = simpleCodec(CargoJunctionBlock::new);
    public static final EnumProperty<Rule> RULE = EnumProperty.create("rule", Rule.class);
    public static final Map<Direction, EnumProperty<Side>> SIDES = new EnumMap<>(Map.of(
            Direction.NORTH, EnumProperty.create("north", Side.class), Direction.EAST, EnumProperty.create("east", Side.class),
            Direction.SOUTH, EnumProperty.create("south", Side.class), Direction.WEST, EnumProperty.create("west", Side.class)));

    /** {@link JunctionRule} as a block state value. */
    public enum Rule implements StringRepresentable {
        BALANCE(JunctionRule.BALANCE),
        PRIORITY(JunctionRule.PRIORITY),
        CROSSING(JunctionRule.CROSSING);

        private final JunctionRule rule;

        Rule(JunctionRule rule) {
            this.rule = rule;
        }

        static Rule of(JunctionRule rule) {
            return values()[rule.ordinal()];
        }

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /**
     * What a side does. The second ones let another side of their kind go first. Where all four sides do the same, nothing goes
     * first, and the second one is the side that was connected last, see {@link #wrong}.
     */
    public enum Side implements StringRepresentable {
        NONE(JunctionLinks.FREE, false),
        IN(JunctionLinks.IN, false),
        OUT(JunctionLinks.OUT, false),
        IN_SECOND(JunctionLinks.IN, true),
        OUT_SECOND(JunctionLinks.OUT, true);

        private final int way;
        private final boolean second;

        Side(int way, boolean second) {
            this.way = way;
            this.second = second;
        }

        /** @param way see {@link JunctionLinks} */
        static Side of(int way, boolean second) {
            return way == JunctionLinks.FREE ? NONE : way == JunctionLinks.IN ? second ? IN_SECOND : IN : second ? OUT_SECOND : OUT;
        }

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    /** Shown on a side's curtain. */
    public enum Sign {
        EQUAL,
        ONE,
        TWO,
        CROSS
    }

    public CargoJunctionBlock(Properties properties) {
        super(properties);
        BlockState state = stateDefinition.any().setValue(RULE, Rule.BALANCE);
        for (EnumProperty<Side> side : SIDES.values()) {
            state = state.setValue(side, Side.NONE);
        }
        registerDefaultState(state);
    }

    @Override
    public MapCodec<CargoJunctionBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(RULE);
        SIDES.values().forEach(builder::add);
    }

    /** Whether this side was connected last to a junction whose four sides now all lead in or all lead away. */
    public static boolean wrong(BlockState state, Direction side) {
        Side value = state.getValue(SIDES.get(side));
        return value.second && Direction.Plane.HORIZONTAL.stream().allMatch(other -> state.getValue(SIDES.get(other)).way == value.way);
    }

    /** The sign on this side's curtain, null at a free side and at a {@link #wrong} one. */
    public static @Nullable Sign sign(BlockState state, Direction side) {
        Side way = state.getValue(SIDES.get(side));
        if (way == Side.NONE || wrong(state, side)) {
            return null;
        }
        return switch (state.getValue(RULE)) {
            case BALANCE -> Sign.EQUAL;
            case PRIORITY -> way.second ? Sign.TWO : Sign.ONE;
            case CROSSING -> Sign.CROSS;
        };
    }

    /**
     * What the block is at the moment, by its sides.
     * @param filtered whether a filter at an output counts
     */
    public static Component title(BlockState state, boolean filtered) {
        return Component.translatable(FilterKeys.key("junction." + name(state, filtered)));
    }

    private static String name(BlockState state, boolean filtered) {
        int junction = packed(state);
        boolean splits = count(junction, JunctionLinks.OUT) > 1;
        boolean merges = count(junction, JunctionLinks.IN) > 1;
        return switch (state.getValue(RULE)) {
            case CROSSING -> "crossing";
            case PRIORITY -> splits && merges ? "priority_balancer" : splits ? "overflow_splitter" : merges ? "priority_merger" : "none";
            case BALANCE -> splits && merges ? "balancer" : merges ? "merger" : !splits ? "none" : filtered ? "filter_splitter" : "splitter";
        };
    }

    private static long count(int junction, int way) {
        return Direction.Plane.HORIZONTAL.stream().filter(side -> JunctionLinks.side(junction, side) == way).count();
    }

    /** See {@link JunctionLinks}. Its sides also count as its joins. */
    public static int packed(BlockState state) {
        int junction = JunctionLinks.pack(state.getValue(RULE).rule);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            int way = state.getValue(SIDES.get(side)).way;
            junction = JunctionLinks.withSide(JunctionLinks.withSet(junction, side, way), side, way);
        }
        for (Side first : new Side[] {Side.IN, Side.OUT}) {
            Direction chosen = first(state, first);
            if (chosen != null) {
                junction = JunctionLinks.withFirst(junction, first == Side.IN, chosen);
            }
        }
        return junction;
    }

    /** The side that all others of its kind let go first, or null. */
    private static @Nullable Direction first(BlockState state, Side kind) {
        Direction first = null;
        boolean others = false;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            Side value = state.getValue(SIDES.get(side));
            if (value == kind) {
                if (first != null) {
                    return null;
                }
                first = side;
            }
            others |= value.second && value.way == kind.way;
        }
        return others ? first : null;
    }

    /** What the junction at {@code pos} looks like. */
    static BlockState shown(BlockState state, BeltLinks.Lookup belts, long pos) {
        int junction = belts.junctionAt(pos);
        JunctionRule rule = JunctionLinks.rule(junction);
        Direction wrong = JunctionLinks.oneWay(junction) ? last(state, junction) : null;
        BlockState shown = state.setValue(RULE, Rule.of(rule));
        for (Direction side : Direction.Plane.HORIZONTAL) {
            int way = JunctionLinks.side(junction, side);
            boolean second = wrong != null ? side == wrong
                    : way != JunctionLinks.FREE && rule == JunctionRule.PRIORITY && JunctionLinks.number(belts, pos, side) == 2;
            shown = shown.setValue(SIDES.get(side), Side.of(way, second));
        }
        return shown;
    }

    /** The side that does not do yet {@code before} what it does now. If all are as before, the one that was {@link #wrong}. */
    private static Direction last(BlockState before, int junction) {
        Direction last = Direction.NORTH;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            if (wrong(before, side)) {
                return side;
            }
            if (before.getValue(SIDES.get(side)).way != JunctionLinks.side(junction, side)) {
                last = side;
            }
        }
        return last;
    }

    /**
     * State for a new junction that takes from the one behind and gives to the one ahead. At the other sides it fits the
     * junction there. Only the server knows these, on the client the sides stay free until it answers.
     */
    BlockState forPlacing(Level level, BlockPos pos, Direction behind, Direction ahead) {
        BlockState state = defaultBlockState();
        if (!(level instanceof ServerLevel server)) {
            return state;
        }
        for (Direction side : Direction.Plane.HORIZONTAL) {
            int join = side == behind ? JunctionLinks.IN : side == ahead ? JunctionLinks.OUT : BeltStore.in(server).fitting(pos, side);
            state = state.setValue(SIDES.get(side), Side.of(join, false));
        }
        return state;
    }

    /** Way through a new junction that is not set onto a belt: away from the junction that was clicked, or where the player looks. */
    static Direction ahead(BlockPlaceContext context) {
        Direction face = context.getClickedFace();
        BlockPos clicked = context.getClickedPos().relative(face.getOpposite());
        return face.getAxis().isHorizontal() && !context.replacingClickedOnBlock()
                && context.getLevel().getBlockState(clicked).getBlock() instanceof CargoJunctionBlock ? face : context.getHorizontalDirection();
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction ahead = ahead(context);
        return forPlacing(context.getLevel(), context.getClickedPos(), ahead.getOpposite(), ahead);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer serverPlayer) {
            CargoJunctionMenu.open(serverPlayer, pos);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    public boolean inUse(BlockState state, Direction side) {
        return state.getValue(SIDES.get(side)) != Side.NONE;
    }

    @Override
    public boolean takesFrom(BlockState state, Direction side) {
        return state.getValue(SIDES.get(side)).way == JunctionLinks.IN;
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        BlockState turned = state;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            turned = turned.setValue(SIDES.get(rotation.rotate(side)), state.getValue(SIDES.get(side)));
        }
        return turned;
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        BlockState mirrored = state;
        for (Direction side : Direction.Plane.HORIZONTAL) {
            mirrored = mirrored.setValue(SIDES.get(mirror.mirror(side)), state.getValue(SIDES.get(side)));
        }
        return mirrored;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        if (level instanceof ServerLevel server) {
            BeltStore.in(server).placedCargoJunction(pos, state);
        }
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        BeltStore.in(level).removedCargoJunction(pos);
    }

    /** Also called on the client, where sides in use are added to {@link LiftEndChanges}. */
    @Override
    public void onBlockStateChange(LevelReader level, BlockPos pos, BlockState oldState, BlockState newState) {
        if (level.isClientSide() && Direction.Plane.HORIZONTAL.stream().anyMatch(side -> inUse(newState, side))) {
            LiftEndChanges.linked(pos.asLong());
        }
    }
}
