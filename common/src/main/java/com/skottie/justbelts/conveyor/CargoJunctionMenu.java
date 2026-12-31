package com.skottie.justbelts.conveyor;

import java.util.Comparator;
import java.util.List;

import org.jspecify.annotations.Nullable;

import com.skottie.justbelts.common.Parcel;
import com.skottie.justbelts.filter.FilterMenu;
import com.skottie.justbelts.filter.FilterShownPayload;
import com.skottie.justbelts.filter.ItemFilter;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.manager.ItemPalette;
import com.skottie.justbelts.registry.ModBlocks;
import com.skottie.justbelts.registry.ModMenuTypes;
import com.skottie.linecore.BeltGraph;
import com.skottie.linecore.JunctionRule;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Menu of a cargo junction: a filter per side, by {@link Direction#get2DDataValue}, and buttons for the rule, the side that
 * goes first and the joins. What the sides do is read from the block state, so it is always the current one. Buttons name the
 * side and the wanted result, so two players cannot undo each other's click.
 */
public class CargoJunctionMenu extends FilterMenu {
    private static final int SIDES = 4;
    /** Ticks without a package leaving until the oldest one is shown. */
    private static final int STUCK = 40;
    /** Button ids: a rule, or one of these plus the side. A join adds {@link #WAY} times the way, and {@link #ROW}. */
    private static final int FIRST = 0x10;
    private static final int JOIN = 0x20;
    private static final int WAY = 4;
    private static final int ROW = 0x10;
    /** Payload of the open packet. */
    public static final StreamCodec<RegistryFriendlyByteBuf, Opening> OPENING = Opening.codec(SIDES);

    private final Player owner;
    /** Where the player looked when opening it, up in the screen. */
    private final Direction view;
    /** Palette id of what each lane is stuck with, in two halves because a data slot holds 16 bits. */
    private final DataSlot[] stuck = new DataSlot[4];

    /** Client side. */
    public CargoJunctionMenu(int containerId, Inventory inventory, Opening opening) {
        this(containerId, inventory, opening.pos());
        showOpening(opening);
    }

    public CargoJunctionMenu(int containerId, Inventory inventory, BlockPos pos) {
        super(ModMenuTypes.CARGO_JUNCTION.get(), containerId, inventory, pos, SIDES);
        owner = inventory.player;
        view = owner.getDirection();
        for (int half = 0; half < stuck.length; half++) {
            stuck[half] = addDataSlot(DataSlot.standalone());
        }
        look();
    }

    public static void open(ServerPlayer player, BlockPos pos) {
        BeltStore store = BeltStore.in(player.level());
        ItemFilter[] filters = new ItemFilter[SIDES];
        for (Direction side : Direction.Plane.HORIZONTAL) {
            filters[side.get2DDataValue()] = store.filter(pos, side);
        }
        openWithFilters(player, player.level().getBlockState(pos).getBlock().getName(), OPENING, pos,
                (id, inventory, opener) -> new CargoJunctionMenu(id, inventory, pos), filters);
    }

    private void look() {
        if (!(owner.level() instanceof ServerLevel level)) {
            return;
        }
        BeltManager manager = BeltManager.get(level);
        for (int lane = 0; lane < 2; lane++) {
            // without lanes the first one stands for all
            int cargo = lane > 0 && rule() != JunctionRule.CROSSING ? BeltGraph.NO_CARGO : BeltStore.of(manager).graph().waiting(pos.asLong(), lane, STUCK);
            int kind = cargo == BeltGraph.NO_CARGO ? ItemPalette.EMPTY : Parcel.kind(cargo);
            stuck[2 * lane].set(kind & 0xFFFF);
            stuck[2 * lane + 1].set(kind >>> 16);
        }
    }

    @Override
    public void broadcastChanges() {
        look();
        if (owner instanceof ServerPlayer player) {
            FilterShownPayload.showChanged(player, this);
        }
        super.broadcastChanges();
    }

    /**
     * Id in the level's palette of what the junction is stuck with, {@link ItemPalette#EMPTY} without anything. In a
     * crossing the lane from north to south is 1.
     */
    public int stuckWith(int lane) {
        return (stuck[2 * lane + 1].get() & 0xFFFF) << 16 | stuck[2 * lane].get() & 0xFFFF;
    }

    /** Nothing connected if the block is gone. */
    private BlockState state() {
        BlockState state = owner.level().getBlockState(pos);
        return state.getBlock() instanceof CargoJunctionBlock ? state : ModBlocks.CARGO_JUNCTION.get().defaultBlockState();
    }

    /** See {@link JunctionLinks}. */
    private int junction() {
        return CargoJunctionBlock.packed(state());
    }

    public JunctionRule rule() {
        return JunctionLinks.rule(junction());
    }

    /** {@link JunctionLinks#FREE}, {@link JunctionLinks#IN} or {@link JunctionLinks#OUT}. */
    public int way(Direction side) {
        return JunctionLinks.side(junction(), side);
    }

    /** See {@link CargoJunctionBlock#wrong}. */
    public boolean wrong(Direction side) {
        return CargoJunctionBlock.wrong(state(), side);
    }

    /** Up in the screen. */
    public Direction view() {
        return view;
    }

    /** Left, right, top and bottom in the screen. */
    public List<Direction> sides() {
        return List.of(view.getCounterClockWise(), view.getClockWise(), view, view.getOpposite());
    }

    /** Outputs that are not straight across from an input first, then the others. */
    @Override
    public List<Integer> filling() {
        int junction = junction();
        return sides().stream().filter(side -> JunctionLinks.hasFilter(junction, side))
                .sorted(Comparator.comparing(side -> JunctionLinks.side(junction, side.getOpposite()) == JunctionLinks.IN))
                .map(Direction::get2DDataValue).toList();
    }

    /** Whether a filter at an output counts. */
    private boolean filtersCount() {
        return filling().stream().anyMatch(filter -> !shown(filter).isNone());
    }

    /** What the block is at the moment. */
    public Component title() {
        return CargoJunctionBlock.title(state(), filtersCount());
    }

    /** 1 or 2 at a side in use with {@link JunctionRule#PRIORITY}, otherwise 0. */
    public int number(Direction side) {
        CargoJunctionBlock.Sign sign = CargoJunctionBlock.sign(state(), side);
        return sign == CargoJunctionBlock.Sign.ONE ? 1 : sign == CargoJunctionBlock.Sign.TWO ? 2 : 0;
    }

    /** Whether the number is a button: other sides do the same, and this one does not go before all of them. */
    public boolean canGoFirst(Direction side) {
        List<Direction> others = sides().stream().filter(other -> other != side && way(other) == way(side)).toList();
        return number(side) > 0 && !others.isEmpty() && (number(side) == 2 || others.stream().anyMatch(other -> number(other) == 1));
    }

    /** Whether another junction is at this side, directly or through a lift, and a button sets which one gives. */
    public boolean joins(Direction side) {
        BeltLinks.Lookup belts = BeltRoute.lookup(owner.level());
        int junction = belts.junctionAt(pos.asLong());
        long other = junction == BeltLinks.NONE ? BeltGraph.NOWHERE : JunctionLinks.joinedTo(belts, pos.asLong(), side);
        return other != BeltGraph.NOWHERE
                && (JunctionLinks.rule(junction) != JunctionRule.CROSSING || JunctionLinks.rule(belts.junctionAt(other)) != JunctionRule.CROSSING);
    }

    /** Whether the junction at this side touches, so there can be a row and they can be apart. */
    public boolean touches(Direction side) {
        return owner.level().getBlockState(pos.relative(side)).getBlock() instanceof CargoJunctionBlock;
    }

    /**
     * The block connected at this side: a belt, a lift, a cargo void or a junction, also one that is set apart. Null at a
     * free side, whatever stands there.
     */
    public @Nullable BlockPos connected(Direction side) {
        if (way(side) == JunctionLinks.FREE && !joins(side)) {
            return null;
        }
        BlockPos beside = pos.relative(side);
        return BeltLinks.leadsBelow(BeltRoute.lookup(owner.level()), pos.asLong(), side) ? beside.below() : beside;
    }

    /** What the join button does next: gives, takes, apart. */
    public int nextJoin(Direction side) {
        return switch (way(side)) {
            case JunctionLinks.OUT -> JunctionLinks.IN;
            case JunctionLinks.IN -> touches(side) ? JunctionLinks.FREE : JunctionLinks.OUT;
            default -> JunctionLinks.OUT;
        };
    }

    public static int ruleButton(JunctionRule rule) {
        return rule.ordinal();
    }

    public static int firstButton(Direction side) {
        return FIRST + side.get2DDataValue();
    }

    /** @param row for all junctions touching in this line */
    public static int joinButton(Direction side, int way, boolean row) {
        return JOIN + side.get2DDataValue() + WAY * way + (row ? ROW : 0);
    }

    /** The id is untrusted. The client only checks it, what changed comes back with the block state. */
    @Override
    public boolean clickMenuButton(Player player, int buttonId) {
        BeltStore store = player.level() instanceof ServerLevel level ? BeltStore.in(level) : null;
        if (buttonId >= 0 && buttonId < JunctionRule.values().length) {
            return store == null || store.setRule(pos, JunctionRule.values()[buttonId]);
        }
        if (buttonId >= FIRST && buttonId < FIRST + SIDES) {
            return store == null || store.setFirst(pos, Direction.from2DDataValue(buttonId - FIRST));
        }
        int join = buttonId - JOIN;
        int way = join % ROW / WAY;
        if (join < 0 || join >= 2 * ROW || way > JunctionLinks.OUT) {
            return false;
        }
        Direction side = Direction.from2DDataValue(join % WAY);
        return store == null || (join >= ROW ? store.setJoinRow(pos, side, way) : store.setJoin(pos, side, way));
    }

    @Override
    public ItemFilter stored(ServerLevel level, int slot) {
        return BeltStore.in(level).filter(pos, Direction.from2DDataValue(slot));
    }

    @Override
    protected void setStored(ServerLevel level, int slot, ItemFilter filter) {
        BeltStore.in(level).setFilter(pos, Direction.from2DDataValue(slot), filter);
    }

    @Override
    protected boolean isOwn(Block block) {
        return block instanceof CargoJunctionBlock;
    }
}
