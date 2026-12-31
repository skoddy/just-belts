package com.skottie.justbelts.datagen;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.common.TooltipKeys;
import com.skottie.justbelts.compat.jade.JadeTexts;
import com.skottie.justbelts.conveyor.CargoJunctionItem;
import com.skottie.justbelts.conveyor.CargoLiftItem;
import com.skottie.justbelts.conveyor.CargoSensorItem;
import com.skottie.justbelts.filter.FilterKeys;
import com.skottie.justbelts.port.CargoPortItem;
import com.skottie.justbelts.registry.ModBlocks;
import com.skottie.justbelts.registry.ModItems;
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
        add(FilterKeys.key("stack.label"), "Stack size");
        add(FilterKeys.key("stack.tank"), "Fluids: %s mB");
        add(FilterKeys.key("stack.parcel"), "Send as parcels");
        add(FilterKeys.key("stack.mode.up_to"), "Up to");
        add(FilterKeys.key("stack.mode.exactly"), "Exactly");
        add(FilterKeys.key("junction.none"), "Cargo Junction");
        add(FilterKeys.key("junction.splitter"), "Splitter");
        add(FilterKeys.key("junction.filter_splitter"), "Filter Splitter");
        add(FilterKeys.key("junction.merger"), "Merger");
        add(FilterKeys.key("junction.balancer"), "Balancer");
        add(FilterKeys.key("junction.overflow_splitter"), "Overflow Splitter");
        add(FilterKeys.key("junction.priority_merger"), "Priority Merger");
        add(FilterKeys.key("junction.priority_balancer"), "Priority Balancer");
        add(FilterKeys.key("junction.crossing"), "Crossing");
        add(FilterKeys.key("rule.balance"), "Balance");
        add(FilterKeys.key("rule.priority"), "Priority");
        add(FilterKeys.key("rule.crossing"), "Crossing");
        add(FilterKeys.key("rule.first"), "Goes first");
        add(FilterKeys.key("join.out"), "Gives to the other junction");
        add(FilterKeys.key("join.in"), "Takes from the other junction");
        add(FilterKeys.key("join.apart"), "Not joined");
        add(FilterKeys.key("join.row"), "Shift: whole row");
        add(FilterKeys.key("to_warehouse"), "Send to Warehouse");
        add(FilterKeys.key("order.on"), "On Demand: On");
        add(FilterKeys.key("order.off"), "On Demand: Off");
        add(FilterKeys.key("order.connected"), "Warehouse Connected");
        add(FilterKeys.key("order.not_connected"), "Connect a Warehouse first");
        add(FilterKeys.key("order.state.connected"), "In stock");
        add(FilterKeys.key("order.state.filter"), "No path for this item");
        add(FilterKeys.key("order.state.filter.hint"), "Check the filters");
        add(FilterKeys.key("order.state.not_in_stock"), "Not in stock");
        add(FilterKeys.key("order.amount"), "Amount to keep in the machine");
        add(FilterKeys.key("order.suggested"), "Suggested: %s");
        add(FilterKeys.key("order.first"), "Set Prio");
        add(FilterKeys.key("order.copy"), "Copy settings");
        add(FilterKeys.key("order.paste"), "Paste");
        add(FilterKeys.key("warehouse.used"), "%s / %s stacks");
        add(ModCreativeTabs.MAIN_TITLE_KEY, "Just Belts");

        addBlock(ModBlocks.SIMPLE_BELT, "Simple Belt");
        addBlock(ModBlocks.SWIFT_BELT, "Swift Belt");
        addBlock(ModBlocks.RAPID_BELT, "Rapid Belt");
        addBlock(ModBlocks.LIGHTSPEED_BELT, "Lightspeed Belt");
        addBlock(ModBlocks.CARGO_LIFT, "Cargo Lift");
        addBlock(ModBlocks.CARGO_JUNCTION, "Cargo Junction");
        addBlock(ModBlocks.CARGO_VOID, "Cargo Void");
        addBlock(ModBlocks.CARGO_PORT, "Cargo Port");
        addBlock(ModBlocks.CARGO_WAREHOUSE, "Cargo Warehouse");
        add(ModItems.CARGO_SENSOR.get().getDescriptionId(), "Cargo Sensor");
        add(ModItems.TANK_PACKAGE.get().getDescriptionId(), "Fluid Package");

        add(CargoSensorItem.ONLY_ON_A_STRAIGHT_BELT, "Only on a straight, level belt");
        add(CargoSensorItem.NOT_ON_A_CARGO_PORT, "Not on a cargo port");
        add(CargoPortItem.NO_CURVE, "No curve at a cargo port");
        add(CargoJunctionItem.NOT_ON_A_RAMP, "Not on a ramp");
        add(CargoJunctionItem.NOT_ON_A_CARGO_PORT, "Not on a cargo port");
        add(CargoLiftItem.TOO_HIGH, "This lift is as long as it goes");

        add(TooltipKeys.PER_MINUTE, "%s / min");
        add(TooltipKeys.BLOCKS, "%s blocks");
        add(TooltipKeys.STACKS, "%s stacks");
        add(TooltipKeys.INPUT, "Input");
        add(TooltipKeys.OUTPUT, "Output");
        add(TooltipKeys.VOIDS, "Nothing escapes the void");
        add(TooltipKeys.SHIFT, "Shift");
        add(TooltipKeys.MAKES_SENSOR, "Right-click a belt with redstone dust to turn it into a Cargo Sensor.");
        add(TooltipKeys.ON_DEMAND, "On Demand");
        add(TooltipKeys.ABOUT_ON_DEMAND, "Needed for On Demand delivery. Send your items to the warehouse and activate On Demand in a Cargo Port. "
                + "Items then arrive on time without filling the belts.");
        add(TooltipKeys.COMPARATOR, "Comparator 1\u201315");
        add(TooltipKeys.REDSTONE_LOCK, "Redstone lock");
        add(TooltipKeys.BEND, "Bend");
        add(TooltipKeys.FUNCTIONS, "Splitter, Merger, Balancer, Crossing");
        add(TooltipKeys.ROUTE_TOO_LONG, "%s / %s belts");
        add(TooltipKeys.ROUTE_TOO_STEEP, "Too steep: use a lift");

        add(JadeTexts.CONFIG + "cargo_port", "Cargo port without a belt");
        add(JadeTexts.CONFIG + "junction", "Cargo junction's function and contents");
        add(JadeTexts.CONFIG + "belt", "Items on a belt");
        add(JadeTexts.CONFIG + "warehouse", "Cargo warehouse's contents");
        add(JadeTexts.CONFIG + "port_on_belt", "Cargo port's name where a belt lies in it");
        add(JadeTexts.ROLE_NEUTRAL, "No belt yet");
        add(JadeTexts.PORT_IN, "%s (In)");
        add(JadeTexts.PORT_OUT, "%s (Out)");
        add(JadeTexts.PORT_UNLINKED, "%s (Not connected)");
        add(JadeTexts.HOLDING, "Holding %s");
        add(JadeTexts.COUNT, "%s× %s");
        add(JadeTexts.AMOUNT, "%s mB %s");
        add(JadeTexts.COMPARATOR, "Comparator %s");
        add(JadeTexts.LOCKED, "Locked");


        add("key.category." + JustBelts.MODID + ".main", "Just Belts");
        add("key." + JustBelts.MODID + ".belt_bend", "Turn the belt's bend");

        String config = JustBelts.MODID + ".configuration.";
        add(config + "title", "Just Belts");
        add(config + "lift", "Cargo lift");
        add(config + "lift.maxHeight", "Most blocks of a lift");
    }
}
