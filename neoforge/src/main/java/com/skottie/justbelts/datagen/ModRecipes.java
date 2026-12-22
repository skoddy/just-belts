package com.skottie.justbelts.datagen;

import java.util.List;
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
import net.minecraft.world.item.crafting.ShapelessRecipe;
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
        // the pattern shows the block: one belt in, two out for splitters, the reverse for mergers
        shaped(context, "splitter", ModItems.SPLITTER.get(), 1, Map.of('B', belt, 'I', iron, 'C', copper),
                " B ",
                "ICI");
        shapeless(context, "filter_splitter", ModItems.FILTER_SPLITTER.get(),
                List.of(Ingredient.of(ModItems.SPLITTER.get()), Ingredient.of(Items.COMPARATOR)));
        shaped(context, "merger", ModItems.MERGER.get(), 1, Map.of('B', belt, 'I', iron, 'C', copper),
                "CIC",
                " B ");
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
        context.register(key(name), new ShapedRecipe(new Recipe.CommonInfo(true), book(), ShapedRecipePattern.of(key, rows),
                new ItemStackTemplate(result.asItem(), count)));
    }

    private static void shapeless(BootstrapContext<Recipe<?>> context, String name, ItemLike result, List<Ingredient> ingredients) {
        context.register(key(name), new ShapelessRecipe(new Recipe.CommonInfo(true), book(), new ItemStackTemplate(result.asItem(), 1),
                ingredients));
    }

    private static CraftingRecipe.CraftingBookInfo book() {
        return new CraftingRecipe.CraftingBookInfo(CraftingBookCategory.MISC, "");
    }

    public static ResourceKey<Recipe<?>> key(String name) {
        return ResourceKey.create(Registries.RECIPE, JustBelts.id(name));
    }
}
