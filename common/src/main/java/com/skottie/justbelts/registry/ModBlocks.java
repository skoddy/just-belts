package com.skottie.justbelts.registry;

import java.util.List;
import java.util.function.Function;

import com.skottie.justbelts.conveyor.BeltTier;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.CargoJunctionBlock;
import com.skottie.justbelts.conveyor.CargoLiftBlock;
import com.skottie.justbelts.conveyor.CargoVoidBlock;
import com.skottie.justbelts.port.CargoPortBlock;
import com.skottie.justbelts.warehouse.CargoWarehouseBlock;

import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.sounds.BlockSoundSets;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;

/** All blocks. None of them has a block entity, their data is in the {@code BeltManager}. */
public final class ModBlocks {
    public static final Registrar<Block> BLOCKS = Registrar.of(Registries.BLOCK);

    public static final RegistryEntry<Block, BeltBlock> SIMPLE_BELT = registerBelt("simple_belt", BeltTier.SIMPLE);
    public static final RegistryEntry<Block, BeltBlock> SWIFT_BELT = registerBelt("swift_belt", BeltTier.SWIFT);
    public static final RegistryEntry<Block, BeltBlock> RAPID_BELT = registerBelt("rapid_belt", BeltTier.RAPID);
    public static final RegistryEntry<Block, BeltBlock> LIGHTSPEED_BELT = registerBelt("lightspeed_belt", BeltTier.LIGHTSPEED);
    public static final RegistryEntry<Block, CargoJunctionBlock> CARGO_JUNCTION = registerBlock("cargo_junction", CargoJunctionBlock::new);
    public static final RegistryEntry<Block, CargoVoidBlock> CARGO_VOID = registerBlock("cargo_void", CargoVoidBlock::new);
    public static final RegistryEntry<Block, CargoLiftBlock> CARGO_LIFT = registerBlock("cargo_lift", CargoLiftBlock::new);

    public static final RegistryEntry<Block, CargoWarehouseBlock> CARGO_WAREHOUSE = registerBlock("cargo_warehouse", CargoWarehouseBlock::new);

    public static final RegistryEntry<Block, CargoPortBlock> CARGO_PORT = registerBlock("cargo_port", CargoPortBlock::new);

    /** Blocks of older versions that load as a cargo junction. */
    static final List<String> OLD_JUNCTIONS = List.of("splitter", "filter_splitter", "merger");
    /** Same for the cargo void. */
    static final String OLD_VOID = "cargo_shredder";

    static {
        OLD_JUNCTIONS.forEach(name -> BLOCKS.alias(name, CARGO_JUNCTION));
        BLOCKS.alias(OLD_VOID, CARGO_VOID);
    }

    private ModBlocks() {
    }

    private static RegistryEntry<Block, BeltBlock> registerBelt(String name, BeltTier tier) {
        return registerBlock(name, properties -> new BeltBlock(properties, tier));
    }

    private static <B extends Block> RegistryEntry<Block, B> registerBlock(String name, Function<BlockBehaviour.Properties, ? extends B> factory) {
        return BLOCKS.register(name, id -> factory.apply(device(BlockBehaviour.Properties.of()).setId(ResourceKey.create(Registries.BLOCK, id))));
    }

    private static BlockBehaviour.Properties device(BlockBehaviour.Properties properties) {
        // Pistons must not move them, because their data is stored by position.
        return properties.mapColor(MapColor.COLOR_GRAY).strength(1.5F).sound(BlockSoundSets.METAL).noOcclusion().pushReaction(PushReaction.IMMOVEABLE);
    }
}
