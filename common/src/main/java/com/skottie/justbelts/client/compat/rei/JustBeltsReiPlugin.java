package com.skottie.justbelts.client.compat.rei;

import java.util.List;
import java.util.stream.Stream;

import org.jspecify.annotations.Nullable;

import com.skottie.justbelts.client.filter.FilterWindowScreen;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.platform.TankContent;

import dev.architectury.fluid.FluidStack;
import me.shedaniel.math.Point;
import me.shedaniel.math.Rectangle;
import me.shedaniel.rei.api.client.gui.drag.DraggableStack;
import me.shedaniel.rei.api.client.gui.drag.DraggableStackVisitor;
import me.shedaniel.rei.api.client.gui.drag.DraggedAcceptorResult;
import me.shedaniel.rei.api.client.gui.drag.DraggingContext;
import me.shedaniel.rei.api.client.plugins.REIClientPlugin;
import me.shedaniel.rei.api.client.registry.screen.ScreenRegistry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.world.item.ItemStack;

/** Drag and drop from REI into filter slots. Only loaded by REI. */
public class JustBeltsReiPlugin implements REIClientPlugin {
    @Override
    public void registerScreens(ScreenRegistry registry) {
        registry.registerDraggableStackVisitor(new RuleDrop());
    }

    /** Null if a filter can't hold it. */
    private static @Nullable ItemKey key(DraggableStack stack) {
        return switch (stack.getStack().getValue()) {
            case ItemStack item -> ItemKey.of(item.getItem());
            case FluidStack fluid -> ItemKey.of(TankContent.of(fluid.getFluid()));
            case null, default -> null;
        };
    }

    private static final class RuleDrop implements DraggableStackVisitor<FilterWindowScreen<?>> {
        @Override
        public <R extends Screen> boolean isHandingScreen(R screen) {
            return screen instanceof FilterWindowScreen<?>;
        }

        /** The marked slots. */
        @Override
        public Stream<BoundsProvider> getDraggableAcceptingBounds(DraggingContext<FilterWindowScreen<?>> context, DraggableStack stack) {
            if (key(stack) == null) {
                return Stream.empty();
            }
            return context.getScreen().dropAreas().stream()
                    .map(area -> BoundsProvider.ofRectangle(new Rectangle(area.getX(), area.getY(), area.getWidth(), area.getHeight())));
        }

        @Override
        public DraggedAcceptorResult acceptDraggedStack(DraggingContext<FilterWindowScreen<?>> context, DraggableStack stack) {
            Point mouse = context.getCurrentPosition();
            ItemKey key = key(stack);
            if (mouse == null || key == null) {
                return DraggedAcceptorResult.PASS;
            }
            FilterWindowScreen<?> screen = context.getScreen();
            List<Rect2i> areas = screen.dropAreas();
            for (int index = 0; index < areas.size(); index++) {
                if (areas.get(index).contains(mouse.x, mouse.y)) {
                    FilterWindowScreen.Place place = screen.dropPlace(index);
                    screen.put(place.filter(), place.slot(), key);
                    return DraggedAcceptorResult.CONSUMED;
                }
            }
            return DraggedAcceptorResult.PASS;
        }
    }
}
