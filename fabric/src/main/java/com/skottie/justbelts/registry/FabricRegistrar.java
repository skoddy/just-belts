package com.skottie.justbelts.registry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;

import com.skottie.justbelts.JustBelts;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;

/** Registers values immediately, in the order given by {@link ModRegistries#init()}. */
public final class FabricRegistrar<R> implements Registrar<R> {
    private final Registry<R> registry;
    private final List<RegistryEntry<R, ? extends R>> entries = new ArrayList<>();

    @SuppressWarnings("unchecked")
    private FabricRegistrar(ResourceKey<? extends Registry<R>> key) {
        Registry<R> found = (Registry<R>) BuiltInRegistries.REGISTRY.getValue(key.identifier());
        if (found == null) {
            throw new IllegalStateException("No built-in registry " + key.identifier());
        }
        registry = found;
    }

    @Override
    public <T extends R> RegistryEntry<R, T> register(String name, Function<Identifier, ? extends T> factory) {
        Identifier id = JustBelts.id(name);
        ResourceKey<R> key = ResourceKey.create(registry.key(), id);
        T value = Registry.register(registry, key, factory.apply(id));
        RegistryEntry<R, T> entry = new Entry<>(value, id, key);
        entries.add(entry);
        return entry;
    }

    @Override
    public void alias(String oldName, RegistryEntry<R, ? extends R> entry) {
        registry.addAlias(JustBelts.id(oldName), entry.id());
    }

    @Override
    public List<RegistryEntry<R, ? extends R>> entries() {
        return Collections.unmodifiableList(entries);
    }

    private record Entry<R, T extends R>(T value, Identifier id, ResourceKey<R> key) implements RegistryEntry<R, T> {
        @Override
        public T get() {
            return value;
        }
    }

    public static final class Factory implements Registrar.Factory {
        @Override
        public <R> Registrar<R> create(ResourceKey<? extends Registry<R>> key) {
            return new FabricRegistrar<>(key);
        }
    }
}
