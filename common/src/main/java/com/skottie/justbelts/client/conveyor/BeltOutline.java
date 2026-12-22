package com.skottie.justbelts.client.conveyor;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.skottie.justbelts.client.render.OutlineDrawer;
import com.skottie.justbelts.conveyor.BeltEnds;
import com.skottie.justbelts.conveyor.BeltShape;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.RampPath;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.BlockOutlineRenderState;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.ARGB;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Outlines for ramps, curves and joins. Their voxel shapes are stair-stepped boxes, so vanilla would outline the steps.
 * This draws the edges of the rails instead.
 */
public final class BeltOutline {
    private static final float MIDDLE = 0.5F;
    private static final int HIGH_CONTRAST_COLOR = 0xFF57FFE1;
    private static final float HIGH_CONTRAST_BACK_WIDTH = 7;
    /** Rail edges, measured from the block side in pixels. */
    private static final double RAIL_OUT = 3;
    private static final double RAIL_IN = 4;
    private static final double RAIL_BOTTOM = 2.3;
    private static final double RAIL_TOP = 4.5;
    /** Same as in the mesh. */
    private static final int ARC_SEGMENTS = 16;
    private static final float[] CURVE_LEFT = curve(false);
    private static final float[] CURVE_RIGHT = curve(true);
    /** Belt surface at the foot of a ramp, in pixels. */
    private static final double SURFACE = 4;
    private static final Map<RampPath, float[]> RAMPS = new ConcurrentHashMap<>();

    private BeltOutline() {
    }

    /** Null for blocks that keep the vanilla outline, including straight belts. */
    public static @Nullable OutlineDrawer extract(BlockGetter level, BlockPos pos, BlockState state) {
        if (!(state.getBlock() instanceof BeltBlock)) {
            return null;
        }
        if (state.getValue(BeltBlock.SHAPE) == BeltShape.STRAIGHT) {
            return null;
        }
        float[] lines = lines(state, BeltEnds.of(level, pos, state));
        Direction turn = turn(state);
        return (outline, collector, pose, levelState) -> {
            begin(outline, turn, pose, levelState);
            draw(outline, lines, collector, pose);
            pose.popPose();
        };
    }

    /** In model space, facing north. */
    private static float[] lines(BlockState state, BeltEnds ends) {
        BeltShape shape = state.getValue(BeltBlock.SHAPE);
        if (shape.isRamp()) {
            return RAMPS.computeIfAbsent(RampPath.of(shape, ends.back(), ends.front()), BeltOutline::ramp);
        }
        return shape == BeltShape.CURVE_LEFT ? CURVE_LEFT : CURVE_RIGHT;
    }

    /** A ramp going down is modeled as one going up the other way. */
    private static Direction turn(BlockState state) {
        Direction facing = state.getValue(BeltBlock.FACING);
        return state.getValue(BeltBlock.SHAPE) == BeltShape.RAMP_DOWN ? facing.getOpposite() : facing;
    }

    /** Rail edges of a curve around the north-west corner. The right curve is mirrored. */
    private static float[] curve(boolean right) {
        List<Float> lines = new ArrayList<>();
        arc(lines, right, RAIL_OUT, RAIL_IN);
        arc(lines, right, 16 - RAIL_IN, 16 - RAIL_OUT);
        return array(lines);
    }

    /** One rail as an arc from north to west, or to east if {@code east} is set. */
    private static void arc(List<Float> lines, boolean east, double inner, double outer) {
        float bottom = (float) RAIL_BOTTOM / 16;
        float top = (float) RAIL_TOP / 16;
        for (double radius : new double[] {inner, outer}) {
            for (int segment = 0; segment < ARC_SEGMENTS; segment++) {
                for (float y : new float[] {bottom, top}) {
                    add(lines, east, radius, segment, y, radius, segment + 1, y);
                }
            }
        }
        for (int end : new int[] {0, ARC_SEGMENTS}) {
            add(lines, east, inner, end, bottom, outer, end, bottom);
            add(lines, east, inner, end, top, outer, end, top);
            add(lines, east, inner, end, bottom, inner, end, top);
            add(lines, east, outer, end, bottom, outer, end, top);
        }
    }

    static float[] array(List<Float> lines) {
        float[] result = new float[lines.size()];
        for (int index = 0; index < result.length; index++) {
            result[index] = lines.get(index);
        }
        return result;
    }

    /** Rail edges of a ramp rising to the north, as {x, y, z, x, y, z} lines. */
    private static float[] ramp(RampPath path) {
        double[] steps = path.steps();
        // z and y of the lower and upper rail edge per step, in pixels
        double[][] under = new double[steps.length][];
        double[][] over = new double[steps.length][];
        for (int step = 0; step < steps.length; step++) {
            double heading = path.heading(step);
            double z = 16 - 16 * steps[step];
            double y = SURFACE + 16 * path.up(steps[step]);
            under[step] = new double[] {z + (RAIL_BOTTOM - SURFACE) * Math.sin(heading), y + (RAIL_BOTTOM - SURFACE) * Math.cos(heading)};
            over[step] = new double[] {z + (RAIL_TOP - SURFACE) * Math.sin(heading), y + (RAIL_TOP - SURFACE) * Math.cos(heading)};
        }
        int last = steps.length - 1;
        List<Float> lines = new ArrayList<>();
        for (double[] rail : new double[][] {{RAIL_OUT, RAIL_IN}, {16 - RAIL_IN, 16 - RAIL_OUT}}) {
            for (double x : rail) {
                for (int step = 0; step < last; step++) {
                    add(lines, x, under[step][1], under[step][0], x, under[step + 1][1], under[step + 1][0]);
                    add(lines, x, over[step][1], over[step][0], x, over[step + 1][1], over[step + 1][0]);
                }
                for (int end : new int[] {0, last}) {
                    add(lines, x, under[end][1], under[end][0], x, over[end][1], over[end][0]);
                }
            }
            for (int end : new int[] {0, last}) {
                for (double[][] edge : new double[][][] {under, over}) {
                    add(lines, rail[0], edge[end][1], edge[end][0], rail[1], edge[end][1], edge[end][0]);
                }
            }
        }
        return array(lines);
    }

