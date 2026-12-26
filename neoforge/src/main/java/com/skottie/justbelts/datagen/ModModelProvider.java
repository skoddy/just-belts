package com.skottie.justbelts.datagen;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.function.BiConsumer;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.client.conveyor.BeltModel;
import com.skottie.justbelts.client.model.NeoForgeBeltModel;
import com.skottie.justbelts.conveyor.BeltEnd;
import com.skottie.justbelts.conveyor.BeltLinks;
import com.skottie.justbelts.conveyor.BeltShape;
import com.skottie.justbelts.conveyor.BeltTier;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.CargoJunctionBlock;
import com.skottie.justbelts.conveyor.CargoLiftBlock;
import com.skottie.justbelts.conveyor.CargoVoidBlock;
import com.skottie.justbelts.conveyor.GateLink;
import com.skottie.justbelts.conveyor.LiftPart;
import com.skottie.justbelts.port.CargoPortSide;
import com.skottie.justbelts.port.CargoPortBlock;
import com.skottie.justbelts.port.PortStore;
import com.skottie.justbelts.registry.ModBlocks;
import com.skottie.justbelts.registry.ModItems;

import net.minecraft.client.color.item.Constant;
import net.minecraft.client.data.models.BlockModelGenerators;
import net.minecraft.client.data.models.ItemModelGenerators;
import net.minecraft.client.data.models.ModelProvider;
import net.minecraft.client.data.models.MultiVariant;
import net.minecraft.client.data.models.blockstates.BlockModelDefinitionGenerator;
import net.minecraft.client.data.models.blockstates.ConditionBuilder;
import net.minecraft.client.data.models.blockstates.MultiPartGenerator;
import net.minecraft.client.data.models.model.ItemModelUtils;
import net.minecraft.client.data.models.model.ModelLocationUtils;
import net.minecraft.client.data.models.model.ModelTemplate;
import net.minecraft.client.data.models.model.TextureMapping;
import net.minecraft.client.data.models.model.TextureSlot;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelDispatcher;
import net.minecraft.client.renderer.block.dispatch.VariantMutator;
import net.minecraft.client.renderer.block.dispatch.multipart.KeyValueCondition;
import net.minecraft.client.resources.model.sprite.Material;
import net.minecraft.core.Direction;
import net.minecraft.data.PackOutput;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.EnumProperty;

/** Block states and item models. Assembles the blocks from the model parts in {@code models/block}. */
public class ModModelProvider extends ModelProvider {
    private static final TextureSlot BELT_SURFACE = TextureSlot.create("belt");
    /** Models face north. Uses a fixed order for reproducible output. */
    private static final Map<Direction, VariantMutator> FACINGS = new EnumMap<>(Map.of(
            Direction.NORTH, BlockModelGenerators.NOP, Direction.EAST, BlockModelGenerators.Y_ROT_90,
            Direction.SOUTH, BlockModelGenerators.Y_ROT_180, Direction.WEST, BlockModelGenerators.Y_ROT_270));

    /** Belt ends, treated like block properties by {@link BeltModel}. */
    private static final EnumProperty<BeltEnd> BACK = EnumProperty.create(BeltModel.BACK, BeltEnd.class);
    private static final EnumProperty<BeltEnd> FRONT = EnumProperty.create(BeltModel.FRONT, BeltEnd.class);
    /** Modeled for an end to the north. */
    private static final Identifier BELT_CAP = JustBelts.id("block/belt_cap");
    private static final Identifier BELT_CAP_HIGH = JustBelts.id("block/belt_cap_high");
    /** Modeled for a store to the north. */
    private static final Identifier PORT = JustBelts.id("block/cargo_port");
    private static final Identifier PORT_CURTAIN = JustBelts.id("block/cargo_port_curtain");

    /**
     * Sides are modeled facing north and rotated. Links have one model per side, because each uses a different tint
     * index.
     */
    private static final Identifier ENTRANCE_BODY = JustBelts.id("block/entrance_body");
    private static final Identifier ENTRANCE_OPEN = JustBelts.id("block/entrance_side_open");
    private static final Identifier ENTRANCE_PLAIN_REST = JustBelts.id("block/entrance_sides_plain_rest");
    private static final Identifier ENTRANCE_CURTAIN = JustBelts.id("block/entrance_curtain");
    private static final Identifier ENTRANCE_LAMP_WRONG = JustBelts.id("block/entrance_lamp_wrong");

