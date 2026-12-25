package com.skottie.justbelts.dev.gametest;

import java.util.List;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.conveyor.BeltStore;
import com.skottie.justbelts.filter.ItemFilter;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.platform.ItemStore;
import com.skottie.justbelts.platform.ItemStores;
import com.skottie.justbelts.platform.MekanismChemicals;
import com.skottie.justbelts.platform.TankContent;
import com.skottie.justbelts.platform.Tanks;
import com.skottie.justbelts.port.PortStore;
import com.skottie.linecore.BeltGraph;

import mekanism.api.chemical.Chemical;
import mekanism.api.chemical.ChemicalResource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponentPatch;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.ItemCapability;
import net.neoforged.neoforge.transfer.ResourceHandler;
import net.neoforged.neoforge.transfer.access.ItemAccess;
import net.neoforged.neoforge.transfer.energy.EnergyHandler;
import net.neoforged.neoforge.transfer.fluid.FluidResource;
import net.neoforged.neoforge.transfer.item.ItemResource;
import net.neoforged.neoforge.transfer.item.ItemStacksResourceHandler;
import net.neoforged.neoforge.transfer.resource.Resource;
import net.neoforged.neoforge.transfer.transaction.Transaction;

/** Mekanism's chemicals and tanks, only with {@code -Pmekanism=true}. */
final class MekanismGasTests {
    private static final Identifier AREA = JustBelts.id(ModGameTests.emptyName(9));
    private static final Identifier CHEMICAL = Identifier.fromNamespaceAndPath("mekanism", "chemical");
    private static final ResourceKey<Registry<Chemical>> CHEMICALS = ResourceKey.createRegistryKey(CHEMICAL);
    private static final BlockCapability<ResourceHandler<ChemicalResource>, Direction> TANK = BlockCapability
            .createSided(Identifier.fromNamespaceAndPath("mekanism", "chemical_handler"), ResourceHandler.asClass());
    private static final ItemCapability<ResourceHandler<ChemicalResource>, ItemAccess> TANK_ITEM = ItemCapability
            .create(Identifier.fromNamespaceAndPath("mekanism", "chemical_handler"), ResourceHandler.asClass(), ItemAccess.class);
    /** Tank, port, belt, port, tank. */
    private static final BlockPos SOURCE = new BlockPos(2, 1, 4);
    private static final BlockPos TARGET = SOURCE.east(4);

    private MekanismGasTests() {
    }

    static void register() {
        ModGameTests.add("mekanism_line_moves_a_gas_from_tank_to_tank", AREA, 600, MekanismGasTests::gas);
        ModGameTests.add("mekanism_line_moves_a_fluid_from_tank_to_tank", AREA, 600, MekanismGasTests::fluid);
        ModGameTests.add("mekanism_ports_feed_and_empty_a_separator", AREA, 2400, MekanismGasTests::separator);
        ModGameTests.add("mekanism_radioactive_waste_stays_in_its_barrel", AREA, 10, MekanismGasTests::radioactive);
        ModGameTests.add("mekanism_tank_as_an_item_tells_its_gas", AREA, 5, MekanismGasTests::tankItem);
        ModGameTests.add("mekanism_gases_are_saved_and_filtered", AREA, 5, MekanismGasTests::saved);
    }

    private static TankContent content(String name) {
        return new TankContent(CHEMICAL, Identifier.fromNamespaceAndPath("mekanism", name), DataComponentPatch.EMPTY);
    }

    private static ChemicalResource chemical(GameTestHelper helper, String name) {
        return ChemicalResource.of(helper.getLevel().registryAccess().lookupOrThrow(CHEMICALS)
                .getOrThrow(ResourceKey.create(CHEMICALS, Identifier.fromNamespaceAndPath("mekanism", name))));
    }

    /** Placed from its item, which holds the default sides. */
    private static void place(GameTestHelper helper, BlockPos at, String name) {
        helper.setBlock(at.below(), Blocks.STONE);
        Player player = helper.makeMockPlayer(GameType.SURVIVAL);
        player.setYRot(180);
        OtherModTests.use(helper, player, new ItemStack(OtherModTests.item(name)), at.below());
    }

    /** Through whichever side takes it. */
    private static <R extends Resource> int fill(GameTestHelper helper, BlockPos at, BlockCapability<ResourceHandler<R>, Direction> kind, R resource, int amount) {
        for (Direction side : Direction.values()) {
            ResourceHandler<R> tank = helper.getLevel().getCapability(kind, helper.absolutePos(at), side);
            try (Transaction transaction = Transaction.openRoot()) {
                int filled = tank == null ? 0 : tank.insert(resource, amount, transaction);
                if (filled > 0) {
                    transaction.commit();
                    return filled;
                }
            }
        }
        return 0;
    }

