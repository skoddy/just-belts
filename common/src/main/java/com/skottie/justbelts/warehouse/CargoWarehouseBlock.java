package com.skottie.justbelts.warehouse;

import org.jspecify.annotations.Nullable;

import com.mojang.serialization.MapCodec;
import com.skottie.justbelts.conveyor.BeltStore;
import com.skottie.justbelts.conveyor.CargoJunctionBlock.Side;
import com.skottie.justbelts.conveyor.JunctionSides;
import com.skottie.justbelts.conveyor.LiftEndChanges;
import com.skottie.justbelts.conveyor.WarehouseStore;
import com.skottie.justbelts.platform.StateChangeAware;
import com.skottie.justbelts.platform.WarehouseContent;
import com.skottie.justbelts.registry.ModDataComponents;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;

/** Holds very many items. Belts lead in at its four sides, and away from there for what cargo ports order. See {@link WarehouseStore}. */
public class CargoWarehouseBlock extends Block implements StateChangeAware, JunctionSides {
    public static final MapCodec<CargoWarehouseBlock> CODEC = simpleCodec(CargoWarehouseBlock::new);

    public CargoWarehouseBlock(Properties properties) {
        super(properties);
        BlockState state = stateDefinition.any().setValue(WarehouseStore.FILLED, false);
        for (EnumProperty<Side> side : WarehouseStore.SIDES.values()) {
            state = state.setValue(side, Side.NONE);
        }
        registerDefaultState(state);
    }

    @Override
    public MapCodec<CargoWarehouseBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(WarehouseStore.FILLED);
        WarehouseStore.SIDES.values().forEach(builder::add);
    }

    @Override
    public boolean inUse(BlockState state, Direction side) {
        return state.getValue(WarehouseStore.SIDES.get(side)) != Side.NONE;
    }

    @Override
    public boolean takesFrom(BlockState state, Direction side) {
        return state.getValue(WarehouseStore.SIDES.get(side)) == Side.IN;
    }

    /** Also called on the client, where sides in use are added to {@link LiftEndChanges}. */
    @Override
    public void onBlockStateChange(LevelReader level, BlockPos pos, BlockState oldState, BlockState newState) {
        if (level.isClientSide() && Direction.Plane.HORIZONTAL.stream().anyMatch(side -> inUse(newState, side))) {
            LiftEndChanges.linked(pos.asLong());
        }
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(WarehouseStore.FILLED, context.getItemInHand().has(ModDataComponents.WAREHOUSE_CONTENT.get()));
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity by, ItemStack stack) {
        super.setPlacedBy(level, pos, state, by, stack);
        if (level instanceof ServerLevel server) {
            BeltStore.in(server).built(pos);
            WarehouseContent content = stack.get(ModDataComponents.WAREHOUSE_CONTENT.get());
            if (content != null) {
                WarehouseStore.in(server).placedWith(pos, content);
            }
        }
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        if (level instanceof ServerLevel server) {
            WarehouseStore.in(server).add(pos);
        }
    }

    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        WarehouseStore.in(level).removeAt(pos, state.getValue(WarehouseStore.FILLED));
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer serverPlayer) {
            WarehouseMenu.open(serverPlayer, pos, getName());
        }
        return InteractionResult.SUCCESS;
    }
}
