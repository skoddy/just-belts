package com.skottie.linecore;

/**
 * One item an on-demand port asks for, as numbers: how much of it there is, how fast it is used up, and whether to order now so that
 * the next package arrives before the machine runs out.
 */
public final class Demand {
    /** Ticks between two looks into the machine. */
    public static final int POLL = 8;
    /** Ticks over which the use is counted, more if the way takes longer. */
    private static final int LONG = 1200;
    /** Ticks for the use of a machine that just started. */
    private static final int SHORT = 100;
    /** Ticks without a load after which a single missing item is enough. */
    private static final int SMALL = 600;
    /** Ticks a store lasts at most when ports are put in order. */
    private static final int LASTS = 6000;
    private static final long NEVER = Long.MIN_VALUE / 2;

    public final long port;
    public final int item;
    private int amount;
    /** Its orders go before those of all others without it. */
    private boolean first;
    /** Whether it may order at the moment. */
    private boolean open;
    private int stock;
    private int inside;
    /** What was loaded for it and still moves. */
    int way;
    /** Whether something for it stood at the last count and is missing in {@link #way}. */
    boolean stuck;
    /** Ticks from the warehouse that would deliver now. */
    int travel;
    private double use;
    /** What was used up between two looks, times two, plus one if there was nothing left. A ring. */
    private int[] looks = new int[LONG / POLL];
    private int newest;
    private int count;
    private long sum;
    private int empty;
    private long lastLoad = NEVER;
    /** Since when it orders, or {@link #NEVER}. */
    private long since = NEVER;

    public Demand(long port, int item, int amount) {
        this.port = port;
        this.item = item;
        this.amount = amount;
    }

    public int amount() {
        return amount;
    }

    public void setAmount(int amount) {
        this.amount = amount;
    }

    public void setFirst(boolean first) {
        this.first = first;
    }

    boolean first() {
        return first;
    }

    public void setOpen(boolean open) {
        this.open = open;
    }

    public int stock() {
        return stock;
    }

    public int inside() {
        return inside;
    }

    public int way() {
        return way;
    }

    /** Items per tick. */
    public double use() {
        return use;
    }

    public int travel() {
        return travel;
    }

    /** What the port put into the machine. */
    public void inserted(int items) {
        stock += items;
        inside -= items;
    }

    /** What came into the port. */
    public void arrived(int items) {
        inside += items;
    }

    /** What waits in the port, without counting it as used or arrived. */
    public void setInside(int items) {
        inside = items;
    }

    /** What is in the machine now, without counting the difference as used. For a new one, and after a look somewhere else. */
    public void start(int items) {
        stock = items;
        use = 0;
        newest = 0;
        count = 0;
        sum = 0;
        empty = 0;
    }

    /** Call this every {@link #POLL} ticks with what is in the machine. */
    public void look(int items, long now) {
        // what was put in since the last look is in stock already
        int used = Math.max(0, stock - items);
        stock = items;
        note(used, items == 0 && inside == 0);
        int recent = 0;
        int most = 0;
        for (int back = 0; back < Math.min(count, SHORT / POLL); back++) {
            int look = looks[Math.floorMod(newest - back, looks.length)] >> 1;
            recent += look;
            most = Math.max(most, look);
        }
        double seen = Math.max(sum / (double) (window() * POLL), (recent - most) / (double) SHORT);
        // who had nothing to use does not need less
        use = empty > 0 ? Math.max(use, seen) : seen;
        if (!wants(now)) {
            since = NEVER;
        } else if (since == NEVER) {
            since = now;
        }
    }

    private int window() {
        return Math.max(LONG, travel) / POLL;
    }

    private void note(int used, boolean nothingLeft) {
        int window = window();
        if (window > looks.length) {
            int[] longer = new int[Math.max(window, looks.length * 2)];
            for (int back = 0; back < count; back++) {
                longer[count - 1 - back] = looks[Math.floorMod(newest - back, looks.length)];
            }
            looks = longer;
            newest = Math.max(0, count - 1);
        }
        while (count >= window) {
            int oldest = looks[Math.floorMod(newest - count + 1, looks.length)];
            sum -= oldest >> 1;
            empty -= oldest & 1;
            count--;
        }
        newest = count == 0 ? 0 : (newest + 1) % looks.length;
        looks[newest] = used << 1 | (nothingLeft ? 1 : 0);
        count++;
        sum += used;
        empty += nothingLeft ? 1 : 0;
    }

    /** What lacks when a package loaded now arrives. */
    int missing() {
        return (int) Math.floor(amount - (stock + inside + way - use * travel) + 1e-9);
    }

    /** Whether it orders. */
    boolean wants(long now) {
        return open && missing() >= Math.max(1, now - lastLoad >= SMALL ? 1 : amount / 4);
    }

    void loaded(int items, int ticks, long now) {
        way += items;
        travel = ticks;
        lastLoad = now;
        since = now;
    }

    /** The lowest goes first. Who would run out before a package arrives takes turns with the others that do. */
    double urgency(long now) {
        int have = stock + inside + way;
        double lasts = have == 0 ? 0 : use > 0 ? Math.min(LASTS, have / use) : LASTS;
        double left = lasts - travel - (since == NEVER ? 0 : now - since);
        return left > 0 ? left : Math.max(lastLoad - now, -1e15);
    }

    /** What the machine uses during one trip and ten seconds more. */
    public int suggested(int stackSize) {
        int needed = (int) Math.ceil(use * (travel + 200));
        return Math.max(1, (needed + stackSize - 1) / stackSize) * stackSize;
    }

    @Override
    public String toString() {
        return item + ": " + stock + " + " + inside + " + " + way + " of " + amount + ", use " + use + ", travel " + travel;
    }
}