    private static <R extends Resource> long amount(GameTestHelper helper, BlockPos at, BlockCapability<ResourceHandler<R>, Direction> kind, R resource) {
        for (Direction side : Direction.values()) {
            ResourceHandler<R> tank = helper.getLevel().getCapability(kind, helper.absolutePos(at), side);
            for (int slot = 0; tank != null && slot < tank.size(); slot++) {
                if (tank.getResource(slot).equals(resource)) {
                    return tank.getAmountAsLong(slot);
                }
            }
        }
        return 0;
    }

    /** The first side of the store that gives {@code key}. */
    private static Direction giving(GameTestHelper helper, BlockPos at, ItemKey key) {
        for (Direction side : Direction.values()) {
            ItemStore store = ItemStores.INSTANCE.cache(helper.getLevel(), helper.absolutePos(at), side).get();
            if (store != null && store.extract(ItemStore.ANY_SLOT, key, 1, false) > 0) {
                return side;
            }
        }
        throw helper.assertionException("no side gives " + key);
    }

    private static Direction taking(GameTestHelper helper, BlockPos at, ItemKey key) {
        for (Direction side : Direction.values()) {
            ItemStore store = ItemStores.INSTANCE.cache(helper.getLevel(), helper.absolutePos(at), side).get();
            if (store != null && store.insert(key, 1, true, false) > 0) {
                return side;
            }
        }
        throw helper.assertionException("no side takes " + key);
    }

    /** A line whose ports use a side that gives or takes {@code key}. */
    private static void line(GameTestHelper helper, BlockPos from, ItemKey key, int take) {
        Direction out = giving(helper, from, key);
        Direction in = taking(helper, from.east(4), key);
        PortStore ports = PortStore.in(helper.getLevel());
        OtherModTests.port(helper, from.east(), Direction.EAST);
        ports.setTake(helper.absolutePos(from.east()), take);
        ports.setAccess(helper.absolutePos(from.east()), out.get3DDataValue());
        OtherModTests.port(helper, from.east(3), Direction.WEST);
        ports.setAccess(helper.absolutePos(from.east(3)), in.get3DDataValue());
        OtherModTests.line(helper, from);
    }

    private static void gas(GameTestHelper helper) {
        ChemicalResource hydrogen = chemical(helper, "hydrogen");
        place(helper, SOURCE, "mekanism:basic_chemical_tank");
        place(helper, TARGET, "mekanism:basic_chemical_tank");
        helper.assertValueEqual(fill(helper, SOURCE, TANK, hydrogen, 40_500), 40_500, "hydrogen in the first tank");
        line(helper, SOURCE, ItemKey.of(content("hydrogen")), 32);
        BeltGraph graph = BeltStore.in(helper.getLevel()).graph();
        int[] first = graph.cargoOn(helper.absolutePos(SOURCE.east()).asLong());
        ItemStack shown = BeltManager.get(helper.getLevel()).items().stack(first[0]);
        helper.assertValueEqual(shown.getCount(), 32, "a package of 32 buckets");
        helper.assertValueEqual(shown.getHoverName().getString(), Component.translatable("chemical.mekanism.hydrogen").getString(), "its name");
        helper.succeedWhen(() -> {
            helper.assertValueEqual(amount(helper, TARGET, TANK, hydrogen), 40_000L, "all whole buckets arrived");
            helper.assertValueEqual(amount(helper, SOURCE, TANK, hydrogen), 500L, "half a bucket stays");
        });
    }

    private static void fluid(GameTestHelper helper) {
        FluidResource water = FluidResource.of(Fluids.WATER);
        place(helper, SOURCE, "mekanism:basic_fluid_tank");
        place(helper, TARGET, "mekanism:basic_fluid_tank");
        helper.assertValueEqual(fill(helper, SOURCE, Capabilities.Fluid.BLOCK, water, 20_000), 20_000, "water in the first tank");
        line(helper, SOURCE, ItemKey.of(TankContent.of(Fluids.WATER)), 64);
        helper.succeedWhen(() -> helper.assertValueEqual(amount(helper, TARGET, Capabilities.Fluid.BLOCK, water), 20_000L, "all of it arrived"));
    }

