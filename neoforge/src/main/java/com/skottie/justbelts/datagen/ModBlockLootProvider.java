package com.skottie.justbelts.datagen;

import java.util.Set;

import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.WarehouseStore;
import com.skottie.justbelts.port.CargoPortSide;
import com.skottie.justbelts.registry.ModBlocks;
import com.skottie.justbelts.registry.RegistryEntry;

import net.minecraft.advancements.predicates.StatePropertiesPredicate;
import net.minecraft.core.HolderLookup;
import net.minecraft.data.loot.BlockLootSubProvider;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.storage.loot.LootPool;
import net.minecraft.world.level.storage.loot.LootTable;
import net.minecraft.world.level.storage.loot.entries.LootItem;
import net.minecraft.world.level.storage.loot.predicates.LootItemBlockStatePropertyCondition;

public class ModBlockLootProvider extends BlockLootSubProvider {
    public ModBlockLootProvider(HolderLookup.Provider registries) {
        super(Set.of(), FeatureFlags.REGISTRY.allFlags(), registries);
    }

    @Override
    protected void generate() {
        getKnownBlocks().forEach(block -> block.getLootTable().ifPresent(table -> add(block, block instanceof BeltBlock ? belt(block)
                : block == ModBlocks.CARGO_WAREHOUSE.get() ? warehouse(block) : createSingleItemTable(block))));
    }

    /** The belt and the dust of a sensor on it. */
    private LootTable.Builder belt(Block belt) {
        Item sensor = Items.REDSTONE;
        return createSingleItemTable(belt).withPool(applyExplosionCondition(sensor, LootPool.lootPool().add(LootItem.lootTableItem(sensor)
                .when(LootItemBlockStatePropertyCondition.hasBlockStateProperties(belt).setProperties(
                        StatePropertiesPredicate.Builder.properties().hasProperty(BeltBlock.PORT, CargoPortSide.SENSOR))))));
    }

    /** One with content drops itself. */
    private LootTable.Builder warehouse(Block warehouse) {
        return LootTable.lootTable().withPool(applyExplosionCondition(warehouse, LootPool.lootPool().add(LootItem.lootTableItem(warehouse)
                .when(LootItemBlockStatePropertyCondition.hasBlockStateProperties(warehouse).setProperties(
                        StatePropertiesPredicate.Builder.properties().hasProperty(WarehouseStore.FILLED, false))))));
    }

    @Override
    protected Iterable<Block> getKnownBlocks() {
        return ModBlocks.BLOCKS.entries().stream().<Block>map(RegistryEntry::get).toList();
    }
}
