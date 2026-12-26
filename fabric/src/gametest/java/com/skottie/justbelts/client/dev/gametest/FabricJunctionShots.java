package com.skottie.justbelts.client.dev.gametest;

import java.util.List;
import java.util.function.BiConsumer;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;
import com.skottie.justbelts.client.filter.CargoJunctionScreen;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.BeltShape;
import com.skottie.justbelts.conveyor.BeltStore;
import com.skottie.justbelts.conveyor.CargoJunctionBlock;
import com.skottie.justbelts.conveyor.CargoJunctionMenu;
import com.skottie.justbelts.filter.ItemFilter;
import com.skottie.justbelts.port.CargoPortSide;
import com.skottie.justbelts.registry.ModBlocks;
import com.skottie.justbelts.registry.ModDataComponents;
import com.skottie.justbelts.registry.ModItems;
import com.skottie.linecore.JunctionRule;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Screenshots of the cargo junction's screen in different situations, and clicks on its buttons and slots. */
public final class FabricJunctionShots implements FabricClientGameTest {
    private static final int WIDTH = 176;
    private static final int HEIGHT = 228;
    private static final int SPACING = 9;

    /**
     * @param hoverX in the window, negative to keep the mouse away
     */
    private record Scene(String name, BiConsumer<ServerLevel, BlockPos> build, int hoverX, int hoverY) {
    }

