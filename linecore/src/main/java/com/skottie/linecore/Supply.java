package com.skottie.linecore;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Decides what warehouses load for on-demand ports and what outputs may send to a warehouse. Nothing departs that cannot arrive:
 * a place is kept for every package that has a destination.
 * <p>What is on the way is counted on the belts every few ticks and never kept in a list, because packages can get lost.
 */
public final class Supply implements Ways.Places {
    /** At most this many ticks between two parts of a package's worth, for an item that ran short. */
    private static final int COLLECT = 200;
    /** Items in one package. */
    private static final int PACKAGE = 64;
    /** Part of a warehouse that is kept for the items ports order. */
    private static final double KEPT = 0.25;

    /** What the mod knows about packages. */
    public interface Goods {
        /** See {@link Ways.Places#placeOf}. */
        long placeOf(int cargo);

        /** See {@link Ways.Places#itemOf}. */
        int itemOf(int cargo);

        int count(int cargo);

        int withCount(int item, int count);

        int stackSize(int item);

        /** The same package with another destination. */
        int sendTo(int cargo, long place);

        /** Whether a port stands there that takes packages. */
        boolean isPort(long place);
    }

    /** What an on-demand port shows for an item. */
    public enum Link {
        CONNECTED, NO_WAREHOUSE, FILTER, NOT_IN_STOCK
    }

    /** What is known about a warehouse until its blocks change. */
    private static final class Flow {
        /** Exits of all its blocks. */
        final List<Long> exits = new ArrayList<>();
        /** On the way here, by item. */
        final Map<Integer, Integer> coming = new HashMap<>();
        /** When the last of an item left. */
        final Map<Integer, Long> ranShort = new HashMap<>();
        /** Items that ports in reach order. */
        Set<Integer> ordered = new HashSet<>();
    }

    /** An exit of a warehouse from where an item comes to a port. */
    private record Source(Stock.Warehouse from, long exit, int ticks) {
    }

    private record Load(Demand demand, Stock.Warehouse from, long exit, int count, int ticks) {
    }

    private final BeltGraph graph;
    private final Goods goods;
    private final Stock stock;
    private final Ways ways;
    private final Map<Long, List<Demand>> demands = new LinkedHashMap<>();
    private final Map<Integer, List<Demand>> byItem = new HashMap<>();
    /** By block. */
    private final Map<Long, long[]> exits = new HashMap<>();
    private Map<Stock.Warehouse, Flow> flows = new HashMap<>();
    /** Whether {@link Flow#ordered} is up to date. */
    private boolean orderedKnown;
    /** {@link Ways#version} when it was worked out what ports order. */
    private int orderedSeen = -1;
    /** By demand, until a way or a warehouse changes. */
    private final Map<Demand, List<Source>> sources = new IdentityHashMap<>();
    private int waysSeen = -1;
    private int stockSeen = -1;
    /** Whether a warehouse changed since the last {@link #count}, so nothing is known about what comes to it. */
    private boolean uncounted;
    /** {@link Ways#version} at the last {@link #count}. Belts that are built anew forget what stood on them. */
    private int waysCounted = -1;
    /** Whether {@link #count} ran in this tick. */
    private boolean counted;

    public Supply(BeltGraph graph, Stock stock, Goods goods) {
        this.graph = graph;
        this.stock = stock;
        this.goods = goods;
        ways = new Ways(graph, this);
    }

    public Ways ways() {
        return ways;
    }

    // ---- ports and warehouses ----------------------------------------------------------------------------------------

    /** What a port orders, an empty list for nothing. One for each item. */
    public void setDemands(long port, List<Demand> wanted) {
        List<Demand> before = demands.remove(port);
        if (before != null) {
            before.forEach(demand -> {
                byItem.get(demand.item).remove(demand);
                sources.remove(demand);
            });
        }
        if (!wanted.isEmpty()) {
            demands.put(port, List.copyOf(wanted));
            wanted.forEach(demand -> byItem.computeIfAbsent(demand.item, key -> new ArrayList<>()).add(demand));
        }
        orderedKnown = false;
        // something may already be on the way there
        uncounted = true;
    }

