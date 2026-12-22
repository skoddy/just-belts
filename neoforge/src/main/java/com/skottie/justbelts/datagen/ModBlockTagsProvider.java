package com.skottie.justbelts.datagen;

import java.util.List;
import java.util.concurrent.CompletableFuture;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.registry.ModBlocks;
import com.skottie.justbelts.registry.RegistryEntry;

import net.minecraft.core.HolderLookup;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.common.data.BlockTagsProvider;

/** Our blocks are mined fastest with a pickaxe, but do not require one. */
public class ModBlockTagsProvider extends BlockTagsProvider {
    public ModBlockTagsProvider(PackOutput output, CompletableFuture<HolderLookup.Provider> lookupProvider) {
        super(output, lookupProvider, JustBelts.MODID);
    }

    @Override
    protected void addTags(HolderLookup.Provider registries) {
        List<ResourceKey<Block>> devices = ModBlocks.BLOCKS.entries().stream().map(RegistryEntry::key).toList();

        tag(BlockTags.MINEABLE_WITH_PICKAXE).addAll(devices);
        // Block data is stored by position and would be left behind. Pistons are already blocked by the push reaction.
        tag(Tags.Blocks.RELOCATION_NOT_SUPPORTED).addAll(devices);
    }
}
