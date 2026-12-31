package com.skottie.justbelts.client.filter;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.stream.IntStream;

import org.jspecify.annotations.Nullable;

import com.mojang.blaze3d.platform.InputConstants;
import com.skottie.justbelts.client.platform.ClientPlatform;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.platform.TankContent;
import com.skottie.justbelts.port.AmountStep;
import com.skottie.justbelts.port.CargoPortMenu;
import com.skottie.justbelts.port.OrderSlotPayload;
import com.skottie.justbelts.port.PortStore;
import com.skottie.linecore.Supply;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Cargo port screen: the store with the face to use. Output ports also have a filter, the stack size, the look of their packages and the inventory. Whether a
 * port is input or output depends on its belt.
 * <p>Input ports have a switch for On Demand. While it is on they have slots for what they order: a click with an item sets it, one
 * without selects the slot, a right-click clears it. The amount and the side of the store belong to the selected slot.
 */
public class CargoPortScreen extends FilterWindowScreen<CargoPortMenu> {
    private static final int FILTER_X = 129;
    private static final int FILTER_Y = PICTURE_Y + PICTURE_HEIGHT / 2 - SLOT;
    private static final List<Row> ROWS = List.of(new Row(0, FILTER_X, FILTER_Y));
    /** Width of the store's part of the picture beside the filter. */
    private static final int BESIDE_FILTER = FILTER_X - PICTURE_X;
    private static final int MODE_WIDTH = 56;
    private static final int PARCEL_X = CONTROLS_X + MODE_WIDTH + 2;
    private static final StackSizeControl STACK = new StackSizeControl(WIDTH - CONTROLS_X - StackSizeControl.WIDTH, CONTROLS_Y);
    private static final int STORE_NAME = 0xFFE4E4E4;

    private static final int SWITCH_WIDTH = 80;
    private static final StackSizeControl AMOUNT = new StackSizeControl(WIDTH - CONTROLS_X - StackSizeControl.WIDTH, CONTROLS_Y);
    private static final int ORDERS_Y = 33;
    /** Below the order slots. */
    private static final int TOOLS_Y = 71;
    private static final int PASTE_X = FILTER_X + CONTROLS_HEIGHT;
    private static final int FIRST_X = FILTER_X - CONTROLS_HEIGHT;
    /** Below the filter of an output. */
    private static final int STORE_X = FILTER_X + SLOT - CONTROLS_HEIGHT / 2;
    private static final int STORE_Y = FILTER_Y + 2 * SLOT + 2;
    private static final int STATE_HEIGHT = 12;
    private static final int GREEN = 0xFF6CD46C;
    private static final int RED = 0xFFF05A5A;
    private static final int STATE_BACK = 0xC0101214;
    private static final int SELECTED = 0xFFFFFFFF;
    private static final int LAMP = 4;

    /** What the last click on copy took, for the next ports. */
    private static @Nullable Copy copied;

    /** @param registries of the world it comes from, its items cannot go to another one */
    private record Copy(RegistryAccess registries, boolean first, List<ItemStack> items, List<Integer> amounts, List<Integer> sides) {
    }

    private int selected;

    private final StoreView view = new StoreView();