    public ModModelProvider(PackOutput output) {
        super(output, JustBelts.MODID);
    }

    @Override
    protected void registerModels(BlockModelGenerators blockModels, ItemModelGenerators itemModels) {
        conveyorBelt(blockModels, ModBlocks.SIMPLE_BELT.get(), "belt_");
        beltTier(blockModels, "swift_belt");
        beltTier(blockModels, "rapid_belt");
        beltTier(blockModels, "lightspeed_belt");
        conveyorBelt(blockModels, ModBlocks.SWIFT_BELT.get(), "swift_belt_");
        conveyorBelt(blockModels, ModBlocks.RAPID_BELT.get(), "rapid_belt_");
        conveyorBelt(blockModels, ModBlocks.LIGHTSPEED_BELT.get(), "lightspeed_belt_");
        beltItem(itemModels, ModItems.SIMPLE_BELT.get(), "belt_straight", BeltTier.SIMPLE);
        beltItem(itemModels, ModItems.SWIFT_BELT.get(), "swift_belt_straight", BeltTier.SWIFT);
        beltItem(itemModels, ModItems.RAPID_BELT.get(), "rapid_belt_straight", BeltTier.RAPID);
        beltItem(itemModels, ModItems.LIGHTSPEED_BELT.get(), "lightspeed_belt_straight", BeltTier.LIGHTSPEED);
        cargoLift(blockModels, itemModels);
        cargoPort(blockModels, itemModels);
        junction(blockModels, itemModels);
        cargoVoid(blockModels, itemModels);
        itemModels.itemModelOutput.accept(ModItems.CARGO_SENSOR.get(), ItemModelUtils.composite(
                ItemModelUtils.plainModel(JustBelts.id("block/cargo_sensor_item")), ItemModelUtils.plainModel(JustBelts.id("block/cargo_sensor_item_lamps"))));
        // drawn as its content everywhere the mod shows it
        itemModels.itemModelOutput.accept(ModItems.TANK_PACKAGE.get(), ItemModelUtils.plainModel(ModelLocationUtils.getModelLocation(Blocks.GLASS)));
        // dev blocks are plain cubes and not part of the release jar
        getKnownBlocks().filter(block -> ModBlocks.BLOCKS.entries().stream().noneMatch(entry -> block.is(entry.key())))
                .forEach(block -> blockModels.createTrivialCube(block.value()));
    }

    private static void beltItem(ItemModelGenerators itemModels, Item item, String model, BeltTier tier) {
        itemModels.itemModelOutput.accept(item, ItemModelUtils.composite(
                ItemModelUtils.tintedModel(JustBelts.id("block/" + model), new Constant(tier.color())),
                ItemModelUtils.tintedModel(JustBelts.id("block/" + model + "_body"), new Constant(tier.color()))));
    }

