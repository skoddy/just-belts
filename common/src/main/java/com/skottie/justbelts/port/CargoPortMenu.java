package com.skottie.justbelts.port;

import com.skottie.justbelts.common.MenuNumbersPayload;
import com.skottie.justbelts.common.Parcel;
import com.skottie.justbelts.filter.FilterMenu;
import com.skottie.justbelts.filter.ItemFilter;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.conveyor.WarehouseStore;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.manager.ItemPalette;
import com.skottie.justbelts.platform.ItemKey;
import com.skottie.justbelts.registry.ModMenuTypes;
import com.skottie.linecore.Demand;
import com.skottie.linecore.Supply;

import org.jspecify.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

/**
 * Cargo port menu: the store's face to use, for outputs the filter and stack size, for inputs what they order ({@link OnDemand}). All of it is stored in the
 * {@link PortStore} and synced while the menu is open, since other players and ports can change it.
 */
public class CargoPortMenu extends FilterMenu implements MenuNumbersPayload.Shows {
    /** Button ids. */
    public static final int UP_TO = 0x1000;
    public static final int EXACTLY = UP_TO + 1;
    public static final int PLAIN = UP_TO + 2;
    public static final int WRAPPED = UP_TO + 3;
    public static final int TO_ANYWHERE = UP_TO + 4;
    public static final int TO_WAREHOUSE = UP_TO + 5;
    /** Button ids for the stack size: this plus the {@link AmountStep}. */
    private static final int TAKE_STEP = 0x1100;
    /** With Shift the stack size goes in steps of this. */
    private static final int TAKE_STACK = 8;
    private static final int STEPS = AmountStep.values().length;
    /** Button ids for the faces: this plus the 3D data value, or plus 6 for none. */
    private static final int ACCESS = 0x2000;
    private static final int FACES = Direction.values().length;
    public static final int OFF = 0x3000;
    public static final int ON = OFF + 1;
    public static final int NOT_FIRST = OFF + 2;
    public static final int FIRST = OFF + 3;
    /** Button ids for the sides of the order slots: this plus slot times 8 plus the 3D data value. */
    private static final int ORDER_SIDE = 0x3100;
    /** Button ids for the amounts of the order slots: this plus slot times {@link #STEPS} plus the {@link AmountStep}. */
    private static final int ORDER_STEP = 0x3200;
    /** The same with a number: this plus slot times {@link #AMOUNTS} plus the amount. */
    private static final int ORDER_AMOUNT = 0x4000;
    private static final int AMOUNTS = 0x1000;
    public static final int ORDERS = OnDemand.SLOTS;
    /** Two by two. */
    private static final int ORDER_X = 130;
    private static final int ORDER_Y = 34;
    /** Among the numbers for the client: the switches as bits, the sides that other ports use, then these for each slot. */
    private static final int FIRST_ORDER = 2;
    private static final int AMOUNT = 0;
    private static final int SIDE = 1;
    private static final int LINK = 2;
    private static final int SUGGESTED = 3;
    private static final int PER_ORDER = 4;
    /** Payload of the open packet. */
    public static final StreamCodec<RegistryFriendlyByteBuf, Opening> OPENING = Opening.codec(1);

    private final DataSlot take = DataSlot.standalone();
    /** 1 for exactly the stack size, 0 for up to it. */
    private final DataSlot exact = DataSlot.standalone();
    /** 1 to send packages as parcels. */
    private final DataSlot wraps = DataSlot.standalone();
    /** 1 to send items only to warehouses. */
    private final DataSlot toWarehouse = DataSlot.standalone();
    /** Bit set of 3D data values. */
    private final DataSlot open = DataSlot.standalone();
    /** By 2D data value, encoded by {@link PortSides}. */
    private final DataSlot[] beside = new DataSlot[4];
    /** The menu closes if the port changes between input and output. */
    private final boolean input;
    private final Player owner;
    private final SimpleContainer orders = new SimpleContainer(ORDERS);
    private final MenuNumbersPayload.Sent sent = new MenuNumbersPayload.Sent();
    private long[] numbers = new long[FIRST_ORDER + ORDERS * PER_ORDER];

    /** Client side. */
    public CargoPortMenu(int containerId, Inventory inventory, Opening opening) {
        this(containerId, inventory, opening.pos());
        showOpening(opening);
    }

    public static void open(ServerPlayer player, BlockPos pos, Component title) {
        ItemFilter filter = filterAt(player.level(), pos);
        openWithFilters(player, title, OPENING, pos, (id, inventory, opener) -> new CargoPortMenu(id, inventory, pos), filter);
    }

