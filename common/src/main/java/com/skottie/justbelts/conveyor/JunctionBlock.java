package com.skottie.justbelts.conveyor;

import java.util.EnumMap;
import java.util.Map;

import com.skottie.justbelts.platform.StateChangeAware;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/**
 * Base for splitters and mergers. No block entity: buffers and filters are stored in the {@link
 * com.skottie.linecore.BeltGraph}.
 */
public abstract class JunctionBlock extends HorizontalDirectionalBlock implements StateChangeAware {
    /** Connection state per side, updated by {@code BeltStore}. */
    public static final Map<Direction, EnumProperty<GateLink>> SIDES = new EnumMap<>(Map.of(
            Direction.NORTH, EnumProperty.create("north", GateLink.class), Direction.EAST, EnumProperty.create("east", GateLink.class),
            Direction.SOUTH, EnumProperty.create("south", GateLink.class), Direction.WEST, EnumProperty.create("west", GateLink.class)));

    protected JunctionBlock(Properties properties) {
        super(properties);
        registerDefaultState(unlinked(stateDefinition.any().setValue(FACING, Direction.NORTH)));
    }

    public static BlockState unlinked(BlockState state) {
        for (EnumProperty<GateLink> side : SIDES.values()) {
            state = state.setValue(side, GateLink.NONE);
        }
        return state;
    }

    protected abstract void placed(BeltStore store, BlockPos pos, Direction facing);

    protected abstract void removed(BeltStore store, BlockPos pos);

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
        SIDES.values().forEach(builder::add);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection());
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        if (level instanceof ServerLevel server) {
            placed(BeltStore.in(server), pos, state.getValue(FACING));
        }
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        removed(BeltStore.in(level), pos);
    }

    /** Also called on the client, where newly linked sides are added to {@link LiftEndChanges}. */
    @Override
    public void onBlockStateChange(LevelReader level, BlockPos pos, BlockState oldState, BlockState newState) {
        if (level.isClientSide() && SIDES.values().stream().anyMatch(side -> newState.getValue(side).linked())) {
            LiftEndChanges.linked(pos.asLong());
        }
    }
}
