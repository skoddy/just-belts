package com.skottie.justbelts.client.dev.gametest;

import java.util.concurrent.atomic.AtomicBoolean;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.minecraft.client.Screenshot;

/**
 * Saves the last rendered frame. Fabric's {@code takeScreenshot} renders outside of the game loop, which makes Sodium
 * 0.9.4 throw an exception.
 */
final class FrameShot {
    private static int taken;

    private FrameShot() {
    }

    /** Waits until the file is written. */
    static void take(ClientGameTestContext context, String name) {
        AtomicBoolean written = new AtomicBoolean();
        String file = String.format("%04d_%s.png", taken++, name);
        context.runOnClient(minecraft -> Screenshot.grab(minecraft.gameDirectory, file, minecraft.gameRenderer.mainRenderTarget(), 1, message -> written.set(true)));
        context.waitFor(minecraft -> written.get());
    }
}