    /**
     * Belt models. Each shape has two parts: the surface with smooth lighting, and the body without ambient occlusion.
     * A falling ramp is a rotated rising ramp with a reversed texture.
     */
    private static void conveyorBelt(BlockModelGenerators blockModels, Block block, String models) {
        BeltParts parts = new BeltParts(block, JustBelts.id("block/" + models + "straight"));
        String bodies = "belt_";
        for (Direction facing : FACINGS.keySet()) {
            // caps for free ends, one block higher at the upper end of a ramp
            for (BeltShape shape : BeltShape.values()) {
                parts.with(BlockModelGenerators.condition().term(BeltBlock.FACING, facing).term(BeltBlock.SHAPE, shape)
                        .term(FRONT, BeltEnd.CAP),
                        BlockModelGenerators.plainVariant(shape == BeltShape.RAMP_UP ? BELT_CAP_HIGH : BELT_CAP).with(FACINGS.get(facing)));
                parts.with(BlockModelGenerators.condition().term(BeltBlock.FACING, facing).term(BeltBlock.SHAPE, shape)
                        .term(BACK, BeltEnd.CAP),
                        BlockModelGenerators.plainVariant(shape == BeltShape.RAMP_DOWN ? BELT_CAP_HIGH : BELT_CAP).with(FACINGS.get(facing.getOpposite())));
                // connection into the opening of an entrance block, one block higher at the upper end of a ramp
                String front = shape == BeltShape.RAMP_UP ? "reach_front_high" : "reach_front";
                String back = shape == BeltShape.RAMP_DOWN ? "reach_back_high" : "reach_back";
                Direction backWay = shape == BeltShape.CURVE_RIGHT ? facing.getCounterClockWise() : shape == BeltShape.CURVE_LEFT ? facing.getClockWise() : facing;
                for (var reach : List.of(Map.entry(FRONT, Map.entry(front, facing)), Map.entry(BACK, Map.entry(back, backWay)))) {
                    var when = BlockModelGenerators.condition().term(BeltBlock.FACING, facing).term(BeltBlock.SHAPE, shape)
                            .term(reach.getKey(), BeltEnd.GATE);
                    String name = reach.getValue().getKey();
                    VariantMutator turn = FACINGS.get(reach.getValue().getValue());
                    parts.with(when, BlockModelGenerators.plainVariant(JustBelts.id("block/" + models + name)).with(turn));
                    parts.with(when, BlockModelGenerators.plainVariant(JustBelts.id("block/" + bodies + name + "_body")).with(turn));
                }
            }
            for (BeltShape shape : BeltShape.values()) {
                Direction turned = shape == BeltShape.RAMP_DOWN ? facing.getOpposite() : facing;
                if (shape.isRamp()) {
                    // ramps depend on both ends
                    for (String foot : RAMP_ENDS.keySet()) {
                        for (String head : RAMP_ENDS.keySet()) {
                            boolean rising = shape == BeltShape.RAMP_UP;
                            var when = ends(facing, shape, RAMP_ENDS.get(rising ? foot : head), RAMP_ENDS.get(rising ? head : foot));
                            parts.with(when, BlockModelGenerators.plainVariant(JustBelts.id("block/" + models + shape.getSerializedName()
                                    + "_" + foot + "_" + head)).with(FACINGS.get(turned)));
                            parts.with(when, BlockModelGenerators.plainVariant(JustBelts.id("block/" + bodies + "ramp_" + foot + "_" + head + "_body"))
                                    .with(FACINGS.get(turned)));
                        }
                    }
                    continue;
                }
                // level belts next to ramps
                String name = shape.getSerializedName();
                for (String back : LEVEL_ENDS.keySet()) {
                    for (String front : LEVEL_ENDS.keySet()) {
                        String bent = name + levelEnds(back, front);
                        var when = ends(facing, shape, LEVEL_ENDS.get(back), LEVEL_ENDS.get(front));
                        parts.with(when, BlockModelGenerators.plainVariant(JustBelts.id("block/" + models + bent)).with(FACINGS.get(turned)));
                        // separate per tier for resource packs
                        String body = bent.equals("straight") ? models : bodies;
                        parts.with(when, BlockModelGenerators.plainVariant(JustBelts.id("block/" + body + bent + "_body")).with(FACINGS.get(turned)));
                    }
                }
            }
        }
        beltPort(parts);
        beltSensor(parts);
        blockModels.blockStateOutput.accept(parts);
    }

    /** Ramp mesh names and the ends they are used for. Unconnected ramps are round. */
    private static final Map<String, BeltEnd[]> RAMP_ENDS = ends(Map.of("plain", BeltEnd.PLAIN, "level", BeltEnd.LEVEL, "turn", BeltEnd.TURN), "round");
    /** Level belt mesh names and the ends they are used for. Everything else is flat. */
    private static final Map<String, BeltEnd[]> LEVEL_ENDS = ends(Map.of("up", BeltEnd.UP, "down", BeltEnd.DOWN), "flat");

    /** Adds all remaining ends as {@code other}. */
    private static Map<String, BeltEnd[]> ends(Map<String, BeltEnd> named, String other) {
        Map<String, BeltEnd[]> ends = new TreeMap<>();
        named.forEach((name, end) -> ends.put(name, new BeltEnd[] {end}));
        ends.put(other, Arrays.stream(BeltEnd.values()).filter(end -> !named.containsValue(end)).toArray(BeltEnd[]::new));
        return ends;
    }

    private static ConditionBuilder ends(Direction facing, BeltShape shape, BeltEnd[] back, BeltEnd[] front) {
        return BlockModelGenerators.condition().term(BeltBlock.FACING, facing).term(BeltBlock.SHAPE, shape)
                .term(BACK, back[0], Arrays.copyOfRange(back, 1, back.length))
                .term(FRONT, front[0], Arrays.copyOfRange(front, 1, front.length));
    }

