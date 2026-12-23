package com.skottie.justbelts.registry;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Function;

import com.skottie.justbelts.JustBelts;

import net.minecraft.core.Registry;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.registries.DeferredHolder;
import net.neoforged.neoforge.registries.DeferredRegister;

/** Wraps a {@link DeferredRegister}. {@link #attach} connects all of them to the mod event bus. */
public final class NeoForgeRegistrar<R> implements Registrar<R> {
    private static final List<DeferredRegister<?>> REGISTERS = new ArrayList<>();
    private static boolean attached;

    private final DeferredRegister<R> register;
    private final List<RegistryEntry<R, ? extends R>> entries = new ArrayList<>();

    private NeoForgeRegistrar(ResourceKey<? extends Registry<R>> key) {
        // would never be registered
        if (attached) {
            throw new IllegalStateException("Registrar for " + key.identifier() + " made after the registrars were attached");
        }
        register = DeferredRegister.create(key, JustBelts.MODID);
        REGISTERS.add(register);
    }

    /** Call once, after {@link ModRegistries#init()}. */
    public static void attach(IEventBus modEventBus) {
        attached = true;
        REGISTERS.forEach(register -> register.register(modEventBus));
    }

    @Override
    public <T extends R> RegistryEntry<R, T> register(String name, Function<Identifier, ? extends T> factory) {
        RegistryEntry<R, T> entry = new Entry<>(register.register(name, factory));
        entries.add(entry);
        return entry;
    }

    @Override
    public void alias(String oldName, RegistryEntry<R, ? extends R> entry) {
        register.addAlias(JustBelts.id(oldName), entry.id());
    }

    @Override
    public List<RegistryEntry<R, ? extends R>> entries() {
        return Collections.unmodifiableList(entries);
    }

    private record Entry<R, T extends R>(DeferredHolder<R, T> holder) implements RegistryEntry<R, T> {
        @Override
        public T get() {
            return holder.get();
        }

        @Override
        public Identifier id() {
            return holder.getId();
        }

        @Override
        public ResourceKey<R> key() {
            return holder.getKey();
        }
    }

    public static final class Factory implements Registrar.Factory {
        @Override
        public <R> Registrar<R> create(ResourceKey<? extends Registry<R>> key) {
            return new NeoForgeRegistrar<>(key);
        }
    }
}
