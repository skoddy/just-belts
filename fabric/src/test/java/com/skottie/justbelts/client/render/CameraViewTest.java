package com.skottie.justbelts.client.render;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.joml.Matrix4f;
import org.junit.jupiter.api.Test;

import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.world.phys.Vec3;

class CameraViewTest {
    /** Looks north, 90 degrees wide and high: at a distance of 10 blocks the picture ends 10 blocks to each side. */
    private static final CameraView NORTH = view(new Vec3(29_000_000.5, -40.25, -1_234.75));

    private static CameraView view(Vec3 camera) {
        Frustum frustum = new Frustum(new Matrix4f(), new Matrix4f().perspective((float) Math.toRadians(90), 1, 0.05F, 512));
        frustum.prepare(camera.x, camera.y, camera.z);
        return new CameraView(frustum, camera);
    }

    @Test
    void seesWhatIsAhead() {
        assertTrue(NORTH.sees(0, 0, -10));
        assertTrue(NORTH.sees(9, -9, -10));
        assertTrue(NORTH.sees(0, 0, -48));
    }

    @Test
    void doesNotSeeWhatIsBehindOrBeside() {
        assertFalse(NORTH.sees(0, 0, 10));
        assertFalse(NORTH.sees(20, 0, -10));
        assertFalse(NORTH.sees(0, -20, -10));
    }

    @Test
    void seesWhatReachesIntoThePicture() {
        assertTrue(NORTH.sees(10.9F, 0, -10));
        assertTrue(NORTH.sees(0, 0, 0.5F), "a package the camera is in");
    }

    @Test
    void seesABlockByItsMiddle() {
        // corners equally far out, but the left block reaches towards the picture and the right one away from it
        assertTrue(NORTH.seesBlock(-12.4F, 0, -10.5F));
        assertFalse(NORTH.seesBlock(12.4F, 0, -10.5F));
    }
}
