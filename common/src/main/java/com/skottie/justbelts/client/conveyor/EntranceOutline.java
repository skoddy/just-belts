package com.skottie.justbelts.client.conveyor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.jspecify.annotations.Nullable;

import com.skottie.justbelts.client.render.OutlineDrawer;
import com.skottie.justbelts.conveyor.BeltShape;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.CargoLiftBlock;
import com.skottie.justbelts.conveyor.CargoVoidBlock;
import com.skottie.justbelts.conveyor.JunctionSides;
import com.skottie.justbelts.conveyor.LiftPart;
import com.skottie.justbelts.port.CargoPortBlock;
import com.skottie.justbelts.port.CargoPortSide;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Outlines for entrance blocks, cargo ports and lift shafts along their edges. Vanilla would draw a plain box. */
public final class EntranceOutline {
    private static final Map<BlockState, float[]> LINES = new ConcurrentHashMap<>();

    private EntranceOutline() {
    }

    /** Null for other blocks. */
    public static @Nullable OutlineDrawer extract(BlockGetter level, BlockPos pos, BlockState state) {
        Block block = state.getBlock();
        boolean attached = block instanceof BeltBlock && state.getValue(BeltBlock.PORT).store() != null;
        if (!(block instanceof JunctionSides || block instanceof CargoVoidBlock || block instanceof CargoPortBlock || attached
                || block instanceof CargoLiftBlock)) {
            return null;
        }
        float[] lines = LINES.computeIfAbsent(state, EntranceOutline::lines);
        VoxelShape belt = plainBelt(level, pos, state);
        return (outline, collector, pose, levelState) -> {
            BeltOutline.begin(outline, Direction.NORTH, pose, levelState);
            BeltOutline.draw(outline, lines, collector, pose);
            if (!belt.isEmpty()) {
                BeltOutline.draw(outline, belt, collector, pose);
            }
            pose.popPose();
        };
    }

    /** Straight belts keep the vanilla outline without the port, {@link BeltOutline} handles curves. */
    private static VoxelShape plainBelt(BlockGetter level, BlockPos pos, BlockState state) {
        if (!(state.getBlock() instanceof BeltBlock) || state.getValue(BeltBlock.SHAPE) != BeltShape.STRAIGHT) {
            return Shapes.empty();
        }
        VoxelShape belt = state.setValue(BeltBlock.PORT, CargoPortSide.NONE).getShape(level, pos);
        Direction store = state.getValue(BeltBlock.PORT).store();
        return store == null ? belt : Shapes.join(belt, CargoPortBlock.SLABS.get(store), BooleanOp.ONLY_FIRST);
    }

    private static float[] lines(BlockState state) {
        List<Float> lines = new ArrayList<>();
        Block block = state.getBlock();
        if (block instanceof CargoPortBlock) {
            EntranceEdges.port(lines, quarters(state.getValue(CargoPortBlock.FACING).getOpposite()));
        } else if (block instanceof BeltBlock) {
            EntranceEdges.port(lines, quarters(state.getValue(BeltBlock.PORT).store()));
        } else if (block instanceof CargoLiftBlock && state.getValue(CargoLiftBlock.PART) == LiftPart.SHAFT) {
            EntranceEdges.shaft(lines, CargoLiftBlock.closedShaft(state));
        } else if (block instanceof CargoLiftBlock) {
            EntranceEdges.housing(lines);
            int port = quarters(state.getValue(CargoLiftBlock.PORT));
            EntranceEdges.mouth(lines, 0, port);
            LiftPart part = state.getValue(CargoLiftBlock.PART);
            boolean onTop = part == LiftPart.SINGLE || part == LiftPart.bottom(state.getValue(CargoLiftBlock.DOWN));
            EntranceEdges.hatch(lines, onTop ? 16 : 0, port);
        } else {
            EntranceEdges.housing(lines);
            for (int side = 0; side < 4; side++) {
                EntranceEdges.mouth(lines, 0, side);
            }
        }
        return BeltOutline.array(lines);
    }

    /** Quarter turns clockwise from north. */
    private static int quarters(Direction side) {
        return switch (side) {
            case EAST -> 1;
            case SOUTH -> 2;
            case WEST -> 3;
            default -> 0;
        };
    }
}
