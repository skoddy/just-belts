package com.skottie.justbelts.client.dev.gametest;

import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;

import com.skottie.justbelts.dev.ModelShowcase;
import com.skottie.justbelts.registry.ModItems;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.TextureFilteringMethod;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.ChatVisiblity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;

/**
 * Screenshots of {@link ModelShowcase} and the block items on Fabric, for comparison with NeoForge. The matching
 * NeoForge images come from {@code ./gradlew runTest -Pwindow=854x480 -PstructureTour=model_showcase
 * -PstructureTourView=dx,dy,dz,yaw,pitch} and {@code -PitemShot=true}. Asserts nothing.
 */
public final class FabricModelShots implements FabricClientGameTest {
    /** Relative to the center of the player's block. */
    record View(String name, double dx, double dy, double dz, float yaw, float pitch) {
    }

    static final List<View> VIEWS = List.of(
            new View("overview", 2, 7, -5, -50, 42),
            new View("close", 6, 0.5, -1.5, -27, 42),
            new View("tiers", 2, 3.5, -2.5, -33, 31),
            new View("close_lift", 16, 1, -2, -34, 17),
            new View("close_ports", 16, 1, 3.5, -30, 28),
            new View("slopes", 3, 3, 9, -35, 34),
            // signs on the west and north, then on the east and south sides, and from afar
            new View("signs", 14, 1.5, 10.5, -32, 22),
            new View("signs_crossing", 23, 1.5, 10.5, -32, 22),
            new View("signs_back", 26, 1.5, 17.2, 135, 22),
            new View("signs_far", 13, 3, 0, -15, 14));
    /** Same timing as the NeoForge structure tour. */
    private static final int NOON = 6000;
    private static final int MIDNIGHT = 18000;
    private static final int OVERVIEW_TICKS = 320;
    private static final int VIEW_TICKS = 350;
    private static final int SETTLE_TICKS = 20;
    /** Same order as in {@code ItemShot}. */
    private static final List<Supplier<? extends Item>> ITEMS = List.of(ModItems.CARGO_JUNCTION, ModItems.CARGO_SHREDDER, ModItems.CARGO_SENSOR,
            ModItems.CARGO_LIFT, ModItems.CARGO_PORT, ModItems.SIMPLE_BELT);
    /** Same distance as in {@code TestStructureCommand}. */
    private static final int AHEAD = 4;

    @Override
    public void runTest(ClientGameTestContext context) {
        try (TestSingleplayerContext world = context.worldBuilder().create()) {
            context.runOnClient(minecraft -> {
                minecraft.options.textureFiltering().set(TextureFilteringMethod.ANISOTROPIC);
                minecraft.options.maxAnisotropyBit().set(2);
                minecraft.options.chatVisibility().set(ChatVisiblity.HIDDEN);
            });
            world.getClientLevel().waitForChunksRender();
            BlockPos stand = world.getServer().computeOnServer(server -> {
                ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
                ServerLevel level = player.level();
                BlockPos at = player.blockPosition();
                for (int x = -8; x <= 32; x++) {
                    for (int z = -12; z <= 24; z++) {
                        level.setBlockAndUpdate(at.offset(x, -1, z), Blocks.SMOOTH_STONE.defaultBlockState());
                    }
                }
                ModelShowcase.place(level, at.east(AHEAD));
                return at;
            });
            world.getServer().runCommand("gamemode spectator @a");
            world.getServer().runCommand("weather clear");
            for (int time : new int[] {NOON, MIDNIGHT}) {
                for (View view : VIEWS) {
                    world.getServer().runCommand(String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f %.1f %.1f", stand.getX() + 0.5 + view.dx(),
                            stand.getY() + view.dy(), stand.getZ() + 0.5 + view.dz(), view.yaw(), view.pitch()));
                    // time keeps running while the frames settle
                    int at = time + (view.name().equals("overview") ? OVERVIEW_TICKS : VIEW_TICKS);
                    world.getServer().runCommand("time set " + (at - SETTLE_TICKS));
                    context.waitTicks(SETTLE_TICKS);
                    world.getClientLevel().waitForChunksRender();
                    FrameShot.take(context, "justbelts_model_" + (time == NOON ? "noon" : "midnight") + "_" + view.name());
                }
            }
            items(context, world);
        }
    }

    /** Items in first person and in the inventory, with the same setup as {@code ItemShot}. */
    private static void items(ClientGameTestContext context, TestSingleplayerContext world) {
        world.getServer().runCommand("time set " + MIDNIGHT);
        world.getServer().runCommand("gamemode survival @a");
        world.getServer().runOnServer(server -> {
            ServerPlayer player = server.getPlayerList().getPlayers().getFirst();
            for (int slot = 0; slot < ITEMS.size(); slot++) {
                player.getInventory().setItem(slot, new ItemStack(ITEMS.get(slot).get()));
            }
        });
        world.getServer().runCommand("tp @a ~ ~ ~ -90 15");
        for (int slot = 0; slot < ITEMS.size(); slot++) {
            int selected = slot;
            context.runOnClient(minecraft -> minecraft.player.getInventory().setSelectedSlot(selected));
            context.waitTicks(SETTLE_TICKS);
            FrameShot.take(context, "justbelts_model_item_" + slot + "_hand");
        }
        context.setScreen(() -> new InventoryScreen(Minecraft.getInstance().player));
        context.waitForScreen(InventoryScreen.class);
        context.waitTicks(SETTLE_TICKS);
        FrameShot.take(context, "justbelts_model_item_inventory");
        context.setScreen(() -> null);
    }
}
