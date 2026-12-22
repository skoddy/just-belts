package com.skottie.justbelts.datagen;

import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.registry.ModItems;

import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.PackOutput;
import net.minecraft.data.recipes.RecipeOutput;
import net.minecraft.data.recipes.RecipeProvider;
import net.minecraft.resources.ResourceKey;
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

/** Crafting recipes, without unlock advancements. */
public final class ModRecipes extends RecipeProvider {
    private ModRecipes(HolderLookup.Provider registries, RecipeOutput output) {
        super(registries, output);
    }

    @Override
    protected void buildRecipes() {
        // common tags, so ingots from other mods work too
        Ingredient iron = Ingredient.of(items.getOrThrow(Tags.Items.INGOTS_IRON));
        Ingredient copper = Ingredient.of(items.getOrThrow(Tags.Items.INGOTS_COPPER));
        Ingredient redstone = Ingredient.of(items.getOrThrow(Tags.Items.DUSTS_REDSTONE));
        Ingredient hopper = Ingredient.of(Items.HOPPER);
        Ingredient belt = Ingredient.of(ModItems.SIMPLE_BELT.get());

        shaped("simple_belt", ModItems.SIMPLE_BELT.get(), 8, Map.of('I', iron, 'R', redstone),
                "IRI");
        upgrade("swift_belt", ModItems.SWIFT_BELT.get(), belt, Ingredient.of(items.getOrThrow(Tags.Items.INGOTS_GOLD)));
        upgrade("rapid_belt", ModItems.RAPID_BELT.get(), Ingredient.of(ModItems.SWIFT_BELT.get()),
                Ingredient.of(items.getOrThrow(Tags.Items.GEMS_DIAMOND)));
        upgrade("lightspeed_belt", ModItems.LIGHTSPEED_BELT.get(), Ingredient.of(ModItems.RAPID_BELT.get()),
                Ingredient.of(items.getOrThrow(Tags.Items.ENDER_PEARLS)));
        // the pattern shows the block: one belt in, two out for splitters, the reverse for mergers
        shaped("splitter", ModItems.SPLITTER.get(), 1, Map.of('B', belt, 'I', iron, 'C', copper),
                " B ",
                "ICI");
        shapeless("filter_splitter", ModItems.FILTER_SPLITTER.get(),
                List.of(Ingredient.of(ModItems.SPLITTER.get()), Ingredient.of(Items.COMPARATOR)));
        shaped("merger", ModItems.MERGER.get(), 1, Map.of('B', belt, 'I', iron, 'C', copper),
                "CIC",
                " B ");
        shaped("cargo_lift", ModItems.CARGO_LIFT.get(), 2, Map.of(
                'I', iron, 'B', belt, 'P', Ingredient.of(Items.PISTON)),
                "IBI",
                "IPI",
                "IBI");
        shaped("cargo_port", ModItems.CARGO_PORT.get(), 2, Map.of(
                'C', copper, 'H', hopper),
                "CCC",
                "CHC");
    }

    /** Upgrades eight belts around a core item to the next tier. */
    private void upgrade(String name, ItemLike result, Ingredient previous, Ingredient core) {
        shaped(name, result, 8, Map.of('B', previous, 'X', core),
                "BBB",
                "BXB",
                "BBB");
    }

    private void shaped(String name, ItemLike result, int count, Map<Character, Ingredient> key,
            String... rows) {
        output.accept(key(name), new ShapedRecipe(new Recipe.CommonInfo(true), book(), ShapedRecipePattern.of(key, rows),
                new ItemStackTemplate(result.asItem(), count)), null);
    }

    private void shapeless(String name, ItemLike result, List<Ingredient> ingredients) {
        output.accept(key(name), new ShapelessRecipe(new Recipe.CommonInfo(true), book(), new ItemStackTemplate(result.asItem(), 1),
                ingredients), null);
    }

    private static CraftingRecipe.CraftingBookInfo book() {
        return new CraftingRecipe.CraftingBookInfo(CraftingBookCategory.MISC, "");
    }

    public static ResourceKey<Recipe<?>> key(String name) {
        return ResourceKey.create(Registries.RECIPE, JustBelts.id(name));
    }

    public static final class Runner extends RecipeProvider.Runner {
        public Runner(PackOutput output, CompletableFuture<HolderLookup.Provider> registries) {
            super(output, registries);
        }

        @Override
        protected RecipeProvider createRecipeProvider(HolderLookup.Provider registries, RecipeOutput output) {
            return new ModRecipes(registries, output);
        }

        @Override
        public String getName() {
            return "Recipes - " + JustBelts.MODID;
        }
    }
}
