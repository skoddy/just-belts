package com.skottie.justbelts;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;

import net.minecraft.resources.Identifier;

/** Mod id, logger and ids shared by all loaders. */
public final class JustBelts {
    public static final String MODID = "justbelts";
    public static final Logger LOGGER = LogUtils.getLogger();

    private JustBelts() {
    }

    public static Identifier id(String path) {
        return Identifier.fromNamespaceAndPath(MODID, path);
    }
}
