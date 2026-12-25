package com.skottie.justbelts.dev.creative;

import java.util.function.Supplier;

import org.jspecify.annotations.Nullable;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.registry.ModCreativeTabs;

import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.transfer.EmptyResourceHandler;
import net.neoforged.neoforge.transfer.InfiniteResourceHandler;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.VoidingResourceHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.resource.Resource;
import net.neoforged.neoforge.transfer.transaction.TransactionContext;

/**
 * Creative blocks for testing. Dev runs only, the release jar contains neither the blocks nor their assets. The names
 * are not in the language file.
 */
public final class CreativeBlocks {
    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(JustBelts.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(JustBelts.MODID);
    private static final DeferredRegister<BlockEntityType<?>> BLOCK_ENTITY_TYPES = DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, JustBelts.MODID);

    public static final DeferredBlock<CreativeItemSourceBlock> SOURCE =
            BLOCKS.registerBlock("creative_item_source", CreativeItemSourceBlock::new, CreativeBlocks::properties);
    public static final DeferredBlock<CreativeItemVoidBlock> VOID =
            BLOCKS.registerBlock("creative_item_void", CreativeItemVoidBlock::new, CreativeBlocks::properties);
    static final Supplier<BlockEntityType<CreativeItemSourceBlockEntity>> SOURCE_ENTITY = BLOCK_ENTITY_TYPES.register("creative_item_source",
            () -> new BlockEntityType<>(CreativeItemSourceBlockEntity::new, SOURCE.get()));
    private static final DeferredItem<BlockItem> SOURCE_ITEM = item(SOURCE);
    private static final DeferredItem<BlockItem> VOID_ITEM = item(VOID);

    private static final ResourceHandler<ItemResource> VOIDING = new VoidingResourceHandler<>(ItemResource.EMPTY);
    private static final ResourceHandler<FluidResource> VOIDING_FLUIDS = new VoidingResourceHandler<>(FluidResource.EMPTY);

    private CreativeBlocks() {
    }

    public static void register(IEventBus modEventBus) {
        BLOCKS.register(modEventBus);
        ITEMS.register(modEventBus);
        BLOCK_ENTITY_TYPES.register(modEventBus);
        modEventBus.addListener(CreativeBlocks::registerCapabilities);
        modEventBus.addListener(CreativeBlocks::addToTab);
    }

    private static BlockBehaviour.Properties properties(BlockBehaviour.Properties properties) {
        return properties.mapColor(MapColor.COLOR_GRAY).strength(-1.0F, 3600000.0F).sound(BlockSoundSets.METAL).noLootTable();
    }

    /** Uses the block's name, a name component would be replaced by the translation key. */
    private static DeferredItem<BlockItem> item(DeferredBlock<? extends Block> block) {
        return ITEMS.registerItem(block.getId().getPath(), properties -> new BlockItem(block.get(), properties) {
            @Override
            public Component getName(ItemStack stack) {
                return getBlock().getName();
            }
        });
    }

    private static void addToTab(BuildCreativeModeTabContentsEvent event) {
        if (event.getTab() == ModCreativeTabs.MAIN.get()) {
            event.accept(SOURCE_ITEM);
            event.accept(VOID_ITEM);
        }
    }

    private static void registerCapabilities(RegisterCapabilitiesEvent event) {
        event.registerBlock(Capabilities.Item.BLOCK, (level, pos, state, blockEntity, side) -> VOIDING, VOID.get());
        event.registerBlock(Capabilities.Fluid.BLOCK, (level, pos, state, blockEntity, side) -> VOIDING_FLUIDS, VOID.get());
        event.registerBlockEntity(Capabilities.Item.BLOCK, SOURCE_ENTITY.get(), (source, side) -> source(source.item()));
        event.registerBlockEntity(Capabilities.Fluid.BLOCK, SOURCE_ENTITY.get(), (source, side) -> source(source.fluid()));
    }

    private static <R extends Resource> ResourceHandler<R> source(@Nullable R given) {
        return given == null ? EmptyResourceHandler.instance() : new Source<>(given);
    }

    /** Provides an infinite amount and accepts nothing, so an input port against it stays blocked. */
    private static final class Source<R extends Resource> extends InfiniteResourceHandler<R> {
        Source(R given) {
            super(given);
        }

        @Override
        public int insert(int index, R resource, int amount, TransactionContext transaction) {
            return 0;
        }
    }
}
