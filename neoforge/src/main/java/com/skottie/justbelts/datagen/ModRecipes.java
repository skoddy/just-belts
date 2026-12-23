package com.skottie.justbelts.datagen;

import java.util.Map;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.registry.ModItems;

import net.minecraft.core.HolderGetter;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.BootstrapContext;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingBookCategory;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapedRecipePattern;
import net.minecraft.world.level.ItemLike;
import net.neoforged.neoforge.common.Tags;

/** Crafting recipes. */
public final class ModRecipes {
    private ModRecipes() {
    }

    public static void bootstrap(BootstrapContext<Recipe<?>> context) {
        // common tags, so ingots from other mods work too
        HolderGetter<Item> items = context.lookup(Registries.ITEM);
        Ingredient iron = Ingredient.of(items.getOrThrow(Tags.Items.INGOTS_IRON));
        Ingredient copper = Ingredient.of(items.getOrThrow(Tags.Items.INGOTS_COPPER));
        Ingredient redstone = Ingredient.of(items.getOrThrow(Tags.Items.DUSTS_REDSTONE));
        Ingredient hopper = Ingredient.of(Items.HOPPER);
        Ingredient belt = Ingredient.of(ModItems.SIMPLE_BELT.get());

        shaped(context, "simple_belt", ModItems.SIMPLE_BELT.get(), 8, Map.of('I', iron, 'R', redstone),
                "IRI");
        upgrade(context, "swift_belt", ModItems.SWIFT_BELT.get(), belt, Ingredient.of(items.getOrThrow(Tags.Items.INGOTS_GOLD)));
        upgrade(context, "rapid_belt", ModItems.RAPID_BELT.get(), Ingredient.of(ModItems.SWIFT_BELT.get()),
                Ingredient.of(items.getOrThrow(Tags.Items.GEMS_DIAMOND)));
        upgrade(context, "lightspeed_belt", ModItems.LIGHTSPEED_BELT.get(), Ingredient.of(ModItems.RAPID_BELT.get()),
                Ingredient.of(items.getOrThrow(Tags.Items.ENDER_PEARLS)));
        shaped(context, "cargo_junction", ModItems.CARGO_JUNCTION.get(), 1, Map.of('B', belt, 'I', iron, 'C', copper),
                " B ",
                "ICI");
        shaped(context, "cargo_shredder", ModItems.CARGO_SHREDDER.get(), 1, Map.of('F', Ingredient.of(Items.FLINT), 'J', Ingredient.of(ModItems.CARGO_JUNCTION.get())),
                "FJF");
        shaped(context, "cargo_sensor", ModItems.CARGO_SENSOR.get(), 2, Map.of('C', copper, 'R', redstone),
                "CRC");
        shaped(context, "cargo_lift", ModItems.CARGO_LIFT.get(), 2, Map.of(
                'I', iron, 'B', belt, 'P', Ingredient.of(Items.PISTON)),
                "IBI",
                "IPI",
                "IBI");
        shaped(context, "cargo_port", ModItems.CARGO_PORT.get(), 2, Map.of(
                'C', copper, 'H', hopper),
                "CCC",
                "CHC");
    }

    /** Upgrades eight belts around a core item to the next tier. */
    private static void upgrade(BootstrapContext<Recipe<?>> context, String name, ItemLike result, Ingredient previous, Ingredient core) {
        shaped(context, name, result, 8, Map.of('B', previous, 'X', core),
                "BBB",
                "BXB",
                "BBB");
    }

    private static void shaped(BootstrapContext<Recipe<?>> context, String name, ItemLike result, int count, Map<Character, Ingredient> key,
            String... rows) {
        if (ModItems.hidden(result.asItem())) {
            return;
        }
        context.register(key(name), new ShapedRecipe(new Recipe.CommonInfo(true), book(), ShapedRecipePattern.of(key, rows),
                new ItemStackTemplate(result.asItem(), count)));
    }

    private static CraftingRecipe.CraftingBookInfo book() {
        return new CraftingRecipe.CraftingBookInfo(CraftingBookCategory.MISC, "");
    }

    public static ResourceKey<Recipe<?>> key(String name) {
        return ResourceKey.create(Registries.RECIPE, JustBelts.id(name));
    }
}