    public CargoPortMenu(int containerId, Inventory inventory, BlockPos pos) {
        super(ModMenuTypes.CARGO_PORT.get(), containerId, inventory, pos, 1);
        owner = inventory.player;
        input = BeltBlock.feedsStore(owner.level().getBlockState(pos));
        addDataSlot(take);
        addDataSlot(exact);
        addDataSlot(wraps);
        addDataSlot(toWarehouse);
        addDataSlot(open);
        for (int side = 0; side < beside.length; side++) {
            beside[side] = addDataSlot(DataSlot.standalone());
        }
        for (int slot = 0; slot < ORDERS; slot++) {
            addSlot(new OrderSlot(slot));
        }
        take.set(1);
        if (inventory.player.level() instanceof ServerLevel level) {
            look(level);
        }
    }

    /** Only shows the item, see {@link OrderSlotPayload}. */
    private final class OrderSlot extends Slot {
        OrderSlot(int slot) {
            super(orders, slot, ORDER_X + slot % 2 * 18, ORDER_Y + slot / 2 * 18, Section.CONTAINER);
        }

        @Override
        public boolean isActive() {
            return onDemand();
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }

        @Override
        public boolean mayPickup(Player player) {
            return false;
        }
    }

    /** -1 if it is not an order slot. */
    public int orderAt(Slot slot) {
        return slot instanceof OrderSlot order ? order.getContainerSlot() : -1;
    }

    /** Reads the current state for syncing. */
    private void look(ServerLevel level) {
        PortStore ports = PortStore.in(level);
        take.set(ports.takeAt(pos));
        exact.set(ports.exactAt(pos) ? 1 : 0);
        wraps.set(ports.wrapsAt(pos) ? 1 : 0);
        toWarehouse.set(ports.sendsToWarehouse(pos) ? 1 : 0);
        open.set(ports.openFaces(pos));
        for (int side = 0; side < beside.length; side++) {
            beside[side].set(ports.besideStore(pos, Direction.from2DDataValue(side)));
        }
        if (input) {
            lookAtOrders(level, ports);
        }
    }

    private void lookAtOrders(ServerLevel level, PortStore ports) {
        BeltManager manager = BeltManager.get(level);
        Supply supply = WarehouseStore.of(manager).supply();
        long[] now = new long[numbers.length];
        now[1] = ports.takenFaces(pos);
        OnDemand known = ports.ordersAt(pos);
        now[0] = (known != null && known.on ? 1 : 0) | (known != null && known.first ? 2 : 0) | (supply.connected(pos.asLong()) ? 4 : 0);
        for (int slot = 0; slot < ORDERS; slot++) {
            int item = known == null ? ItemPalette.EMPTY : known.items[slot];
            ItemKey key = manager.items().key(item);
            if (!ItemKey.of(orders.getItem(slot)).equals(key)) {
                orders.setItem(slot, key.toStack(1));
            }
            if (key.isEmpty()) {
                continue;
            }
            int first = FIRST_ORDER + slot * PER_ORDER;
            Demand demand = supply.demand(pos.asLong(), item);
            now[first + AMOUNT] = known.amounts[slot];
            now[first + SIDE] = known.sides[slot];
            now[first + LINK] = supply.link(pos.asLong(), item).ordinal();
            int stack = key.maxStackSize();
            now[first + SUGGESTED] = demand == null ? stack : Math.min(demand.suggested(stack), OnDemand.MOST * stack);
        }
        numbers = now;
    }

    /** Server side. */
    void setOrder(ServerLevel level, int slot, ItemKey key) {
        PortStore ports = PortStore.in(level);
        OnDemand known = ports.ordersAt(pos);
        int into = slot;
        for (int free = 0; slot < 0 && free < ORDERS; free++) {
            int item = known == null ? ItemPalette.EMPTY : known.items[free];
            if (!key.isEmpty() && BeltManager.get(level).items().key(item).equals(key)) {
                return;
            }
            into = into < 0 && item == ItemPalette.EMPTY ? free : into;
        }
        ports.setOrder(pos, into, key);
    }

    @Override
    public void showNumbers(long[] shown) {
        if (shown.length == numbers.length) {
            numbers = shown;
        }
    }

    public boolean onDemand() {
        return (numbers[0] & 1) != 0;
    }

    /** Whether the orders of this port go before those of others. */
    public boolean first() {
        return (numbers[0] & 2) != 0;
    }

    /** Whether a warehouse is in reach. */
    public boolean connected() {
        return (numbers[0] & 4) != 0;
    }