    private static String levelEnds(String back, String front) {
        return back.equals("flat") && front.equals("flat") ? "" : "_" + back + "_" + front;
    }

    /** Models of the other tiers, which only replace the textures. */
    private static void beltTier(BlockModelGenerators blockModels, String tier) {
        for (BeltShape shape : BeltShape.values()) {
            String name = shape.getSerializedName();
            if (shape.isRamp()) {
                for (String foot : RAMP_ENDS.keySet()) {
                    for (String head : RAMP_ENDS.keySet()) {
                        beltTierModel(blockModels, tier, name + "_" + foot + "_" + head, shape == BeltShape.RAMP_DOWN ? tier + "_reverse" : tier);
                    }
                }
            } else {
                for (String back : LEVEL_ENDS.keySet()) {
                    for (String front : LEVEL_ENDS.keySet()) {
                        beltTierModel(blockModels, tier, name + levelEnds(back, front), tier);
                    }
                }
            }
        }
        beltTierModel(blockModels, tier, "straight_body", tier);
        for (String reach : REACHES) {
            beltTierModel(blockModels, tier, reach, tier);
        }
    }

    /** Connections into an entrance block at both ends, level and one block higher. */
    private static final List<String> REACHES = List.of("reach_front", "reach_back", "reach_front_high", "reach_back_high");

    private static void beltTierModel(BlockModelGenerators blockModels, String tier, String name, String surface) {
        new ModelTemplate(Optional.of(JustBelts.id("block/belt_" + name)), Optional.empty(), BELT_SURFACE).create(
                JustBelts.id("block/" + tier + "_" + name), TextureMapping.singleSlot(BELT_SURFACE, new Material(JustBelts.id("block/" + surface))),
                blockModels.modelOutput);
    }

    /**
     * Lift models. Ends are entrance blocks with one opening and a hatch towards the shaft. The lamps are blue at the
     * inlet, orange at the outlet and red if something is connected the wrong way ({@link CargoLiftBlock#LINK}). Only
     * single blocks and the item have a static curtain, otherwise it is animated.
     */
    private static void cargoLift(BlockModelGenerators blockModels, ItemModelGenerators itemModels) {
        Block block = ModBlocks.CARGO_LIFT.get();
        MultiPartGenerator parts = MultiPartGenerator.multiPart(block);
        Identifier hatchUp = JustBelts.id("block/entrance_body_hatch_up");
        Identifier hatchDown = JustBelts.id("block/entrance_body_hatch_down");
        Identifier flaps = JustBelts.id("block/entrance_flaps");
        Identifier none = JustBelts.id("block/entrance_lamp_none");
        Identifier noneGlass = glass(none);
        for (Direction facing : Direction.Plane.HORIZONTAL) {
            VariantMutator turn = FACINGS.get(facing);
            parts.with(BlockModelGenerators.condition().term(CargoLiftBlock.FACING, facing).term(CargoLiftBlock.PART, LiftPart.SHAFT),
                    BlockModelGenerators.plainVariant(JustBelts.id("block/lift_shaft")).with(turn));
            for (LiftPart end : List.of(LiftPart.INLET, LiftPart.OUTLET)) {
                // the shaft reaches into the hatch
                for (boolean down : new boolean[] {false, true}) {
                    parts.with(BlockModelGenerators.condition().term(CargoLiftBlock.FACING, facing).term(CargoLiftBlock.PART, end).term(CargoLiftBlock.DOWN, down),
                            BlockModelGenerators.plainVariant(JustBelts.id("block/lift_shaft_" + (end == LiftPart.bottom(down) ? "low" : "high"))).with(turn));
                }
            }
            // from here on facing is the port side
            for (LiftPart end : List.of(LiftPart.SINGLE, LiftPart.INLET, LiftPart.OUTLET)) {
                for (Identifier model : List.of(ENTRANCE_OPEN, ENTRANCE_PLAIN_REST)) {
                    parts.with(BlockModelGenerators.condition().term(CargoLiftBlock.PORT, facing).term(CargoLiftBlock.PART, end),
                            BlockModelGenerators.plainVariant(model).with(turn));
                }
            }
            var single = BlockModelGenerators.condition().term(CargoLiftBlock.PORT, facing)
                    .term(CargoLiftBlock.PART, LiftPart.SINGLE);
            lamp(parts::with, single, none, turn);
            for (Identifier model : List.of(ENTRANCE_CURTAIN, flaps, hatchUp)) {
                parts.with(single, BlockModelGenerators.plainVariant(model).with(turn));
            }
            liftLamp(parts, facing, LiftPart.INLET, "in");
            liftLamp(parts, facing, LiftPart.OUTLET, "out");
            liftEnd(parts, facing, LiftPart.INLET, false, hatchUp);
            liftEnd(parts, facing, LiftPart.OUTLET, true, hatchUp);
            liftEnd(parts, facing, LiftPart.INLET, true, hatchDown);
            liftEnd(parts, facing, LiftPart.OUTLET, false, hatchDown);
        }
        blockModels.blockStateOutput.accept(parts);
        itemModels.itemModelOutput.accept(ModItems.CARGO_LIFT.get(), ItemModelUtils.composite(ItemModelUtils.plainModel(hatchUp),
                ItemModelUtils.plainModel(ENTRANCE_OPEN), ItemModelUtils.plainModel(ENTRANCE_PLAIN_REST), ItemModelUtils.plainModel(none),
                ItemModelUtils.plainModel(noneGlass),
                ItemModelUtils.plainModel(ENTRANCE_CURTAIN), ItemModelUtils.plainModel(flaps)));
    }

