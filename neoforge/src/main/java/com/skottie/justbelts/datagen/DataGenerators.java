package com.skottie.justbelts.datagen;

import com.skottie.justbelts.JustBelts;

import net.minecraft.core.registries.Registries;
import net.minecraft.data.loot.LootTableProvider;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.data.event.GatherDataEvent;
import net.neoforged.neoforge.data.event.GatherDataRegistryEntriesEvent;

/** Data generation ({@code ./gradlew runData}). Generates client and server data in one run. */
@EventBusSubscriber(modid = JustBelts.MODID)
public final class DataGenerators {
    private DataGenerators() {
    }

    @SubscribeEvent
    static void onGatherData(GatherDataEvent.Client event) {
        event.addProvider(output -> new ModLanguageProvider(output, "en_us"));
        event.addProvider(ModModelProvider::new);
        event.addProvider(ModSoundProvider::new);
        event.addProvider(TestStructureProvider::new);
        event.addProvider(ModBlockTagsProvider::new);
    }

    /** Loot tables are a datapack registry since 26.x. */
    @SubscribeEvent
    static void onGatherRegistries(GatherDataRegistryEntriesEvent event) {
        event.lootTable(new LootTableProvider.SubProviderEntry(ModBlockLootProvider::new, LootContextParamSets.BLOCK))
                .add(Registries.RECIPE, ModRecipes::bootstrap);
    }
}