    /** Null if the port does not order it. */
    public Demand demand(long port, int item) {
        for (Demand demand : demands.getOrDefault(port, List.of())) {
            if (demand.item == item) {
                return demand;
            }
        }
        return null;
    }

    /** Belts that lead away from a block, by the position of their feed points. */
    public void setExits(long block, long... from) {
        if (from.length == 0) {
            exits.remove(block);
        } else {
            exits.put(block, from.clone());
        }
        // worked out again with the next question
        flows = new HashMap<>();
        sources.clear();
        orderedKnown = false;
    }

    private Flow flow(Stock.Warehouse warehouse) {
        return flows.computeIfAbsent(warehouse, key -> {
            Flow flow = new Flow();
            for (long exit : exits.getOrDefault(key.place(), new long[0])) {
                flow.exits.add(exit);
            }
            orderedKnown = false;
            uncounted = true;
            return flow;
        });
    }

    // ---- places ------------------------------------------------------------------------------------------------------

    @Override
    public long placeOf(int cargo) {
        return goods.placeOf(cargo);
    }

    @Override
    public int itemOf(int cargo) {
        return goods.itemOf(cargo);
    }

    @Override
    public boolean isPort(long place) {
        return goods.isPort(place);
    }

    @Override
    public long ifThere(long place) {
        return stock.has(place) || goods.isPort(place) ? place : BeltGraph.NOWHERE;
    }

    // ---- what is on the way ------------------------------------------------------------------------------------------

    /** Call this every tick, after the belts have moved and the ports have looked into their machines. */
    public void tick() {
        stock.warehouses().forEach(this::flow);
        if (uncounted || waysCounted != ways.version()) {
            count();
        }
        dispatch();
        counted = false;
    }

    /** Call this every {@link Demand#POLL} ticks, before the ports look into their machines. */
    public void count() {
        if (demands.isEmpty() && stock.warehouses().isEmpty()) {
            return;
        }
        ways.look();
        flows.keySet().retainAll(new HashSet<>(stock.warehouses()));
        stock.warehouses().forEach(this::flow);
        uncounted = false;
        waysCounted = ways.version();
        counted = true;
        flows.values().forEach(flow -> flow.coming.clear());
        demands.values().forEach(wanted -> wanted.forEach(demand -> {
            demand.way = 0;
            demand.stuck = false;
        }));
        ways.forEachMoving((cargo, stands) -> {
            long place = goods.placeOf(cargo);
            Stock.Warehouse warehouse = stock.at(place);
            int item = goods.itemOf(cargo);
            if (warehouse != null) {
                // its room stays kept, also while it stands
                flow(warehouse).coming.merge(item, goods.count(cargo), Integer::sum);
                return;
            }
            Demand demand = demand(place, item);
            if (demand != null) {
                demand.way += stands ? 0 : goods.count(cargo);
                demand.stuck |= stands;
            }
        });
        orderedKnown = false;
        for (List<Demand> wanted : demands.values()) {
            for (Demand demand : wanted) {
                Load load = source(demand, Math.min(demand.amount(), packed(demand.item)));
                if (load != null) {
                    demand.travel = load.ticks();
                }
            }
        }
    }

    private int packed(int item) {
        return Math.min(goods.stackSize(item), PACKAGE);
    }

    /** Call this when a package arrives at the place it was meant for. */
    public void arrived(int cargo) {
        long place = goods.placeOf(cargo);
        int item = goods.itemOf(cargo);
        Stock.Warehouse warehouse = stock.at(place);
        if (warehouse != null) {
            flow(warehouse).coming.computeIfPresent(item, (key, coming) -> coming > goods.count(cargo) ? coming - goods.count(cargo) : null);
        } else if (demand(place, item) != null) {
            Demand demand = demand(place, item);
            demand.way = Math.max(0, demand.way - goods.count(cargo));
        }
    }

