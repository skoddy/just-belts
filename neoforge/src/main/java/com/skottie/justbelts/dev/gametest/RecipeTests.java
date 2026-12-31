package com.skottie.justbelts.dev.gametest;

import java.util.List;
import java.util.Optional;

import com.skottie.justbelts.registry.ModCreativeTabs;
import com.skottie.justbelts.registry.ModItems;
import com.skottie.justbelts.registry.RegistryEntry;

import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.CreativeModeTab;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.RecipeType;

/** Every item has a recipe and is in the creative tab, except for the hidden ones. */
final class RecipeTests {
    private RecipeTests() {
    }

    static void register() {
        ModGameTests.add("recipe_for_every_item", 5, RecipeTests::everyItem);
        ModGameTests.add("recipe_hidden_items_are_not_in_the_creative_tab", 5, RecipeTests::creativeTab);
        ModGameTests.add("recipe_crafts_belts_and_the_next_tier", 5, RecipeTests::crafts);
    }

    private static void everyItem(GameTestHelper helper) {
        for (RegistryEntry<Item, ? extends Item> item : ModItems.ITEMS.entries()) {
            boolean found = helper.getLevel().recipeAccess().getRecipes().stream()
                    .anyMatch(holder -> holder.value() instanceof CraftingRecipe recipe && holder.id().identifier().getNamespace().equals(item.id().getNamespace())
                            && holder.id().identifier().getPath().equals(item.id().getPath()));
            helper.assertTrue(found != ModItems.HIDDEN.contains(item), (found ? "no recipe for " : "a recipe for ") + item.id());
        }
        helper.succeed();
    }

    private static void creativeTab(GameTestHelper helper) {
        CreativeModeTab tab = ModCreativeTabs.MAIN.get();
        tab.buildContents(new CreativeModeTab.ItemDisplayParameters(helper.getLevel().enabledFeatures(), true, helper.getLevel().registryAccess()));
        for (RegistryEntry<Item, ? extends Item> item : ModItems.ITEMS.entries()) {
            boolean shown = tab.getDisplayItems().stream().anyMatch(stack -> stack.is(item.get()));
            boolean found = tab.getSearchTabDisplayItems().stream().anyMatch(stack -> stack.is(item.get()));
            boolean hidden = ModItems.HIDDEN.contains(item);
            helper.assertTrue(shown != hidden && found != hidden, item.id() + (hidden ? " hidden" : " shown") + " in the creative tab and its search");
        }
        helper.succeed();
    }

    private static ItemStack craft(GameTestHelper helper, int width, int height, List<ItemStack> grid) {
        CraftingInput input = CraftingInput.of(width, height, grid);
        Optional<RecipeHolder<CraftingRecipe>> recipe = helper.getLevel().recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, helper.getLevel());
        return recipe.map(holder -> holder.value().assemble(input)).orElse(ItemStack.EMPTY);
    }

    /** Eight belts around {@code core} make eight of the next tier. */
    private static void upgrades(GameTestHelper helper, Item from, Item core, Item to) {
        ItemStack belt = new ItemStack(from);
        ItemStack made = craft(helper, 3, 3, List.of(belt, belt, belt, belt, new ItemStack(core), belt, belt, belt, belt));
        helper.assertTrue(made.is(to) && made.getCount() == 8, "eight of " + to + ", got " + made);
    }

    private static void crafts(GameTestHelper helper) {
        ItemStack iron = new ItemStack(Items.IRON_INGOT);
        ItemStack copper = new ItemStack(Items.COPPER_INGOT);
        ItemStack belts = craft(helper, 3, 1, List.of(iron, copper, iron));
        helper.assertTrue(belts.is(ModItems.SIMPLE_BELT.get()) && belts.getCount() == 8, "eight belts, got " + belts);
        ItemStack belt = new ItemStack(ModItems.SIMPLE_BELT.get());
        upgrades(helper, ModItems.SIMPLE_BELT.get(), Items.GOLD_INGOT, ModItems.SWIFT_BELT.get());
        upgrades(helper, ModItems.SWIFT_BELT.get(), Items.DIAMOND, ModItems.RAPID_BELT.get());
        upgrades(helper, ModItems.RAPID_BELT.get(), Items.AMETHYST_SHARD, ModItems.LIGHTSPEED_BELT.get());
        ItemStack junction = craft(helper, 3, 2, List.of(ItemStack.EMPTY, belt, ItemStack.EMPTY, iron, copper, iron));
        helper.assertTrue(junction.is(ModItems.CARGO_JUNCTION.get()) && junction.getCount() == 1, "one Cargo Junction, got " + junction);
        ItemStack obsidian = new ItemStack(Items.OBSIDIAN);
        ItemStack cargoVoid = craft(helper, 3, 1, List.of(obsidian, new ItemStack(ModItems.CARGO_JUNCTION.get()), obsidian));
        helper.assertTrue(cargoVoid.is(ModItems.CARGO_VOID.get()) && cargoVoid.getCount() == 1, "one Cargo Void, got " + cargoVoid);
        helper.succeed();
    }
}
