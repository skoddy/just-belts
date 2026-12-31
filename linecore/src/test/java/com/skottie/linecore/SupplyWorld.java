package com.skottie.linecore;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Belts with warehouses, machines behind on-demand ports, and producers. Everything but the belts and {@link Supply} is kept simple. */
final class SupplyWorld implements Supply.Goods {
    static final int IRON = 1;
    static final int COPPER = 2;
    static final int REDSTONE = 3;
    static final int COAL = 4;
    static final int SWORD = 5;
    static final int PEARL = 6;
    static final int INGOT = 7;
    static final int COBBLE = 8;
    static final int SIMPLE = 15;
    static final int SWIFT = 30;
    static final int RAPID = 60;
    static final int LIGHTSPEED = 120;
    /** From here on a kind is an item with a destination. */
    private static final int FIRST_ADDRESS = 1000;
    private static final int KIND = 0xffffff;

    private record Address(int item, long place) {
    }

    final BeltGraph graph = new BeltGraph((pos, distance, cargo) -> drop(cargo));
    final Map<Integer, Long> dropped = new TreeMap<>();
    final Stock stock = new Stock(this::stackSize);
    final Supply supply;
    private final List<Address> addresses = new ArrayList<>();
    private final Map<Address, Integer> addressIds = new HashMap<>();
    final Map<Long, Port> portAt = new HashMap<>();
    final List<Port> ports = new ArrayList<>();
    final List<Machine> machines = new ArrayList<>();
    final List<Output> outputs = new ArrayList<>();
    private final Map<Long, Integer> laneOf = new HashMap<>();
    private final Map<Long, List<Long>> exitsOf = new HashMap<>();
    private long nextCell = 1_000_000;
    private long nextBlock = 1;
    int time;

    SupplyWorld() {
        graph.setKindMask(KIND);
        graph.setCargoMatcher((filter, cargo) -> filter == itemOf(cargo));
        graph.setLanes((junction, side) -> laneOf.getOrDefault(side, 0));
        supply = new Supply(graph, stock, this);
    }

    private void drop(int cargo) {
        dropped.merge(itemOf(cargo), (long) count(cargo), Long::sum);
    }

    // ---- goods -------------------------------------------------------------------------------------------------------

    private Address address(int cargo) {
        int kind = cargo & KIND;
        return kind < FIRST_ADDRESS ? null : addresses.get(kind - FIRST_ADDRESS);
    }

    @Override
    public long placeOf(int cargo) {
        Address address = address(cargo);
        return address == null ? BeltGraph.NOWHERE : address.place();
    }

    @Override
    public int itemOf(int cargo) {
        Address address = address(cargo);
        return address == null ? cargo & KIND : address.item();
    }

    @Override
    public int count(int cargo) {
        return (cargo >>> 24) + 1;
    }

    @Override
    public int withCount(int item, int count) {
        return item & KIND | count - 1 << 24;
    }

    @Override
    public int stackSize(int item) {
        return item == SWORD ? 1 : item == PEARL ? 16 : 64;
    }

    @Override
    public int sendTo(int cargo, long place) {
        int id = addressIds.computeIfAbsent(new Address(itemOf(cargo), place), key -> {
            addresses.add(key);
            return FIRST_ADDRESS + addresses.size() - 1;
        });
        return withCount(id, count(cargo));
    }

    @Override
    public boolean isPort(long place) {
        return portAt.containsKey(place);
    }

    // ---- building ----------------------------------------------------------------------------------------------------

    /** A straight belt between two positions, returns its cells. */
    long[] belt(long from, int length, long to, int speed) {
        long[] cells = new long[length];
        for (int i = 0; i < length; i++) {
            cells[i] = nextCell++;
        }
        for (int i = 0; i < length; i++) {
            graph.setBelt(cells[i], i == length - 1 ? to : cells[i + 1], i == 0 ? from : cells[i - 1], speed);
        }
        nextCell += 10;
        return cells;
    }

    long[] belt(long from, int length, long to) {
        return belt(from, length, to, SIMPLE);
    }

    long junction() {
        long cell = nextCell;
        nextCell += 10;
        graph.addJunction(cell);
        return cell;
    }

    /** A belt that goes through a crossing on this lane, the crossing not included. */
    long[] through(long crossing, int lane, int half) {
        long[] in = belt(BeltGraph.NOWHERE, half, crossing);
        long[] out = belt(crossing, half, BeltGraph.NOWHERE);
        laneOf.put(in[half - 1], lane);
        laneOf.put(out[0], lane);
        long[] all = Arrays.copyOf(in, 2 * half);
        System.arraycopy(out, 0, all, half, half);
        return all;
    }

    /** A warehouse of one block. Belts lead there, or start with {@link #exit}. */
    long warehouse() {
        long block = nextBlock;
        nextBlock += 10;
        block(block);
        return block;
    }

