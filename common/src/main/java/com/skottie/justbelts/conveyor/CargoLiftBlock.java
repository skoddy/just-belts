package com.skottie.justbelts.conveyor;

import com.mojang.serialization.MapCodec;
import com.skottie.justbelts.platform.StateChangeAware;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Part of a vertical lift. Its position in the column decides if it is an end or a shaft ({@link LiftColumn}), the
 * connected belts decide which end is the inlet ({@link BeltStore}). No block entity: a lift is a vertical run of cells
 * in the {@link com.skottie.linecore.BeltGraph}. {@link #FACING} is the side of the bottom port, for all blocks of a lift.
 */
public class CargoLiftBlock extends HorizontalDirectionalBlock implements StateChangeAware {
    public static final MapCodec<CargoLiftBlock> CODEC = simpleCodec(CargoLiftBlock::new);
    public static final EnumProperty<LiftPart> PART = EnumProperty.create("part", LiftPart.class);
    /** Set by the store. If true, the inlet is at the top. */
    public static final BooleanProperty DOWN = BlockStateProperties.DOWN;
    /** Side of the port. Shafts keep it in case they become an end later. */
    public static final EnumProperty<Direction> PORT = EnumProperty.create("port", Direction.class, Direction.Plane.HORIZONTAL);
    /** What is connected to the port, for the lamps. In the shaft the lift's speed, for its light. Set by the store. */
    public static final EnumProperty<GateLink> LINK = EnumProperty.create("link", GateLink.class);
    /** Solid all round, about as wide as its ring. Ends are full blocks. */
    private static final VoxelShape SHAFT = Block.box(1, 0, 1, 15, 16, 15);

    public CargoLiftBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PART, LiftPart.SINGLE).setValue(DOWN, false)
                .setValue(PORT, Direction.NORTH).setValue(LINK, GateLink.NONE));
    }

    @Override
    public MapCodec<CargoLiftBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, PART, DOWN, PORT, LINK);
    }

    /** Whether this is a shaft with closed sides: the lift is so fast that its packages would only flicker. */
    public static boolean closedShaft(BlockState state) {
        return state.getBlock() instanceof CargoLiftBlock && state.getValue(LINK) == GateLink.LIGHTSPEED;
    }

    /** See {@link LiftLinks}. {@link BeltLinks#NONE} for a single block. */
    public static int packed(BlockState state) {
        LiftPart part = state.getValue(PART);
        return part == LiftPart.SINGLE ? BeltLinks.NONE : LiftLinks.pack(part, state.getValue(DOWN), state.getValue(PORT), state.getValue(FACING), BeltTier.SIMPLE);
    }

    /** Places a block as if by a player looking towards {@code look}. Used by structures and tests. */
    public boolean place(Level level, BlockPos pos, Direction look) {
        BlockState state = LiftColumn.forPlacing(level, pos, look, defaultBlockState());
        return state != null && level.setBlockAndUpdate(pos, state);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return LiftColumn.forPlacing(context.getLevel(), context.getClickedPos(), context.getHorizontalDirection(), defaultBlockState());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return state.getValue(PART) == LiftPart.SHAFT ? SHAFT : Shapes.block();
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        if (level instanceof ServerLevel server) {
            BeltStore.in(server).placedLift(pos, packed(state));
            if (!oldState.is(this)) {
                LiftColumn.connect(server, pos, state);
            }
        }
    }

    /** Also called on the client, where new ends are added to {@link LiftEndChanges}. */
    @Override
    public void onBlockStateChange(LevelReader level, BlockPos pos, BlockState oldState, BlockState newState) {
        LiftPart part = newState.getValue(PART);
        if (level.isClientSide() && (part == LiftPart.INLET || part == LiftPart.OUTLET)) {
            LiftEndChanges.became(pos.asLong());
        }
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        BeltStore.in(level).removedLift(pos);
        LiftColumn.split(level, pos, state);
    }
}
