package com.skottie.justbelts.warehouse;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.jspecify.annotations.Nullable;

import com.skottie.justbelts.common.MenuNumbersPayload;
import com.skottie.justbelts.conveyor.WarehouseStore;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.platform.Platform;
import com.skottie.justbelts.registry.ModBlocks;
import com.skottie.justbelts.registry.ModMenuTypes;
import com.skottie.linecore.Stock;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * What a cargo warehouse holds, in pages. A click takes a stack out. The slots only show the items, their counts
 * follow as numbers ({@link MenuNumbersPayload}).
 */
public class WarehouseMenu extends AbstractContainerMenu implements MenuNumbersPayload.Shows {
    public static final StreamCodec<RegistryFriendlyByteBuf, BlockPos> OPENING = BlockPos.STREAM_CODEC.cast();
    public static final int COLUMNS = 9;
    public static final int ROWS = 6;
    public static final int SHOWN = COLUMNS * ROWS;
    public static final int BACK = 0;
    public static final int NEXT = 1;
    private static final int LEFT = 8;
    private static final int TOP = 18;
    private static final int INVENTORY_TOP = 140;
    private static final int SLOT = 18;
    private static final double REACH = 4.0;
    /** Page, pages and stacks in use come before the counts. */
    private static final int FIRST_COUNT = 3;

    private final BlockPos pos;
    private final Player owner;
    private final SimpleContainer display = new SimpleContainer(SHOWN);
    /** Server side: item ids in the order of display. It stays while the menu is open, so a click never hits another item than the one seen. */
    private final List<Integer> items = new ArrayList<>();
    private final Set<Integer> listed = new HashSet<>();
    private final MenuNumbersPayload.Sent sent = new MenuNumbersPayload.Sent();
    private long[] numbers = new long[FIRST_COUNT + SHOWN];

    public WarehouseMenu(int containerId, Inventory inventory, BlockPos pos) {
        super(ModMenuTypes.CARGO_WAREHOUSE.get(), containerId);
        this.pos = pos;
        owner = inventory.player;
        for (int slot = 0; slot < SHOWN; slot++) {
            addSlot(new Slot(display, slot, LEFT + slot % COLUMNS * SLOT, TOP + slot / COLUMNS * SLOT, Slot.Section.CONTAINER) {
                @Override
                public boolean mayPlace(ItemStack stack) {
                    return false;
                }

                @Override
                public boolean mayPickup(Player player) {
                    return false;
                }
            });
        }
        addStandardInventorySlots(inventory, LEFT, INVENTORY_TOP);
        look();
    }

    public static void open(ServerPlayer player, BlockPos pos, Component title) {
        Platform.INSTANCE.openMenu(player, new SimpleMenuProvider((id, inventory, opener) -> new WarehouseMenu(id, inventory, pos), title), OPENING, pos);
    }

    /** Reads what the warehouse holds now. */
    private void look() {
        if (!(owner.level() instanceof ServerLevel level)) {
            return;
        }
        BeltManager manager = BeltManager.get(level);
        Stock.@Nullable Warehouse warehouse = WarehouseStore.of(manager).warehouse(pos);
        if (warehouse == null) {
            return;
        }
        List<Integer> added = warehouse.content().keySet().stream().filter(listed::add)
                .sorted(Comparator.<Integer>comparingInt(id -> BuiltInRegistries.ITEM.getId(manager.items().key(id).item())).thenComparingInt(id -> id)).toList();
        items.addAll(added);
        int pages = Math.max(1, (items.size() + SHOWN - 1) / SHOWN);
        long[] now = new long[FIRST_COUNT + SHOWN];
        now[0] = Math.min(numbers[0], pages - 1);
        now[1] = pages;
        now[2] = warehouse.shown();
        for (int slot = 0; slot < SHOWN; slot++) {
            int index = (int) now[0] * SHOWN + slot;
            long count = index < items.size() ? warehouse.has(items.get(index)) : 0;
            now[FIRST_COUNT + slot] = count;
            ItemKey key = count > 0 ? manager.items().key(items.get(index)) : ItemKey.EMPTY;
            if (!ItemKey.of(display.getItem(slot)).equals(key)) {
                display.setItem(slot, key.toStack(1));
            }
        }
        numbers = now;
    }

    @Override
    public void broadcastChanges() {
        look();
        super.broadcastChanges();
        if (owner instanceof ServerPlayer player) {
            sent.send(player, containerId, numbers);
        }
    }

    @Override
    public void showNumbers(long[] shown) {
        if (shown.length == numbers.length) {
            numbers = shown;
        }
    }

    /** From 0. */
    public int page() {
        return (int) numbers[0];
    }

    public int pages() {
        return (int) numbers[1];
    }

    /** In stacks. */
    public long used() {
        return numbers[2];
    }

    /** Of the item in a slot of the display. */
    public long count(int slot) {
        return numbers[FIRST_COUNT + slot];
    }

    @Override
    public boolean clickMenuButton(Player player, int buttonId) {
        long wanted = buttonId == BACK ? numbers[0] - 1 : buttonId == NEXT ? numbers[0] + 1 : -1;
        if (wanted < 0 || wanted >= numbers[1]) {
            return false;
        }
        if (player.level() instanceof ServerLevel) {
            numbers[0] = wanted;
            look();
        }
        return true;
    }

    /** A click on the display takes a stack out, into the hand or with Shift into the inventory. The server does it and sends the result. */
    @Override
    public void clicked(int slot, int button, ContainerInput input, Player player) {
        if (slot < 0 || slot >= SHOWN) {
            super.clicked(slot, button, input, player);
            return;
        }
        int index = page() * SHOWN + slot;
        if (!(player.level() instanceof ServerLevel level) || index >= items.size() || input != ContainerInput.PICKUP && input != ContainerInput.QUICK_MOVE
                || input == ContainerInput.PICKUP && !getCarried().isEmpty()) {
            return;
        }
        WarehouseStore store = WarehouseStore.in(level);
        int item = items.get(index);
        ItemStack taken = store.takeOut(pos, item, BeltManager.get(level).items().key(item).maxStackSize());
        if (input == ContainerInput.PICKUP) {
            setCarried(taken);
        } else {
            moveItemStackTo(taken, SHOWN, slots.size(), true);
            store.putBack(pos, item, taken.getCount());
        }
        look();
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack carried, Slot target) {
        return target.index >= SHOWN && super.canTakeItemForPickAll(carried, target);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int slot) {
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        return player.level().getBlockState(pos).is(ModBlocks.CARGO_WAREHOUSE.get()) && player.isWithinBlockInteractionRange(pos, REACH);
    }
}