    void block(long block) {
        stock.add(block);
        graph.addJunction(block);
        graph.setRoom(block, 1);
        graph.addJunctionTaker(block, block, new BeltGraph.Taker() {
            @Override
            public boolean take(int cargo) {
                boolean promised = placeOf(cargo) == block;
                if (!promised && !supply.fits(stock.at(block), itemOf(cargo), count(cargo))) {
                    return false;
                }
                stock.at(block).store(itemOf(cargo), count(cargo));
                if (promised) {
                    supply.arrived(cargo);
                }
                return true;
            }

            @Override
            public long place() {
                return block;
            }
        });
    }

    void breakBlock(long block) {
        graph.removeJunctionTaker(block, block);
        graph.removeJunction(block);
        supply.setExits(block);
        stock.remove(block).forEach((item, count) -> dropped.merge(item, count, Long::sum));
    }

    void put(long block, int item, long count) {
        stock.at(block).store(item, count);
    }

    /** A belt that leads away from a block. */
    long[] exit(long block, int length, long to, int speed) {
        long[] cells = belt(BeltGraph.NOWHERE, length, to, speed);
        graph.addEdgeFeedPoint(cells[0], 0);
        exitsOf.computeIfAbsent(block, key -> new ArrayList<>()).add(cells[0]);
        supply.setExits(block, exitsOf.get(block).stream().mapToLong(exit -> exit).toArray());
        return cells;
    }

    long[] exit(long block, int length, long to) {
        return exit(block, length, to, SIMPLE);
    }

    /** A line from a warehouse with a branch at each of its junctions. */
    final class Trunk {
        final List<Long> junctions = new ArrayList<>();
        final List<long[]> branches = new ArrayList<>();
        final List<long[]> parts = new ArrayList<>();

        Trunk(long block, int first, int between, int branch, int count, int speed) {
            long before = junction();
            junctions.add(before);
            parts.add(exit(block, first, before, speed));
            branches.add(belt(before, branch, BeltGraph.NOWHERE, speed));
            for (int i = 1; i < count; i++) {
                long next = junction();
                junctions.add(next);
                parts.add(belt(before, between, next, speed));
                branches.add(belt(next, branch, BeltGraph.NOWHERE, speed));
                before = next;
            }
        }

        long last() {
            return junctions.getLast();
        }
    }

    // ---- machines ----------------------------------------------------------------------------------------------------

    /** An on-demand port and the slots of its machine, one for each item. */
    final class Port {
        static final int LEFTOVERS = 64;
        final long cell;
        final List<Demand> demands = new ArrayList<>();
        final Map<Integer, Integer> inMachine = new TreeMap<>();
        final Map<Integer, Integer> inside = new TreeMap<>();
        boolean onDemand = true;
        int leftovers;
        int arrived;
        private final BeltGraph.Taker taker = new BeltGraph.Taker() {
            @Override
            public boolean ready(int cargo) {
                return placeOf(cargo) == cell || (onDemand ? leftovers < LEFTOVERS : room(itemOf(cargo)) >= count(cargo));
            }

            @Override
            public boolean take(int cargo) {
                if (!ready(cargo)) {
                    return false;
                }
                int item = itemOf(cargo);
                if (placeOf(cargo) == cell) {
                    supply.arrived(cargo);
                    arrived++;
                } else if (onDemand) {
                    leftovers++;
                }
                inside.merge(item, count(cargo), Integer::sum);
                if (demand(item) != null) {
                    demand(item).arrived(count(cargo));
                }
                insert();
                return true;
            }

            @Override
            public long place() {
                return cell;
            }

            @Override
            public boolean onlyOrdered() {
                return onDemand;
            }
        };

        Port(long[] belt, int amount, int... items) {
            cell = belt[belt.length - 1];
            for (int item : items) {
                demands.add(new Demand(cell, item, amount));
                inMachine.put(item, 0);
            }
            portAt.put(cell, this);
            ports.add(this);
            graph.addEdgeTaker(cell, taker, 0);
            order(true);
        }

        void order(boolean on) {
            onDemand = on;
            leftovers = 0;
            demands.forEach(demand -> demand.setOpen(on));
            supply.setDemands(cell, on ? demands : List.of());
            graph.takersChanged();
            graph.wake(cell);
        }

        Demand demand(int item) {
            return demands.stream().filter(demand -> demand.item == item).findFirst().orElse(null);
        }

        private int room(int item) {
            return inMachine.containsKey(item) ? 64 - inMachine.get(item) - inside.getOrDefault(item, 0) : 0;
        }

        private void insert() {
            for (Demand demand : demands) {
                int most = onDemand ? demand.amount() : 64;
                int moved = Math.min(most - inMachine.get(demand.item), inside.getOrDefault(demand.item, 0));
                if (moved > 0) {
                    inMachine.merge(demand.item, moved, Integer::sum);
                    inside.merge(demand.item, -moved, Integer::sum);
                    demand.inserted(moved);
                }
            }
        }

        private void look() {
            demands.forEach(demand -> demand.look(inMachine.get(demand.item), graph.tickCount()));
        }

        void remove() {
            supply.setDemands(cell, List.of());
            graph.removeTaker(cell, taker);
            portAt.remove(cell);
            ports.remove(this);
            inside.forEach((item, count) -> dropped.merge(item, (long) count, Long::sum));
            inMachine.forEach((item, count) -> dropped.merge(item, (long) count, Long::sum));
        }
    }

