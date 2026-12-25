package com.skottie.justbelts.dev.creative;

import org.jspecify.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;

/** Stores the item or fluid of a {@link CreativeItemSourceBlock}. Does not tick. */
public class CreativeItemSourceBlockEntity extends BlockEntity {
    private static final String ITEM = "item";
    private static final String FLUID = "fluid";

    private @Nullable ItemResource item;
    private @Nullable FluidResource fluid;

    public CreativeItemSourceBlockEntity(BlockPos pos, BlockState state) {
        super(CreativeBlocks.SOURCE_ENTITY.get(), pos, state);
    }

    /** Null if not set. */
    public @Nullable ItemResource item() {
        return item;
    }

    /** Null if not set. */
    public @Nullable FluidResource fluid() {
        return fluid;
    }

    /** Null or empty clears it. */
    public void setItem(@Nullable ItemResource item) {
        set(item == null || item.isEmpty() ? null : item, null);
    }

    public void setFluid(FluidResource fluid) {
        set(null, fluid);
    }

    private void set(@Nullable ItemResource item, @Nullable FluidResource fluid) {
        this.item = item;
        this.fluid = fluid;
        setChanged();
        invalidateCapabilities();
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        item = input.read(ITEM, ItemResource.CODEC).filter(resource -> !resource.isEmpty()).orElse(null);
        fluid = input.read(FLUID, FluidResource.CODEC).orElse(null);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.storeNullable(ITEM, ItemResource.CODEC, item);
        output.storeNullable(FLUID, FluidResource.CODEC, fluid);
    }
}
