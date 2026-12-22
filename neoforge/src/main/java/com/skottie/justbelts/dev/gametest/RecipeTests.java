package com.skottie.justbelts.dev.gametest;

import java.util.List;
import java.util.Optional;

import com.skottie.justbelts.registry.ModItems;
import com.skottie.justbelts.registry.RegistryEntry;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;

/** Every survival item has a recipe. */
final class RecipeTests {
    private RecipeTests() {
    }

    static void register() {
        ModGameTests.add("recipe_for_every_item", 5, RecipeTests::everyItem);
        ModGameTests.add("recipe_crafts_belts_and_the_next_tier", 5, RecipeTests::crafts);
    }

    private static void everyItem(GameTestHelper helper) {
        for (RegistryEntry<Item, ? extends Item> item : ModItems.ITEMS.entries()) {
            boolean found = helper.getLevel().recipeAccess().getRecipes().stream()
                    .anyMatch(holder -> holder.value() instanceof CraftingRecipe recipe && holder.id().identifier().getNamespace().equals(item.id().getNamespace())
                            && holder.id().identifier().getPath().equals(item.id().getPath()));
            helper.assertTrue(found, "a recipe for " + item.id());
        }
        helper.succeed();
    }

    private static ItemStack craft(GameTestHelper helper, int width, int height, List<ItemStack> grid) {
        CraftingInput input = CraftingInput.of(width, height, grid);
        Optional<RecipeHolder<CraftingRecipe>> recipe = helper.getLevel().recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, helper.getLevel());
        return recipe.map(holder -> holder.value().assemble(input)).orElse(ItemStack.EMPTY);
    }

    private static void crafts(GameTestHelper helper) {
        ItemStack iron = new ItemStack(Items.IRON_INGOT);
        ItemStack belts = craft(helper, 3, 1, List.of(iron, new ItemStack(Items.REDSTONE), iron));
        helper.assertTrue(belts.is(ModItems.SIMPLE_BELT.get()) && belts.getCount() == 8, "eight belts, got " + belts);
        ItemStack belt = new ItemStack(ModItems.SIMPLE_BELT.get());
        ItemStack swift = craft(helper, 3, 3, List.of(belt, belt, belt, belt, new ItemStack(Items.GOLD_INGOT), belt, belt, belt, belt));
        helper.assertTrue(swift.is(ModItems.SWIFT_BELT.get()) && swift.getCount() == 8, "eight Swift Belts, got " + swift);
        ItemStack copper = new ItemStack(Items.COPPER_INGOT);
        ItemStack splitter = craft(helper, 3, 2, List.of(ItemStack.EMPTY, belt, ItemStack.EMPTY, iron, copper, iron));
        helper.assertTrue(splitter.is(ModItems.SPLITTER.get()), "a Splitter, got " + splitter);
        ItemStack merger = craft(helper, 3, 2, List.of(copper, iron, copper, ItemStack.EMPTY, belt, ItemStack.EMPTY));
        helper.assertTrue(merger.is(ModItems.MERGER.get()), "a Merger, got " + merger);
        helper.succeed();
    }
}
