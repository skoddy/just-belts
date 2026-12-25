package com.skottie.justbelts.client.dev.gametest;

import java.util.List;
import java.util.Locale;

import com.mojang.blaze3d.platform.InputConstants;
import com.skottie.justbelts.client.filter.CargoJunctionScreen;
import com.skottie.justbelts.client.filter.CargoPortScreen;
import com.skottie.justbelts.client.filter.FilterWindowScreen;
import com.skottie.justbelts.common.Parcel;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.BeltStore;
import com.skottie.justbelts.conveyor.CargoJunctionMenu;
import com.skottie.justbelts.filter.FilterShownPayload;
import com.skottie.justbelts.filter.ItemFilter;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.platform.TankContent;
import com.skottie.justbelts.port.CargoPortMenu;
import com.skottie.justbelts.port.CargoPortSide;
import com.skottie.justbelts.port.PortStore;
import com.skottie.justbelts.registry.ModBlocks;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;

/** Fluids on belts by amount, with blocks for comparison, and in the screens. */
public final class FabricTankShots implements FabricClientGameTest {
    private static final int[] AMOUNTS = {1, 8, 16, 32, 40, 64};
    private static final int WINDOW_HEIGHT = 228;
    /** First hotbar slot in the window: the inventory starts at 8, 146. */
    private static final int HOTBAR_X = 8 + 8;
    private static final int HOTBAR_Y = 146 + 58 + 8;

