package com.skottie.justbelts.client.filter;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

import com.mojang.blaze3d.platform.InputConstants;
import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.client.platform.ClientPlatform;
import com.skottie.justbelts.client.render.TankLook;
import com.skottie.justbelts.filter.FilterMenu;
import com.skottie.justbelts.filter.FilterSlotPayload;
import com.skottie.justbelts.filter.ItemFilter;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.platform.TankContent;
import com.skottie.justbelts.platform.Tanks;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.components.inventory.SlotGroup;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Base for screens with filter slots.
 * <p>Slots are ghost slots: clicking with an item sets it, clicking empty-handed clears it, shift-clicking an inventory
 * item adds it to the first free slot. A filled bucket or tank sets its content, with the right button itself. No items
 * are consumed. The server applies the change ({@link FilterSlotPayload})
 * and sends the result back.
 * <p>All of them have a picture at the top. A screen without filters has no inventory either ({@link #filtering}).
 */
public abstract class FilterWindowScreen<M extends FilterMenu> extends AbstractContainerScreen<M> {
    public static final int WIDTH = 176;
    public static final Identifier PANEL = JustBelts.id("filterkit/panel");
    public static final Identifier SLOT_SPRITE = JustBelts.id("filterkit/slot");
    protected static final int LABEL = 0xFF404040;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int DARK = 0xFF373737;
    private static final int BACK = 0xFF495058;
    private static final int BAND = 0xFFB5B5B5;
    private static final int HOVERED = 0x80FFFFFF;

    private static final int BAND_TOP = 3;
    private static final int BAND_HEIGHT = 18;
    private static final int TITLE_X = 8;
    private static final int TITLE_Y = 8;
    protected static final int SLOT = 18;

    /** The picture inside its frame. */
    static final int PICTURE_X = 7;
    static final int PICTURE_Y = 24;
    static final int PICTURE_WIDTH = 162;
    static final int PICTURE_HEIGHT = 98;
    /** Height of the window with controls below the picture and the inventory, and of one with only the picture. */
    protected static final int TALL = 228;
    protected static final int ONLY_PICTURE = 129;
    protected static final int CONTROLS_X = 7;
    protected static final int CONTROLS_Y = 125;
    static final int CONTROLS_HEIGHT = 18;

    /**
     * Filter slots as a block.
     * @param filter  filter index, for junctions the side
     * @param columns slots side by side
     */
    protected record Row(int filter, int x, int y, int columns) {
        /** Two by two. */
        Row(int filter, int x, int y) {
            this(filter, x, y, 2);
        }

        int slotX(int slot) {
            return x + slot % columns * SLOT;
        }

        int slotY(int slot) {
            return y + slot / columns * SLOT;
        }
    }

    public record Place(int filter, int slot) {
    }

    protected FilterWindowScreen(M menu, Inventory inventory, Component title, int height) {
        super(menu, inventory, title, WIDTH, height);
        titleLabelX = TITLE_X;
        titleLabelY = TITLE_Y;
    }

    protected abstract List<Row> rows();

    /** Whether the filters and the inventory are shown. */
    protected boolean filtering() {
        return true;
    }

    @Override
    protected void init() {
        super.init();
        // an inactive slot group gets no mouse wheel and no keyboard focus
        for (GuiEventListener child : children()) {
            if (child instanceof SlotGroup group) {
                group.active = filtering();
            }
        }
    }

    @Override
    protected void updateSlotWidgets() {
        setSlotWidgets(menu.slots.stream().map(slot -> new SlotWidget(slot, minecraft, imageWidth, leftPos, topPos,
                (hovered, stack) -> Tooltip.createForItem(slotLines(hovered, stack), stack))).toList());
    }

    /** Tooltip of an item in a slot. Can be changed. */
    protected List<Component> slotLines(Slot slot, ItemStack stack) {
        return new ArrayList<>(getTooltipFromItem(minecraft, stack));
    }

    public ItemFilter filter(int filter) {
        return menu.shown(filter);
    }

    /** {@link ItemKey#EMPTY} clears the slot. Slot -1 means the first free one. */
    public void put(int filter, int slot, ItemKey key) {
        ClientPlatform.INSTANCE.sendToServer(new FilterSlotPayload(menu.containerId, filter, slot, key));
    }

    /** Adds {@code key} to the first free slot, unless the filter already has it. */
    public void put(ItemKey key) {
        int filter = key.isEmpty() ? -1 : menu.fillsNext(key);
        if (filter >= 0) {
            put(filter, -1, key);
        }
    }

    /** Shift-click on an item of the inventory. */
    protected void putFree(ItemStack stack, boolean left) {
        put(meant(stack, left));
    }

    /** What a click with this item sets. */
    private static ItemKey meant(ItemStack stack, boolean left) {
        TankContent content = left ? Tanks.INSTANCE.inside(stack) : null;
        return content == null ? ItemKey.of(stack.getItem()) : ItemKey.of(content);
    }

    /** Drop targets for recipe viewers. */
    public List<Rect2i> dropAreas() {
        List<Rect2i> areas = new ArrayList<>();
        if (filtering()) {
            for (Row row : rows()) {
                for (int slot = 0; slot < ItemFilter.SLOTS; slot++) {
                    areas.add(new Rect2i(leftPos + row.slotX(slot), topPos + row.slotY(slot), SLOT, SLOT));
                }
            }
        }
        return areas;
    }

    /** Slot for an index in {@link #dropAreas}. */
    public Place dropPlace(int area) {
        return new Place(rows().get(area / ItemFilter.SLOTS).filter(), area % ItemFilter.SLOTS);
    }

    protected static boolean in(double x, double y, int left, int top, int w, int h) {
        return x >= left && x < left + w && y >= top && y < top + h;
    }

    protected @Nullable Place placeAt(double x, double y) {
        for (Row row : rows()) {
            for (int slot = 0; slot < ItemFilter.SLOTS; slot++) {
                if (in(x, y, leftPos + row.slotX(slot), topPos + row.slotY(slot), SLOT, SLOT)) {
                    return new Place(row.filter(), slot);
                }
            }
        }
        return null;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double x = event.x();
        double y = event.y();
        boolean left = event.button() == InputConstants.MOUSE_BUTTON_LEFT;
        boolean right = event.button() == InputConstants.MOUSE_BUTTON_RIGHT;
        if (filtering()) {
            Place place = placeAt(x, y);
            if (place != null) {
                ItemStack carried = menu.getCarried();
                if (left || right && !carried.isEmpty()) {
                    put(place.filter(), place.slot(), meant(carried, left));
                }
                return true;
            }
        }
        return clickPanel(event) || super.mouseClicked(event, doubleClick);
    }

    /** Click outside of slots. Returns true if handled. */
    protected boolean clickPanel(MouseButtonEvent event) {
        return false;
    }

    protected void menuButton(int id) {
        if (menu.clickMenuButton(minecraft.player, id)) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id);
        }
    }

    /** Shift-click adds the item to a filter instead of moving it. */
    @Override
    protected void slotClicked(@Nullable SlotWidget slotWidget, int slotId, int buttonNum, ContainerInput containerInput) {
        if (filtering() && slotWidget != null && slotWidget.slot().hasItem() && containerInput == ContainerInput.QUICK_MOVE) {
            // not InputConstants: container clicks count the left button as 0
            putFree(slotWidget.slot().getItem(), buttonNum == 0);
            return;
        }
        super.slotClicked(slotWidget, slotId, buttonNum, containerInput);
    }

    /** No slot is hovered or focused without an inventory. */
    @Override
    protected @Nullable SlotWidget getHoveredSlot() {
        return filtering() ? super.getHoveredSlot() : null;
    }

    @Override
    protected @Nullable SlotWidget getFocusedSlotWidget() {
        return filtering() ? super.getFocusedSlotWidget() : null;
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        super.extractBackground(graphics);
        graphics.blitSprite(GuiPipeline.TEXTURED, PANEL, leftPos, topPos, imageWidth, imageHeight);
        graphics.fill(leftPos + 3, topPos + BAND_TOP, leftPos + imageWidth - 3, topPos + BAND_TOP + BAND_HEIGHT, BAND);
        int left = leftPos + PICTURE_X;
        int top = topPos + PICTURE_Y;
        int right = left + PICTURE_WIDTH;
        int bottom = top + PICTURE_HEIGHT;
        graphics.fill(left - 1, top - 1, right + 1, bottom + 1, WHITE);
        graphics.fill(left - 1, top - 1, right, bottom, DARK);
        graphics.fill(left, top, right, bottom, BACK);
        extractPicture(graphics, graphics.mouseX(), graphics.mouseY());
        if (filtering()) {
            for (Row row : rows()) {
                for (int slot = 0; slot < ItemFilter.SLOTS; slot++) {
                    graphics.blitSprite(GuiPipeline.TEXTURED, SLOT_SPRITE, leftPos + row.slotX(slot), topPos + row.slotY(slot), SLOT, SLOT);
                }
            }
            for (Slot slot : menu.slots) {
                if (slot.isActive()) {
                    graphics.blitSprite(GuiPipeline.TEXTURED, SLOT_SPRITE, leftPos + slot.x - 1, topPos + slot.y - 1, SLOT, SLOT);
                }
            }
        }
    }

    /** Below the slots. */
    protected void extractPicture(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics) {
        graphics.enableScissor(titleLabelX, 0, imageWidth - 8, imageHeight);
        graphics.text(font, getTitle(), titleLabelX, titleLabelY, LABEL, false);
        graphics.disableScissor();
    }

    @Override
    protected void extractSlots(GuiGraphicsExtractor graphics) {
        if (filtering()) {
            super.extractSlots(graphics);
        }
    }

    @Override
    public void extractContents(GuiGraphicsExtractor graphics) {
        super.extractContents(graphics);
        int mouseX = graphics.mouseX();
        int mouseY = graphics.mouseY();
        if (!filtering()) {
            return;
        }
        List<Component> tooltip = extractFilters(graphics, mouseX, mouseY);
        if (tooltip != null && menu.getCarried().isEmpty()) {
            graphics.setTooltipForNextFrame(font, tooltip, Optional.empty(), mouseX, mouseY);
        }
    }

    protected void extractExtras(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
    }

    /** Returns the tooltip of the hovered filter item, or null. */
    private @Nullable List<Component> extractFilters(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        extractExtras(graphics, mouseX, mouseY);
        List<Component> tooltip = null;
        Place hovered = placeAt(mouseX, mouseY);
        for (Row row : rows()) {
            ItemFilter filter = filter(row.filter());
            for (int slot = 0; slot < ItemFilter.SLOTS; slot++) {
                int x = leftPos + row.slotX(slot);
                int y = topPos + row.slotY(slot);
                ItemStack picture = filter.key(slot).toStack(1);
                if (!picture.isEmpty()) {
                    TankLook.icon(graphics, picture, x + 1, y + 1);
                    if (hovered != null && hovered.equals(new Place(row.filter(), slot))) {
                        tooltip = List.of(picture.getHoverName());
                    }
                }
                if (hovered != null && hovered.equals(new Place(row.filter(), slot))) {
                    graphics.fill(x + 1, y + 1, x + 17, y + 17, HOVERED);
                }
            }
        }
        return tooltip;
    }

    /** Keeps the focus off the widgets so the inventory key closes the screen. */
    @Override
    protected void setInitialFocus() {
    }
}
