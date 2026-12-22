package com.skottie.justbelts.registry;

import java.util.function.Function;

import com.skottie.justbelts.conveyor.BeltTier;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.CargoLiftBlock;
import com.skottie.justbelts.conveyor.FilterSplitterBlock;
import com.skottie.justbelts.conveyor.MergerBlock;
import com.skottie.justbelts.conveyor.SplitterBlock;
import com.skottie.justbelts.port.CargoPortBlock;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/** All blocks. None of them has a block entity, their data is in the {@code BeltManager}. */
public final class ModBlocks {
    public static final Registrar<Block> BLOCKS = Registrar.of(Registries.BLOCK);

    public static final RegistryEntry<Block, BeltBlock> SIMPLE_BELT =
            registerBlock("simple_belt", properties -> new BeltBlock(properties, BeltTier.SIMPLE));
    public static final RegistryEntry<Block, BeltBlock> SWIFT_BELT =
            registerBlock("swift_belt", properties -> new BeltBlock(properties, BeltTier.SWIFT));
    public static final RegistryEntry<Block, BeltBlock> RAPID_BELT =
            registerBlock("rapid_belt", properties -> new BeltBlock(properties, BeltTier.RAPID));
    public static final RegistryEntry<Block, BeltBlock> LIGHTSPEED_BELT =
            registerBlock("lightspeed_belt", properties -> new BeltBlock(properties, BeltTier.LIGHTSPEED));
    public static final RegistryEntry<Block, SplitterBlock> SPLITTER = registerBlock("splitter", SplitterBlock::new);
    public static final RegistryEntry<Block, FilterSplitterBlock> FILTER_SPLITTER = registerBlock("filter_splitter", FilterSplitterBlock::new);
    public static final RegistryEntry<Block, MergerBlock> MERGER = registerBlock("merger", MergerBlock::new);
    public static final RegistryEntry<Block, CargoLiftBlock> CARGO_LIFT = registerBlock("cargo_lift", CargoLiftBlock::new);

    public static final RegistryEntry<Block, CargoPortBlock> CARGO_PORT = registerBlock("cargo_port", CargoPortBlock::new);

    private ModBlocks() {
    }

    private static <B extends Block> RegistryEntry<Block, B> registerBlock(String name, Function<BlockBehaviour.Properties, ? extends B> factory) {
        return BLOCKS.register(name, id -> factory.apply(device(BlockBehaviour.Properties.of()).setId(ResourceKey.create(Registries.BLOCK, id))));
    }

    private static BlockBehaviour.Properties device(BlockBehaviour.Properties properties) {
        // Pistons must not move them, because their data is stored by position.
        return properties.mapColor(MapColor.COLOR_GRAY).strength(1.5F).sound(SoundType.METAL).noOcclusion().pushReaction(PushReaction.IMMOVEABLE);
    }
}
