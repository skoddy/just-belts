package com.skottie.justbelts.client.dev;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWWindowFocusCallback;

import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Runs that need no player leave the mouse alone. The game only grabs it while its window has the focus, so it is told once that it has not. */
final class FreeMouse {
    private static boolean pending = Boolean.getBoolean("justbelts.dev.freeMouse");

    private FreeMouse() {
    }

    static void onClientTick(ClientTickEvent.Pre event) {
        if (!pending) {
            return;
        }
        pending = false;
        long window = Minecraft.getInstance().getWindow().handle();
        GLFWWindowFocusCallback focus = GLFW.glfwSetWindowFocusCallback(window, null);
        if (focus != null) {
            focus.invoke(window, false);
        }
    }
}
