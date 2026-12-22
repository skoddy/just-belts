package com.skottie.justbelts.port;

import com.skottie.justbelts.common.Parcel;
import com.skottie.justbelts.filter.FilterMenu;
import com.skottie.justbelts.filter.ItemFilter;
import com.skottie.justbelts.conveyor.BeltBlock;
import com.skottie.justbelts.manager.BeltManager;
import com.skottie.justbelts.registry.ModMenuTypes;

import org.jspecify.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.level.block.Block;

/**
 * Cargo port menu: the store's face to use, and for outputs the filter and stack size. All of it is stored in the
 * {@link PortStore}. Also syncs which faces of the store are available and used by other ports, since those can change
 * while the menu is open.
 */
public class CargoPortMenu extends FilterMenu {
    /** Button ids. Far above the stack sizes, so an invalid size is not mistaken for one of these. */
    public static final int UP_TO = 0x1000;
    public static final int EXACTLY = UP_TO + 1;
    /** Button ids for the faces: this plus the 3D data value, or plus 6 for none. */
    private static final int ACCESS = 0x2000;
    private static final int FACES = Direction.values().length;
    /** Payload of the open packet. */
    public static final StreamCodec<RegistryFriendlyByteBuf, Opening> OPENING = Opening.codec(1);

    private final DataSlot take = DataSlot.standalone();
    /** 1 for exactly the stack size, 0 for up to it. */
    private final DataSlot exact = DataSlot.standalone();
    /** Bit set of 3D data values. */
    private final DataSlot open = DataSlot.standalone();
    /** By 2D data value, encoded by {@link PortSides}. */
    private final DataSlot[] beside = new DataSlot[4];
    /** The menu closes if the port changes between input and output. */
    private final boolean input;
    private final Player owner;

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
        addDataSlot(open);
        for (int side = 0; side < beside.length; side++) {
            beside[side] = addDataSlot(DataSlot.standalone());
        }
        take.set(1);
        if (inventory.player.level() instanceof ServerLevel level) {
            take.set(PortStore.in(level).takeAt(pos));
            exact.set(PortStore.in(level).exactAt(pos) ? 1 : 0);
            look(level);
        }
    }

    /** Reads the current state for syncing. */
    private void look(ServerLevel level) {
        PortStore ports = PortStore.in(level);
        open.set(ports.openFaces(pos));
        for (int side = 0; side < beside.length; side++) {
            beside[side].set(ports.besideStore(pos, Direction.from2DDataValue(side)));
        }
    }

    @Override
    public void broadcastChanges() {
        if (owner.level() instanceof ServerLevel level) {
            look(level);
        }
        super.broadcastChanges();
    }

    /** Inputs have no filter and no stack size. */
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

    /** Items per package. */
    public int take() {
        return take.get();
    }

    public boolean exact() {
        return exact.get() == 1;
    }

    /**
     * Handles stack size, mode and face buttons. Also runs on the client for immediate feedback. The id is untrusted,
     * invalid sizes are rejected here and in the store.
     */
    @Override
    public boolean clickMenuButton(Player player, int buttonId) {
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
        if (buttonId != UP_TO && buttonId != EXACTLY) {
            if (buttonId < 1 || buttonId > Parcel.MAX_COUNT) {
                return false;
            }
            if (player.level() instanceof ServerLevel level && !PortStore.in(level).setTake(pos, buttonId)) {
                return false;
            }
            take.set(buttonId);
            return true;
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

    /** Closes when the belt changes direction, because inputs and outputs have different screens. */
    @Override
    public boolean stillValid(Player player) {
        return super.stillValid(player) && BeltBlock.feedsStore(player.level().getBlockState(pos)) == input;
    }

    @Override
    protected boolean isOwn(Block block) {
        // A belt counts as the port once it took one over; one without a port has no menu to keep open
        return block instanceof CargoPortBlock || block instanceof BeltBlock;
    }
}