    @Override
    public void runTest(ClientGameTestContext context) {
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            BlockPos first = world.getServer().computeOnServer(server -> {
                ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
                BlockPos start = player.blockPosition().offset(4, 1, 0);
                ServerLevel level = player.level();
                List<ItemKey> rows = List.of(ItemKey.of(TankContent.of(Fluids.WATER)), ItemKey.of(TankContent.of(Fluids.LAVA)), ItemKey.of(Items.GOLD_BLOCK));
                for (int row = 0; row < rows.size(); row++) {
                    for (int column = 0; column < AMOUNTS.length; column++) {
                        BlockPos at = start.offset(column, row, -2 * row);
                        level.setBlockAndUpdate(at.below(), Blocks.SMOOTH_STONE.defaultBlockState());
                        lay(level, at, rows.get(row), AMOUNTS[column]);
                    }
                }
                stores(level, start.south(8));
                return start;
            });
            world.getServer().runCommand("time set noon");
            world.getServer().runCommand("gamemode spectator @a");
            context.runOnClient(minecraft -> minecraft.gui.hud.toggle());
            Vec3 middle = Vec3.atCenterOf(first).add((AMOUNTS.length - 1) / 2.0, 0, 0);
            view(context, world, middle.add(0, 2.6, 4.2), middle.add(0, 0.5, -1.5));
            context.waitTicks(60);
            FrameShot.take(context, "tank_rows");
            for (int row = 0; row < 2; row++) {
                Vec3 at = middle.add(0, row, -2 * row);
                view(context, world, at.add(-1.5, 0.75, 1.5), at.add(-1.5, -0.25, 0.3));
                FrameShot.take(context, "tank_little_" + row);
                view(context, world, at.add(1.5, 0.75, 1.5), at.add(1.5, -0.25, 0.3));
                FrameShot.take(context, "tank_much_" + row);
                // the texture has to move, Sodium stops those that it thinks nobody sees
                context.waitTicks(20);
                FrameShot.take(context, "tank_moved_" + row);
            }
            context.runOnClient(minecraft -> minecraft.gui.hud.toggle());
            BlockPos stores = first.south(8);
            // spectators can't change filters
            world.getServer().runCommand("gamemode survival @a");
            world.getServer().runCommand(String.format("tp @a %d %d %d", stores.getX() + 2, stores.getY(), stores.getZ() + 2));
            context.waitTicks(5);
            world.getServer().runOnServer(server -> CargoPortMenu.open(server.getPlayerList().getPlayers().getFirst(), stores.east(),
                    ModBlocks.CARGO_PORT.get().getName()));
            context.waitForScreen(CargoPortScreen.class);
            context.waitTicks(10);
            FrameShot.take(context, "tank_port_screen");
            clicks(context, world, stores.east());
            // the client with the release jar has no JEI
            if (FabricLoader.getInstance().isModLoaded("jei")) {
                dragFromJei(context, world, stores.east());
            }
            context.setScreen(() -> null);
            // until the junction counts as stuck
            context.waitTicks(80);
            world.getServer().runOnServer(server -> CargoJunctionMenu.open(server.getPlayerList().getPlayers().getFirst(), stores.east(4)));
            context.waitForScreen(CargoJunctionScreen.class);
            context.waitTicks(60);
            FrameShot.take(context, "tank_junction_screen");
            context.setScreen(() -> null);
        }
    }

    /** The left button sets what is in the bucket, the right one the bucket. The same with Shift from the inventory. */
    private static void clicks(ClientGameTestContext context, TestSingleplayerContext world, BlockPos port) {
        holdNothing(world);
        ItemKey lava = ItemKey.of(TankContent.of(Fluids.LAVA));
        ItemKey bucket = ItemKey.of(Items.LAVA_BUCKET);
        setFilter(context, world, port, ItemFilter.NONE);
        click(context, HOTBAR_X, HOTBAR_Y, InputConstants.MOUSE_BUTTON_LEFT);
        click(context, slot(context, 0), InputConstants.MOUSE_BUTTON_LEFT);
        click(context, slot(context, 1), InputConstants.MOUSE_BUTTON_RIGHT);
        expect(world, port, "clicks", ItemFilter.of(List.of(lava, bucket)));
        holdNothing(world);
        setFilter(context, world, port, ItemFilter.NONE);
        shiftClick(context, InputConstants.MOUSE_BUTTON_RIGHT);
        shiftClick(context, InputConstants.MOUSE_BUTTON_LEFT);
        expect(world, port, "clicks with Shift", ItemFilter.of(List.of(bucket, lava)));
        click(context, slot(context, 0), InputConstants.MOUSE_BUTTON_LEFT);
        expect(world, port, "an empty hand", ItemFilter.of(List.of(ItemKey.EMPTY, lava)));
    }

    /** The bucket is back in the hotbar. */
    private static void holdNothing(TestSingleplayerContext world) {
        world.getServer().runOnServer(server -> {
            ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
            player.containerMenu.setCarried(ItemStack.EMPTY);
            player.getInventory().setItem(0, new ItemStack(Items.LAVA_BUCKET));
        });
    }

    private static void dragFromJei(ClientGameTestContext context, TestSingleplayerContext world, BlockPos port) {
        setFilter(context, world, port, ItemFilter.NONE);
        context.runOnClient(minecraft -> JeiProbe.runtime().getIngredientFilter().setFilterText("water"));
        context.waitTicks(20);
        double[] found = null;
        int width = context.computeOnClient(minecraft -> minecraft.getWindow().getGuiScaledWidth());
        for (int y = 30; y < 200 && found == null; y += 9) {
            for (int x = width - 110; x < width - 5 && found == null; x += 9) {
                move(context, new double[] {x, y});
                boolean fluid = context.computeOnClient(minecraft -> JeiProbe.runtime().getIngredientListOverlay().getIngredientUnderMouse()
                        .filter(ingredient -> ingredient.getItemStack().isEmpty()).isPresent());
                found = fluid ? new double[] {x, y} : null;
            }
        }
        if (found == null) {
            throw new AssertionError("JEI lists no fluid for 'water'");
        }
        context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(2);
        move(context, new double[] {found[0] - 40, found[1]});
        context.waitTicks(4);
        double[] slot = slot(context, 2);
        move(context, new double[] {slot[0] - 25, slot[1]});
        context.waitTicks(4);
        FrameShot.take(context, "tank_jei_drag");
        move(context, slot);
        context.waitTicks(4);
        context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
        context.waitTicks(6);
        context.runOnClient(minecraft -> JeiProbe.runtime().getIngredientFilter().setFilterText(""));
        expect(world, port, "a drag from JEI", ItemFilter.NONE.with(2, ItemKey.of(TankContent.of(Fluids.WATER))));
    }

    private static void setFilter(ClientGameTestContext context, TestSingleplayerContext world, BlockPos port, ItemFilter filter) {
        world.getServer().runOnServer(server -> {
            ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
            ((CargoPortMenu) player.containerMenu).setFilter(player, 0, filter);
            FilterShownPayload.showAll(player, (CargoPortMenu) player.containerMenu, 0);
        });
        context.waitTicks(5);
    }

    private static void expect(TestSingleplayerContext world, BlockPos port, String what, ItemFilter wanted) {
        ItemFilter now = world.getServer().computeOnServer(server -> {
            BeltManager manager = BeltManager.get(server.getPlayerList().getPlayers().getFirst().level());
            return manager.filters().filter(PortStore.of(manager).filterAt(port));
        });
        if (!now.equals(wanted)) {
            throw new AssertionError(what + " set " + now + " instead of " + wanted);
        }
    }

    /** Middle of a filter slot. */
    private static double[] slot(ClientGameTestContext context, int slot) {
        Rect2i area = context.computeOnClient(minecraft -> ((CargoPortScreen) minecraft.gui.screen()).dropAreas().get(slot));
        return new double[] {area.getX() + 9, area.getY() + 9};
    }

    /** Relative to the window. */
    private static void click(ClientGameTestContext context, int x, int y, int button) {
        int left = context.computeOnClient(minecraft -> (minecraft.getWindow().getGuiScaledWidth() - FilterWindowScreen.WIDTH) / 2);
        int top = context.computeOnClient(minecraft -> (minecraft.getWindow().getGuiScaledHeight() - WINDOW_HEIGHT) / 2);
        click(context, new double[] {left + x, top + y}, button);
    }

    /** On the first hotbar slot. The clicks of the test input never have a modifier. */
    private static void shiftClick(ClientGameTestContext context, int button) {
        double[] at = context.computeOnClient(minecraft -> new double[] {(minecraft.getWindow().getGuiScaledWidth() - FilterWindowScreen.WIDTH) / 2 + HOTBAR_X,
                (minecraft.getWindow().getGuiScaledHeight() - WINDOW_HEIGHT) / 2 + HOTBAR_Y});
        move(context, at);
        context.waitTicks(2);
        context.runOnClient(minecraft -> {
            MouseButtonEvent click = new MouseButtonEvent(at[0], at[1], new MouseButtonInfo(button, InputConstants.MOD_SHIFT));
            minecraft.gui.screen().mouseClicked(click, false);
            minecraft.gui.screen().mouseReleased(click);
        });
        context.waitTicks(6);
    }

    private static void click(ClientGameTestContext context, double[] at, int button) {
        move(context, at);
        context.waitTicks(2);
        context.getInput().pressMouse(button);
        context.waitTicks(6);
    }

    private static void move(ClientGameTestContext context, double[] at) {
        double scale = context.computeOnClient(minecraft -> (double) minecraft.getWindow().getGuiScale());
        context.getInput().setCursorPos(at[0] * scale, at[1] * scale);
        context.waitTicks(1);
    }

    /** A cauldron with a port that has a filter, and a junction without a way out. */
    private static void stores(ServerLevel level, BlockPos start) {
        BeltManager manager = BeltManager.get(level);
        level.setBlockAndUpdate(start, Blocks.LAVA_CAULDRON.defaultBlockState());
        level.setBlockAndUpdate(start.east(4), ModBlocks.CARGO_JUNCTION.get().defaultBlockState());
        level.setBlockAndUpdate(start.east(), ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.EAST)
                .setValue(BeltBlock.PORT, CargoPortSide.towards(Direction.WEST)));
        for (int step = 2; step <= 3; step++) {
            level.setBlockAndUpdate(start.east(step), ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.EAST));
        }
        PortStore.of(manager).setFilter(start.east(), manager.filters().idOf(ItemFilter.of(List.of(ItemKey.of(TankContent.of(Fluids.LAVA)),
                ItemKey.of(TankContent.of(Fluids.WATER)), ItemKey.of(Items.WATER_BUCKET)))));
    }

    /** A belt with a package that waits at its end. */
    private static void lay(ServerLevel level, BlockPos at, ItemKey key, int count) {
        level.setBlockAndUpdate(at, ModBlocks.SIMPLE_BELT.get().defaultBlockState().setValue(BeltBlock.FACING, Direction.SOUTH));
        BeltManager manager = BeltManager.get(level);
        BeltStore.of(manager).graph().putAt(at.asLong(), 128, Parcel.of(manager.items().idOf(key), count));
    }

    private static void view(ClientGameTestContext context, TestSingleplayerContext world, Vec3 eyes, Vec3 at) {
        float height = context.computeOnClient(minecraft -> minecraft.player.getEyeHeight());
        world.getServer().runCommand(String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f", eyes.x, eyes.y - height, eyes.z));
        context.waitTicks(4);
        context.runOnClient(minecraft -> minecraft.player.lookAt(EntityAnchorArgument.Anchor.EYES, at));
        context.waitTicks(2);
    }
}