    private void departed(int cargo) {
        Stock.Warehouse warehouse = stock.at(goods.placeOf(cargo));
        if (warehouse != null) {
            flow(warehouse).coming.merge(goods.itemOf(cargo), goods.count(cargo), Integer::sum);
        }
    }

    // ---- loading for ports -------------------------------------------------------------------------------------------

    /** All exits with a way to the port, the nearest first. */
    private List<Source> sources(Demand demand) {
        if (waysSeen != ways.version() || stockSeen != stock.version()) {
            waysSeen = ways.version();
            stockSeen = stock.version();
            sources.clear();
        }
        List<Source> known = sources.get(demand);
        if (known == null) {
            known = new ArrayList<>();
            for (Stock.Warehouse warehouse : stock.warehouses()) {
                for (long exit : flow(warehouse).exits) {
                    int ticks = ways.ticks(exit, demand.item, demand.port);
                    if (ticks != Ways.NO_WAY) {
                        known.add(new Source(warehouse, exit, ticks));
                    }
                }
            }
            known.sort(Comparator.comparingInt(Source::ticks));
            sources.put(demand, known);
        }
        return known;
    }

    /** The nearest warehouse with a free way that has enough, otherwise the nearest that has something. Null if there is none. */
    private Load source(Demand demand, int wanted) {
        Load part = null;
        for (Source source : sources(demand)) {
            long has = source.from().has(demand.item);
            if (has <= 0 || has < wanted && part != null || ways.blocked(source.exit(), demand.item, demand.port)) {
                continue;
            }
            Load load = new Load(demand, source.from(), source.exit(), (int) Math.min(has, wanted), source.ticks());
            if (has >= wanted) {
                return load;
            }
            part = load;
        }
        return part;
    }

    /** One package for each exit that has room, for whoever needs it most. */
    private void dispatch() {
        long now = graph.tickCount();
        Set<Long> free = new HashSet<>();
        for (Flow flow : flows.values()) {
            for (long exit : flow.exits) {
                if (graph.hasRoom(exit)) {
                    free.add(exit);
                }
            }
        }
        if (free.isEmpty()) {
            return;
        }
        // what stands may move again at any time, so only a new count tells what it still needs
        if (!counted && anyStuck(free, now)) {
            count();
        }
        Map<Long, Load> next = new LinkedHashMap<>();
        for (List<Demand> wanted : demands.values()) {
            for (Demand demand : wanted) {
                if (!demand.wants(now) || !anyFree(demand, free)) {
                    continue;
                }
                int missing = Math.min(demand.missing(), packed(demand.item));
                Load load = source(demand, missing);
                if (load != null && (load.count() == missing || now - flow(load.from()).ranShort.getOrDefault(demand.item, now - COLLECT) >= COLLECT)) {
                    next.merge(load.exit(), load, (one, other) -> goesBefore(other.demand(), one.demand(), now) ? other : one);
                }
            }
        }
        for (Load load : next.values()) {
            Demand demand = load.demand();
            // another exit may have taken the last of it
            int count = (int) Math.min(load.count(), load.from().has(demand.item));
            if (count > 0 && graph.hasRoom(load.exit())) {
                load.from().take(demand.item, count);
                if (!graph.feed(load.exit(), goods.sendTo(goods.withCount(demand.item, count), demand.port))) {
                    load.from().store(demand.item, count);
                    continue;
                }
                demand.loaded(count, load.ticks(), now);
                if (load.from().has(demand.item) < count) {
                    flow(load.from()).ranShort.put(demand.item, now);
                }
            }
        }
    }

