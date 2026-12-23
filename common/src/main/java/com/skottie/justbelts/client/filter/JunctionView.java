package com.skottie.justbelts.client.filter;

import java.util.ArrayList;
import java.util.List;

import org.joml.Matrix3x2f;
import org.joml.Vector3f;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.client.platform.ClientPlatform;
import com.skottie.justbelts.conveyor.BeltBlock;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Vec3i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.state.BlockState;

/** A cargo junction and what stands at its sides, seen straight from above. Rendered by {@link StoreBlockRenderer}. */
final class JunctionView {
    /** Pixels per block. */
    static final int SCALE = 40;

    private JunctionView() {
    }

    /** @param up the direction that points up in the picture */
    static void extract(GuiGraphicsExtractor graphics, int left, int top, BlockPos junction, Direction up) {
        int x0 = left + FilterWindowScreen.PICTURE_X;
        int y0 = top + FilterWindowScreen.PICTURE_Y;
        int x1 = x0 + FilterWindowScreen.PICTURE_WIDTH;
        int y1 = y0 + FilterWindowScreen.PICTURE_HEIGHT;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return;
        }
        float yaw = (float) Math.toRadians(up.toYRot() - 180.0F);
        ClientPlatform.INSTANCE.submitPictureInPicture(graphics, new StoreBlockState(junction, yaw, (float) Math.PI / 2, x0, y0, x1, y1, SCALE,
                new Matrix3x2f(graphics.pose()), ClientPlatform.INSTANCE.scissor(graphics),
                new StoreBlockState.Drawing(blocks(level, junction), true, new Vector3f(), List.of(), List.of(), List.of())));
    }

    /** The junction, the block at each side, and one more where a line goes on. */
    private static List<Vec3i> blocks(ClientLevel level, BlockPos junction) {
        List<Vec3i> blocks = new ArrayList<>();
        blocks.add(Vec3i.ZERO);
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockPos at = beside(level, junction, side);
            if (StoreBlockRenderer.drawable(level, at)) {
                blocks.add(at.subtract(junction));
            }
            if (isOwn(level.getBlockState(at))) {
                BlockPos next = beside(level, at, side);
                if (isOwn(level.getBlockState(next))) {
                    blocks.add(next.subtract(junction));
                }
            }
        }
        return blocks;
    }

    /** A line can go on one block higher or lower. */
    private static BlockPos beside(ClientLevel level, BlockPos pos, Direction side) {
        BlockPos beside = pos.relative(side);
        if (level.getBlockState(beside).isAir()) {
            for (BlockPos other : new BlockPos[] {beside.below(), beside.above()}) {
                BlockState state = level.getBlockState(other);
                if (state.getBlock() instanceof BeltBlock && state.getValue(BeltBlock.FACING).getAxis() == side.getAxis()) {
                    return other;
                }
            }
        }
        return beside;
    }

    private static boolean isOwn(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).getNamespace().equals(JustBelts.MODID);
    }
}
