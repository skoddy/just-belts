package com.skottie.justbelts.client.dev;

import java.util.List;
import java.util.Locale;

import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.dev.DevEnvironment;
import com.skottie.justbelts.registry.ModItems;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/**
 * Takes screenshots of the block items in first person, third person and the inventory. Run with {@code ./gradlew
 * runTest -PitemShot=true}, saved as {@code run/screenshots/item_*.png}. Dev only. Restores hotbar and camera
 * afterwards.
 */
public final class ItemShot {
    private static final boolean ACTIVE = Boolean.getBoolean("justbelts.dev.itemShot") && DevEnvironment.isActive();
    /** In ticks. */
    private static final int START = 100;
    /** In ticks. */
    private static final int STEP = 40;
    private static final List<Item> ITEMS = List.of(ModItems.CARGO_JUNCTION.get(), ModItems.CARGO_SHREDDER.get(), ModItems.CARGO_SENSOR.get(),
            ModItems.CARGO_LIFT.get(), ModItems.CARGO_PORT.get(), ModItems.SIMPLE_BELT.get());

    private static int ticks;
    private static ItemStack[] kept;
    private static int keptSlot;
    private static float[] look;

    private ItemShot() {
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (!ACTIVE || minecraft.level == null || minecraft.player == null) {
            return;
        }
        int tick = ticks++ - START;
        if (tick < 0) {
            return;
        }
        int item = tick / STEP;
        int phase = tick % STEP;
        if (tick == 0) {
            kept = new ItemStack[ITEMS.size()];
            keptSlot = minecraft.player.getInventory().getSelectedSlot();
            look = new float[] {minecraft.player.getYRot(), minecraft.player.getXRot()};
            for (int slot = 0; slot < ITEMS.size(); slot++) {
                kept[slot] = minecraft.player.getInventory().getItem(slot).copy();
                ItemStack stack = new ItemStack(ITEMS.get(slot));
                int at = slot;
                onServer(minecraft, player -> player.getInventory().setItem(at, stack.copy()));
            }
            minecraft.player.connection.sendCommand(String.format(Locale.ROOT, "tp @s ~ ~ ~ %.2f 15", look[0]));
        }
        if (item < ITEMS.size()) {
            if (phase == 0) {
                minecraft.options.setCameraType(CameraType.FIRST_PERSON);
                minecraft.player.getInventory().setSelectedSlot(item);
            } else if (phase == 20) {
                shot(minecraft, "item_" + item + "_hand.png");
                minecraft.options.setCameraType(CameraType.THIRD_PERSON_FRONT);
            } else if (phase == 35) {
                shot(minecraft, "item_" + item + "_third.png");
                minecraft.options.setCameraType(CameraType.FIRST_PERSON);
            }
            return;
        }
        int end = tick - ITEMS.size() * STEP;
        if (end == 0) {
            minecraft.gui.setScreen(new InventoryScreen(minecraft.player));
        } else if (end == 20) {
            shot(minecraft, "item_inventory.png");
            minecraft.gui.setScreen(null);
            for (int slot = 0; slot < kept.length; slot++) {
                ItemStack stack = kept[slot];
                int at = slot;
                onServer(minecraft, player -> player.getInventory().setItem(at, stack));
            }
            minecraft.player.getInventory().setSelectedSlot(keptSlot);
            minecraft.player.connection.sendCommand(String.format(Locale.ROOT, "tp @s ~ ~ ~ %.2f %.2f", look[0], look[1]));
        } else if (end == 30) {
            minecraft.stop();
        }
    }

    private static void onServer(Minecraft minecraft, java.util.function.Consumer<ServerPlayer> change) {
        var server = minecraft.getSingleplayerServer();
        var uuid = minecraft.player.getUUID();
        server.execute(() -> {
            ServerPlayer player = server.getPlayerList().getPlayer(uuid);
            if (player != null) {
                change.accept(player);
            }
        });
    }

    private static void shot(Minecraft minecraft, String name) {
        Screenshot.grab(minecraft.gameDirectory, name, minecraft.gameRenderer.mainRenderTarget(), 1,
                message -> JustBelts.LOGGER.info("[item shot] {}", message.getString()));
    }
}
