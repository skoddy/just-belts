package com.skottie.justbelts.client.dev;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

import org.jspecify.annotations.Nullable;

import com.mojang.blaze3d.platform.InputConstants;
import com.skottie.justbelts.JustBelts;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.BeltStore;
import com.skottie.justbelts.conveyor.CargoJunctionBlock;
import com.skottie.justbelts.conveyor.CargoJunctionMenu;
import com.skottie.justbelts.dev.DevEnvironment;
import com.skottie.justbelts.dev.TestStructures;
import com.skottie.justbelts.filter.ItemFilter;
import com.skottie.justbelts.port.CargoPortMenu;
import com.skottie.justbelts.port.PortRole;
import com.skottie.justbelts.registry.ModBlocks;
import com.skottie.justbelts.registry.ModCreativeTabs;
import com.skottie.justbelts.registry.ModItems;
import com.skottie.justbelts.warehouse.WarehouseMenu;
import com.skottie.linecore.JunctionRule;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.WidgetTooltipHolder;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.gui.ConfigurationScreen;

/**
 * Takes a screenshot of every screen of the mod and of every item's tooltip: {@code run/screenshots/gui_<name>.png}. Run with
 * {@code ./gradlew runTest -PguiShot=true}; {@code -PstructureTour=all} ends with it. Dev only.
 */
public final class GuiShot {
    private static final boolean ACTIVE = Boolean.getBoolean("justbelts.dev.guiShot") && DevEnvironment.isActive();
    /** The superflat floor is at y = -61. */
    private static final int GROUND = -60;
    /** Away from the structures of the tour. */
    private static final int FIRST = -200;
    private static final int SPACING = 48;
    /** How far a structure is searched for blocks with a screen. */
    private static final int REACH = 40;

    private record Step(int delay, Consumer<Minecraft> action) {
    }

    private static final Deque<Step> STEPS = new ArrayDeque<>();
    /** Names of the pictures so far. */
    private static final Set<String> TAKEN = new HashSet<>();
    private static boolean started;
    private static int wait;

    private GuiShot() {
    }

