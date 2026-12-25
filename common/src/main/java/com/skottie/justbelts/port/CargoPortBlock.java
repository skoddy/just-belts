package com.skottie.justbelts.port;

import java.util.Map;

import org.jspecify.annotations.Nullable;

import com.mojang.serialization.MapCodec;
import com.skottie.justbelts.conveyor.BeltBlock;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Cargo port without a belt, attached to a block with an inventory. Placing a belt in the same block turns it into a
 * {@link BeltBlock} with {@link BeltBlock#PORT} set, and removing that belt restores this block. The data stays in the
 * {@link PortStore} the whole time.
 */
public class CargoPortBlock extends HorizontalDirectionalBlock {
    public static final MapCodec<CargoPortBlock> CODEC = simpleCodec(CargoPortBlock::new);
    /** In pixels. */
    public static final int DEPTH = 3;
    /** By store side. */
    public static final Map<Direction, VoxelShape> SLABS = Shapes.rotateHorizontal(Block.box(0, 0, 0, 16, 16, DEPTH));

    public CargoPortBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    @Override
    public MapCodec<CargoPortBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(FACING);
    }

    /** Direction the port in {@code state} faces, also for belts with a port. Null for other blocks. */
    public static @Nullable Direction portAt(BlockState state) {
        if (state.getBlock() instanceof CargoPortBlock) {
            return state.getValue(FACING);
        }
        if (state.getBlock() instanceof BeltBlock) {
            Direction store = state.getValue(BeltBlock.PORT).store();
            return store == null ? null : store.getOpposite();
        }
        return null;
    }

    /** Only on the side of a block with an inventory. */
    @Override
    public @Nullable BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction face = context.getClickedFace();
        if (!face.getAxis().isHorizontal() || !PortStore.hasInventory(context.getLevel(), context.getClickedPos().relative(face.getOpposite()))) {
            return null;
        }
        return defaultBlockState().setValue(FACING, face);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return SLABS.get(state.getValue(FACING).getOpposite());
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer serverPlayer) {
            CargoPortMenu.open(serverPlayer, pos, getName());
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean movedByPiston) {
        if (level instanceof ServerLevel server) {
            // keeps the settings if the port already existed
            PortStore.in(server).setAgain(pos, state.getValue(FACING));
        }
    }

    /** Drops a tick later if the inventory behind it is gone, because Mekanism's cardboard box deletes what drops while it takes a block. */
    @Override
    protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, @Nullable Orientation orientation, boolean movedByPiston) {
        if (level instanceof ServerLevel server) {
            if (!PortStore.hasInventory(server, pos.relative(state.getValue(FACING).getOpposite()))) {
                server.scheduleTick(pos, this, 1);
            }
            PortStore.in(server).relinkAt(pos);
        }
    }

    @Override
    protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!PortStore.hasInventory(level, pos.relative(state.getValue(FACING).getOpposite()))) {
            level.destroyBlock(pos, true);
        }
    }

    /** Keeps the data if a belt took over the port. */
    @Override
    protected void affectNeighborsAfterRemoval(BlockState state, ServerLevel level, BlockPos pos, boolean movedByPiston) {
        if (portAt(level.getBlockState(pos)) == null) {
            PortStore.in(level).removeAt(pos);
        }
    }
}
