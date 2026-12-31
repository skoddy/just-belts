package com.skottie.justbelts.client.dev;

import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Runs that need no player leave the mouse alone. The game grabs it whenever a screen closes, so it is let go every tick. */
final class FreeMouse {
    private static final boolean ACTIVE = Boolean.getBoolean("justbelts.dev.freeMouse");

    private FreeMouse() {
    }

    static void onClientTick(ClientTickEvent.Pre event) {
        if (ACTIVE) {
            Minecraft.getInstance().mouseHandler.releaseMouse();
        }
    }
}