    /** Water in, hydrogen or oxygen out, whichever the side gives. Without upgrades a bucket takes about 1,000 ticks. */
    private static void separator(GameTestHelper helper) {
        BlockPos machine = new BlockPos(4, 1, 4);
        BlockPos water = machine.west(4);
        BlockPos tank = machine.east(4);
        place(helper, water, "mekanism:basic_fluid_tank");
        place(helper, machine, "mekanism:electrolytic_separator");
        place(helper, tank, "mekanism:basic_chemical_tank");
        fill(helper, water, Capabilities.Fluid.BLOCK, FluidResource.of(Fluids.WATER), 16_000);
        line(helper, water, ItemKey.of(TankContent.of(Fluids.WATER)), 8);
        OtherModTests.port(helper, machine.east(), Direction.EAST);
        OtherModTests.port(helper, machine.east(3), Direction.WEST);
        PortStore ports = PortStore.in(helper.getLevel());
        ports.setAccess(helper.absolutePos(machine.east(3)), taking(helper, tank, ItemKey.of(content("hydrogen"))).get3DDataValue());
        OtherModTests.line(helper, machine);
        BlockPos at = helper.absolutePos(machine);
        helper.onEachTick(() -> {
            for (Direction side : Direction.values()) {
                EnergyHandler energy = helper.getLevel().getCapability(Capabilities.Energy.BLOCK, at, side);
                if (energy != null) {
                    try (Transaction transaction = Transaction.openRoot()) {
                        energy.insert(Integer.MAX_VALUE, transaction);
                        transaction.commit();
                    }
                }
            }
        });
        helper.succeedWhen(() -> helper.assertTrue(amount(helper, tank, TANK, chemical(helper, "hydrogen")) + amount(helper, tank, TANK, chemical(helper, "oxygen")) >= 1000,
                "gas from the machine in the tank"));
    }

    private static void radioactive(GameTestHelper helper) {
        BlockPos at = new BlockPos(4, 1, 4);
        place(helper, at, "mekanism:radioactive_waste_barrel");
        helper.assertTrue(fill(helper, at, TANK, chemical(helper, "nuclear_waste"), 5000) >= 1000, "waste in the barrel");
        for (Direction side : Direction.values()) {
            ItemStore store = ItemStores.INSTANCE.cache(helper.getLevel(), helper.absolutePos(at), side).get();
            for (int slot = 0; store != null && slot < store.slots(); slot++) {
                helper.assertTrue(store.at(slot).isEmpty(), "a port sees nothing in it");
            }
        }
        helper.succeed();
    }

    private static void saved(GameTestHelper helper) {
        BeltManager manager = new BeltManager().boundTo(helper.getLevel());
        ItemKey hydrogen = ItemKey.of(content("hydrogen"));
        ItemKey gone = ItemKey.of(content("no_such_gas"));
        int id = manager.items().idOf(hydrogen);
        int lost = manager.items().idOf(gone);
        int filter = manager.filters().idOf(ItemFilter.of(List.of(hydrogen)));
        RegistryOps<Tag> ops = RegistryOps.create(NbtOps.INSTANCE, helper.getLevel().registryAccess());
        CompoundTag tag = (CompoundTag) BeltManager.CODEC.encodeStart(ops, manager).getOrThrow();
        BeltManager loaded = BeltManager.CODEC.parse(ops, tag).getOrThrow();
        helper.assertValueEqual(loaded.items().key(id), hydrogen, "hydrogen");
        helper.assertTrue(loaded.items().key(lost).isEmpty(), "a gas that is gone loads as empty");
        helper.assertTrue(loaded.filters().passes(filter, id), "the filter lets hydrogen through");
        helper.assertFalse(loaded.filters().passes(filter, ItemKey.of(content("oxygen"))), "but not oxygen");
        helper.assertValueEqual(MekanismChemicals.listed(chemical(helper, "hydrogen").toStack(1000)), content("hydrogen"), "what JEI hands over");
        helper.assertTrue(MekanismChemicals.listed(new ItemStack(Items.STONE)) == null, "nothing for an item");
        helper.succeed();
    }

    /** A tank in the inventory, for a click on a filter slot. */
    private static void tankItem(GameTestHelper helper) {
        ItemStacksResourceHandler inventory = new ItemStacksResourceHandler(1);
        inventory.set(0, ItemResource.of(OtherModTests.item("mekanism:basic_chemical_tank")), 1);
        helper.assertTrue(Tanks.INSTANCE.inside(inventory.getResource(0).toStack(1)) == null, "nothing in an empty tank");
        ResourceHandler<ChemicalResource> tank = ItemAccess.forHandlerIndexStrict(inventory, 0).getCapability(TANK_ITEM);
        try (Transaction transaction = Transaction.openRoot()) {
            helper.assertTrue(tank.insert(chemical(helper, "oxygen"), 1000, transaction) > 0, "oxygen goes in");
            transaction.commit();
        }
        helper.assertValueEqual(Tanks.INSTANCE.inside(inventory.getResource(0).toStack(1)), content("oxygen"), "oxygen in the tank");
        helper.succeed();
    }
}