    /** Runs whenever all ingredients are there. */
    final class Machine {
        final Port port;
        final int[] counts;
        double period;
        double next;
        int runs;
        int starved;
        boolean on = true;

        Machine(Port port, double perMinute, int... counts) {
            this.port = port;
            this.counts = counts.length > 0 ? counts : port.demands.stream().mapToInt(demand -> 1).toArray();
            period = 1200 / perMinute;
            machines.add(this);
        }

        void tick() {
            if (!on || time < next) {
                return;
            }
            for (int i = 0; i < counts.length; i++) {
                if (port.inMachine.get(port.demands.get(i).item) < counts[i]) {
                    starved++;
                    return;
                }
            }
            for (int i = 0; i < counts.length; i++) {
                port.inMachine.merge(port.demands.get(i).item, -counts[i], Integer::sum);
                dropped.merge(port.demands.get(i).item, (long) counts[i], Long::sum);
            }
            runs++;
            next = Math.max(next + period, time);
        }
    }

    /** A producer at the start of a belt. */
    final class Output {
        final long cell;
        final int item;
        final boolean toWarehouse;
        final double perTick;
        int most = 64;
        private double part;
        int inside;
        long made;
        private int since = -1;

        Output(long[] belt, int item, double perMinute, boolean toWarehouse) {
            cell = belt[0];
            this.item = item;
            this.toWarehouse = toWarehouse;
            perTick = perMinute / 1200;
            graph.addEdgeFeedPoint(cell, 0);
            outputs.add(this);
        }

        void tick() {
            for (part += perTick; part >= 1; part--) {
                if (inside < 640) {
                    inside++;
                    made++;
                }
            }
            if (inside == 0) {
                return;
            }
            int count = Math.min(inside, Math.min(most, stackSize(item)));
            if (!toWarehouse) {
                if (graph.feed(cell, withCount(item, count))) {
                    inside -= count;
                }
                return;
            }
            if (since < 0) {
                since = time;
            }
            long place = count < Math.min(most, stackSize(item)) && time - since < 200 ? BeltGraph.NOWHERE : supply.warehouseFor(cell, item, count);
            if (place != BeltGraph.NOWHERE && supply.send(cell, sendTo(withCount(item, count), place))) {
                since = -1;
                inside -= count;
            }
        }
    }

    // ---- running -----------------------------------------------------------------------------------------------------

    void run(int ticks) {
        for (int i = 0; i < ticks; i++) {
            tick();
        }
    }

    void tick() {
        machines.forEach(Machine::tick);
        if (time % Demand.POLL == 0) {
            supply.count();
            ports.forEach(Port::look);
        }
        ports.forEach(Port::insert);
        supply.tick();
        outputs.forEach(Output::tick);
        graph.tick();
        time++;
    }

    void forget() {
        machines.forEach(machine -> {
            machine.starved = 0;
            machine.runs = 0;
        });
    }

    /** Everything there is, minus what was made meanwhile. */
    Map<Integer, Long> total() {
        Map<Integer, Long> all = new TreeMap<>(dropped);
        graph.forEachCargo((pos, distance, cargo) -> all.merge(itemOf(cargo), (long) count(cargo), Long::sum));
        for (Junction junction : graph.junctions.values()) {
            junction.held.forEach(held -> all.merge(itemOf(held.cargo()), (long) count(held.cargo()), Long::sum));
        }
        graph.gates.values().stream().filter(gate -> gate.holding).forEach(gate -> all.merge(itemOf(gate.cargo), (long) count(gate.cargo), Long::sum));
        stock.warehouses().forEach(warehouse -> warehouse.content().forEach((item, count) -> all.merge(item, count, Long::sum)));
        for (Port port : ports) {
            port.inside.forEach((item, count) -> all.merge(item, (long) count, Long::sum));
            port.inMachine.forEach((item, count) -> all.merge(item, (long) count, Long::sum));
        }
        outputs.forEach(output -> all.merge(output.item, output.inside - output.made, Long::sum));
        all.values().removeIf(count -> count == 0);
        return all;
    }

    void assertNothingLost(Map<Integer, Long> before) {
        assertEquals(before, total(), "Nothing may be lost or doubled");
    }

    /** Packages that wait or move somewhere, for a place. */
    int comingTo(long place) {
        int[] count = new int[1];
        supply.ways().forEachMoving((cargo, stands) -> count[0] += placeOf(cargo) == place ? 1 : 0);
        return count[0];
    }

    /** Stops the packages on a belt for as long as it says so. */
    static final class Stop implements BeltGraph.Taker {
        boolean on;

        @Override
        public boolean take(int cargo) {
            return false;
        }

        @Override
        public boolean ready(int cargo) {
            return false;
        }

        @Override
        public boolean holds() {
            return on;
        }
    }

    Stop stop(long cell) {
        Stop stop = new Stop();
        graph.addTaker(cell, stop);
        return stop;
    }

    void setLast(long junction, long output) {
        graph.setLast(junction, Set.of(output));
    }
}
