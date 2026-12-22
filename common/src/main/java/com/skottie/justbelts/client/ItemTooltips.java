package com.skottie.justbelts.client;

import java.util.ArrayList;
import java.util.List;

import com.mojang.datafixers.util.Either;
import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.client.conveyor.BeltBendControl;
import com.skottie.justbelts.client.tooltip.TooltipParts.Carrier;
import com.skottie.justbelts.client.tooltip.TooltipParts.Control;
import com.skottie.justbelts.client.tooltip.TooltipParts.Gap;
import com.skottie.justbelts.client.tooltip.TooltipParts.Keys;
import com.skottie.justbelts.client.tooltip.TooltipParts.Name;
import com.skottie.justbelts.client.tooltip.TooltipParts.Pips;
import com.skottie.justbelts.client.tooltip.TooltipParts.Spec;
import com.skottie.justbelts.client.tooltip.TooltipSheets;
import com.skottie.justbelts.common.ColorLanguage;
import com.skottie.justbelts.common.TooltipKeys;
import com.skottie.justbelts.config.ServerConfig;
import com.skottie.justbelts.conveyor.BeltTier;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.BeltItem;
import com.skottie.justbelts.conveyor.FilterSplitterMenu;
import com.skottie.justbelts.filter.ItemFilter;
import com.skottie.justbelts.platform.Platform;
import com.skottie.justbelts.registry.ModCreativeTabs;
import com.skottie.justbelts.registry.ModItems;
import com.skottie.linecore.TransportLine;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.tooltip.ClientTooltipComponent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

/**
 * Item tooltips built from icons and values, with the controls shown while Shift is held.
 * <p>The parts are only created when the tooltip is drawn ({@link #gather}). Vanilla also requests tooltips off-thread
 * for the creative search, where fonts and keys must not be touched.
 */
public final class ItemTooltips {
    private static final int TICKS_PER_MINUTE = 20 * 60;
    /** Mods that already add the mod name to tooltips. */
    private static final String[] MOD_NAME_ADDERS = {"jade", "jei", "emi", "rei"};

    private ItemTooltips() {
    }

    /** Adds the mod name. Can run off-thread, so no key state or font access here. */
    public static void addLines(ItemStack stack, List<Component> lines) {
        if (BuiltInRegistries.ITEM.getKey(stack.getItem()).getNamespace().equals(JustBelts.MODID) && !modNameAdded() && !inCreativeInventory()) {
            lines.add(Component.translatable(ModCreativeTabs.MAIN_TITLE_KEY).withStyle(ChatFormatting.BLUE, ChatFormatting.ITALIC));
        }
    }

    /** Replaces the name line and adds the drawn parts. */
    public static void gather(ItemStack stack, List<Either<FormattedText, TooltipComponent>> elements) {
        if (elements.isEmpty() || elements.getFirst().left().isEmpty()) {
            return;
        }
        List<ClientTooltipComponent> parts = parts(stack, elements.getFirst().left().get(), Minecraft.getInstance().hasShiftDown());
        if (parts.isEmpty()) {
            return;
        }
        elements.set(0, Either.right(new Carrier(parts.getFirst())));
        for (int i = 1; i < parts.size(); i++) {
            elements.add(i, Either.right(new Carrier(parts.get(i))));
        }
    }

    public static List<ClientTooltipComponent> parts(ItemStack stack, FormattedText name, boolean shift) {
        TooltipSheets.Sheet sheet = sheet(stack.getItem());
        List<ClientTooltipComponent> parts = new ArrayList<>();
        if (sheet.isEmpty()) {
            return parts;
        }
        parts.add(new Name(name, !sheet.controls().isEmpty(), shift));
        parts.add(new Gap(2));
        parts.addAll(sheet.facts());
        if (shift && !sheet.controls().isEmpty()) {
            int column = sheet.controls().stream().mapToInt(control -> Keys.width(Minecraft.getInstance().font, control.keys())).max().orElse(0);
            parts.add(new Gap(3));
            for (TooltipSheets.Row control : sheet.controls()) {
                parts.add(new Control(control.keys(), control.effect(), column));
            }
        }
        return parts;
    }

    private static TooltipSheets.Sheet sheet(Item item) {
        Options options = Minecraft.getInstance().options;
        Keys.Key use = Keys.Key.of(options.keyUse);
        Keys.Key sneak = Keys.Key.of(options.keyShift);
        TooltipSheets.Sheet sheet = new TooltipSheets.Sheet();
        if (item instanceof BeltItem belt) {
            BeltTier tier = ((BeltBlock) belt.getBlock()).tier();
            int perMinute = TICKS_PER_MINUTE * tier.speed() / TransportLine.ITEM_SPACING;
            sheet.fact(new Pips(tier.ordinal() + 1, BeltTier.values().length, tier.color(), Component.translatable(TooltipKeys.PER_MINUTE, perMinute)));
            sheet.control(TooltipKeys.LAY, use);
            sheet.control(TooltipKeys.BEND, Keys.Key.of(BeltBendControl.BEND));
            sheet.control(TooltipKeys.CANCEL, sneak, use);
        } else if (item == ModItems.CARGO_LIFT.get()) {
            sheet.fact(TooltipSheets.spec(TooltipSheets.LIFT, TooltipSheets.GRAY,
                    value(Component.translatable(TooltipKeys.BLOCKS, ServerConfig.valueOrDefault(ServerConfig.LIFT_MAX_HEIGHT)))));
            sheet.control(TooltipKeys.STACK, use);
        } else if (item == ModItems.SPLITTER.get()) {
            sheet.fact(TooltipSheets.spec(TooltipSheets.OUTPUTS, TooltipSheets.GRAY, value(Component.literal("3"))));
            sheet.control(TooltipKeys.PLACE_ON_BELT, use);
        } else if (item == ModItems.FILTER_SPLITTER.get()) {
            sheet.fact(TooltipSheets.spec(TooltipSheets.OUTPUTS, TooltipSheets.GRAY, value(Component.literal(Integer.toString(FilterSplitterMenu.OUTPUTS)))));
            sheet.fact(TooltipSheets.spec(TooltipSheets.FUNNEL, TooltipSheets.GRAY,
                    value(Component.translatable(TooltipKeys.SLOTS, ItemFilter.SLOTS, FilterSplitterMenu.OUTPUTS))));
            sheet.control(TooltipKeys.PLACE_ON_BELT, use);
            sheet.control(TooltipKeys.OPEN_FILTERS, use);
        } else if (item == ModItems.MERGER.get()) {
            sheet.fact(TooltipSheets.spec(TooltipSheets.INPUTS, TooltipSheets.GRAY, value(Component.literal("3"))));
            sheet.control(TooltipKeys.PLACE_ON_BELT, use);
        } else if (item == ModItems.CARGO_PORT.get()) {
            sheet.fact(TooltipSheets.spec(TooltipSheets.IN, ColorLanguage.ITEMS_IN,
                    new Spec.Value(Component.translatable(TooltipKeys.INSERTS), ColorLanguage.ITEMS_IN)));
            sheet.fact(TooltipSheets.spec(TooltipSheets.OUT, ColorLanguage.ITEMS_OUT,
                    new Spec.Value(Component.translatable(TooltipKeys.EXTRACTS), ColorLanguage.ITEMS_OUT)));
            sheet.control(TooltipKeys.PLACE_ON_STORAGE, use);
            sheet.control(TooltipKeys.OPEN_FILTER, use);
        }
        return sheet;
    }

    private static Spec.Value value(Component text) {
        return new Spec.Value(text, ColorLanguage.TEXT_HIGHLIGHT);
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