    /** Lamps for a link state, plus the belt piece if a block is directly connected. */
    private static void liftLamp(MultiPartGenerator parts, Direction port, LiftPart part, String role) {
        for (GateLink link : GateLink.values()) {
            lamp(parts::with, BlockModelGenerators.condition().term(CargoLiftBlock.PORT, port).term(CargoLiftBlock.PART, part)
                    .term(CargoLiftBlock.LINK, link), entranceLamp(link, role), FACINGS.get(port));
        }
        parts.with(BlockModelGenerators.condition().term(CargoLiftBlock.PORT, port).term(CargoLiftBlock.PART, part)
                .term(CargoLiftBlock.LINK, GateLink.JOINED), BlockModelGenerators.plainVariant(link(port)));
    }

    private static Identifier entranceLamp(GateLink link, String role) {
        return switch (link) {
            case LINKED, JOINED -> JustBelts.id("block/entrance_lamp_" + role);
            case NONE -> JustBelts.id("block/entrance_lamp_" + role + "_dim");
            case WRONG -> ENTRANCE_LAMP_WRONG;
        };
    }

    /** One model per side, because the tint index differs. */
    private static Identifier link(Direction side) {
        return JustBelts.id("block/entrance_link_" + side.getSerializedName());
    }

    /** A little smaller, so a belt's own piece hides it. */
    private static Identifier junctionLink(Direction side) {
        return JustBelts.id("block/junction_link_" + side.getSerializedName());
    }

    private static void liftEnd(MultiPartGenerator parts, Direction port, LiftPart part, boolean down, Identifier body) {
        parts.with(BlockModelGenerators.condition().term(CargoLiftBlock.PORT, port).term(CargoLiftBlock.PART, part)
                .term(CargoLiftBlock.DOWN, down), BlockModelGenerators.plainVariant(body).with(FACINGS.get(port)));
    }

    private static void cargoPort(BlockModelGenerators blockModels, ItemModelGenerators itemModels) {
        MultiPartGenerator parts = MultiPartGenerator.multiPart(ModBlocks.CARGO_PORT.get());
        for (Direction gate : FACINGS.keySet()) {
            VariantMutator store = FACINGS.get(gate.getOpposite());
            var when = BlockModelGenerators.condition().term(CargoPortBlock.FACING, gate);
            for (Identifier model : List.of(PORT, PORT_CURTAIN)) {
                parts.with(when, BlockModelGenerators.plainVariant(model).with(store));
            }
            lamp(parts::with, when, portLamp("none"), store);
        }
        blockModels.blockStateOutput.accept(parts);
        itemModels.itemModelOutput.accept(ModItems.CARGO_PORT.get(), ItemModelUtils.plainModel(JustBelts.id("block/cargo_port_item")));
    }

