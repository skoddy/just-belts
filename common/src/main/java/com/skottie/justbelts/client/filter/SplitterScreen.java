package com.skottie.justbelts.client.filter;

import java.util.List;

import com.skottie.justbelts.conveyor.FilterSplitterMenu;
import com.skottie.justbelts.filter.FilterMenu;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** Filter splitter screen with one slot block per output. Outputs without a filter take everything else. */
public class SplitterScreen extends FilterWindowScreen<FilterSplitterMenu> {
    private static final int STEP = 14 + BLOCK + 4;
    private static final int FIRST_X = (WIDTH - 3 * STEP + 4) / 2 + 14;
    private static final int ROWS_Y = 27;
    private static final List<Row> ROWS = List.of(
            new Row(0, FIRST_X, ROWS_Y, PixelIcons.TAB_LEFT),
            new Row(1, FIRST_X + STEP, ROWS_Y, PixelIcons.TAB_AHEAD),
            new Row(2, FIRST_X + 2 * STEP, ROWS_Y, PixelIcons.TAB_RIGHT));

    public SplitterScreen(FilterSplitterMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, HEIGHT, FilterMenu.WINDOW_INVENTORY_Y - 12);
    }

    @Override
    protected List<Row> rows() {
        return ROWS;
    }
}
