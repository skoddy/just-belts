package com.skottie.justbelts.client.filter;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import org.jspecify.annotations.Nullable;

import com.mojang.blaze3d.platform.InputConstants;
import com.skottie.justbelts.client.conveyor.ClientBelts;
import com.skottie.justbelts.client.render.TankLook;
import com.skottie.justbelts.common.ColorLanguage;
import com.skottie.justbelts.conveyor.CargoJunctionMenu;
import com.skottie.justbelts.conveyor.JunctionLinks;
import com.skottie.linecore.JunctionRule;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/**
 * Cargo junction screen: the block from above with what is connected to it, a filter at every side that is no input, and a button
 * per rule. Everything is read from the menu each frame, so it follows what changes in the world.
 */
public class CargoJunctionScreen extends FilterWindowScreen<CargoJunctionMenu> {
    /** Middle of the junction in the picture. */
    private static final int MIDDLE_X = PICTURE_X + PICTURE_WIDTH / 2;
    private static final int MIDDLE_Y = PICTURE_Y + PICTURE_HEIGHT / 2;

    /** Distances from the middle. */
    private static final int LID = 17;
    private static final int KNOT = 5;
    private static final int NUMBER = 12;
    private static final int ARROW = 26;
    private static final int JOIN = 24;
    private static final int STUCK = 12;
    private static final int LINE = 2;

    private static final int NUMBER_WIDTH = 10;
    private static final int NUMBER_HEIGHT = 12;
    private static final int JOIN_SIZE = 12;

    private static final int RULE_STEP = 22;
    private static final int RULE_WIDTH = 20;

    private static final int WHITE = 0xFFFFFFFF;
    private static final int PALE = 0xFFD8D8D8;
    /** Light, the lid under them is dark. */
    private static final int LINES = 0xFFB5BCC2;
    private static final int CROSSED_OUT = 0xFF1C1C1C;
    private static final int SIGN = 0xFF24272B;
    private static final Identifier BUTTON = Identifier.withDefaultNamespace("widget/button");
    private static final Identifier BUTTON_HOVERED = Identifier.withDefaultNamespace("widget/button_highlighted");
    private static final Identifier BUTTON_PRESSED = Identifier.withDefaultNamespace("widget/button_disabled");