    private boolean anyStuck(Set<Long> free, long now) {
        for (List<Demand> wanted : demands.values()) {
            for (Demand demand : wanted) {
                if (demand.stuck && demand.wants(now) && anyFree(demand, free)) {
                    return true;
                }
            }
        }
        return false;
    }

    private boolean anyFree(Demand demand, Set<Long> free) {
        for (Source source : sources(demand)) {
            if (free.contains(source.exit())) {
                return true;
            }
        }
        return false;
    }

    private static boolean goesBefore(Demand one, Demand other, long now) {
        return one.first() == other.first() ? one.urgency(now) < other.urgency(now) : one.first();
    }

    // ---- room --------------------------------------------------------------------------------------------------------

    /** Items that ports in reach of the warehouse order. */
    private Set<Integer> ordered(Stock.Warehouse warehouse) {
        Flow flow = flow(warehouse);
        if (!orderedKnown || orderedSeen != ways.version()) {
            flows.values().forEach(known -> known.ordered = new HashSet<>());
            orderedKnown = true;
            orderedSeen = ways.version();
            demands.values().forEach(wanted -> wanted.forEach(demand ->
                    sources(demand).forEach(source -> flow(source.from()).ordered.add(demand.item))));
        }
        return flow.ordered;
    }

    private double stacks(long count, int item) {
        return count / (double) goods.stackSize(item);
    }

    /** After a change nobody knows what is on the way until the next count. */
    private void countAnew() {
        stock.warehouses().forEach(this::flow);
        if (uncounted) {
            count();
            // the belts still move in this tick
            counted = false;
        }
    }

    /**
     * Whether it fits besides what is on the way there. A part of the room is kept for the items that ports order, the same share for
     * each of them.
     */
    public boolean fits(Stock.Warehouse warehouse, int item, int count) {
        countAnew();
        return hasRoom(warehouse, item, count);
    }

    /** The same for many warehouses in a row, after one {@link #countAnew}. */
    private boolean hasRoom(Stock.Warehouse warehouse, int item, int count) {
        Flow flow = flow(warehouse);
        Set<Integer> ordered = ordered(warehouse);
        double share = Stock.STACKS * KEPT / Math.max(1, ordered.size());
        double used = warehouse.used() + stacks(count, item);
        for (Map.Entry<Integer, Integer> coming : flow.coming.entrySet()) {
            used += stacks(coming.getValue(), coming.getKey());
        }
        double inShares = 0;
        for (int other : ordered) {
            inShares += Math.min(share, stacks(warehouse.has(other) + flow.coming.getOrDefault(other, 0) + (other == item ? count : 0), other));
        }
        boolean inOwnShare = ordered.contains(item) && stacks(warehouse.has(item) + flow.coming.getOrDefault(item, 0) + count, item) <= share;
        return used <= Stock.STACKS && (inOwnShare || used - inShares <= Stock.STACKS * (1 - KEPT)) && warehouse.holds(item, count);
    }

    // ---- sending to a warehouse ----------------------------------------------------------------------------------------

    /**
     * The warehouse for what an output has. If a port orders the item, one that can reach such a port and has least of it, otherwise the
     * nearest. {@link BeltGraph#NOWHERE} if none has room or the way there is blocked.
     */
    public long warehouseFor(long start, int item, int count) {
        countAnew();
        List<Stock.Warehouse> inReach = new ArrayList<>();
        boolean isOrdered = false;
        for (Stock.Warehouse warehouse : stock.warehouses()) {
            if (ways.ticks(start, item, warehouse.place()) != Ways.NO_WAY) {
                inReach.add(warehouse);
                isOrdered |= ordered(warehouse).contains(item);
            }
        }
        long best = BeltGraph.NOWHERE;
        long least = 0;
        int nearest = 0;
        for (Stock.Warehouse warehouse : inReach) {
            if (isOrdered && !ordered(warehouse).contains(item) || !hasRoom(warehouse, item, count) || ways.blocked(start, item, warehouse.place())) {
                continue;
            }
            long has = isOrdered ? warehouse.has(item) + flow(warehouse).coming.getOrDefault(item, 0) : 0;
            int ticks = ways.ticks(start, item, warehouse.place());
            if (best == BeltGraph.NOWHERE || has < least || has == least && ticks < nearest) {
                best = warehouse.place();
                least = has;
                nearest = ticks;
            }
        }
        return best;
    }