    private static final List<Scene> SCENES = List.of(
            new Scene("fresh", (level, pos) -> {
            }, -20, 0),
            new Scene("filter_splitter", (level, pos) -> {
                line(level, pos, Direction.SOUTH, true);
                line(level, pos, Direction.NORTH, false);
                line(level, pos, Direction.WEST, false);
                BeltStore.in(level).setFilter(pos, Direction.WEST, ItemFilter.of(Items.STONE, Items.PRISMARINE));
            }, 20, 64),
            new Scene("overflow_splitter", (level, pos) -> {
                line(level, pos, Direction.SOUTH, true);
                line(level, pos, Direction.NORTH, false);
                line(level, pos, Direction.WEST, false);
                line(level, pos, Direction.EAST, false);
                BeltStore.in(level).setRule(pos, JunctionRule.PRIORITY);
            }, 76, 73),
            new Scene("priority_merger", (level, pos) -> {
                line(level, pos, Direction.SOUTH, true);
                line(level, pos, Direction.WEST, true);
                line(level, pos, Direction.EAST, true);
                line(level, pos, Direction.NORTH, false);
                BeltStore.in(level).setRule(pos, JunctionRule.PRIORITY);
            }, 62, 134),
            new Scene("crossing", (level, pos) -> {
                line(level, pos, Direction.SOUTH, true);
                line(level, pos, Direction.NORTH, false);
                line(level, pos, Direction.WEST, true);
                line(level, pos, Direction.EAST, false);
                BeltStore.in(level).setRule(pos, JunctionRule.CROSSING);
            }, -20, 0),
            new Scene("stuck_beside_a_junction", (level, pos) -> {
                level.setBlockAndUpdate(pos.east(), ModBlocks.CARGO_JUNCTION.get().defaultBlockState());
                line(level, pos, Direction.NORTH, false);
                line(level, pos, Direction.WEST, false);
                line(level, pos, Direction.SOUTH, true);
                source(level, pos.south(3), Items.STONE);
            }, 40, 134),
            new Scene("stuck_crossing_with_a_join", (level, pos) -> {
                level.setBlockAndUpdate(pos.east(), ModBlocks.CARGO_JUNCTION.get().defaultBlockState());
                line(level, pos, Direction.NORTH, false);
                line(level, pos, Direction.SOUTH, true);
                line(level, pos, Direction.WEST, true);
                line(level, pos.east(), Direction.EAST, false);
                source(level, pos.south(3), Items.STONE);
                source(level, pos.west(3), Items.PRISMARINE);
                BeltStore.in(level).setRule(pos, JunctionRule.CROSSING);
                BeltStore.in(level).setJoin(pos, Direction.EAST, 2);
            }, 112, 73),
            // a sensor that stops its belt, a port, a lift and a void beside it, and behind them what is not shown
            new Scene("all_kinds", (level, pos) -> {
                line(level, pos, Direction.WEST, true);
                for (int step = 1; step <= 2; step++) {
                    level.setBlockAndUpdate(pos.west(step), level.getBlockState(pos.west(step)).setValue(BeltBlock.PORT, CargoPortSide.SENSOR));
                }
                level.setBlockAndUpdate(pos.west().below(), Blocks.REDSTONE_BLOCK.defaultBlockState());
                level.setBlockAndUpdate(pos.south(2), Blocks.CHEST.defaultBlockState());
                level.setBlockAndUpdate(pos.south(), ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.NORTH)
                        .setValue(BeltBlock.PORT, CargoPortSide.towards(Direction.SOUTH)));
                ModBlocks.CARGO_LIFT.get().place(level, pos.east(), Direction.EAST);
                ModBlocks.CARGO_LIFT.get().place(level, pos.east().above(), Direction.WEST);
                level.setBlockAndUpdate(pos.east(2).above(), ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.EAST));
                level.setBlockAndUpdate(pos.north(), ModBlocks.CARGO_VOID.get().defaultBlockState());
            }, -20, 0),
            // a curve and a ramp of the fastest belt, and beside them what is not connected
            new Scene("curve_and_ramp", (level, pos) -> {
                line(level, pos, Direction.SOUTH, true);
                BlockState fast = ModBlocks.LIGHTSPEED_BELT.get().defaultBlockState();
                level.setBlockAndUpdate(pos.east(), fast.setValue(BeltBlock.FACING, Direction.NORTH).setValue(BeltBlock.SHAPE, BeltShape.CURVE_LEFT));
                for (int step = 1; step <= 2; step++) {
                    level.setBlockAndUpdate(pos.east().north(step), fast.setValue(BeltBlock.FACING, Direction.NORTH));
                }
                level.setBlockAndUpdate(pos.west(), fast.setValue(BeltBlock.FACING, Direction.WEST).setValue(BeltBlock.SHAPE, BeltShape.RAMP_UP));
                level.setBlockAndUpdate(pos.west(2).above(), fast.setValue(BeltBlock.FACING, Direction.WEST));
                level.setBlockAndUpdate(pos.north(), Blocks.BRICKS.defaultBlockState());
                line(level, pos.north(), Direction.NORTH, false);
            }, -20, 0));

    @Override
    public void runTest(ClientGameTestContext context) {
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            BlockPos first = world.getServer().computeOnServer(server -> {
                BlockPos start = player(server).blockPosition().east(8);
                for (int scene = 0; scene < SCENES.size(); scene++) {
                    BlockPos at = start.south(SPACING * scene);
                    player(server).level().setBlockAndUpdate(at, ModBlocks.CARGO_JUNCTION.get().defaultBlockState());
                    SCENES.get(scene).build().accept(player(server).level(), at);
                }
                return start;
            });
            world.getServer().runCommand("gamemode creative @a");
            // until the full lines stand
            context.waitTicks(260);
            for (int scene = 0; scene < SCENES.size(); scene++) {
                BlockPos at = first.south(SPACING * scene);
                Scene shown = SCENES.get(scene);
                for (Direction view : new Direction[] {Direction.NORTH, Direction.EAST}) {
                    open(context, world, at, view);
                    move(context, shown.hoverX(), shown.hoverY());
                    context.waitTicks(3);
                    FrameShot.take(context, "junction_" + shown.name() + "_" + view.getName());
                    if (shown == SCENES.getLast()) {
                        // the belts stand still
                        context.waitTicks(3);
                        FrameShot.take(context, "junction_" + shown.name() + "_" + view.getName() + "_later");
                    }
                    context.setScreen(() -> null);
                    context.waitTicks(2);
                }
            }
            clicks(context, world, first.south(2 * SPACING));
        }
    }

    /** On the overflow splitter, looking north. */
    private static void clicks(ClientGameTestContext context, TestSingleplayerContext world, BlockPos at) {
        open(context, world, at, Direction.NORTH);
        context.setScreen(() -> null);
        context.waitTicks(2);
        // with the use key, whatever is in the hand
        context.runOnClient(minecraft -> minecraft.player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(at)));
        for (Item held : List.of(Items.AIR, ModItems.CARGO_JUNCTION.get(), ModItems.SIMPLE_BELT.get())) {
            hold(context, world, held);
            context.getInput().pressKey(options -> options.keyUse);
            context.waitForScreen(CargoJunctionScreen.class);
            context.setScreen(() -> null);
            context.waitTicks(6);
        }
        sneakClicks(context, world);
        hold(context, world, Items.AIR);
        open(context, world, at, Direction.NORTH);
        click(context, 76, 73);
        check(world, at, Direction.WEST, CargoJunctionBlock.Side.OUT, "the 2 on the left makes that side go first");
        check(world, at, Direction.NORTH, CargoJunctionBlock.Side.OUT_SECOND, "and the others not");
        world.getServer().runOnServer(server -> player(server).getInventory().setItem(0, new ItemStack(Items.STONE)));
        context.waitTicks(3);
        // first place of the hotbar
        move(context, 16, 212);
        shiftClick(context);
        filter(world, at, Direction.WEST, "a shift-click fills the filter on the left");
        click(context, 17, 134);
        check(world, at, Direction.NORTH, CargoJunctionBlock.Side.OUT, "Balance has no first side");
        FrameShot.take(context, "junction_clicked");
        world.getServer().runOnServer(server -> player(server).level().setBlockAndUpdate(at, Blocks.AIR.defaultBlockState()));
        context.waitFor(minecraft -> minecraft.gui.screen() == null);
        // the same at a chest
        world.getServer().runOnServer(server -> player(server).level().setBlockAndUpdate(at, Blocks.CHEST.defaultBlockState()));
        hold(context, world, ModItems.SIMPLE_BELT.get());
        context.runOnClient(minecraft -> minecraft.player.lookAt(EntityAnchorArgument.Anchor.EYES, Vec3.atCenterOf(at)));
        context.getInput().pressKey(options -> options.keyUse);
        context.waitForScreen(ContainerScreen.class);
        context.setScreen(() -> null);
        sneakClicks(context, world);
    }

    /** With belts in hand: the first one lays a belt from the block, the second one cancels that. */
    private static void sneakClicks(ClientGameTestContext context, TestSingleplayerContext world) {
        context.getInput().holdKey(options -> options.keyShift);
        for (boolean started : new boolean[] {true, false}) {
            context.waitTicks(6);
            context.getInput().pressKey(options -> options.keyUse);
            context.waitTicks(6);
            boolean now = world.getServer().computeOnServer(server -> player(server).getMainHandItem().has(ModDataComponents.BELT_START.get()));
            if (now != started || context.computeOnClient(minecraft -> minecraft.gui.screen() != null)) {
                throw new AssertionError("a sneaking click with belts: route started " + now + " instead of " + started + ", or a screen opened");
            }
        }
        context.getInput().releaseKey(options -> options.keyShift);
    }

    private static void hold(ClientGameTestContext context, TestSingleplayerContext world, Item item) {
        world.getServer().runOnServer(server -> player(server).setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item)));
        context.waitTicks(5);
    }

    private static void check(TestSingleplayerContext world, BlockPos at, Direction side, CargoJunctionBlock.Side expected, String what) {
        CargoJunctionBlock.Side now = world.getServer()
                .computeOnServer(server -> player(server).level().getBlockState(at).getValue(CargoJunctionBlock.SIDES.get(side)));
        if (now != expected) {
            throw new AssertionError(what + ": expected " + expected + " but was " + now);
        }
    }

    private static void filter(TestSingleplayerContext world, BlockPos at, Direction side, String what) {
        ItemFilter now = world.getServer().computeOnServer(server -> BeltStore.in(player(server).level()).filter(at, side));
        if (!now.equals(ItemFilter.of(Items.STONE))) {
            throw new AssertionError(what + ", but it is " + now);
        }
    }

    private static void open(ClientGameTestContext context, TestSingleplayerContext world, BlockPos at, Direction view) {
        BlockPos stand = at.relative(view.getOpposite(), 2).relative(view.getClockWise(), 2);
        world.getServer().runCommand(String.format("tp @a %d %d %d %d 40", stand.getX(), stand.getY() + 1, stand.getZ(), (int) view.toYRot()));
        context.waitTicks(4);
        world.getServer().runOnServer(server -> CargoJunctionMenu.open(player(server), at));
        context.waitForScreen(CargoJunctionScreen.class);
    }

    /** A point in the window. */
    private static void move(ClientGameTestContext context, int x, int y) {
        double[] at = context.computeOnClient(minecraft -> {
            double scale = minecraft.getWindow().getGuiScale();
            int left = (minecraft.getWindow().getGuiScaledWidth() - WIDTH) / 2;
            int top = (minecraft.getWindow().getGuiScaledHeight() - HEIGHT) / 2;
            return new double[] {(left + x + 0.5) * scale, (top + y + 0.5) * scale};
        });
        context.getInput().setCursorPos(at[0], at[1]);
        context.waitTicks(2);
    }

    private static void click(ClientGameTestContext context, int x, int y) {
        move(context, x, y);
        context.getInput().pressMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(4);
    }

    /** The test input leaves out modifier keys for mouse buttons. */
    private static void shiftClick(ClientGameTestContext context) {
        context.runOnClient(minecraft -> {
            Window window = minecraft.getWindow();
            MouseButtonEvent event = new MouseButtonEvent(minecraft.mouseHandler.getScaledXPos(window), minecraft.mouseHandler.getScaledYPos(window),
                    new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, InputConstants.MOD_SHIFT));
            minecraft.gui.screen().mouseClicked(event, false);
            minecraft.gui.screen().mouseReleased(event);
        });
        context.waitTicks(4);
    }

    private static ServerPlayer player(MinecraftServer server) {
        return server.getPlayerList().getPlayers().getFirst();
    }

    /** Two belts at this side of the junction. */
    private static void line(ServerLevel level, BlockPos junction, Direction side, boolean in) {
        for (int step = 1; step <= 2; step++) {
            level.setBlockAndUpdate(junction.relative(side, step),
                    ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, in ? side.getOpposite() : side));
        }
    }

    /** Port with a chest behind it, at the start of a line. */
    private static void source(ServerLevel level, BlockPos port, Item item) {
        Direction behind = level.getBlockState(port.north()).getBlock() instanceof BeltBlock ? Direction.SOUTH : Direction.WEST;
        level.setBlockAndUpdate(port.relative(behind), Blocks.CHEST.defaultBlockState());
        if (level.getBlockEntity(port.relative(behind)) instanceof ChestBlockEntity chest) {
            chest.setItem(0, new ItemStack(item, 64));
        }
        BlockState state = ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, behind.getOpposite());
        level.setBlockAndUpdate(port, state.setValue(BeltBlock.PORT, CargoPortSide.towards(behind)));
    }
}
