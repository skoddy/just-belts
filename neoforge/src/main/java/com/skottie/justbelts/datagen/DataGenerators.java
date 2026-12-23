package com.skottie.justbelts.datagen;

import java.util.List;
import java.util.Set;

import com.skottie.justbelts.JustBelts;

import net.minecraft.data.loot.LootTableProvider;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.data.event.GatherDataEvent;

/** Data generation ({@code ./gradlew runData}). Generates client and server data in one run. */
@EventBusSubscriber(modid = JustBelts.MODID)
public final class DataGenerators {
    private DataGenerators() {
    }

    @SubscribeEvent
    static void onGatherData(GatherDataEvent.Client event) {
        event.createProvider(output -> new ModLanguageProvider(output, "en_us"));
        event.createProvider(ModModelProvider::new);
        event.createProvider(ModSoundProvider::new);
        event.createProvider(TestStructureProvider::new);
        event.createProvider(ModBlockTagsProvider::new);
        event.createProvider((output, registries) -> new LootTableProvider(output, Set.of(),
                List.of(new LootTableProvider.SubProviderEntry(ModBlockLootProvider::new, LootContextParamSets.BLOCK)), registries));
        event.createProvider(ModRecipes.Runner::new);
    }
}