    private static void add(List<Float> lines, double fromX, double fromY, double fromZ, double toX, double toY, double toZ) {
        for (double part : new double[] {fromX, fromY, fromZ, toX, toY, toZ}) {
            lines.add((float) (part / 16));
        }
    }

    private static void add(List<Float> lines, boolean east, double fromRadius, int fromEdge, float fromY, double toRadius,
            int toEdge, float toY) {
        for (double[] point : new double[][] {{fromRadius, fromEdge, fromY}, {toRadius, toEdge, toY}}) {
            double angle = point[1] * Math.PI / 2 / ARC_SEGMENTS;
            float x = (float) (point[0] * Math.cos(angle) / 16);
            float z = (float) (point[0] * Math.sin(angle) / 16);
            lines.add(east ? 1 - x : x);
            lines.add((float) point[2]);
            lines.add(z);
        }
    }

    /** Outline of a planned belt in the route preview. */
    public static void submitPreview(SubmitNodeCollector collector, PoseStack pose, Vec3 camera, BlockPos pos, BlockState state, BeltEnds ends,
            int color) {
        float width = Minecraft.getInstance().gameRenderer.gameRenderState().windowRenderState.appropriateLineWidth;
        RenderType type = RenderTypes.linesTranslucent();
        pose.pushPose();
        pose.translate(pos.getX() - camera.x, pos.getY() - camera.y, pos.getZ() - camera.z);
        if (state.getValue(BeltBlock.SHAPE) == BeltShape.STRAIGHT) {
            collector.submitShapeOutline(pose, state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO), type, color, width, false);
        } else {
            pose.rotateAround(Axis.YP.rotationDegrees(180 - turn(state).toYRot()), MIDDLE, 0, MIDDLE);
            submit(lines(state, ends), collector, pose, type, color, width);
        }
        pose.popPose();
    }

    /** Rotates the model to {@code facing}. The caller has to pop the pose. */
    public static void begin(BlockOutlineRenderState outline, Direction facing, PoseStack pose, LevelRenderState levelState) {
        Vec3 camera = levelState.cameraRenderState.pos;
        BlockPos pos = outline.pos();
        pose.pushPose();
        pose.translate(pos.getX() - camera.x, pos.getY() - camera.y, pos.getZ() - camera.z);
        pose.rotateAround(Axis.YP.rotationDegrees(180 - facing.toYRot()), MIDDLE, 0, MIDDLE);
    }

    public static void draw(BlockOutlineRenderState outline, VoxelShape shape, SubmitNodeCollector collector, PoseStack pose) {
        GameRenderer renderer = Minecraft.getInstance().gameRenderer;
        boolean highContrast = outline.highContrast();
        if (highContrast) {
            collector.submitShapeOutline(pose, shape, RenderTypes.secondaryBlockOutline(), ARGB.black(255), HIGH_CONTRAST_BACK_WIDTH, outline.isTranslucent());
        }
        collector.submitShapeOutline(pose, shape, lineType(highContrast, renderer), highContrast ? HIGH_CONTRAST_COLOR : ARGB.black(102),
                renderer.gameRenderState().windowRenderState.appropriateLineWidth, outline.isTranslucent());
    }

    /** {@code lines} contains x, y, z of both ends of each line. */
    static void draw(BlockOutlineRenderState outline, float[] lines, SubmitNodeCollector collector, PoseStack pose) {
        GameRenderer renderer = Minecraft.getInstance().gameRenderer;
        boolean highContrast = outline.highContrast();
        if (highContrast) {
            submit(lines, collector, pose, RenderTypes.secondaryBlockOutline(), ARGB.black(255), HIGH_CONTRAST_BACK_WIDTH);
        }
        submit(lines, collector, pose, lineType(highContrast, renderer), highContrast ? HIGH_CONTRAST_COLOR : ARGB.black(102),
                renderer.gameRenderState().windowRenderState.appropriateLineWidth);
    }

    private static RenderType lineType(boolean highContrast, GameRenderer renderer) {
        return highContrast ? RenderTypes.linesDepthBias()
                : renderer.useImprovedTransparency() ? RenderTypes.linesTranslucentNoDepthWrite() : RenderTypes.linesTranslucent();
    }

    private static void submit(float[] lines, SubmitNodeCollector collector, PoseStack pose, RenderType type, int color, float width) {
        collector.submitCustomGeometry(pose, type, (frame, buffer) -> {
            Vector3f along = new Vector3f();
            for (int at = 0; at < lines.length; at += 6) {
                along.set(lines[at + 3] - lines[at], lines[at + 4] - lines[at + 1], lines[at + 5] - lines[at + 2]).normalize();
                buffer.addVertex(frame, lines[at], lines[at + 1], lines[at + 2]).setColor(color).setNormal(frame, along).setLineWidth(width);
                buffer.addVertex(frame, lines[at + 3], lines[at + 4], lines[at + 5]).setColor(color).setNormal(frame, along).setLineWidth(width);
            }
        });
    }
}
