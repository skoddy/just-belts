package com.skottie.justbelts.client.render;

import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.state.level.LevelRenderState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** What the camera sees. The game checks this for entities and block entities, but not for custom geometry. */
public record CameraView(Frustum frustum, Vec3 camera) {
    /** Nothing we draw reaches further from its position, in blocks. */
    private static final double REACH = 1;

    public static CameraView of(LevelRenderState levelState) {
        return new CameraView(levelState.cameraRenderState.cullFrustum, levelState.cameraRenderState.pos);
    }

    /** Whether something at this position can be in the picture. Relative to the camera. */
    public boolean sees(float x, float y, float z) {
        return frustum.isVisible(AABB.ofSize(camera.add(x, y, z), 2 * REACH, 2 * REACH, 2 * REACH));
    }

    /** Same for something inside a block, given the block's corner. */
    public boolean seesBlock(float x, float y, float z) {
        return sees(x + 0.5F, y + 0.5F, z + 0.5F);
    }
}
