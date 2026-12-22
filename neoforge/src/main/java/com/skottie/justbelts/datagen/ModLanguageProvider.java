package com.skottie.justbelts.datagen;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.common.TooltipKeys;
import com.skottie.justbelts.compat.jade.JadeTexts;
import com.skottie.justbelts.conveyor.CargoLiftItem;
import com.skottie.justbelts.conveyor.SplitterItem;
import com.skottie.justbelts.filter.FilterKeys;
import com.skottie.justbelts.registry.ModBlocks;
import com.skottie.justbelts.registry.ModCreativeTabs;

import net.minecraft.data.PackOutput;
import net.neoforged.neoforge.common.data.LanguageProvider;

/** All translations are defined here. */
public class ModLanguageProvider extends LanguageProvider {
    public ModLanguageProvider(PackOutput output, String locale) {
        super(output, JustBelts.MODID, locale);
    }

    @Override
    protected void addTranslations() {
        add(FilterKeys.key("sides.legend.in"), "Input");
        add(FilterKeys.key("sides.legend.out"), "Output");
        add(FilterKeys.key("stack.label"), "Stack size");
        add(FilterKeys.key("stack.mode.up_to"), "Up to");
        add(FilterKeys.key("stack.mode.exactly"), "Exactly");
        add(ModCreativeTabs.MAIN_TITLE_KEY, "Just Belts");

        addBlock(ModBlocks.SIMPLE_BELT, "Simple Belt");
        addBlock(ModBlocks.SWIFT_BELT, "Swift Belt");
        addBlock(ModBlocks.RAPID_BELT, "Rapid Belt");
        addBlock(ModBlocks.LIGHTSPEED_BELT, "Lightspeed Belt");
        addBlock(ModBlocks.CARGO_LIFT, "Cargo Lift");
        addBlock(ModBlocks.SPLITTER, "Splitter");
        addBlock(ModBlocks.FILTER_SPLITTER, "Filter Splitter");
        addBlock(ModBlocks.MERGER, "Merger");
        addBlock(ModBlocks.CARGO_PORT, "Cargo Port");

        add(SplitterItem.NOT_ON_THIS_BELT, "Only on a straight belt without a join");
        add(SplitterItem.NOT_ON_A_RAMP, "Not on a ramp");
        add(CargoLiftItem.TOO_HIGH, "This lift is as long as it goes");

        add(TooltipKeys.PER_MINUTE, "%s / min");
        add(TooltipKeys.BLOCKS, "%s blocks");
        add(TooltipKeys.SLOTS, "%s \u00d7 %s");
        add(TooltipKeys.INSERTS, "inserts");
        add(TooltipKeys.EXTRACTS, "extracts");
        add(TooltipKeys.LAY, "Lay");
        add(TooltipKeys.BEND, "Bend");
        add(TooltipKeys.CANCEL, "Cancel");
        add(TooltipKeys.PLACE_ON_BELT, "Place on belt");
        add(TooltipKeys.PLACE_ON_STORAGE, "Place on storage");
        add(TooltipKeys.OPEN_FILTER, "Filter");
        add(TooltipKeys.OPEN_FILTERS, "Filters");
        add(TooltipKeys.STACK, "Stack");
        add(TooltipKeys.ROUTE_TOO_LONG, "%s / %s belts");
        add(TooltipKeys.ROUTE_TOO_STEEP, "Too steep: use a lift");

        add(JadeTexts.CONFIG + "cargo_port", "Cargo port without a belt");
        add(JadeTexts.CONFIG + "junction", "Splitter and merger contents");
        add(JadeTexts.CONFIG + "belt", "Items on a belt");
        add(JadeTexts.CONFIG + "port_on_belt", "Cargo port's name where a belt lies in it");
        add(JadeTexts.ROLE_NEUTRAL, "No belt yet");
        add(JadeTexts.PORT_IN, "%s (In)");
        add(JadeTexts.PORT_OUT, "%s (Out)");
        add(JadeTexts.PORT_UNLINKED, "%s (Not connected)");
        add(JadeTexts.HOLDING, "Holding %s");
        add(JadeTexts.COUNT, "%s× %s");


        add("key.category." + JustBelts.MODID + ".main", "Just Belts");
        add("key." + JustBelts.MODID + ".belt_bend", "Turn the belt's bend");

        String config = JustBelts.MODID + ".configuration.";
        add(config + "title", "Just Belts");
        add(config + "lift", "Cargo lift");
        add(config + "lift.maxHeight", "Most blocks of a lift");
    }
}
