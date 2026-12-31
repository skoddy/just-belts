package com.skottie.justbelts.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import com.mojang.datafixers.util.Either;
import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.client.conveyor.BeltBendControl;
import com.skottie.justbelts.client.filter.ItemCounts;
import com.skottie.justbelts.client.filter.PixelIcons;
import com.skottie.justbelts.client.tooltip.Pictograms;
import com.skottie.justbelts.client.tooltip.TooltipParts;
import com.skottie.justbelts.client.tooltip.TooltipParts.Carrier;
import com.skottie.justbelts.client.tooltip.TooltipParts.Gap;
import com.skottie.justbelts.client.tooltip.TooltipParts.KeyHint;
import com.skottie.justbelts.client.tooltip.TooltipParts.Plain;
import com.skottie.justbelts.client.tooltip.TooltipParts.Pips;
import com.skottie.justbelts.client.tooltip.TooltipParts.Sentence;
import com.skottie.justbelts.client.tooltip.TooltipParts.Spec;
import com.skottie.justbelts.common.ColorLanguage;
import com.skottie.justbelts.common.TooltipKeys;
import com.skottie.justbelts.config.ServerConfig;
import com.skottie.justbelts.conveyor.BeltTier;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.BeltItem;
import com.skottie.justbelts.filter.FilterKeys;
import com.skottie.justbelts.platform.Platform;
import com.skottie.justbelts.platform.WarehouseContent;
import com.skottie.justbelts.registry.ModCreativeTabs;
import com.skottie.justbelts.registry.ModDataComponents;
import com.skottie.justbelts.registry.ModItems;
import com.skottie.linecore.Stock;
import com.skottie.linecore.TransportLine;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Item tooltips built from icons and values.
 * <p>The parts are only created when the tooltip is drawn ({@link #gather}). Vanilla also requests tooltips off-thread
 * for the creative search, where fonts and keys must not be touched.
 */
public final class ItemTooltips {
    private static final int TICKS_PER_MINUTE = 20 * 60;
    /** Items of a cargo warehouse. */
    private static final int LISTED = 5;
    /** Lighter than the signs on the curtains, to be read on a tooltip. */
    private static final int SIGN = 0xFFA0ABB6;
    /** Mods that already add the mod name to tooltips. */
    private static final String[] MOD_NAME_ADDERS = {"jade", "jei", "emi", "rei"};

    private ItemTooltips() {
    }

    /** Adds the mod name. Can run off-thread, so no key state or font access here. */
    public static void addLines(ItemStack stack, List<Component> lines) {
        if (ownLines(stack) > 0 && !lines.isEmpty()) {
            // plain text, so the search finds the block by what it can be
            lines.add(1, functions());
        }
        WarehouseContent content = stack.get(ModDataComponents.WAREHOUSE_CONTENT.get());
        if (content != null && !lines.isEmpty()) {
            lines.addAll(1, contentLines(content.entries()));
        }
        if (BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace().equals(JustBelts.MODID) && !modNameAdded() && !inCreativeInventory()) {
            lines.add(Component.translatable(ModCreativeTabs.MAIN_TITLE_KEY).withStyle(ChatFormatting.BLUE, ChatFormatting.ITALIC));
        }
    }

    /** As on a shulker box. */
    private static List<Component> contentLines(List<WarehouseContent.Entry> entries) {
        List<Component> lines = new ArrayList<>();
        for (WarehouseContent.Entry entry : entries.subList(0, Math.min(LISTED, entries.size()))) {
            lines.add(Component.translatable("item.container.item_count", entry.item().toStack(1).getHoverName(), String.format(Locale.ROOT, "%,d", entry.count()))
                    .withStyle(ChatFormatting.GRAY));
        }
        if (entries.size() > LISTED) {
            lines.add(Component.translatable("item.container.more_items", entries.size() - LISTED).withStyle(ChatFormatting.GRAY, ChatFormatting.ITALIC));
        }
        return lines;
    }

    private static Component functions() {
        return Component.translatable(TooltipKeys.FUNCTIONS).withStyle(ChatFormatting.GRAY);
    }

    /**
     * Moves the line of {@link #addLines} back below the name. The creative inventory puts the names of tabs in between.
     *
     * @param elements what is drawn for {@code lines}, changed
     */
    public static <T> void ownLineUp(ItemStack stack, List<? extends FormattedText> lines, List<T> elements) {
        int at = ownLines(stack) == 0 ? -1 : lines.indexOf(functions());
        if (at > 1 && at < elements.size()) {
            elements.add(1, elements.remove(at));
        }
    }

    /** Lines of {@link #addLines} right below the name, above the drawn parts. */
    public static int ownLines(ItemStack stack) {
        return stack.is(ModItems.CARGO_JUNCTION.get()) ? 1 : 0;
    }

    /** Adds the drawn parts below the name. */
    public static void gather(ItemStack stack, List<Either<FormattedText, TooltipComponent>> elements) {
        List<ClientTooltipComponent> parts = parts(stack);
        if (parts.isEmpty() || elements.isEmpty()) {
            return;
        }
        ownLineUp(stack, elements.stream().map(element -> element.left().orElse(FormattedText.EMPTY)).toList(), elements);
        int below = Math.min(1 + ownLines(stack), elements.size());
        for (int i = 0; i < parts.size(); i++) {
            elements.add(below + i, Either.right(new Carrier(parts.get(i))));
        }
    }

    /** Empty for items of other mods. */
    public static List<ClientTooltipComponent> parts(ItemStack stack) {
        List<ClientTooltipComponent> facts = facts(stack.getItem());
        List<ClientTooltipComponent> parts = new ArrayList<>();
        if (facts.isEmpty()) {
            return parts;
        }
        parts.add(new Gap(3));
        parts.addAll(facts);
        if (!inCreativeInventory()) {
            // the mod name follows, from this mod or another one
            parts.add(new Gap(3));
        }
        return parts;
    }

    private static List<ClientTooltipComponent> facts(Item item) {
        if (item instanceof BeltItem belt) {
            BeltTier tier = ((BeltBlock) belt.getBlock()).tier();
            int perMinute = TICKS_PER_MINUTE * tier.speed() / TransportLine.ITEM_SPACING;
            return List.of(new Pips(tier.ordinal() + 1, BeltTier.values().length, tier.color(), Component.translatable(TooltipKeys.PER_MINUTE, perMinute)),
                    new KeyHint(BeltBendControl.BEND.getTranslatedKeyMessage(), Component.translatable(TooltipKeys.BEND)),
                    withShift(Component.translatable(ModItems.CARGO_SENSOR.get().getDescriptionId()), TooltipKeys.MAKES_SENSOR));
        }
        if (item == ModItems.CARGO_LIFT.get()) {
            return List.of(new Spec(Pictograms.LIFT, TooltipParts.GRAY,
                    Component.translatable(TooltipKeys.BLOCKS, ServerConfig.valueOrDefault(ServerConfig.LIFT_MAX_HEIGHT))));
        }
        if (item == ModItems.CARGO_JUNCTION.get()) {
            return List.of(rule(PixelIcons.BALANCE, "rule.balance"), rule(PixelIcons.PRIORITY, "rule.priority"), rule(PixelIcons.CROSSING, "rule.crossing"));
        }
        if (item == ModItems.CARGO_VOID.get()) {
            return List.of(new Plain(Component.translatable(TooltipKeys.VOIDS).withStyle(ChatFormatting.ITALIC)),
                    new Plain(Component.translatable(TooltipKeys.REDSTONE_LOCK)));
        }
        if (item == ModItems.CARGO_WAREHOUSE.get()) {
            return List.of(new Plain(Component.translatable(TooltipKeys.STACKS, ItemCounts.exact(Stock.STACKS))),
                    withShift(Component.translatable(TooltipKeys.ON_DEMAND), TooltipKeys.ABOUT_ON_DEMAND));
        }
        if (item == ModItems.CARGO_SENSOR.get()) {
            return List.of(new Plain(Component.translatable(TooltipKeys.COMPARATOR)), new Plain(Component.translatable(TooltipKeys.REDSTONE_LOCK)));
        }
        if (item == ModItems.CARGO_PORT.get()) {
            return List.of(new Spec(Pictograms.IN, ColorLanguage.ITEMS_IN, Component.translatable(TooltipKeys.INPUT)),
                    new Spec(Pictograms.OUT, ColorLanguage.ITEMS_OUT, Component.translatable(TooltipKeys.OUTPUT)));
        }
        return List.of();
    }

    /** What Shift explains, and the explanation while it is held. */
    private static ClientTooltipComponent withShift(Component about, String explanation) {
        return Minecraft.getInstance().hasShiftDown() ? new Sentence(Component.translatable(explanation))
                : new KeyHint(Component.translatable(TooltipKeys.SHIFT), about);
    }

    /** A rule of the cargo junction with its sign. */
    private static Spec rule(String[] sign, String key) {
        return new Spec(sign, SIGN, Component.translatable(FilterKeys.key(key)));
    }

    /**
     * The creative tabs already list "Just Belts" below the item name. The search index is built off-thread and keeps
     * the line, so searching by mod name still works.
     */
    private static boolean inCreativeInventory() {
        Minecraft minecraft = Minecraft.getInstance();
        return minecraft.isSameThread() && minecraft.gui.screen() instanceof CreativeModeInventoryScreen;
    }

    private static boolean modNameAdded() {
        for (String mod : MOD_NAME_ADDERS) {
            if (Platform.INSTANCE.isModLoaded(mod)) {
                return true;
            }
        }
        return false;
    }
}
