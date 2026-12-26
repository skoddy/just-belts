package com.skottie.justbelts.conveyor;

import java.util.EnumMap;
import java.util.Map;

import org.jspecify.annotations.Nullable;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.redstone.Orientation;

/**
 * Destroys every package that comes in, at any of its four sides. For the {@link com.skottie.linecore.BeltGraph} it is a junction
 * without outputs, see {@link BeltStore}. A redstone signal stops it.
 */
public class CargoVoidBlock extends Block {
    public static final MapCodec<CargoVoidBlock> CODEC = simpleCodec(CargoVoidBlock::new);
    /** Stopped by a signal. */
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    /** What is connected at each side, for the lamps. A lift or a junction counts as {@link GateLink#LINKED}. Set by the store. */
    public static final Map<Direction, EnumProperty<GateLink>> SIDES = new EnumMap<>(Map.of(
            Direction.NORTH, side("north"), Direction.EAST, side("east"), Direction.SOUTH, side("south"), Direction.WEST, side("west")));

    private static EnumProperty<GateLink> side(String name) {
        return EnumProperty.create(name, GateLink.class, GateLink.NONE, GateLink.LINKED, GateLink.WRONG);
    }

    public CargoVoidBlock(Properties properties) {
        super(properties);
        BlockState state = stateDefinition.any().setValue(POWERED, false);
        for (EnumProperty<GateLink> side : SIDES.values()) {
            state = state.setValue(side, GateLink.NONE);
        }
        registerDefaultState(state);
    }

    @Override
    public MapCodec<CargoVoidBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(POWERED);
        SIDES.values().forEach(builder::add);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(POWERED, context.getLevel().hasNeighborSignal(context.getClickedPos()));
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
            BeltStore.in(server).placedVoid(pos, state.getValue(POWERED));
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
        BeltStore.in(level).removedVoid(pos);
    }
}
