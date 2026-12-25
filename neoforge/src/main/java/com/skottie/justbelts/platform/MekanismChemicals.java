package com.skottie.justbelts.platform;

import java.util.Optional;

import org.jspecify.annotations.Nullable;

import mekanism.api.MekanismAPITags;
import mekanism.api.chemical.Chemical;
import mekanism.api.chemical.ChemicalResource;
import mekanism.api.chemical.ChemicalStack;
import mekanism.api.datamaps.IMekanismDataMapTypes;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Registry;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.ItemCapability;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.access.ItemAccess;

/**
 * Mekanism's chemicals as contents of tanks. Radioactive ones stay in their tank: a broken belt would get rid of them for
 * free. Use only if {@link NeoForgeTanks#MEKANISM}, its classes are missing otherwise.
 */
public final class MekanismChemicals {
    private static final Identifier NAME = Identifier.fromNamespaceAndPath("mekanism", "chemical");
    private static final Identifier HANDLER = Identifier.fromNamespaceAndPath("mekanism", "chemical_handler");
    private static final ResourceKey<Registry<Chemical>> REGISTRY = ResourceKey.createRegistryKey(NAME);
    private static final BlockCapability<ResourceHandler<ChemicalResource>, @Nullable Direction> BLOCK =
            BlockCapability.createSided(HANDLER, ResourceHandler.asClass());
    private static final ItemCapability<ResourceHandler<ChemicalResource>, ItemAccess> ITEM =
            ItemCapability.create(HANDLER, ResourceHandler.asClass(), ItemAccess.class);

    private MekanismChemicals() {
    }

    public static boolean is(TankContent content) {
        return content.registry().equals(NAME);
    }

    static NeoForgeItemStores.Kind<ChemicalResource> kind(RegistryAccess registries) {
        return new NeoForgeItemStores.Kind<>(BLOCK, ItemStore.UNIT,
                chemical -> travels(chemical, registries) ? ItemKey.of(content(chemical.typeHolder())) : ItemKey.EMPTY, key -> {
            TankContent content = key.tank();
            return content == null || !is(content) ? null : holder(content, registries).map(ChemicalResource::of).orElse(null);
        });
    }

    private static boolean travels(ChemicalResource chemical, RegistryAccess registries) {
        return chemical.getData(registries, IMekanismDataMapTypes.INSTANCE.chemicalRadioactivity()) == null;
    }

    private static TankContent content(Holder<Chemical> chemical) {
        return new TankContent(NAME, chemical.unwrapKey().orElseThrow().identifier(), DataComponentPatch.EMPTY);
    }

    /** What a recipe viewer lists, null if it is something else. */
    public static @Nullable TankContent listed(Object ingredient) {
        return ingredient instanceof ChemicalStack stack ? content(stack.typeHolder()) : null;
    }

    static @Nullable TankContent inside(ItemStack container) {
        ResourceHandler<ChemicalResource> tanks = container.isEmpty() ? null : ItemAccess.forStack(container).oneByOne().getCapability(ITEM);
        for (int tank = 0; tanks != null && tank < tanks.size(); tank++) {
            if (!tanks.getResource(tank).isEmpty()) {
                return content(tanks.getResource(tank).typeHolder());
            }
        }
        return null;
    }

    static Component name(TankContent content) {
        return Chemical.getTranslatedName(ResourceKey.create(REGISTRY, content.id()));
    }

    public static Optional<Holder.Reference<Chemical>> holder(TankContent content, HolderLookup.Provider registries) {
        return registries.lookup(REGISTRY).flatMap(chemicals -> chemicals.get(ResourceKey.create(REGISTRY, content.id())));
    }

    /** Fills its container whatever the amount. */
    public static boolean gas(Holder<Chemical> chemical) {
        return chemical.is(MekanismAPITags.Chemicals.GASEOUS);
    }
}