    /** Adds a lamp and the glass covering it. */
    private static void lamp(BiConsumer<ConditionBuilder, MultiVariant> parts, ConditionBuilder when, Identifier lamp, VariantMutator turn) {
        parts.accept(when, BlockModelGenerators.plainVariant(lamp).with(turn));
        parts.accept(when, BlockModelGenerators.plainVariant(glass(lamp)).with(turn));
    }

    private static Identifier portLamp(String name) {
        return JustBelts.id("block/cargo_port_lamp_" + name);
    }

    /**
     * {@code entrance_lamp_x} belongs to {@code entrance_glass_x}, {@code cargo_port_lamp_x} to {@code
     * cargo_port_glass_x}.
     */
    private static Identifier glass(Identifier lamp) {
        return lamp.withPath(lamp.getPath().replace("_lamp_", "_glass_"));
    }

    /**
     * Port on a belt. The lamps are blue for inputs, orange for outputs, red if the belt is neither, and off if the
     * port is not linked ({@link BeltBlock#UNLINKED}). The curtain is animated.
     */
    private static void beltPort(BeltParts parts) {
        for (Direction store : FACINGS.keySet()) {
            CargoPortSide side = CargoPortSide.towards(store);
            parts.with(BlockModelGenerators.condition().term(BeltBlock.PORT, side), BlockModelGenerators.plainVariant(PORT).with(FACINGS.get(store)));
            lamp(parts::with, BlockModelGenerators.condition().term(BeltBlock.PORT, side).term(BeltBlock.UNLINKED, true),
                    portLamp("none"), FACINGS.get(store));
            for (Direction facing : FACINGS.keySet()) {
                for (BeltShape shape : BeltShape.values()) {
                    String lamp = switch (PortStore.byBelt(BeltLinks.pack(facing, shape), store.getOpposite())) {
                        case INPUT -> "in";
                        case OUTPUT -> "out";
                        case NEUTRAL -> "wrong";
                    };
                    lamp(parts::with, BlockModelGenerators.condition().term(BeltBlock.PORT, side).term(BeltBlock.FACING, facing)
                            .term(BeltBlock.SHAPE, shape).term(BeltBlock.UNLINKED, false), portLamp(lamp), FACINGS.get(store));
                }
            }
        }
    }

    /** The two heads of a sensor and their lamps, lit while a signal stops the belt. */
    private static void beltSensor(BeltParts parts) {
        for (Direction facing : FACINGS.keySet()) {
            parts.with(BlockModelGenerators.condition().term(BeltBlock.PORT, CargoPortSide.SENSOR).term(BeltBlock.FACING, facing),
                    BlockModelGenerators.plainVariant(JustBelts.id("block/cargo_sensor")).with(FACINGS.get(facing)));
            for (boolean stopped : new boolean[] {false, true}) {
                parts.with(BlockModelGenerators.condition().term(BeltBlock.PORT, CargoPortSide.SENSOR).term(BeltBlock.FACING, facing)
                        .term(BeltBlock.UNLINKED, stopped), BlockModelGenerators.plainVariant(JustBelts.id("block/cargo_sensor_lamps_"
                                + (stopped ? "stopped" : "off"))).with(FACINGS.get(facing)));
            }
        }
    }

    /**
     * An entrance block with four openings. A free side has no lamps and a static curtain without a sign. The belt piece is shown at
     * every side in use: the one of a belt there is a little larger and hides it.
     */
    private static void junction(BlockModelGenerators blockModels, ItemModelGenerators itemModels) {
        MultiPartGenerator parts = MultiPartGenerator.multiPart(ModBlocks.CARGO_JUNCTION.get());
        parts.with(BlockModelGenerators.plainVariant(ENTRANCE_BODY));
        for (Map.Entry<Direction, VariantMutator> side : FACINGS.entrySet()) {
            EnumProperty<CargoJunctionBlock.Side> way = CargoJunctionBlock.SIDES.get(side.getKey());
            parts.with(BlockModelGenerators.plainVariant(ENTRANCE_OPEN).with(side.getValue()));
            parts.with(BlockModelGenerators.condition().term(way, CargoJunctionBlock.Side.NONE),
                    BlockModelGenerators.plainVariant(ENTRANCE_CURTAIN).with(side.getValue()));
            lamp(parts::with, BlockModelGenerators.condition().term(way, CargoJunctionBlock.Side.IN, CargoJunctionBlock.Side.IN_SECOND),
                    JustBelts.id("block/entrance_lamp_in"), side.getValue());
            lamp(parts::with, BlockModelGenerators.condition().term(way, CargoJunctionBlock.Side.OUT, CargoJunctionBlock.Side.OUT_SECOND),
                    JustBelts.id("block/entrance_lamp_out"), side.getValue());
            parts.with(BlockModelGenerators.condition().term(way, CargoJunctionBlock.Side.IN, CargoJunctionBlock.Side.IN_SECOND,
                    CargoJunctionBlock.Side.OUT, CargoJunctionBlock.Side.OUT_SECOND), BlockModelGenerators.plainVariant(junctionLink(side.getKey())));
        }
        blockModels.blockStateOutput.accept(parts);
        itemModels.itemModelOutput.accept(ModItems.CARGO_JUNCTION.get(), ItemModelUtils.composite(ItemModelUtils.plainModel(ENTRANCE_BODY),
                ItemModelUtils.plainModel(JustBelts.id("block/junction_item"))));
    }

