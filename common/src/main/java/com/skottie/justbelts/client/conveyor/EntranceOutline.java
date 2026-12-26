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

/** Outlines for entrance blocks, cargo ports and sensors with chamfered edges. Vanilla would draw a plain box. */
public final class EntranceOutline {
    /** In pixels. */
    private static final double CHAMFER = 1;
    private static final double MOUTH_LOW = 2;
    private static final double MOUTH_HIGH = 14;
    private static final double PORT_DEPTH = CargoPortBlock.DEPTH;
    private static final Map<BlockState, float[]> LINES = new ConcurrentHashMap<>();

    private EntranceOutline() {
    }

    /** Null for other blocks. */
    public static @Nullable OutlineDrawer extract(BlockGetter level, BlockPos pos, BlockState state) {
        Block block = state.getBlock();
        boolean attached = block instanceof BeltBlock && state.getValue(BeltBlock.PORT) != CargoPortSide.NONE;
        if (!(block instanceof JunctionSides || block instanceof CargoVoidBlock || block instanceof CargoPortBlock || attached
                || block instanceof CargoLiftBlock && state.getValue(CargoLiftBlock.PART) != LiftPart.SHAFT)) {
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

    /** Straight belts keep the vanilla outline without the port or the sensor, {@link BeltOutline} handles curves. */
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
            port(lines, state.getValue(CargoPortBlock.FACING).getOpposite());
        } else if (BeltBlock.hasSensor(state)) {
            sensor(lines, quarters(state.getValue(BeltBlock.FACING)));
        } else if (block instanceof BeltBlock) {
            port(lines, state.getValue(BeltBlock.PORT).store());
        } else if (block instanceof CargoLiftBlock) {
            chamfered(lines, 0, 16, 16, 0);
            int port = quarters(state.getValue(CargoLiftBlock.PORT));
            mouth(lines, 0, port);
            LiftPart part = state.getValue(CargoLiftBlock.PART);
            boolean onTop = part == LiftPart.SINGLE || part == LiftPart.bottom(state.getValue(CargoLiftBlock.DOWN));
            hatch(lines, onTop ? 16 : 0, port);
        } else {
            chamfered(lines, 0, 16, 16, 0);
            for (int side = 0; side < 4; side++) {
                mouth(lines, 0, side);
            }
        }
        return BeltOutline.array(lines);
    }

    private static void port(List<Float> lines, Direction store) {
        int turn = quarters(store);
        chamfered(lines, 0, 16, PORT_DEPTH, turn);
        mouth(lines, PORT_DEPTH, turn);
    }

    /** The two heads, each with chamfers around its outer side. Same measures as the model, for a belt facing north. */
    private static void sensor(List<Float> lines, int turn) {
        double c = CHAMFER;
        double[][] corners = {{2, 5}, {8, 5}, {8, 11}, {2, 11}};
        double[][] outer = {{2 + c, 5 + c}, {8 - c, 5 + c}, {8 - c, 11 - c}, {2 + c, 11 - c}};
        for (boolean east : new boolean[] {false, true}) {
            double face = east ? 15 : 1;
            double edge = east ? 15 - c : 1 + c;
            double inner = east ? 13 : 3;
            for (int k = 0; k < 4; k++) {
                double[] from = corners[k];
                double[] to = corners[(k + 1) % 4];
                double[] next = outer[(k + 1) % 4];
                add(lines, turn, new double[] {face, outer[k][0], outer[k][1]}, new double[] {face, next[0], next[1]});
                add(lines, turn, new double[] {edge, from[0], from[1]}, new double[] {edge, to[0], to[1]});
                add(lines, turn, new double[] {inner, from[0], from[1]}, new double[] {inner, to[0], to[1]});
                add(lines, turn, new double[] {face, outer[k][0], outer[k][1]}, new double[] {edge, from[0], from[1]});
                add(lines, turn, new double[] {edge, from[0], from[1]}, new double[] {inner, from[0], from[1]});
            }
        }
    }

    /** Box from {@code z0} to {@code z1} with chamfered edges, rotated by {@code turn} quarter turns. */
    private static void chamfered(List<Float> lines, double z0, double y1, double z1, int turn) {
        double c = CHAMFER;
        double[] low = {0, 0, z0};
        double[] high = {16, y1, z1};
        for (int axis = 0; axis < 3; axis++) {
            int u = (axis + 1) % 3;
            int v = (axis + 2) % 3;
            for (double at : new double[] {low[axis], high[axis]}) {
                double[][] corners = {{low[u] + c, low[v] + c}, {high[u] - c, low[v] + c}, {high[u] - c, high[v] - c}, {low[u] + c, high[v] - c}};
                for (int k = 0; k < 4; k++) {
                    double[] from = new double[3];
                    double[] to = new double[3];
                    from[axis] = at;
                    to[axis] = at;
                    from[u] = corners[k][0];
                    from[v] = corners[k][1];
                    to[u] = corners[(k + 1) % 4][0];
                    to[v] = corners[(k + 1) % 4][1];
                    add(lines, turn, from, to);
                }
            }
        }
        for (int corner = 0; corner < 8; corner++) {
            double[] point = new double[3];
            double[] in = new double[3];
            for (int axis = 0; axis < 3; axis++) {
                boolean up = (corner >> axis & 1) == 1;
                point[axis] = up ? high[axis] : low[axis];
                in[axis] = up ? -c : c;
            }
            double[][] tips = new double[3][];
            for (int axis = 0; axis < 3; axis++) {
                tips[axis] = point.clone();
                for (int other = 0; other < 3; other++) {
                    if (other != axis) {
                        tips[axis][other] += in[other];
                    }
                }
            }
            for (int k = 0; k < 3; k++) {
                add(lines, turn, tips[k], tips[(k + 1) % 3]);
            }
        }
    }

    private static void mouth(List<Float> lines, double z, int turn) {
        double[][] corners = {{MOUTH_LOW, MOUTH_LOW}, {MOUTH_HIGH, MOUTH_LOW}, {MOUTH_HIGH, MOUTH_HIGH}, {MOUTH_LOW, MOUTH_HIGH}};
        for (int k = 0; k < 4; k++) {
            double[] from = corners[k];
            double[] to = corners[(k + 1) % 4];
            add(lines, turn, new double[] {from[0], from[1], z}, new double[] {to[0], to[1], z});
        }
    }

    private static void hatch(List<Float> lines, double y, int turn) {
        double[][] corners = {{MOUTH_LOW, MOUTH_LOW}, {MOUTH_HIGH, MOUTH_LOW}, {MOUTH_HIGH, MOUTH_HIGH}, {MOUTH_LOW, MOUTH_HIGH}};
        for (int k = 0; k < 4; k++) {
            double[] from = corners[k];
            double[] to = corners[(k + 1) % 4];
            add(lines, turn, new double[] {from[0], y, from[1]}, new double[] {to[0], y, to[1]});
        }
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

    /** Coordinates in pixels, rotated by {@code turn} quarter turns around the block center. */
    private static void add(List<Float> lines, int turn, double[] from, double[] to) {
        for (double[] point : new double[][] {from, to}) {
            double x = point[0];
            double z = point[2];
            for (int k = 0; k < turn; k++) {
                double was = x;
                x = 16 - z;
                z = was;
            }
            lines.add((float) (x / 16));
            lines.add((float) (point[1] / 16));
            lines.add((float) (z / 16));
        }
    }
}
