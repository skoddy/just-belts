package com.skottie.justbelts.client.filter;

import java.util.List;

import org.jspecify.annotations.Nullable;

import com.skottie.justbelts.common.ColorLanguage;
import com.skottie.justbelts.filter.FilterMenu;
import com.skottie.justbelts.port.CargoPortMenu;
import com.skottie.justbelts.port.PortStore;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/**
 * Cargo port screen. Output ports have a filter tab and a tab for the store's face, input ports only the latter.
 * Whether a port is input or output depends on its belt.
 */
public class CargoPortScreen extends FilterWindowScreen<CargoPortMenu> {
    private static final Tab FILTER = new Tab(PixelIcons.TAB_FILTER);
    private static final Tab SIDES = new Tab(PixelIcons.TAB_SIDES);
    private static final List<Tab> OUTPUT_TABS = List.of(FILTER, SIDES);
    private static final List<Tab> INPUT_TABS = List.of(SIDES);
    private static final List<Row> ROWS = List.of(new Row(0, 7, 27, null));
    private static final int COLUMN_X = (7 + BLOCK + WIDTH - 7 - StackSizeControl.WIDTH) / 2 + 2;
    private static final StackSizeControl STACK = new StackSizeControl(COLUMN_X, 35);
    private static final int MODE_Y = 53;
    private static final int MODE_HEIGHT = 16;
    private static final int STORE_NAME = 0xFFE4E4E4;
    private static final int KEY = 7;
    private static final int LEGEND_X = 8;
    private static final int LEGEND_Y = StoreView.TOP + StoreView.HEIGHT + 4;
    private static final int LEGEND_GAP = 10;

    private final StoreView view = new StoreView();

    public CargoPortScreen(CargoPortMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, HEIGHT, FilterMenu.WINDOW_INVENTORY_Y - 12);
    }

    @Override
    protected List<Row> rows() {
        return menu.input() ? List.of() : ROWS;
    }

    @Override
    protected List<Tab> tabs() {
        return menu.input() ? INPUT_TABS : OUTPUT_TABS;
    }

    @Override
    protected boolean filterTab(int tab) {
        return !menu.input() && tab == 0;
    }

    /** Always the last tab. */
    private int sidesTab() {
        return tabs().size() - 1;
    }

    private boolean onSides() {
        return tab() == sidesTab();
    }

    private boolean onStack() {
        return filtering();
    }

    /** Selects a face, or clears the selection if it is already selected. */
    private void clickFace(int face) {
        StoreView.Scene scene = scene();
        if (scene != null && scene.chooseable(face)) {
            menuButton(CargoPortMenu.accessButton(face == menu.access() ? PortStore.NO_ACCESS : face));
        }
    }

    private void resetView() {
        Direction gate = menu.gate();
        if (gate != null) {
            view.reset(gate);
        }
    }

    private StoreView.@Nullable Scene scene() {
        Direction gate = menu.gate();
        return gate == null ? null : new StoreView.Scene(gate, menu.access(), menu.wanted(), menu::opens, menu::beside);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        if (onSides() && doubleClick && view.over(event.x(), event.y(), leftPos, topPos) && view.hit(event.x(), event.y()).face() < 0) {
            resetView();
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
        return onSides() && view.drag(dx, dy) || super.mouseDragged(event, dx, dy);
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (view.pressed()) {
            if (view.release() && onSides()) {
                int face = view.hit(event.x(), event.y()).face();
                if (face >= 0) {
                    clickFace(face);
                }
            }
            return true;
        }
        return super.mouseReleased(event);
    }

    /** -1 is ignored. */
    private void setStack(int value) {
        if (value > 0 && value != menu.take()) {
            menuButton(value);
        }
    }

    private void setExact(boolean exactly) {
        if (exactly != menu.exact()) {
            menuButton(exactly ? CargoPortMenu.EXACTLY : CargoPortMenu.UP_TO);
        }
    }

    private boolean overMode(double mouseX, double mouseY) {
        return in(mouseX, mouseY, leftPos + COLUMN_X, topPos + MODE_Y, StackSizeControl.WIDTH, MODE_HEIGHT);
    }

    @Override
    protected boolean clickPanel(MouseButtonEvent event) {
        if (onSides()) {
            if (view.over(event.x(), event.y(), leftPos, topPos)) {
                view.press();
                return true;
            }
            return false;
        }
        if (!onStack()) {
            return false;
        }
        if (overMode(event.x(), event.y())) {
            setExact(!menu.exact());
            return true;
        }
        int wanted = STACK.click(leftPos, topPos, event, menu.take());
        setStack(wanted);
        return wanted > 0;
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        int wanted = onStack() ? STACK.scroll(leftPos, topPos, x, y, scrollY, menu.take()) : -1;
        if (wanted > 0) {
            setStack(wanted);
            return true;
        }
        return super.mouseScrolled(x, y, scrollX, scrollY);
    }

    @Override
    protected void extractPanel(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        if (onSides()) {
            extractSides(graphics, mouseX, mouseY);
        }
    }

    @Override
    protected void extractExtras(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        STACK.extract(graphics, font, leftPos, topPos, mouseX, mouseY, menu.take());
        Component mode = FilterTexts.text(menu.exact() ? "stack.mode.exactly" : "stack.mode.up_to");
        VanillaButton.extract(graphics, font, leftPos + COLUMN_X, topPos + MODE_Y, StackSizeControl.WIDTH, MODE_HEIGHT, mode, mouseX, mouseY);
    }

    private void extractSides(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        StoreView.Scene scene = scene();
        if (scene == null) {
            return;
        }
        BlockPos storePos = menu.pos().relative(scene.gate().getOpposite());
        Component store = minecraft.level.getBlockState(storePos).getBlock().getName();
        view.extract(graphics, font, leftPos, topPos, scene, storePos, mouseX, mouseY);
        graphics.text(font, store, leftPos + StoreView.LEFT + 4, topPos + StoreView.TOP + 4, STORE_NAME, false);
        int x = leftPos + LEGEND_X;
        int y = topPos + LEGEND_Y;
        x = legendKey(graphics, x, y, ColorLanguage.ITEMS_IN, FilterTexts.text("sides.legend.in"));
        legendKey(graphics, x + LEGEND_GAP, y, ColorLanguage.ITEMS_OUT, FilterTexts.text("sides.legend.out"));
    }

    /** Returns the x position for the next entry. */
    private int legendKey(GuiGraphicsExtractor graphics, int x, int y, int color, Component name) {
        graphics.fill(x, y, x + KEY, y + KEY, 0xFF16181B);
        graphics.fill(x + 1, y + 1, x + KEY - 1, y + KEY - 1, color);
        graphics.text(font, name, x + KEY + 3, y, LABEL, false);
        return x + KEY + 3 + font.width(name);
    }
}
