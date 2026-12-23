package com.skottie.justbelts.client.compat.jei;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.client.filter.CargoJunctionScreen;
import com.skottie.justbelts.client.filter.CargoPortScreen;
import com.skottie.justbelts.client.filter.FilterWindowScreen;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/** Drag and drop from JEI into filter slots. Also keeps the JEI overlay off the window tabs. Only loaded by JEI. */
@JeiPlugin
public final class JustBeltsJeiPlugin implements IModPlugin {
    @Override
    public Identifier getPluginUid() {
        return JustBelts.id("jei");
    }

    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        registration.addGhostIngredientHandler(CargoJunctionScreen.class, new RuleDrop<>());
        registration.addGhostIngredientHandler(CargoPortScreen.class, new RuleDrop<>());
    }

    private static final class RuleDrop<T extends FilterWindowScreen<?>> implements IGhostIngredientHandler<T> {
        @Override
        public <I> List<Target<I>> getTargetsTyped(T screen, ITypedIngredient<I> ingredient, boolean doStart) {
            Optional<ItemStack> stack = ingredient.getItemStack();
            if (stack.isEmpty()) {
                return List.of();
            }
            Item item = stack.get().getItem();
            List<Rect2i> areas = screen.dropAreas();
            List<Target<I>> targets = new ArrayList<>(areas.size());
            for (int index = 0; index < areas.size(); index++) {
                Rect2i area = areas.get(index);
                FilterWindowScreen.Place place = screen.dropPlace(index);
                targets.add(new Target<I>() {
                    @Override
                    public Rect2i getArea() {
                        return area;
                    }

                    @Override
                    public void accept(I dropped) {
                        screen.put(place.filter(), place.slot(), item);
                    }
                });
            }
            return targets;
        }

        @Override
        public void onComplete() {
        }
    }
}
