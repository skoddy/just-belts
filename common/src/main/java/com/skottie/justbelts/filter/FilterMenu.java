package com.skottie.justbelts.filter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;

import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.platform.Platform;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuConstructor;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

/**
 * Base menu for blocks with filters. The filters are not menu slots. The client gets them when the menu opens ({@link
 * Opening}) and after each change ({@link FilterShownPayload}), and sends clicks as {@link FilterSlotPayload}.
 * Subclasses read and write the actual storage.
 */
public abstract class FilterMenu extends AbstractContainerMenu {
    private static final int INVENTORY_X = 8;
    private static final int INVENTORY_Y = 146;
    private static final double REACH = 4.0;

    protected final BlockPos pos;
    private final ItemFilter[] shown;

    /** Calls {@link #stored} from the constructor, so subclasses can only use {@link #pos} there. */
    protected FilterMenu(MenuType<?> type, int containerId, Inventory inventory, BlockPos pos, int filters) {
        super(type, containerId);
        this.pos = pos;
        shown = new ItemFilter[filters];
        Arrays.fill(shown, ItemFilter.NONE);
        addStandardInventorySlots(inventory, INVENTORY_X, INVENTORY_Y);
        if (inventory.player.level() instanceof ServerLevel level) {
            for (int slot = 0; slot < filters; slot++) {
                shown[slot] = stored(level, slot);
            }
        }
    }

    /** Payload of the open packet. */
    public record Opening(BlockPos pos, List<ItemFilter> filters) {
        public Opening {
            filters = List.copyOf(filters);
        }

        /** The number of filters is fixed per menu type and not sent. */
        public static StreamCodec<RegistryFriendlyByteBuf, Opening> codec(int count) {
            return StreamCodec.of((buffer, opening) -> {
                if (opening.filters().size() != count) {
                    throw new IllegalArgumentException("A menu with " + count + " filters opened with " + opening.filters().size());
                }
                buffer.writeBlockPos(opening.pos());
                opening.filters().forEach(filter -> ItemFilter.STREAM_CODEC.encode(buffer, filter));
            }, buffer -> {
                BlockPos pos = buffer.readBlockPos();
                List<ItemFilter> filters = new ArrayList<>(count);
                for (int slot = 0; slot < count; slot++) {
                    filters.add(ItemFilter.STREAM_CODEC.decode(buffer));
                }
                return new Opening(pos, filters);
            });
        }
    }

    protected static void openWithFilters(ServerPlayer player, Component title, StreamCodec<RegistryFriendlyByteBuf, Opening> opening,
            BlockPos pos, MenuConstructor constructor, ItemFilter... filters) {
        Platform.INSTANCE.openMenu(player, new SimpleMenuProvider(constructor, title), opening, new Opening(pos, List.of(filters)));
    }

    /** Client side. */
    protected void showOpening(Opening opening) {
        for (int slot = 0; slot < shown.length; slot++) {
            shown[slot] = opening.filters().get(slot);
        }
    }

    public BlockPos pos() {
        return pos;
    }

    /** 1, 4 for junctions. */
    public int filters() {
        return shown.length;
    }

    /** Filters on display, in the order in which shift-clicks fill them. */
    public List<Integer> filling() {
        return IntStream.range(0, shown.length).boxed().toList();
    }

    /** Filter that a shift-click adds {@code key} to, -1 if one already has it or all are full. */
    public int fillsNext(ItemKey key) {
        for (int filter : filling()) {
            if (shown[filter].matches(key)) {
                return -1;
            }
            if (shown[filter].firstFree() >= 0) {
                return filter;
            }
        }
        return -1;
    }

    /** {@link ItemFilter#NONE} if not set. */
    public ItemFilter shown(int slot) {
        return shown[slot];
    }

    /** Only updates the display. */
    public void show(int slot, ItemFilter filter) {
        shown[slot] = filter;
    }

    /** Server side. Current filter from the block's storage. */
    public abstract ItemFilter stored(ServerLevel level, int slot);

    protected abstract void setStored(ServerLevel level, int slot, ItemFilter filter);

    /** Whether this menu can stay open for {@code block}. */
    protected abstract boolean isOwn(Block block);

    /** Server side. Returns false for a filter that does not exist or is not on display. */
    public boolean setFilter(Player player, int slot, ItemFilter filter) {
        if (!filling().contains(slot) || !(player.level() instanceof ServerLevel level)) {
            return false;
        }
        shown[slot] = filter;
        setStored(level, slot, filter);
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slotIndex) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return isOwn(player.level().getBlockState(pos).getBlock()) && player.isWithinBlockInteractionRange(pos, REACH);
    }
}
