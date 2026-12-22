package com.skottie.justbelts.conveyor;

import java.util.Map;

import com.skottie.justbelts.filter.FilterMenu;
import com.skottie.justbelts.filter.ItemFilter;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.linecore.BeltGraph;
import com.skottie.justbelts.registry.ModMenuTypes;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;

/**
 * Menu for the three output filters of a {@link FilterSplitterBlock}. The filters are stored in the belt graph as ids
 * of the {@link com.skottie.justbelts.manager.FilterPalette}. Items matching a filter only use those outputs,
 * everything else goes to the outputs without one.
 */
public class FilterSplitterMenu extends FilterMenu {
    public static final int OUTPUTS = 3;
    /** Payload of the open packet. */
    public static final StreamCodec<RegistryFriendlyByteBuf, Opening> OPENING = Opening.codec(OUTPUTS);

    /** Client side. */
    public FilterSplitterMenu(int containerId, Inventory inventory, Opening opening) {
        this(containerId, inventory, opening.pos());
        showOpening(opening);
    }

    public static void open(ServerPlayer player, BlockPos pos, Component title) {
        ItemFilter[] filters = filters(player.level(), pos);
        openWithFilters(player, title, OPENING, pos, (id, inventory, opener) -> new FilterSplitterMenu(id, inventory, pos), filters);
    }

    /** {@link ItemFilter#NONE} for outputs without a filter. */
    private static ItemFilter[] filters(ServerLevel level, BlockPos pos) {
        BeltManager manager = BeltManager.get(level);
        Map<Long, Integer> ids = BeltStore.of(manager).graph().filters(pos.asLong());
        ItemFilter[] filters = new ItemFilter[OUTPUTS];
        for (int output = 0; output < OUTPUTS; output++) {
            Integer id = ids.get(output(level, pos, output));
            filters[output] = id == null ? ItemFilter.NONE : manager.filters().filter(id);
        }
        return filters;
    }

    public FilterSplitterMenu(int containerId, Inventory inventory, BlockPos pos) {
        super(ModMenuTypes.FILTER_SPLITTER.get(), containerId, inventory, pos, OUTPUTS);
    }

    /** Position of an output: 0 left, 1 front, 2 right. */
    private static long output(Level level, BlockPos pos, int output) {
        Direction facing = level.getBlockState(pos).getValue(SplitterBlock.FACING);
        Direction side = output == 0 ? facing.getCounterClockWise() : output == 1 ? facing : facing.getClockWise();
        return pos.relative(side).asLong();
    }

    @Override
    public ItemFilter stored(ServerLevel level, int slot) {
        return filters(level, pos)[slot];
    }

    @Override
    protected void setStored(ServerLevel level, int output, ItemFilter shown) {
        BeltManager manager = BeltManager.get(level);
        BeltGraph graph = BeltStore.of(manager).graph();
        int filter = manager.filters().idOf(shown);
        // empty filter: this output takes everything else
        if (!manager.filters().works(filter)) {
            graph.clearFilter(pos.asLong(), output(level, pos, output));
        } else {
            graph.setFilter(pos.asLong(), output(level, pos, output), filter);
        }
        manager.setDirty();
        SplitterFiltersPayload.sendChanged(level, manager, pos);
    }

    @Override
    protected boolean isOwn(Block block) {
        return block instanceof FilterSplitterBlock;
    }
}
