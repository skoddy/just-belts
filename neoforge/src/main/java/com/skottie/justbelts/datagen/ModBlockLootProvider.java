package com.skottie.justbelts.datagen;

import java.util.Set;

import com.skottie.justbelts.registry.ModBlocks;
import com.skottie.justbelts.registry.RegistryEntry;

import net.minecraft.data.loot.BlockLootSubProvider;
import net.minecraft.data.loot.LootTableSubProvider;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.block.Block;

public class ModBlockLootProvider extends BlockLootSubProvider {
    public ModBlockLootProvider(LootTableSubProvider.Context context) {
        super(Set.of(), FeatureFlags.REGISTRY.allFlags(), context);
    }

    @Override
    protected void generate() {
        getKnownBlocks().forEach(block -> block.getLootTable().ifPresent(table -> dropSelf(block)));
    }

    @Override
    protected Iterable<Block> getKnownBlocks() {
        return ModBlocks.BLOCKS.entries().stream().<Block>map(RegistryEntry::get).toList();
    }
}