    public CargoJunctionScreen(CargoJunctionMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, TALL);
    }

    @Override
    public Component getTitle() {
        return menu.title();
    }

    @Override
    protected List<Row> rows() {
        List<Row> rows = new ArrayList<>();
        for (int filter : menu.filling()) {
            Direction side = Direction.from2DDataValue(filter);
            int x = x(side);
            int y = y(side);
            // four in a line at the top and bottom, a block left and right
            rows.add(x == 0 ? new Row(filter, MIDDLE_X - 2 * SLOT, MIDDLE_Y - SLOT / 2 + 39 * y, 4)
                    : new Row(filter, MIDDLE_X - SLOT + 59 * x, MIDDLE_Y - SLOT));
        }
        return rows;
    }

    /** Where a side is in the picture: 1 to the right. */
    private int x(Direction side) {
        return side == menu.view().getClockWise() ? 1 : side == menu.view().getCounterClockWise() ? -1 : 0;
    }

    /** 1 to the bottom. */
    private int y(Direction side) {
        return side == menu.view() ? -1 : side == menu.view().getOpposite() ? 1 : 0;
    }

    private int middleX(Direction side, int distance) {
        return leftPos + MIDDLE_X + distance * x(side);
    }

    private int middleY(Direction side, int distance) {
        return topPos + MIDDLE_Y + distance * y(side);
    }

    private static boolean around(double mouseX, double mouseY, int x, int y, int width, int height) {
        return in(mouseX, mouseY, x - width / 2, y - height / 2, width, height);
    }

    private @Nullable JunctionRule ruleAt(double x, double y) {
        for (JunctionRule rule : JunctionRule.values()) {
            if (in(x, y, leftPos + CONTROLS_X + RULE_STEP * rule.ordinal(), topPos + CONTROLS_Y, RULE_WIDTH, CONTROLS_HEIGHT)) {
                return rule;
            }
        }
        return null;
    }

    /** Side whose number is under the mouse and can be clicked. */
    private @Nullable Direction firstAt(double x, double y) {
        return menu.sides().stream()
                .filter(side -> around(x, y, middleX(side, NUMBER), middleY(side, NUMBER), NUMBER_WIDTH, NUMBER_HEIGHT) && menu.canGoFirst(side))
                .findFirst().orElse(null);
    }

    private @Nullable Direction joinAt(double x, double y) {
        return menu.sides().stream()
                .filter(side -> around(x, y, middleX(side, JOIN), middleY(side, JOIN), JOIN_SIZE, JOIN_SIZE) && menu.joins(side))
                .findFirst().orElse(null);
    }

    @Override
    protected boolean clickPanel(MouseButtonEvent event) {
        if (event.button() != InputConstants.MOUSE_BUTTON_LEFT) {
            return false;
        }
        JunctionRule rule = ruleAt(event.x(), event.y());
        Direction first = firstAt(event.x(), event.y());
        Direction join = joinAt(event.x(), event.y());
        if (rule != null) {
            menuButton(CargoJunctionMenu.ruleButton(rule));
        } else if (first != null) {
            menuButton(CargoJunctionMenu.firstButton(first));
        } else if (join != null) {
            menuButton(CargoJunctionMenu.joinButton(join, menu.nextJoin(join), event.hasShiftDown() && menu.touches(join)));
        }
        return rule != null || first != null || join != null;
    }

    @Override
    protected void extractPicture(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        JunctionView.extract(graphics, leftPos, topPos, menu);
        extractLines(graphics);
        for (Direction side : menu.sides()) {
            int way = menu.way(side);
            if (menu.joins(side)) {
                int x = middleX(side, JOIN);
                int y = middleY(side, JOIN);
                button(graphics, x - JOIN_SIZE / 2, y - JOIN_SIZE / 2, JOIN_SIZE, JOIN_SIZE, side == joinAt(mouseX, mouseY));
                if (way == JunctionLinks.FREE) {
                    PixelIcons.drawAround(graphics, x, y, arrow(side, JunctionLinks.OUT), WHITE);
                    PixelIcons.drawAround(graphics, x, y, PixelIcons.CROSSED_OUT, CROSSED_OUT);
                } else {
                    PixelIcons.drawAround(graphics, x, y, arrow(side, way), color(side));
                }
            } else if (way != JunctionLinks.FREE) {
                PixelIcons.drawAround(graphics, middleX(side, ARROW), middleY(side, ARROW), arrow(side, way), color(side));
            }
            if (menu.number(side) > 0) {
                extractNumber(graphics, side, mouseX, mouseY);
            }
        }
        extractStuck(graphics);
        extractRules(graphics, mouseX, mouseY);
    }

    private int color(Direction side) {
        return menu.wrong(side) ? ColorLanguage.WRONG : menu.way(side) == JunctionLinks.IN ? ColorLanguage.ITEMS_IN : ColorLanguage.ITEMS_OUT;
    }

    private String[] arrow(Direction side, int way) {
        Direction towards = way == JunctionLinks.OUT ? side : side.getOpposite();
        return x(towards) > 0 ? PixelIcons.ARROW_RIGHT : x(towards) < 0 ? PixelIcons.ARROW_LEFT : y(towards) > 0 ? PixelIcons.ARROW_DOWN : PixelIcons.ARROW_UP;
    }

    private static void button(GuiGraphicsExtractor graphics, int x, int y, int width, int height, boolean hovered) {
        graphics.blitSprite(RenderPipelines.GUI_TEXTURED, hovered ? BUTTON_HOVERED : BUTTON, x, y, width, height);
    }

    /** From every side in use to the middle. In a crossing the lane from top to bottom passes under the other one. */
    private void extractLines(GuiGraphicsExtractor graphics) {
        boolean crossing = menu.rule() == JunctionRule.CROSSING;
        boolean over = crossing && menu.sides().stream().anyMatch(side -> x(side) != 0 && menu.way(side) != JunctionLinks.FREE);
        boolean used = false;
        for (Direction side : menu.sides()) {
            if (menu.way(side) == JunctionLinks.FREE) {
                continue;
            }
            used = true;
            int near = over && y(side) != 0 ? KNOT : 0;
            int x0 = middleX(side, near);
            int y0 = middleY(side, near);
            int x1 = middleX(side, LID);
            int y1 = middleY(side, LID);
            int wideX = y(side) != 0 ? LINE : 0;
            int wideY = x(side) != 0 ? LINE : 0;
            graphics.fill(Math.min(x0, x1) - wideX, Math.min(y0, y1) - wideY, Math.max(x0, x1) + wideX, Math.max(y0, y1) + wideY, LINES);
        }
        if (used && !crossing) {
            graphics.fill(leftPos + MIDDLE_X - KNOT, topPos + MIDDLE_Y - KNOT, leftPos + MIDDLE_X + KNOT, topPos + MIDDLE_Y + KNOT, LINES);
        }
    }

    private void extractNumber(GuiGraphicsExtractor graphics, Direction side, int mouseX, int mouseY) {
        int x = middleX(side, NUMBER) - NUMBER_WIDTH / 2;
        int y = middleY(side, NUMBER) - NUMBER_HEIGHT / 2;
        if (menu.canGoFirst(side)) {
            button(graphics, x, y, NUMBER_WIDTH, NUMBER_HEIGHT, side == firstAt(mouseX, mouseY));
        } else {
            graphics.fill(x, y, x + NUMBER_WIDTH, y + NUMBER_HEIGHT, SIGN);
        }
        graphics.text(font, Integer.toString(menu.number(side)), x + 3, y + 2, WHITE, false);
    }

    /** What the line is stuck with: in the middle, in a crossing on its lane before the middle. */
    private void extractStuck(GuiGraphicsExtractor graphics) {
        for (int lane = 0; lane < 2; lane++) {
            ItemStack stuck = stuckWith(lane);
            if (!stuck.isEmpty()) {
                boolean crossing = menu.rule() == JunctionRule.CROSSING;
                Direction from = stuckAt(lane);
                float size = crossing ? 12.0F : 14.0F;
                graphics.pose().pushMatrix();
                graphics.pose().translate(middleX(from, crossing ? STUCK : 0) - size / 2, middleY(from, crossing ? STUCK : 0) - size / 2);
                graphics.pose().scale(size / 16.0F, size / 16.0F);
                TankLook.icon(graphics, stuck, 0, 0);
                graphics.pose().popMatrix();
            }
        }
    }

    private ItemStack stuckWith(int lane) {
        ItemStack stuck = ClientBelts.item(menu.stuckWith(lane));
        return stuck == null ? ItemStack.EMPTY : stuck;
    }

    /** The input of a lane. */
    private Direction stuckAt(int lane) {
        Direction one = lane == 0 ? Direction.WEST : Direction.NORTH;
        return menu.way(one) == JunctionLinks.IN ? one : one.getOpposite();
    }

    private void extractRules(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        JunctionRule hovered = ruleAt(mouseX, mouseY);
        for (JunctionRule rule : JunctionRule.values()) {
            int x = leftPos + CONTROLS_X + RULE_STEP * rule.ordinal();
            int y = topPos + CONTROLS_Y;
            boolean active = rule == menu.rule();
            if (active) {
                graphics.blitSprite(RenderPipelines.GUI_TEXTURED, BUTTON_PRESSED, x, y, RULE_WIDTH, CONTROLS_HEIGHT);
            } else {
                button(graphics, x, y, RULE_WIDTH, CONTROLS_HEIGHT, rule == hovered);
            }
            String[] sign = switch (rule) {
                case BALANCE -> PixelIcons.BALANCE;
                case PRIORITY -> PixelIcons.PRIORITY;
                case CROSSING -> PixelIcons.CROSSING;
            };
            PixelIcons.draw(graphics, x + RULE_WIDTH / 2 - sign[0].length(), y + CONTROLS_HEIGHT / 2 - sign.length, sign, active ? WHITE : PALE, 2);
        }
    }

    @Override
    protected void extractExtras(GuiGraphicsExtractor graphics, int mouseX, int mouseY) {
        List<Component> lines = tooltip(mouseX, mouseY);
        if (!lines.isEmpty() && menu.getCarried().isEmpty()) {
            graphics.setTooltipForNextFrame(font, lines, Optional.empty(), mouseX, mouseY);
        }
    }

    private List<Component> tooltip(int mouseX, int mouseY) {
        JunctionRule rule = ruleAt(mouseX, mouseY);
        if (rule != null) {
            return List.of(FilterTexts.text("rule." + rule.name().toLowerCase(Locale.ROOT)));
        }
        if (firstAt(mouseX, mouseY) != null) {
            return List.of(FilterTexts.text("rule.first"));
        }
        Direction join = joinAt(mouseX, mouseY);
        if (join != null) {
            Component now = FilterTexts.text(switch (menu.way(join)) {
                case JunctionLinks.IN -> "join.in";
                case JunctionLinks.OUT -> "join.out";
                default -> "join.apart";
            });
            return menu.touches(join) ? List.of(now, FilterTexts.text("join.row")) : List.of(now);
        }
        for (int lane = 0; lane < 2; lane++) {
            int distance = menu.rule() == JunctionRule.CROSSING ? STUCK : 0;
            Direction from = stuckAt(lane);
            ItemStack stuck = stuckWith(lane);
            if (!stuck.isEmpty() && around(mouseX, mouseY, middleX(from, distance), middleY(from, distance), NUMBER_HEIGHT, NUMBER_HEIGHT)) {
                return List.of(stuck.getHoverName());
            }
        }
        return List.of();
    }
}
