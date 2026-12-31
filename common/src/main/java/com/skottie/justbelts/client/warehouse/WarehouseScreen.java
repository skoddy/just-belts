package com.skottie.justbelts.client.warehouse;

import java.util.ArrayList;
import java.util.List;

import com.skottie.justbelts.client.filter.FilterWindowScreen;
import com.skottie.justbelts.client.filter.ItemCounts;
import com.skottie.justbelts.filter.FilterKeys;
import com.skottie.justbelts.warehouse.WarehouseMenu;
import com.skottie.linecore.Stock;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.inventory.SlotWidget;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** What a cargo warehouse holds, as a plain list of items with their counts. */
public class WarehouseScreen extends AbstractContainerScreen<WarehouseMenu> {
    private static final int HEIGHT = 222;
    private static final int LABEL = 0xFF404040;
    private static final int BUTTON_WIDTH = 14;
    private static final int BUTTON_HEIGHT = 12;
    private static final int PAGES_TOP = 4;
    private Button back;
    private Button next;

    public WarehouseScreen(WarehouseMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, FilterWindowScreen.WIDTH, HEIGHT);
        titleLabelX = 8;
        titleLabelY = 6;
        inventoryLabelY = HEIGHT - 94;
    }

    @Override
    protected void init() {
        super.init();
        int right = leftPos + imageWidth - 7;
        next = addRenderableWidget(button(">", WarehouseMenu.NEXT, right - BUTTON_WIDTH));
        back = addRenderableWidget(button("<", WarehouseMenu.BACK, right - 2 * BUTTON_WIDTH - 40));
    }

    private Button button(String label, int id, int x) {
        return Button.builder(Component.literal(label), pressed -> minecraft.gameMode.handleInventoryButtonClick(menu.containerId, id))
                .bounds(x, topPos + PAGES_TOP, BUTTON_WIDTH, BUTTON_HEIGHT).build();
    }

    @Override
    protected void containerTick() {
        super.containerTick();
        back.setVisible(menu.pages() > 1);
        next.setVisible(menu.pages() > 1);
        back.active = menu.page() > 0;
        next.active = menu.page() < menu.pages() - 1;
    }

    /** Keeps the focus off the widgets so the inventory key closes the screen. */
    @Override
    protected void setInitialFocus() {
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        super.extractBackground(graphics);
        graphics.blitSprite(GuiPipeline.TEXTURED, FilterWindowScreen.PANEL, leftPos, topPos, imageWidth, imageHeight);
        for (Slot slot : menu.slots) {
            graphics.blitSprite(GuiPipeline.TEXTURED, FilterWindowScreen.SLOT_SPRITE, leftPos + slot.x - 1, topPos + slot.y - 1, 18, 18);
        }
    }

    @Override
    protected void extractLabels(GuiGraphicsExtractor graphics) {
        graphics.text(font, getTitle(), titleLabelX, titleLabelY, LABEL, false);
        Component used = Component.translatable(FilterKeys.key("warehouse.used"), ItemCounts.exact(menu.used()), ItemCounts.exact(Stock.STACKS));
        graphics.text(font, used, inventoryLabelX, inventoryLabelY, LABEL, false);
        if (menu.pages() > 1) {
            String page = menu.page() + 1 + "/" + menu.pages();
            graphics.text(font, page, imageWidth - 7 - BUTTON_WIDTH - 20 - font.width(page) / 2, titleLabelY, LABEL, false);
        }
    }

    @Override
    protected void extractSlots(GuiGraphicsExtractor graphics) {
        super.extractSlots(graphics);
        for (int index = 0; index < WarehouseMenu.SHOWN; index++) {
            Slot slot = menu.slots.get(index);
            if (slot.hasItem() && menu.count(index) > 1) {
                ItemCounts.extract(graphics, font, leftPos + slot.x, topPos + slot.y, menu.count(index));
            }
        }
    }

    @Override
    protected void updateSlotWidgets() {
        setSlotWidgets(menu.slots.stream().map(slot -> new SlotWidget(slot, minecraft, imageWidth, leftPos, topPos, this::tooltip)).toList());
    }

    private Tooltip tooltip(Slot slot, ItemStack stack) {
        List<Component> lines = new ArrayList<>(getTooltipFromItem(minecraft, stack));
        if (slot.index < WarehouseMenu.SHOWN) {
            lines.add(Math.min(1, lines.size()), Component.literal(ItemCounts.exact(menu.count(slot.index))).withStyle(ChatFormatting.GRAY));
        }
        return Tooltip.createForItem(lines, stack);
    }
}
