package com.skottie.justbelts.registry;

import java.util.function.Supplier;

import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;

/** A registered value. Id and key are available immediately, {@link #get()} only after registration. */
public interface RegistryEntry<R, T extends R> extends Supplier<T> {
    Identifier id();

    ResourceKey<R> key();
}
