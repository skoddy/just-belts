package com.skottie.justbelts.client.filter;

import java.util.List;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

import com.skottie.justbelts.platform.TankContent;
import com.skottie.justbelts.port.CargoPortMenu;
import com.skottie.justbelts.port.PortStore;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Cargo port screen: the store with the face to use. Output ports also have a filter, the stack size and the inventory. Whether a
 * port is input or output depends on its belt.
 */
public class CargoPortScreen extends FilterWindowScreen<CargoPortMenu> {
    private static final int FILTER_X = 129;
    private static final int FILTER_Y = PICTURE_Y + PICTURE_HEIGHT / 2 - SLOT;
    private static final List<Row> ROWS = List.of(new Row(0, FILTER_X, FILTER_Y));
    /** Width of the store's part of the picture beside the filter. */
    private static final int BESIDE_FILTER = FILTER_X - PICTURE_X;
    private static final int MODE_WIDTH = 76;
    private static final StackSizeControl STACK = new StackSizeControl(WIDTH - CONTROLS_X - StackSizeControl.WIDTH, CONTROLS_Y);
    private static final int STORE_NAME = 0xFFE4E4E4;

    private final StoreView view = new StoreView();

    public CargoPortScreen(CargoPortMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, menu.input() ? ONLY_PICTURE : TALL);
    }

    @Override
    protected List<Row> rows() {
        return menu.input() ? List.of() : ROWS;
    }

    @Override
    protected boolean filtering() {
        return !menu.input();
    }

    /** Selects a face, or clears the selection if it is already selected. */
    private void clickFace(int face) {
        StoreView.Scene scene = scene();
        if (scene != null && scene.chooseable(face)) {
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
        return gate == null ? null : new StoreView.Scene(gate, menu.access(), menu.wanted(), menu::opens, menu::beside);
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
        return in(mouseX, mouseY, leftPos + CONTROLS_X, topPos + CONTROLS_Y, MODE_WIDTH, CONTROLS_HEIGHT);
    }

    @Override
    protected boolean clickPanel(MouseButtonEvent event) {
        if (view.over(event.x(), event.y(), leftPos, topPos)) {
            view.press();
            return true;
        }
        if (menu.input()) {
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
        int wanted = !menu.input() ? STACK.scroll(leftPos, topPos, x, y, scrollY, menu.take()) : -1;
        if (wanted > 0) {
            setStack(wanted);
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
        view.extract(graphics, font, leftPos, topPos, menu.input() ? PICTURE_WIDTH : BESIDE_FILTER, scene, storePos, mouseX, mouseY);
        graphics.text(font, store, leftPos + PICTURE_X + 4, topPos + PICTURE_Y + 4, STORE_NAME, false);
    }

    @Override
    protected void extractExtras(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        STACK.extract(graphics, font, leftPos, topPos, mouseX, mouseY, menu.take());
        Component mode = FilterTexts.text(menu.exact() ? "stack.mode.exactly" : "stack.mode.up_to");
        VanillaButton.extract(graphics, font, leftPos + CONTROLS_X, topPos + CONTROLS_Y, MODE_WIDTH, CONTROLS_HEIGHT, mode, mouseX, mouseY);
        if (STACK.over(leftPos, topPos, mouseX, mouseY) && menu.getCarried().isEmpty()) {
            List<Component> tooltip = List.of(FilterTexts.text("stack.label"), FilterTexts.text("stack.tank", TankContent.amount(menu.take())));
            graphics.setTooltipForNextFrame(font, tooltip, Optional.empty(), mouseX, mouseY);
        }
    }
}
