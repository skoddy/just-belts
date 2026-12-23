package com.skottie.justbelts.conveyor;

import org.jspecify.annotations.Nullable;

import com.mojang.serialization.MapCodec;
import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.platform.StateChangeAware;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.redstone.Orientation;

/**
 * Destroys every package that comes in at its opening ({@link #FACING}). For the {@link com.skottie.linecore.BeltGraph} it is a
 * junction without outputs, see {@link BeltStore}. A redstone signal stops it.
 */
public class CargoShredderBlock extends HorizontalDirectionalBlock implements StateChangeAware {
    public static final MapCodec<CargoShredderBlock> CODEC = simpleCodec(CargoShredderBlock::new);
    /** Stopped by a signal. */
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    /** What is connected to the opening, for the lamps. Set by the store. */
    public static final EnumProperty<GateLink> LINK = EnumProperty.create("link", GateLink.class);
    /** Not registered, only the client plays it. */
    public static final SoundEvent TURNING = SoundEvent.createVariableRangeEvent(JustBelts.id("block.cargo_shredder.turn"));
    /** Blocks until it has faded out. */
    public static final int TURNING_RANGE = 5;
    public static final String TURNING_SUBTITLE = "subtitles.justbelts.block.cargo_shredder.turn";
    private static final int STOPPED = 4;

    public CargoShredderBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(POWERED, false).setValue(LINK, GateLink.NONE));
    }

    @Override
    public MapCodec<CargoShredderBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING, POWERED, LINK);
    }

    static int packed(BlockState state) {
        return state.getValue(FACING).get2DDataValue() | (state.getValue(POWERED) ? STOPPED : 0);
    }

    static Direction mouth(int shredder) {
        return Direction.from2DDataValue(shredder & 3);
    }

    static boolean stopped(int shredder) {
        return (shredder & STOPPED) != 0;
    }

    /** Whether the rollers turn: something feeds it and no signal stops it. */
    public static boolean turns(BlockState state) {
        return state.getValue(LINK).linked() && !state.getValue(POWERED);
    }

    /** Opens towards the junction, lift or belt end that was clicked, otherwise towards the player. */
    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction face = context.getClickedFace();
        BlockState clicked = context.getLevel().getBlockState(context.getClickedPos().relative(face.getOpposite()));
        boolean feeder = face.getAxis().isHorizontal() && !context.replacingClickedOnBlock() && endsAt(clicked, face);
        Direction mouth = feeder ? face.getOpposite() : context.getHorizontalDirection().getOpposite();
        return defaultBlockState().setValue(FACING, mouth).setValue(POWERED, context.getLevel().hasNeighborSignal(context.getClickedPos()));
    }

    private static boolean endsAt(BlockState state, Direction face) {
        return switch (state.getBlock()) {
            case CargoJunctionBlock _, CargoLiftBlock _ -> true;
            // a rising ramp ends one block higher
            case BeltBlock _ -> state.getValue(BeltBlock.FACING) == face && state.getValue(BeltBlock.SHAPE) != BeltShape.RAMP_UP;
            default -> false;
        };
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity by, ItemStack stack) {
        super.setPlacedBy(level, pos, state, by, stack);
        if (level instanceof ServerLevel server) {
            BeltStore.in(server).built(pos);
        }
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        if (level instanceof ServerLevel server) {
            BeltStore.in(server).placedShredder(pos, packed(state));
            if (!oldState.is(this)) {
                followSignal(server, pos);
            }
        }
    }

    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, @Nullable Orientation orientation, boolean movedByPiston) {
        if (level instanceof ServerLevel server) {
            followSignal(server, pos);
        }
    }

    private void followSignal(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        boolean powered = level.hasNeighborSignal(pos);
        if (state.is(this) && state.getValue(POWERED) != powered) {
            level.setBlock(pos, state.setValue(POWERED, powered), Block.UPDATE_CLIENTS);
        }
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        BeltStore.in(level).removedShredder(pos);
    }

    /** Also called on the client, where the rollers are drawn from then on. */
    @Override
    public void onBlockStateChange(LevelReader level, BlockPos pos, BlockState oldState, BlockState newState) {
        if (level.isClientSide()) {
            LiftEndChanges.shredder(pos.asLong());
        }
    }
}
