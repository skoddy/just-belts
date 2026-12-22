package com.skottie.justbelts.client.filter;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

import com.mojang.blaze3d.platform.InputConstants;
import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.client.platform.ClientPlatform;
import com.skottie.justbelts.filter.FilterMenu;
import com.skottie.justbelts.filter.FilterSlotPayload;
import com.skottie.justbelts.filter.ItemFilter;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Base for screens with filter slots.
 * <p>Slots are ghost slots: clicking with an item sets it, clicking empty-handed clears it, shift-clicking an inventory
 * item adds it to the first free slot. No items are consumed. The server applies the change ({@link FilterSlotPayload})
 * and sends the result back.
 * <p>Screens can have tabs. Only the filter tab shows the inventory ({@link #filtering}).
 */
public abstract class FilterWindowScreen<M extends FilterMenu> extends AbstractContainerScreen<M> {
    public static final int WIDTH = 176;
    public static final int HEIGHT = 166;
    static final Identifier PANEL = JustBelts.id("filterkit/panel");
    static final Identifier SLOT_SPRITE = JustBelts.id("filterkit/slot");
    static final Identifier ICON_FILTER = JustBelts.id("filterkit/icon/filter");
    protected static final int LABEL = 0xFF404040;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int BLACK = 0xFF000000;
    private static final int BAND = 0xFFB5B5B5;
    private static final int HOVERED = 0x80FFFFFF;

    private static final int BAND_TOP = 3;
    private static final int BAND_HEIGHT = 18;
    private static final int ICON = 16;
    private static final int FUNNEL_X = 6;
    private static final int TITLE_X = 25;
    private static final int TITLE_Y = 8;
    protected static final int SLOT = 18;
    private static final int TAB_X = 4;
    private static final int TAB_WIDTH = 28;
    private static final int TAB_HEIGHT = 20;
    private static final int TAB_CHOSEN_HEIGHT = 25;
    private static final int TAB_FILL = 0xFFC6C6C6;
    private static final int TAB_DARK = 0xFF8B8B8B;

    protected record Tab(String[] icon) {
    }

    /**
     * Filter slots as a 2x2 block.
     * @param filter filter index, for splitters the output
     * @param icon   12x12 icon to the left, or null
     */
    protected record Row(int filter, int x, int y, String @Nullable [] icon) {
        int slotX(int slot) {
            return x + slot % 2 * SLOT;
        }

        int slotY(int slot) {
            return y + slot / 2 * SLOT;
        }
    }

    protected static final int BLOCK = 2 * SLOT;

    public record Place(int filter, int slot) {
    }

    private int tab;

    protected FilterWindowScreen(M menu, Inventory inventory, Component title, int height, int inventoryLabelY) {
        super(menu, inventory, title, WIDTH, height);
        titleLabelX = TITLE_X;
        titleLabelY = TITLE_Y;
        inventoryLabelX = 8;
        this.inventoryLabelY = inventoryLabelY;
    }

    protected abstract List<Row> rows();

    /** Empty for screens without tabs. */
    protected List<Tab> tabs() {
        return List.of();
    }

    protected boolean filterTab(int tab) {
        return true;
    }

    public int tab() {
        return tab;
    }

    public void chooseTab(int tab) {
        if (tab >= 0 && tab < tabs().size()) {
            this.tab = tab;
        }
    }

    protected boolean filtering() {
        return filterTab(tab);
    }

    public ItemFilter filter(int filter) {
        return menu.shown(filter);
    }

    /** {@link Items#AIR} clears the slot. Slot -1 means the first free one. */
    public void put(int filter, int slot, Item item) {
        ClientPlatform.INSTANCE.sendToServer(new FilterSlotPayload(menu.containerId, filter, slot, item));
    }

    /** Adds the item to the first free slot, unless the filter already has it. */
    public void put(ItemStack stack) {
        if (stack.isEmpty()) {
            return;
        }
        for (Row row : rows()) {
            ItemFilter filter = filter(row.filter());
            if (filter.matches(stack.getItem())) {
                return;
            }
            if (filter.firstFree() >= 0) {
                put(row.filter(), -1, stack.getItem());
                return;
            }
        }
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

    /** Areas recipe viewer overlays have to keep clear. */
    public List<Rect2i> outsideAreas() {
        return List.of(new Rect2i(tabLeft(0), topPos + 1 - TAB_CHOSEN_HEIGHT, tabs().size() * TAB_WIDTH, TAB_CHOSEN_HEIGHT));
    }

    protected static boolean in(double x, double y, int left, int top, int w, int h) {
        return x >= left && x < left + w && y >= top && y < top + h;
    }

    private @Nullable Place placeAt(double x, double y) {
        for (Row row : rows()) {
            int left = leftPos + row.x();
            int top = topPos + row.y();
            if (in(x, y, left, top, BLOCK, BLOCK)) {
                return new Place(row.filter(), (int) (y - top) / SLOT * 2 + (int) (x - left) / SLOT);
            }
        }
        return null;
    }

    private int tabLeft(int tab) {
        return leftPos + TAB_X + tab * TAB_WIDTH;
    }

    private int tabAt(double x, double y) {
        for (int tab = 0; tab < tabs().size(); tab++) {
            int height = tab == this.tab ? TAB_CHOSEN_HEIGHT : TAB_HEIGHT;
            if (in(x, y, tabLeft(tab), topPos + 1 - height, TAB_WIDTH, height)) {
                return tab;
            }
        }
        return -1;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        double x = event.x();
        double y = event.y();
        boolean left = event.button() == InputConstants.MOUSE_BUTTON_LEFT;
        int tab = tabAt(x, y);
        if (tab >= 0) {
            if (left) {
                chooseTab(tab);
            }
            return true;
        }
        if (filtering()) {
            Place place = placeAt(x, y);
            if (place != null) {
                if (left) {
                    ItemStack carried = menu.getCarried();
                    put(place.filter(), place.slot(), carried.isEmpty() ? Items.AIR : carried.getItem());
                }
                return true;
            }
        }
        return clickPanel(event) || super.mouseClicked(event, doubleClick);
    }

    /** Click outside of slots and tabs. Returns true if handled. */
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
    protected void slotClicked(Slot slot, int slotId, int buttonNum, ContainerInput containerInput) {
        if (filtering() && slot != null && slot.hasItem() && containerInput == ContainerInput.QUICK_MOVE) {
            put(slot.getItem());
            return;
        }
        super.slotClicked(slot, slotId, buttonNum, containerInput);
    }

    /** No slot is hovered on tabs without an inventory. */
    @Override
    protected boolean isHovering(int left, int top, int w, int h, double xm, double ym) {
        return filtering() && super.isHovering(left, top, w, h, xm, ym);
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractBackground(graphics, mouseX, mouseY, a);
        for (int tab = 0; tab < tabs().size(); tab++) {
            if (tab != this.tab) {
                extractTab(graphics, tab);
            }
        }
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, PANEL, leftPos, topPos, imageWidth, imageHeight);
        if (!tabs().isEmpty()) {
            extractTab(graphics, tab);
        }
        graphics.fill(leftPos + 3, topPos + BAND_TOP, leftPos + imageWidth - 3, topPos + BAND_TOP + BAND_HEIGHT, BAND);
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, ICON_FILTER, leftPos + FUNNEL_X, topPos + BAND_TOP + 1, ICON, ICON, LABEL);
        if (filtering()) {
            for (Row row : rows()) {
                for (int slot = 0; slot < ItemFilter.SLOTS; slot++) {
                    graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SLOT_SPRITE, leftPos + row.slotX(slot), topPos + row.slotY(slot), SLOT, SLOT);
                }
                if (row.icon() != null) {
                    PixelIcons.draw(graphics, leftPos + row.x() - 14, topPos + row.y() + (BLOCK - 12) / 2, row.icon(), LABEL);
                }
            }
            for (Slot slot : menu.slots) {
                graphics.blitSprite(RenderPipelines.GUI_TEXTURED, SLOT_SPRITE, leftPos + slot.x - 1, topPos + slot.y - 1, SLOT, SLOT);
            }
        }
    }

    private void extractTab(GuiGraphicsExtractor graphics, int tab) {
        boolean chosen = tab == this.tab;
        int height = chosen ? TAB_CHOSEN_HEIGHT : TAB_HEIGHT;
        int left = tabLeft(tab);
        int top = topPos + 1 - height;
        int bottom = topPos + (chosen ? 3 : 1);
        graphics.fill(left, top, left + TAB_WIDTH, bottom, BLACK);
        graphics.fill(left + 1, top + 1, left + TAB_WIDTH - 1, bottom, chosen ? TAB_FILL : TAB_DARK);
        graphics.fill(left + 1, top + 1, left + TAB_WIDTH - 1, top + 2, WHITE);
        graphics.fill(left + 1, top + 1, left + 2, bottom, WHITE);
        PixelIcons.draw(graphics, left + (TAB_WIDTH - 12) / 2, top + (chosen ? 7 : 5), tabs().get(tab).icon(), chosen ? LABEL : WHITE);
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        graphics.enableScissor(titleLabelX, 0, imageWidth - 8, imageHeight);
        graphics.text(font, title, titleLabelX, titleLabelY, LABEL, false);
        graphics.disableScissor();
        if (filtering()) {
            graphics.text(font, playerInventoryTitle, inventoryLabelX, inventoryLabelY, LABEL, false);
        }
    }

    @Override
    protected void extractSlots(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        if (filtering()) {
            super.extractSlots(graphics, mouseX, mouseY);
        }
    }

    @Override
    public void extractContents(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
        super.extractContents(graphics, mouseX, mouseY, a);
        if (!filtering()) {
            extractPanel(graphics, mouseX, mouseY);
            return;
        }
        List<Component> tooltip = extractFilters(graphics, mouseX, mouseY);
        if (tooltip != null && menu.getCarried().isEmpty()) {
            graphics.setTooltipForNextFrame(font, tooltip, Optional.empty(), mouseX, mouseY);
        }
    }

    protected void extractPanel(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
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
                Item item = filter.item(slot);
                if (item != Items.AIR) {
                    ItemStack picture = new ItemStack(item);
                    graphics.item(picture, x + 1, y + 1);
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
