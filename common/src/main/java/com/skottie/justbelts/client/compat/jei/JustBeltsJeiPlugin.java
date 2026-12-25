package com.skottie.justbelts.client.compat.jei;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.client.filter.CargoJunctionScreen;
import com.skottie.justbelts.client.filter.CargoPortScreen;
import com.skottie.justbelts.client.filter.FilterWindowScreen;
import com.skottie.justbelts.client.platform.ClientPlatform;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.platform.TankContent;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.ingredients.IIngredientTypeWithSubtypes;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.material.Fluid;

/** Drag and drop from JEI into filter slots. Also keeps the JEI overlay off the window tabs. Only loaded by JEI. */
@JeiPlugin
public final class JustBeltsJeiPlugin implements IModPlugin {
    @Override
    public Identifier getPluginUid() {
        return JustBelts.id("jei");
    }

    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        IIngredientTypeWithSubtypes<Fluid, ?> fluids = registration.getJeiHelpers().getPlatformFluidHelper().getFluidIngredientType();
        registration.addGhostIngredientHandler(CargoJunctionScreen.class, new RuleDrop<>(fluids));
        registration.addGhostIngredientHandler(CargoPortScreen.class, new RuleDrop<>(fluids));
    }

    private record RuleDrop<T extends FilterWindowScreen<?>>(IIngredientTypeWithSubtypes<Fluid, ?> fluids) implements IGhostIngredientHandler<T> {
        /** Null if a filter can't hold it. */
        private @Nullable ItemKey key(ITypedIngredient<?> ingredient) {
            return ingredient.getItemStack().map(stack -> ItemKey.of(stack.getItem())).or(() -> fluid(fluids, ingredient))
                    .or(() -> Optional.ofNullable(ClientPlatform.INSTANCE.listed(ingredient.getIngredient())).map(ItemKey::of)).orElse(null);
        }

        private static <F> Optional<ItemKey> fluid(IIngredientTypeWithSubtypes<Fluid, F> fluids, ITypedIngredient<?> ingredient) {
            return ingredient.getIngredient(fluids).map(fluid -> ItemKey.of(TankContent.of(fluids.getBase(fluid))));
        }

        @Override
        public <I> List<Target<I>> getTargetsTyped(T screen, ITypedIngredient<I> ingredient, boolean doStart) {
            ItemKey key = key(ingredient);
            if (key == null) {
                return List.of();
            }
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
                        screen.put(place.filter(), place.slot(), key);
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