    public static void onClientTick(ClientTickEvent.Post event) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.level == null || minecraft.player == null) {
            return;
        }
        if (ACTIVE && !started) {
            start();
        }
        if (!STEPS.isEmpty() && ++wait >= STEPS.getFirst().delay()) {
            wait = 0;
            STEPS.removeFirst().action().accept(minecraft);
        }
    }

    /** Also closes the game at the end. */
    static void start() {
        started = true;
        then(80, minecraft -> {
            minecraft.options.pauseOnLostFocus = false;
            // no chat behind the screens
            hud(minecraft, false);
            minecraft.player.connection.sendCommand("gamemode creative");
            minecraft.player.connection.sendCommand("time set noon");
        });
        structure("junction_rules", FIRST);
        structure("cargo_ports", FIRST - SPACING);
        structure("on_demand", FIRST - 2 * SPACING);
        for (var item : ModItems.ITEMS.entries()) {
            then(1, minecraft -> minecraft.gui.setScreen(new Tooltip(item.get().getDefaultInstance(), null)));
            shot("tooltip_" + item.id().getPath());
        }
        // the creative inventory adds the names of tabs
        then(1, minecraft -> minecraft.gui.setScreen(new CreativeModeInventoryScreen(minecraft.player, minecraft.player.connection.enabledFeatures(), false)));
        then(5, minecraft -> {
            ItemStack junction = ModItems.CARGO_JUNCTION.get().getDefaultInstance();
            List<Component> lines = new ArrayList<>(Screen.getTooltipFromItem(minecraft, junction));
            lines.add(1, Component.translatable(ModCreativeTabs.MAIN_TITLE_KEY));
            minecraft.gui.setScreen(new Tooltip(junction, lines));
        });
        shot("tooltip_cargo_junction_creative");
        then(1, minecraft -> minecraft.gui.setScreen(new ConfigurationScreen(ModList.get().getModContainerById(JustBelts.MODID).orElseThrow(), null)));
        shot("config");
        // the only entry leads to the lift's settings
        then(1, minecraft -> press(minecraft.gui.screen()));
        shot("config_lift");
        then(20, minecraft -> {
            JustBelts.LOGGER.info("[gui shot] done, {} pictures", TAKEN.size());
            minecraft.gui.setScreen(null);
            hud(minecraft, true);
            minecraft.stop();
        });
    }

    /** Presses the first button that does not close the screen. */
    private static boolean press(ContainerEventHandler parent) {
        for (GuiEventListener child : parent.children()) {
            if (child instanceof Button button && button.active && !button.getMessage().equals(CommonComponents.GUI_DONE)) {
                button.onPress(new KeyEvent(InputConstants.KEY_RETURN, 0, 0, false));
                return true;
            }
            if (child instanceof ContainerEventHandler inner && press(inner)) {
                return true;
            }
        }
        return false;
    }

    private static void then(int delay, Consumer<Minecraft> action) {
        STEPS.addLast(new Step(delay, action));
    }

    private static void shot(String name) {
        then(10, minecraft -> take(minecraft, name));
    }

    private static void take(Minecraft minecraft, String name) {
        TAKEN.add(name);
        Screenshot.grab(minecraft.gameDirectory, "gui_" + name + ".png", minecraft.gameRenderer.mainRenderTarget(), 1,
                message -> JustBelts.LOGGER.info("[gui shot] {}: {}", name, message.getString()));
    }

    /** Every kind of screen that the blocks of a test structure open. */
    private static void structure(String name, int x) {
        BlockPos at = new BlockPos(x, GROUND, 0);
        then(1, minecraft -> minecraft.player.connection.sendCommand("tp @s " + (x - 3) + " " + GROUND + " 0 -90 20"));
        then(60, minecraft -> minecraft.getSingleplayerServer().execute(() -> {
            ServerLevel level = player(minecraft).level();
            // junctions of an earlier run would keep their filters
            for (BlockPos pos : around(at)) {
                if (level.getBlockState(pos).getBlock() instanceof CargoJunctionBlock) {
                    level.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
                }
            }
            TestStructures.ALL.get(name).place(level, at);
        }));
        // runs for a while, so there are packages on the belts
        then(100, minecraft -> {
            Deque<Step> after = new ArrayDeque<>(STEPS);
            STEPS.clear();
            List<BlockPos> junctions = new ArrayList<>();
            for (BlockPos pos : around(at)) {
                BlockState state = minecraft.level.getBlockState(pos);
                PortRole port = BeltBlock.portRole(state);
                if (state.is(ModBlocks.CARGO_WAREHOUSE.get())) {
                    open(pos.immutable(), "warehouse");
                } else if (port == PortRole.INPUT && name.equals("on_demand")) {
                    open(pos.immutable(), "port_on_demand");
                } else if (port != PortRole.NEUTRAL || state.getBlock() instanceof CargoJunctionBlock) {
                    open(pos.immutable(), port == PortRole.NEUTRAL ? null : "port_" + port.name().toLowerCase(Locale.ROOT));
                }
                if (state.getBlock() instanceof CargoJunctionBlock) {
                    junctions.add(pos.immutable());
                }
            }
            // what the structure does not have: a splitter with a filter, a balancer with Priority, and a junction alone
            again(junctions, (level, pos) -> BeltStore.in(level).setFilter(pos, Direction.EAST, ItemFilter.of(Items.COPPER_INGOT)));
            again(junctions, (level, pos) -> BeltStore.in(level).setRule(pos, JunctionRule.PRIORITY));
            if (!junctions.isEmpty()) {
                again(List.of(at.west(2)), (level, pos) -> level.setBlockAndUpdate(pos, ModBlocks.CARGO_JUNCTION.get().defaultBlockState()));
            }
            STEPS.addAll(after);
        });
    }

    private static Iterable<BlockPos> around(BlockPos at) {
        return BlockPos.betweenClosed(at.offset(-2, 0, -REACH), at.offset(REACH, 2, REACH));
    }

    /** Opens the junctions once more after a change. */
    private static void again(List<BlockPos> junctions, BiConsumer<ServerLevel, BlockPos> change) {
        then(1, minecraft -> minecraft.getSingleplayerServer().execute(() -> junctions.forEach(pos -> change.accept(player(minecraft).level(), pos))));
        junctions.forEach(pos -> open(pos, null));
    }

    /** @param name of the picture, null for the screen's title */
    private static void open(BlockPos pos, @Nullable String name) {
        then(1, minecraft -> minecraft.player.connection.sendCommand("tp @s " + (pos.getX() + 2) + " " + (GROUND + 1) + " " + (pos.getZ() + 2) + " 180 40"));
        then(3, minecraft -> minecraft.getSingleplayerServer().execute(() -> {
            if (player(minecraft).level().getBlockState(pos).is(ModBlocks.CARGO_WAREHOUSE.get())) {
                WarehouseMenu.open(player(minecraft), pos, ModBlocks.CARGO_WAREHOUSE.get().getName());
            } else if (name == null) {
                CargoJunctionMenu.open(player(minecraft), pos);
            } else {
                CargoPortMenu.open(player(minecraft), pos, ModBlocks.CARGO_PORT.get().getName());
            }
        }));
        then(10, minecraft -> {
            if (minecraft.gui.screen() == null) {
                JustBelts.LOGGER.warn("[gui shot] no screen at {}", pos.toShortString());
                return;
            }
            String picture = name != null ? name : "junction_" + minecraft.gui.screen().getTitle().getString().toLowerCase(Locale.ROOT).replace(' ', '_');
            if (!TAKEN.contains(picture)) {
                take(minecraft, picture);
            }
            minecraft.player.closeContainer();
        });
    }

    private static ServerPlayer player(Minecraft minecraft) {
        return minecraft.getSingleplayerServer().getPlayerList().getPlayer(minecraft.player.getUUID());
    }

    /** Only an item's tooltip. */
    private static final class Tooltip extends Screen {
        private final ItemStack stack;
        private final @Nullable List<Component> lines;

        /** @param lines null for the usual ones */
        private Tooltip(ItemStack stack, @Nullable List<Component> lines) {
            super(stack.getHoverName());
            this.stack = stack;
            this.lines = lines;
        }

        @Override
        public void extractRenderState(GuiGraphicsExtractor graphics) {
            super.extractRenderState(graphics);
            // the same way as a slot
            WidgetTooltipHolder holder = new WidgetTooltipHolder();
            holder.set(net.minecraft.client.gui.components.Tooltip.createForItem(lines == null ? getTooltipFromItem(minecraft, stack) : lines, stack));
            holder.refreshTooltipForNextRenderPass(graphics, width / 3, height / 3, true, false, ScreenRectangle.empty());
        }
    }

    private static void hud(Minecraft minecraft, boolean shown) {
        if (minecraft.gui.hud.isHidden() == shown) {
            minecraft.gui.hud.toggle();
        }
    }
}
