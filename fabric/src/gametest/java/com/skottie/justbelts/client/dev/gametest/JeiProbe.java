package com.skottie.justbelts.client.dev.gametest;

import com.skottie.justbelts.JustBelts;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.resources.Identifier;

/** Lets the client tests ask JEI what it lists. Only loaded by JEI. */
public final class JeiProbe implements IModPlugin {
    private static IJeiRuntime runtime;

    static IJeiRuntime runtime() {
        return runtime;
    }

    @Override
    public Identifier getPluginUid() {
        return JustBelts.id("test_probe");
    }

    @Override
    public void onRuntimeAvailable(IJeiRuntime available) {
        runtime = available;
    }
}
