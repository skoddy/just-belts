package com.skottie.justbelts.registry;

import java.util.List;
import java.util.function.Function;

import com.skottie.justbelts.platform.Services;

import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;

/** Loader independent registration for one registry. */
public interface Registrar<R> {
    static <R> Registrar<R> of(ResourceKey<? extends Registry<R>> key) {
        return Factory.INSTANCE.create(key);
    }

    <T extends R> RegistryEntry<R, T> register(String name, Function<Identifier, ? extends T> factory);

    /** Whatever is saved with this name loads as {@code entry}. */
    void alias(String oldName, RegistryEntry<R, ? extends R> entry);

    /** In registration order. */
    List<RegistryEntry<R, ? extends R>> entries();

    /** Implemented by each loader through {@code META-INF/services}. */
    interface Factory {
        Factory INSTANCE = Services.load(Factory.class);

        <R> Registrar<R> create(ResourceKey<? extends Registry<R>> key);
    }
}