    /** On Demand needs a warehouse to be switched on. It can be switched off when that is gone. */
    public boolean switchable() {
        return onDemand() || connected();
    }

    /** Whether another port uses this side of the store, a 3D data value. */
    public boolean taken(int face) {
        return (numbers[1] & 1L << face) != 0;
    }

    /** What a slot orders, empty for nothing. */
    public ItemStack order(int slot) {
        return orders.getItem(slot);
    }

    private int order(int slot, int number) {
        return (int) numbers[FIRST_ORDER + slot * PER_ORDER + number];
    }

    public int orderAmount(int slot) {
        return order(slot, AMOUNT);
    }

    /** 3D data value. */
    public int orderSide(int slot) {
        return order(slot, SIDE);
    }

    public Supply.Link orderLink(int slot) {
        return Supply.Link.values()[Math.clamp(order(slot, LINK), 0, Supply.Link.values().length - 1)];
    }

    /** What the machine needs for one trip and a bit more. */
    public int orderSuggested(int slot) {
        return order(slot, SUGGESTED);
    }

    public static int orderAmountButton(int slot, int amount) {
        return ORDER_AMOUNT + slot * AMOUNTS + amount;
    }

    public static int orderStepButton(int slot, AmountStep step) {
        return ORDER_STEP + slot * STEPS + step.ordinal();
    }

    public static int orderSideButton(int slot, int side) {
        return ORDER_SIDE + slot * 8 + side;
    }

    private boolean clickOrders(Player player, int buttonId) {
        if (!input) {
            return false;
        }
        if (!(player.level() instanceof ServerLevel level)) {
            return true;
        }
        PortStore ports = PortStore.in(level);
        boolean done;
        if (buttonId >= ORDER_AMOUNT) {
            done = ports.setOrderAmount(pos, (buttonId - ORDER_AMOUNT) / AMOUNTS, (buttonId - ORDER_AMOUNT) % AMOUNTS);
        } else if (buttonId >= ORDER_STEP) {
            done = stepOrder(ports, (buttonId - ORDER_STEP) / STEPS, AmountStep.values()[(buttonId - ORDER_STEP) % STEPS]);
        } else if (buttonId >= ORDER_SIDE) {
            done = ports.setOrderSide(pos, (buttonId - ORDER_SIDE) / 8, (buttonId - ORDER_SIDE) % 8);
        } else if (buttonId == FIRST || buttonId == NOT_FIRST) {
            done = ports.setOrdersFirst(pos, buttonId == FIRST);
        } else {
            look(level);
            done = (buttonId == OFF || buttonId == ON && switchable()) && ports.setOnDemand(pos, buttonId == ON);
        }
        look(level);
        return done;
    }

    private boolean stepOrder(PortStore ports, int slot, AmountStep step) {
        OnDemand known = ports.ordersAt(pos);
        if (known == null || slot >= ORDERS || known.items[slot] == ItemPalette.EMPTY) {
            return false;
        }
        int stack = BeltManager.get((ServerLevel) owner.level()).items().key(known.items[slot]).maxStackSize();
        return ports.setOrderAmount(pos, slot, step.from(known.amounts[slot], stack, OnDemand.MOST * stack));
    }

    /** Nothing can be put into the order slots or taken out. */
    @Override
    public void clicked(int slot, int button, ContainerInput containerInput, Player player) {
        if (slot < 0 || slot >= slots.size() || orderAt(slots.get(slot)) < 0) {
            super.clicked(slot, button, containerInput, player);
        }
    }

    @Override
    public boolean canTakeItemForPickAll(ItemStack carried, Slot target) {
        return orderAt(target) < 0 && super.canTakeItemForPickAll(carried, target);
    }

    @Override
    public void broadcastChanges() {
        if (owner.level() instanceof ServerLevel level) {
            look(level);
        }
        super.broadcastChanges();
        if (input && owner instanceof ServerPlayer player) {
            sent.send(player, containerId, numbers);
        }
    }

    /** Inputs have no filter and no stack size, only they have order slots. */
    public boolean input() {
        return input;
    }

    /** Null if the port is gone. */
    public @Nullable Direction gate() {
        return CargoPortBlock.portAt(owner.level().getBlockState(pos));
    }

    /** Role based on the belt, even if no face is selected. */
    public PortRole wanted() {
        return BeltBlock.portRole(owner.level().getBlockState(pos));
    }

    /** {@code face} is a 3D data value or {@link PortStore#NO_ACCESS}. */
    public boolean opens(int face) {
        return face >= 0 && face < FACES && (open.get() & 1 << face) != 0;
    }