    /**
     * An entrance block with a gate at each side. Its belt piece works as at the junction. A signal turns the lamps red where
     * something is connected.
     */
    private static void cargoVoid(BlockModelGenerators blockModels, ItemModelGenerators itemModels) {
        MultiPartGenerator parts = MultiPartGenerator.multiPart(ModBlocks.CARGO_VOID.get());
        parts.with(BlockModelGenerators.plainVariant(ENTRANCE_BODY));
        for (Map.Entry<Direction, VariantMutator> side : FACINGS.entrySet()) {
            EnumProperty<GateLink> link = CargoVoidBlock.SIDES.get(side.getKey());
            parts.with(BlockModelGenerators.plainVariant(JustBelts.id("block/void_side")).with(side.getValue()));
            parts.with(BlockModelGenerators.condition().term(link, GateLink.NONE, GateLink.WRONG),
                    BlockModelGenerators.plainVariant(JustBelts.id("block/void_gate")).with(side.getValue()));
            parts.with(BlockModelGenerators.condition().term(link, GateLink.LINKED),
                    BlockModelGenerators.plainVariant(JustBelts.id("block/void_gate_belt")).with(side.getValue()));
            parts.with(BlockModelGenerators.condition().term(link, GateLink.LINKED), BlockModelGenerators.plainVariant(junctionLink(side.getKey())));
            lamp(parts::with, BlockModelGenerators.condition().term(link, GateLink.LINKED).term(CargoVoidBlock.POWERED, true),
                    JustBelts.id("block/entrance_lamp_stopped"), side.getValue());
            lamp(parts::with, BlockModelGenerators.condition().term(link, GateLink.LINKED).term(CargoVoidBlock.POWERED, false),
                    entranceLamp(GateLink.LINKED, "void"), side.getValue());
            for (GateLink shown : List.of(GateLink.NONE, GateLink.WRONG)) {
                lamp(parts::with, BlockModelGenerators.condition().term(link, shown), entranceLamp(shown, "void"), side.getValue());
            }
        }
        blockModels.blockStateOutput.accept(parts);
        itemModels.itemModelOutput.accept(ModItems.CARGO_VOID.get(), ItemModelUtils.composite(ItemModelUtils.plainModel(ENTRANCE_BODY),
                ItemModelUtils.plainModel(JustBelts.id("block/void_item")), ItemModelUtils.plainModel(JustBelts.id("block/void_item_lights"))));
    }

    /**
     * Collects the parts of a {@link BeltModel}. {@code fallback} is written to "variants" for readers that only know
     * vanilla blockstates.
     */
    private static final class BeltParts implements BlockModelDefinitionGenerator {
        private final Block block;
        private final Identifier fallback;
        private final List<BeltModel.Part> parts = new ArrayList<>();

        BeltParts(Block block, Identifier fallback) {
            this.block = block;
            this.fallback = fallback;
        }

        void with(ConditionBuilder when, MultiVariant model) {
            parts.add(new BeltModel.Part(Optional.of((KeyValueCondition) when.build()), model.toUnbaked()));
        }

        @Override
        public Block block() {
            return block;
        }

        @Override
        public BlockStateModelDispatcher create() {
            return new BlockStateModelDispatcher(new NeoForgeBeltModel.Definition(new BeltModel.Definition(List.copyOf(parts),
                    Map.of("", BlockModelGenerators.plainVariant(fallback).toUnbaked()))));
        }
    }
}
