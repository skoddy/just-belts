package com.skottie.justbelts.dev.creative;

import org.jspecify.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.neoforged.neoforge.transfer.item.ItemResource;

/** Stores the item of a {@link CreativeItemSourceBlock}. Does not tick. */
public class CreativeItemSourceBlockEntity extends BlockEntity {
    private static final String ITEM = "item";

    private @Nullable ItemResource item;

    public CreativeItemSourceBlockEntity(BlockPos pos, BlockState state) {
        super(CreativeBlocks.SOURCE_ENTITY.get(), pos, state);
    }

    /** Null if not set. */
    public @Nullable ItemResource item() {
        return item;
    }

    /** Null or empty clears it. */
    public void setItem(@Nullable ItemResource item) {
        this.item = item == null || item.isEmpty() ? null : item;
        setChanged();
        invalidateCapabilities();
    }

    @Override
    protected void loadAdditional(ValueInput input) {
        super.loadAdditional(input);
        item = input.read(ITEM, ItemResource.CODEC).filter(resource -> !resource.isEmpty()).orElse(null);
    }

    @Override
    protected void saveAdditional(ValueOutput output) {
        super.saveAdditional(output);
        output.storeNullable(ITEM, ItemResource.CODEC, item);
    }
}