    /** Encoded by {@link PortSides}. */
    public int beside(Direction side) {
        return side.getAxis().isHorizontal() ? beside[side.get2DDataValue()].get() : PortSides.NONE;
    }

    /** {@code face} is a 3D data value or {@link PortStore#NO_ACCESS}. */
    public int access() {
        Direction gate = gate();
        int own = gate == null ? PortSides.NONE : beside(gate);
        return PortSides.present(own) ? PortSides.access(own) : PortStore.NO_ACCESS;
    }

    /** {@code face} is a 3D data value or {@link PortStore#NO_ACCESS}. */
    public static int accessButton(int face) {
        return ACCESS + (face == PortStore.NO_ACCESS ? FACES : face);
    }

    public static int takeButton(AmountStep step) {
        return TAKE_STEP + step.ordinal();
    }

    /** Items per package. */
    public int take() {
        return take.get();
    }

    public boolean exact() {
        return exact.get() == 1;
    }

    /** Whether packages leave as parcels. */
    public boolean wraps() {
        return wraps.get() == 1;
    }

    /** Whether items only leave for warehouses. */
    public boolean toWarehouse() {
        return toWarehouse.get() == 1;
    }

    /**
     * Handles stack size, mode, parcel, warehouse and face buttons. Also runs on the client, where the two-way switches change at once and
     * numbers and faces wait for the server's answer. The id is untrusted.
     */
    @Override
    public boolean clickMenuButton(Player player, int buttonId) {
        if (buttonId >= OFF) {
            return clickOrders(player, buttonId);
        }
        if (buttonId >= ACCESS && buttonId <= ACCESS + FACES) {
            int face = buttonId == ACCESS + FACES ? PortStore.NO_ACCESS : buttonId - ACCESS;
            if (player.level() instanceof ServerLevel level) {
                boolean taken = PortStore.in(level).setAccess(pos, face);
                look(level);
                return taken;
            }
            // the server's answer is synced by look()
            return true;
        }
        if (buttonId == PLAIN || buttonId == WRAPPED) {
            boolean wrapped = buttonId == WRAPPED;
            if (player.level() instanceof ServerLevel level && !PortStore.in(level).setWrap(pos, wrapped)) {
                return false;
            }
            wraps.set(wrapped ? 1 : 0);
            return true;
        }
        if (buttonId == TO_ANYWHERE || buttonId == TO_WAREHOUSE) {
            boolean only = buttonId == TO_WAREHOUSE;
            if (player.level() instanceof ServerLevel level && !PortStore.in(level).setToWarehouse(pos, only)) {
                return false;
            }
            toWarehouse.set(only ? 1 : 0);
            return true;
        }
        if (buttonId >= TAKE_STEP && buttonId < TAKE_STEP + STEPS) {
            if (player.level() instanceof ServerLevel level) {
                PortStore ports = PortStore.in(level);
                boolean taken = ports.setTake(pos, AmountStep.values()[buttonId - TAKE_STEP].from(ports.takeAt(pos), TAKE_STACK, Parcel.MAX_COUNT));
                look(level);
                return taken;
            }
            return true;
        }
        if (buttonId != UP_TO && buttonId != EXACTLY) {
            return false;
        }
        boolean exactly = buttonId == EXACTLY;
        if (player.level() instanceof ServerLevel level && !PortStore.in(level).setExact(pos, exactly)) {
            return false;
        }
        exact.set(exactly ? 1 : 0);
        return true;
    }

    /** {@link ItemFilter#NONE} if there is no port. */
    private static ItemFilter filterAt(ServerLevel level, BlockPos pos) {
        BeltManager manager = BeltManager.get(level);
        return manager.filters().filter(PortStore.of(manager).filterAt(pos));
    }

    @Override
    public ItemFilter stored(ServerLevel level, int slot) {
        return filterAt(level, pos);
    }

    @Override
    protected void setStored(ServerLevel level, int slot, ItemFilter filter) {
        BeltManager manager = BeltManager.get(level);
        PortStore.of(manager).setFilter(pos, manager.filters().idOf(filter));
    }

    /** Closes when the port goes, or when the belt changes direction, because inputs and outputs have different screens. */
    @Override
    public boolean stillValid(Player player) {
        return super.stillValid(player) && gate() != null && BeltBlock.feedsStore(player.level().getBlockState(pos)) == input;
    }

    @Override
    protected boolean isOwn(Block block) {
        // A belt counts as the port once it took one over
        return block instanceof CargoPortBlock || block instanceof BeltBlock;
    }
}
