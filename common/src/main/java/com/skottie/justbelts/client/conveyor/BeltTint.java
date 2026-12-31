package com.skottie.justbelts.client.conveyor;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.function.BiConsumer;

import org.jspecify.annotations.Nullable;

import com.skottie.justbelts.conveyor.BeltTier;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.CargoLiftBlock;
import com.skottie.justbelts.registry.ModBlocks;

import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * Tints for belt rails and entrance blocks. Tint index 0 is the dim color of the belt tier. Entrance blocks use one
 * index per side ({@link Direction#get2DDataValue}) with the color of the belt linked there. The light of a lift's shaft
 * uses index 4 with the color of its speed. Break particles use index 0 and stay untinted.
 */
public final class BeltTint {
    private static final int UNTINTED = 0xFFFFFFFF;

    private BeltTint() {
    }

    public static void register(BiConsumer<List<BlockTintSource>, Block[]> register) {
        register.accept(List.of(source(BeltTier.SIMPLE.dim(), null)), new Block[] {ModBlocks.SIMPLE_BELT.get()});
        register.accept(List.of(source(BeltTier.SWIFT.dim(), null)), new Block[] {ModBlocks.SWIFT_BELT.get()});
        register.accept(List.of(source(BeltTier.RAPID.dim(), null)), new Block[] {ModBlocks.RAPID_BELT.get()});
        register.accept(List.of(source(BeltTier.LIGHTSPEED.dim(), null)), new Block[] {ModBlocks.LIGHTSPEED_BELT.get()});
        List<BlockTintSource> sides = new ArrayList<>();
        for (int side = 0; side < 4; side++) {
            sides.add(source(BeltTier.SIMPLE.dim(), Direction.from2DDataValue(side)));
        }
        register.accept(sides, new Block[] {ModBlocks.CARGO_JUNCTION.get(), ModBlocks.CARGO_VOID.get(), ModBlocks.CARGO_WAREHOUSE.get()});
        List<BlockTintSource> lift = new ArrayList<>(sides);
        lift.add(new BlockTintSource() {
            @Override
            public int color(BlockState state) {
                BeltTier tier = state.getValue(CargoLiftBlock.LINK).tier();
                return tier == null ? UNTINTED : tier.dim();
            }

            @Override
            public Set<Property<?>> relevantProperties() {
                return Set.of(CargoLiftBlock.LINK);
            }
        });
        register.accept(lift, new Block[] {ModBlocks.CARGO_LIFT.get()});
    }

    /** Color of the belt at {@code side}, or {@code dim} if there is none. */
    private static BlockTintSource source(int dim, @Nullable Direction side) {
        return new BlockTintSource() {
            @Override
            public int color(BlockState state) {
                return dim;
            }

            @Override
            public int colorInWorld(BlockState state, BlockAndTintGetter level, BlockPos pos) {
                if (side == null) {
                    return dim;
                }
                return level.getBlockState(pos.relative(side)).getBlock() instanceof BeltBlock belt ? belt.tier().dim() : dim;
            }

            @Override
            public int colorAsTerrainParticle(BlockState state, BlockAndTintGetter level, BlockPos pos) {
                return UNTINTED;
            }
        };
    }
}