    /** Sends a package from an output. Returns false if the belt has no room. */
    public boolean send(long start, int cargo) {
        if (!graph.feed(start, cargo)) {
            return false;
        }
        departed(cargo);
        return true;
    }

    // ---- packages in junctions -----------------------------------------------------------------------------------------

    @Override
    public int adopt(long junction, int cargo) {
        long place = goods.placeOf(cargo);
        // nothing leads on from a warehouse, so what was meant for another place goes in there
        boolean strayed = stock.has(junction) && place != junction;
        if (ifThere(place) != BeltGraph.NOWHERE && !strayed) {
            return cargo;
        }
        int item = goods.itemOf(cargo);
        Demand demand = place == BeltGraph.NOWHERE || !stock.has(junction) ? mostUrgent(junction, item) : null;
        if (demand != null) {
            demand.way += goods.count(cargo);
            return goods.sendTo(cargo, demand.port);
        }
        long warehouse = place == BeltGraph.NOWHERE ? BeltGraph.NOWHERE : nearest(junction, item, goods.count(cargo));
        if (warehouse == BeltGraph.NOWHERE) {
            return cargo;
        }
        int sent = goods.sendTo(cargo, warehouse);
        departed(sent);
        return sent;
    }

    private Demand mostUrgent(long junction, int item) {
        long now = graph.tickCount();
        Demand best = null;
        for (Demand demand : byItem.getOrDefault(item, List.of())) {
            if (demand.wants(now) && !demand.stuck && (best == null || goesBefore(demand, best, now)) && ways.ticksFrom(junction, item, demand.port) != Ways.NO_WAY) {
                best = demand;
            }
        }
        return best;
    }

    private long nearest(long junction, int item, int count) {
        countAnew();
        long best = BeltGraph.NOWHERE;
        int nearest = 0;
        for (Stock.Warehouse warehouse : stock.warehouses()) {
            int ticks = ways.ticksFrom(junction, item, warehouse.place());
            if (ticks != Ways.NO_WAY && (best == BeltGraph.NOWHERE || ticks < nearest) && hasRoom(warehouse, item, count)) {
                best = warehouse.place();
                nearest = ticks;
            }
        }
        return best;
    }

    // ---- what a port shows ---------------------------------------------------------------------------------------------

    /** Whether a way leads from a warehouse to a port, whatever the filters on it let through. */
    public boolean connected(long port) {
        for (Stock.Warehouse warehouse : stock.warehouses()) {
            for (long exit : flow(warehouse).exits) {
                if (ways.leads(exit, port)) {
                    return true;
                }
            }
        }
        return false;
    }

    /** Whether a warehouse can deliver an item to a port, right now. */
    public Link link(long port, int item) {
        boolean way = false;
        boolean withoutFilters = false;
        for (Stock.Warehouse warehouse : stock.warehouses()) {
            for (long exit : flow(warehouse).exits) {
                if (ways.ticks(exit, item, port) != Ways.NO_WAY) {
                    if (warehouse.has(item) > 0) {
                        return Link.CONNECTED;
                    }
                    way = true;
                }
                withoutFilters |= ways.leads(exit, port);
            }
        }
        return way ? Link.NOT_IN_STOCK : withoutFilters ? Link.FILTER : Link.NO_WAREHOUSE;
    }

    /** All ports that order something. */
    public Collection<List<Demand>> demands() {
        return Collections.unmodifiableCollection(demands.values());
    }
}
