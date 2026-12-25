package com.skottie.justbelts.client.dev.gametest;

import com.mojang.blaze3d.platform.InputConstants;
import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.client.filter.CargoPortScreen;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.platform.TankContent;
import com.skottie.justbelts.port.CargoPortMenu;
import com.skottie.justbelts.port.CargoPortSide;
import com.skottie.justbelts.port.PortStore;
import com.skottie.justbelts.registry.ModBlocks;

import dev.architectury.fluid.FluidStack;
import me.shedaniel.rei.api.client.REIRuntime;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.input.MouseButtonInfo;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

/** Drags an item and a fluid from REI's list into a cargo port's filter. Only with {@code -Prei=true}. */
public final class FabricReiShots implements FabricClientGameTest {
    /** The third slot, so that dropping it anywhere else would show. */
    private static final int SLOT = 2;

    @Override
    public void runTest(ClientGameTestContext context) {
        if (FabricLoader.getInstance().isModLoaded("roughlyenoughitems")) {
            Rei.run(context);
        }
    }

    /** Apart, because REI's classes are missing in the usual run. */
    private static final class Rei {
        private static void run(ClientGameTestContext context) {
            try (TestSingleplayerContext world = context.worldBuilder().create()) {
                world.getConnection().waitForChunksRender();
                BlockPos port = world.getServer().computeOnServer(server -> {
                    ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
                    BlockPos chest = player.blockPosition().east(2);
                    player.level().setBlockAndUpdate(chest, Blocks.CHEST.defaultBlockState());
                    player.level().setBlockAndUpdate(chest.south(), ModBlocks.SIMPLE_BELT.get().defaultBlockState()
                            .setValue(BeltBlock.FACING, Direction.SOUTH).setValue(BeltBlock.PORT, CargoPortSide.towards(Direction.NORTH)));
                    return chest.south();
                });
                context.waitTicks(20);
                world.getServer().runOnServer(server -> CargoPortMenu.open(server.getPlayerList().getPlayers().getFirst(), port, ModBlocks.CARGO_PORT.get().getName()));
                context.waitForScreen(CargoPortScreen.class);
                context.waitFor(minecraft -> REIRuntime.getInstance().getOverlay().isPresent()
                        && REIRuntime.getInstance().getOverlay().get().getEntryList().getEntries().findAny().isPresent());
                context.waitTicks(20);

                drag(context, world, port, false, SLOT);
                context.runOnClient(minecraft -> REIRuntime.getInstance().getSearchTextField().setText("water"));
                context.waitTicks(20);
                drag(context, world, port, true, SLOT + 1);
                context.setScreen(() -> null);
            }
        }

        /** Drags the first item or fluid of the list into a filter slot. */
        private static void drag(ClientGameTestContext context, TestSingleplayerContext world, BlockPos port, boolean fluid, int slot) {
            ItemKey dragged = hoverListed(context, fluid);
            context.getInput().holdMouse(InputConstants.MOUSE_BUTTON_LEFT);
            context.waitTicks(2);
            startDrag(context);
            Rect2i area = context.computeOnClient(minecraft -> ((CargoPortScreen) minecraft.gui.screen()).dropAreas().get(slot));
            move(context, area.getX() - 30, area.getY() + 9);
            context.waitTicks(10);
            FrameShot.take(context, "rei_drag" + (fluid ? "_fluid" : ""));
            move(context, area.getX() + 9, area.getY() + 9);
            context.waitTicks(10);
            context.getInput().releaseMouse(InputConstants.MOUSE_BUTTON_LEFT);
            context.waitTicks(10);
            FrameShot.take(context, "rei_dropped" + (fluid ? "_fluid" : ""));

            ItemKey set = world.getServer().computeOnServer(server -> {
                PortStore ports = PortStore.in(server.getPlayerList().getPlayers().getFirst().level());
                return BeltManager.get(server.getPlayerList().getPlayers().getFirst().level()).filters().filter(ports.filterAt(port)).key(slot);
            });
            if (!set.equals(dragged)) {
                throw new AssertionError("REI dragged " + dragged + ", the filter slot has " + set);
            }
        }

        /** REI's list takes the click before a drag can start (shedaniel/RoughlyEnoughItems#2024), so this passes it on where needed. */
        private static void startDrag(ClientGameTestContext context) {
            context.getInput().moveCursor(-40, 0);
            context.waitTicks(4);
            boolean started = context.computeOnClient(minecraft -> REIRuntime.getInstance().getOverlay().get().getDraggingContext().isDraggingStack());
            JustBelts.LOGGER.info("REI starts a drag from its list by itself: {}", started);
            context.getInput().moveCursor(40, 0);
            context.waitTicks(4);
            if (!started) {
                context.runOnClient(minecraft -> {
                    double scale = minecraft.getWindow().getGuiScale();
                    MouseButtonEvent click = new MouseButtonEvent(minecraft.mouseHandler.xpos() / scale, minecraft.mouseHandler.ypos() / scale,
                            new MouseButtonInfo(InputConstants.MOUSE_BUTTON_LEFT, 0));
                    ((GuiEventListener) REIRuntime.getInstance().getOverlay().get().getDraggingContext()).mouseClicked(click, false);
                });
            }
        }

        /** Moves over the right side of the screen until REI names an item or a fluid there. */
        private static ItemKey hoverListed(ClientGameTestContext context, boolean fluid) {
            int width = context.computeOnClient(minecraft -> minecraft.getWindow().getGuiScaledWidth());
            for (int y = 40; y < 200; y += 9) {
                for (int x = width - 110; x < width - 5; x += 9) {
                    move(context, x, y);
                    ItemKey key = context.computeOnClient(minecraft -> switch (REIRuntime.getInstance().getOverlay().get().getEntryList().getFocusedStack().getValue()) {
                        case ItemStack stack when !fluid -> ItemKey.of(stack.getItem());
                        case FluidStack stack when fluid -> ItemKey.of(TankContent.of(stack.getFluid()));
                        case null, default -> ItemKey.EMPTY;
                    });
                    if (!key.isEmpty()) {
                        return key;
                    }
                }
            }
            throw new AssertionError("nothing to drag in REI's list");
        }

        private static void move(ClientGameTestContext context, int x, int y) {
            double scale = context.computeOnClient(minecraft -> (double) minecraft.getWindow().getGuiScale());
            context.getInput().setCursorPos((x + 0.5) * scale, (y + 0.5) * scale);
            context.waitTicks(2);
        }
    }
}