    public CargoPortScreen(CargoPortMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, TALL);
    }

    @Override
    protected List<Row> rows() {
        return menu.input() ? List.of() : ROWS;
    }

    /** Selects a face, or clears the selection if it is already selected. */
    private void clickFace(int face) {
        StoreView.Scene scene = scene();
        int order = selected();
        if (scene == null || !scene.chooseable(face)) {
            return;
        }
        if (order >= 0) {
            menuButton(CargoPortMenu.orderSideButton(order, face));
        } else {
            menuButton(CargoPortMenu.accessButton(face == menu.access() ? PortStore.NO_ACCESS : face));
        }
    }

    /** The item's name, because some mods fill in parts of it only there, like the wood of Sophisticated Storage's chests. */
    private static Component storeName(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        ItemStack stack = state.getCloneItemStack(level, pos, false);
        return stack.isEmpty() ? state.getBlock().getName() : stack.getHoverName();
    }

    private void resetView() {
        Direction gate = menu.gate();
        if (gate != null) {
            view.reset(gate);
        }
    }

    private StoreView.@Nullable Scene scene() {
        Direction gate = menu.gate();
        int order = selected();
        return gate == null ? null : new StoreView.Scene(gate, order < 0 ? menu.access() : menu.orderSide(order), menu.wanted(),
                face -> menu.opens(face) && !menu.taken(face), menu::beside);
    }

    // ---- on demand ---------------------------------------------------------------------------------------------------

    /** The order slot whose amount and side are shown, -1 if nothing is ordered. */
    private int selected() {
        if (!menu.onDemand()) {
            return -1;
        }
        for (int next = 0; next < CargoPortMenu.ORDERS; next++) {
            int slot = (selected + next) % CargoPortMenu.ORDERS;
            if (!menu.order(slot).isEmpty()) {
                return slot;
            }
        }
        return -1;
    }

    private int orderX(int slot) {
        return leftPos + FILTER_X + slot % 2 * SLOT;
    }

    private int orderY(int slot) {
        return topPos + ORDERS_Y + slot / 2 * SLOT;
    }

    /** -1 if there is none. */
    private int orderAt(double mouseX, double mouseY) {
        for (int slot = 0; menu.onDemand() && slot < CargoPortMenu.ORDERS; slot++) {
            if (in(mouseX, mouseY, orderX(slot), orderY(slot), SLOT, SLOT)) {
                return slot;
            }
        }
        return -1;
    }

    private void order(int slot, ItemStack item) {
        ClientPlatform.INSTANCE.sendToServer(new OrderSlotPayload(menu.containerId, slot, item.copyWithCount(item.isEmpty() ? 0 : 1)));
    }

    private boolean clickOrders(MouseButtonEvent event) {
        boolean right = event.button() == InputConstants.MOUSE_BUTTON_RIGHT;
        int slot = orderAt(event.x(), event.y());
        if (slot >= 0) {
            selected = slot;
            if (right || !menu.getCarried().isEmpty()) {
                order(slot, right && menu.getCarried().isEmpty() ? ItemStack.EMPTY : menu.getCarried());
            }
            return true;
        }
        if (overControl(event.x(), event.y(), CONTROLS_X, CONTROLS_Y, SWITCH_WIDTH)) {
            if (menu.switchable()) {
                menuButton(menu.onDemand() ? CargoPortMenu.OFF : CargoPortMenu.ON);
            }
            return true;
        }
        if (canPaste() && overControl(event.x(), event.y(), PASTE_X, TOOLS_Y, CONTROLS_HEIGHT)) {
            paste();
            return true;
        }
        if (!menu.onDemand()) {
            return false;
        }
        if (overControl(event.x(), event.y(), FIRST_X, TOOLS_Y, CONTROLS_HEIGHT)) {
            menuButton(menu.first() ? CargoPortMenu.NOT_FIRST : CargoPortMenu.FIRST);
            return true;
        }
        if (overControl(event.x(), event.y(), FILTER_X, TOOLS_Y, CONTROLS_HEIGHT)) {
            copy();
            return true;
        }
        int order = selected();
        if (order < 0 || !AMOUNT.over(leftPos, topPos, event.x(), event.y())) {
            return false;
        }
        AmountStep step = AMOUNT.click(leftPos, topPos, event);
        if (step != null) {
            menuButton(CargoPortMenu.orderStepButton(order, step));
        } else if (AMOUNT.overValue(leftPos, topPos, event.x(), event.y())) {
            menuButton(CargoPortMenu.orderAmountButton(order, menu.orderSuggested(order)));
        }
        return true;
    }

    private void copy() {
        List<Integer> slots = IntStream.range(0, CargoPortMenu.ORDERS).boxed().toList();
        copied = new Copy(minecraft.player.registryAccess(), menu.first(), slots.stream().map(slot -> menu.order(slot).copy()).toList(), slots.stream().map(menu::orderAmount).toList(),
                slots.stream().map(menu::orderSide).toList());
    }

    /** It switches On Demand on, so it needs a warehouse too. */
    private boolean canPaste() {
        return menu.switchable() && copied != null && copied.registries() == minecraft.player.registryAccess();
    }

    /** A side that this store does not have or that another port uses stays as the port suggests it. */
    private void paste() {
        if (!menu.onDemand()) {
            menuButton(CargoPortMenu.ON);
        }
        menuButton(copied.first() ? CargoPortMenu.FIRST : CargoPortMenu.NOT_FIRST);
        for (int slot = 0; slot < CargoPortMenu.ORDERS; slot++) {
            order(slot, copied.items().get(slot));
            if (!copied.items().get(slot).isEmpty()) {
                menuButton(CargoPortMenu.orderSideButton(slot, copied.sides().get(slot)));
                menuButton(CargoPortMenu.orderAmountButton(slot, copied.amounts().get(slot)));
            }
        }
    }

    private boolean overControl(double mouseX, double mouseY, int x, int y, int width) {
        return in(mouseX, mouseY, leftPos + x, topPos + y, width, CONTROLS_HEIGHT);
    }

    @Override
    protected void putFree(ItemStack stack, boolean left) {
        if (!menu.input()) {
            super.putFree(stack, left);
        } else if (menu.onDemand()) {
            order(-1, stack);
        }
    }

    @Override
    public void put(int filter, int slot, ItemKey key) {
        if (!menu.input()) {
            super.put(filter, slot, key);
        } else if (key.tank() == null) {
            order(slot, key.toStack(1));
        }
    }

    @Override
    public List<Rect2i> dropAreas() {
        if (!menu.input()) {
            return super.dropAreas();
        }
        return !menu.onDemand() ? List.of() : IntStream.range(0, CargoPortMenu.ORDERS).mapToObj(slot -> new Rect2i(orderX(slot), orderY(slot), SLOT, SLOT)).toList();
    }

    @Override
    public Place dropPlace(int area) {
        return menu.input() ? new Place(0, area) : super.dropPlace(area);
    }

    /** Whether the item of a slot comes. Empty without a warehouse, which the picture says. */
    private static List<Component> state(Supply.Link link) {
        if (link == Supply.Link.NO_WAREHOUSE) {
            return List.of();
        }
        Component state = FilterTexts.text("order.state." + link.name().toLowerCase(Locale.ROOT)).withColor(color(link));
        return link == Supply.Link.FILTER ? List.of(state, FilterTexts.text("order.state.filter.hint").withStyle(ChatFormatting.GRAY)) : List.of(state);
    }

    /** Of a slot's lamp. */
    private static int color(Supply.Link link) {
        return switch (link) {
            case CONNECTED -> GREEN;
            case NOT_IN_STOCK -> 0xFFF0D050;
            case FILTER -> 0xFFF09848;
            case NO_WAREHOUSE -> 0xFF303030;
        };
    }

    /** Whether the port has a warehouse, at the bottom of the picture. */
    private void extractState(GuiGraphicsExtractor graphics) {
        if (!menu.onDemand()) {
            return;
        }
        int left = leftPos + PICTURE_X;
        int bottom = topPos + PICTURE_Y + PICTURE_HEIGHT;
        graphics.fill(left, bottom - STATE_HEIGHT, left + PICTURE_WIDTH, bottom, STATE_BACK);
        graphics.text(font, FilterTexts.text(menu.connected() ? "order.connected" : "order.not_connected"), left + 3, bottom - STATE_HEIGHT + 2,
                menu.connected() ? GREEN : RED, false);
    }

    private void extractOrders(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        Component label = FilterTexts.text(menu.onDemand() ? "order.on" : "order.off");
        if (menu.switchable()) {
            VanillaButton.extract(graphics, font, leftPos + CONTROLS_X, topPos + CONTROLS_Y, SWITCH_WIDTH, CONTROLS_HEIGHT, label, mouseX, mouseY);
        } else {
            VanillaButton.grayed(graphics, font, leftPos + CONTROLS_X, topPos + CONTROLS_Y, SWITCH_WIDTH, CONTROLS_HEIGHT, label);
            if (overControl(mouseX, mouseY, CONTROLS_X, CONTROLS_Y, SWITCH_WIDTH)) {
                graphics.setTooltipForNextFrame(font, List.of(FilterTexts.text("order.not_connected")), Optional.empty(), mouseX, mouseY);
            }
        }
        if (!menu.onDemand()) {
            if (canPaste()) {
                extractPaste(graphics, mouseX, mouseY);
                if (overControl(mouseX, mouseY, PASTE_X, TOOLS_Y, CONTROLS_HEIGHT)) {
                    graphics.setTooltipForNextFrame(font, List.of(FilterTexts.text("order.paste")), Optional.empty(), mouseX, mouseY);
                }
            }
            return;
        }
        int order = selected();
        for (int slot = 0; slot < CargoPortMenu.ORDERS; slot++) {
            int x = orderX(slot);
            int y = orderY(slot);
            if (!menu.order(slot).isEmpty()) {
                ItemCounts.extract(graphics, font, x + 1, y + 1, menu.orderAmount(slot));
                graphics.fill(x + 1, y + 1, x + 1 + LAMP, y + 1 + LAMP, 0xFF101010);
                graphics.fill(x + 1, y + 1, x + LAMP, y + LAMP, color(menu.orderLink(slot)));
            }
            if (slot == order) {
                graphics.outline(x, y, SLOT, SLOT, SELECTED);
            }
        }
        VanillaButton.toggle(graphics, leftPos + FIRST_X, topPos + TOOLS_Y, CONTROLS_HEIGHT, CONTROLS_HEIGHT, PixelIcons.PRIORITY, menu.first(), mouseX, mouseY);
        VanillaButton.toggle(graphics, leftPos + FILTER_X, topPos + TOOLS_Y, CONTROLS_HEIGHT, CONTROLS_HEIGHT, PixelIcons.COPY, false, mouseX, mouseY);
        extractPaste(graphics, mouseX, mouseY);
        if (order >= 0) {
            AMOUNT.extract(graphics, font, leftPos, topPos, mouseX, mouseY, menu.orderAmount(order));
        }
        List<Component> tooltip = orderTooltip(order, mouseX, mouseY);
        if (!tooltip.isEmpty() && menu.getCarried().isEmpty()) {
            graphics.setTooltipForNextFrame(font, tooltip, Optional.empty(), mouseX, mouseY);
        }
    }

    private void extractPaste(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        if (canPaste()) {
            VanillaButton.toggle(graphics, leftPos + PASTE_X, topPos + TOOLS_Y, CONTROLS_HEIGHT, CONTROLS_HEIGHT, PixelIcons.PASTE, false, mouseX, mouseY);
        } else {
            VanillaButton.grayed(graphics, leftPos + PASTE_X, topPos + TOOLS_Y, CONTROLS_HEIGHT, CONTROLS_HEIGHT, PixelIcons.PASTE);
        }
    }

    private List<Component> orderTooltip(int order, int mouseX, int mouseY) {
        if (overControl(mouseX, mouseY, FIRST_X, TOOLS_Y, CONTROLS_HEIGHT)) {
            return List.of(FilterTexts.text("order.first"));
        }
        if (overControl(mouseX, mouseY, FILTER_X, TOOLS_Y, CONTROLS_HEIGHT)) {
            return List.of(FilterTexts.text("order.copy"));
        }
        if (canPaste() && overControl(mouseX, mouseY, PASTE_X, TOOLS_Y, CONTROLS_HEIGHT)) {
            return List.of(FilterTexts.text("order.paste"));
        }
        if (order >= 0 && AMOUNT.over(leftPos, topPos, mouseX, mouseY)) {
            return List.of(FilterTexts.text("order.amount"), FilterTexts.text("order.suggested", menu.orderSuggested(order)));
        }
        return List.of();
    }

    @Override
    protected List<Component> getTooltipFromContainerItem(ItemStack stack) {
        List<Component> lines = new ArrayList<>(super.getTooltipFromContainerItem(stack));
        int slot = hoveredSlot == null ? -1 : menu.orderAt(hoveredSlot);
        if (slot >= 0) {
            lines.addAll(1, state(menu.orderLink(slot)));
        }
        return lines;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (doubleClick && view.over(event.x(), event.y(), leftPos, topPos) && placeAt(event.x(), event.y()) == null
                && view.hit(event.x(), event.y()).face() < 0) {
            resetView();
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        return view.drag(dx, dy) || super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (view.pressed()) {
            if (view.release()) {
                int face = view.hit(event.x(), event.y()).face();
                if (face >= 0) {
                    clickFace(face);
                }
            }
            return true;
        }
        return super.mouseReleased(event);
    }

    private void setExact(boolean exactly) {
        if (exactly != menu.exact()) {
            menuButton(exactly ? CargoPortMenu.EXACTLY : CargoPortMenu.UP_TO);
        }
    }

    private boolean overMode(double mouseX, double mouseY) {
        return in(mouseX, mouseY, leftPos + CONTROLS_X, topPos + CONTROLS_Y, MODE_WIDTH, CONTROLS_HEIGHT);
    }

    private boolean overParcel(double mouseX, double mouseY) {
        return in(mouseX, mouseY, leftPos + PARCEL_X, topPos + CONTROLS_Y, CONTROLS_HEIGHT, CONTROLS_HEIGHT);
    }

    private boolean overStore(double mouseX, double mouseY) {
        return overControl(mouseX, mouseY, STORE_X, STORE_Y, CONTROLS_HEIGHT);
    }

    @Override
    protected boolean clickPanel(MouseButtonEvent event) {
        if (menu.input() && clickOrders(event)) {
            return true;
        }
        if (!menu.input() && overStore(event.x(), event.y())) {
            menuButton(menu.toWarehouse() ? CargoPortMenu.TO_ANYWHERE : CargoPortMenu.TO_WAREHOUSE);
            return true;
        }
        if (view.over(event.x(), event.y(), leftPos, topPos)) {
            view.press();
            return true;
        }
        if (menu.input()) {
            return false;
        }
        if (overParcel(event.x(), event.y())) {
            menuButton(menu.wraps() ? CargoPortMenu.PLAIN : CargoPortMenu.WRAPPED);
            return true;
        }
        if (menu.toWarehouse()) {
            return false;
        }
        if (overMode(event.x(), event.y())) {
            setExact(!menu.exact());
            return true;
        }
        AmountStep step = STACK.click(leftPos, topPos, event);
        if (step != null) {
            menuButton(CargoPortMenu.takeButton(step));
        }
        return step != null;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        int order = menu.input() ? selected() : -1;
        // both stand at the same place
        AmountStep step = order >= 0 || !menu.input() && !menu.toWarehouse() ? STACK.scroll(leftPos, topPos, x, y, scrollY) : null;
        if (step != null) {
            menuButton(order >= 0 ? CargoPortMenu.orderStepButton(order, step) : CargoPortMenu.takeButton(step));
            return true;
        }
        return super.mouseScrolled(x, y, scrollX, scrollY);
    }

    @Override
    protected void extractPicture(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        StoreView.Scene scene = scene();
        if (scene == null) {
            return;
        }
        BlockPos storePos = menu.pos().relative(scene.gate().getOpposite());
        Component store = storeName(minecraft.level, storePos);
        view.extract(graphics, font, leftPos, topPos, menu.input() && !menu.onDemand() ? PICTURE_WIDTH : BESIDE_FILTER, scene, storePos, mouseX, mouseY);
        graphics.text(font, store, leftPos + PICTURE_X + 4, topPos + PICTURE_Y + 4, STORE_NAME, false);
        extractState(graphics);
    }

    @Override
    protected void extractExtras(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        if (menu.input()) {
            extractOrders(graphics, mouseX, mouseY);
            return;
        }
        VanillaButton.toggle(graphics, leftPos + PARCEL_X, topPos + CONTROLS_Y, CONTROLS_HEIGHT, CONTROLS_HEIGHT, PixelIcons.PARCEL, menu.wraps(), mouseX, mouseY);
        VanillaButton.toggle(graphics, leftPos + STORE_X, topPos + STORE_Y, CONTROLS_HEIGHT, CONTROLS_HEIGHT, PixelIcons.INTO_BOX, menu.toWarehouse(), mouseX, mouseY);
        // whole stacks go to a warehouse, so these two do not count
        if (!menu.toWarehouse()) {
            STACK.extract(graphics, font, leftPos, topPos, mouseX, mouseY, menu.take());
            Component mode = FilterTexts.text(menu.exact() ? "stack.mode.exactly" : "stack.mode.up_to");
            VanillaButton.extract(graphics, font, leftPos + CONTROLS_X, topPos + CONTROLS_Y, MODE_WIDTH, CONTROLS_HEIGHT, mode, mouseX, mouseY);
        }
        if (!menu.getCarried().isEmpty()) {
            return;
        }
        if (overParcel(mouseX, mouseY)) {
            graphics.setTooltipForNextFrame(font, FilterTexts.text("stack.parcel"), mouseX, mouseY);
        } else if (overStore(mouseX, mouseY)) {
            graphics.setTooltipForNextFrame(font, FilterTexts.text("to_warehouse"), mouseX, mouseY);
        } else if (!menu.toWarehouse() && STACK.over(leftPos, topPos, mouseX, mouseY)) {
            List<Component> tooltip = List.of(FilterTexts.text("stack.label"), FilterTexts.text("stack.tank", TankContent.amount(menu.take())));
            graphics.setTooltipForNextFrame(font, tooltip, Optional.empty(), mouseX, mouseY);
        }
    }
}
