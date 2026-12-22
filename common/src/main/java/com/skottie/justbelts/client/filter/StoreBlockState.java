package com.skottie.justbelts.client.filter;

import java.util.List;

import org.joml.Matrix3x2f;
import org.joml.Vector3f;
import org.jspecify.annotations.Nullable;

import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.state.gui.pip.PictureInPictureRenderState;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

/**
 * Render state for {@link StoreBlockRenderer}. {@code scale} is in GUI pixels per block, {@link Drawing#focus} is the
 * point at the center of the view.
 */
public record StoreBlockState(BlockPos store, float yaw, float pitch, int x0, int y0, int x1, int y1, float scale, Matrix3x2f pose,
        @Nullable ScreenRectangle scissorArea, @Nullable ScreenRectangle bounds, Drawing drawing) implements PictureInPictureRenderState {
    StoreBlockState(BlockPos store, float yaw, float pitch, int x0, int y0, int x1, int y1, float scale, Matrix3x2f pose,
            @Nullable ScreenRectangle scissorArea, Drawing drawing) {
        this(store, yaw, pitch, x0, y0, x1, y1, scale, pose, scissorArea, PictureInPictureRenderState.getBounds(x0, y0, x1, y1, pose, scissorArea),
                drawing);
    }

    /**
     * Coordinates are in blocks relative to the store's center. {@code partner} is the other half of a double chest, or
     * null.
     */
    record Drawing(boolean real, @Nullable Direction partner, Vector3f focus, List<Quad> solid, List<Quad> translucent, List<Port> ports) {
    }

    record Port(Direction side, float gap, CargoPortModels.Lamp lamp, boolean dim) {
    }

    record Quad(Vector3f a, Vector3f b, Vector3f c, Vector3f d, int color) {
    }
}
