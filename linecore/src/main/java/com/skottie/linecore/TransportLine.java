package com.skottie.linecore;

/**
 * A conveyor line that stores gaps instead of positions, like Factorio's transport lines: the front item's distance to
 * the end, and for all others the distance to the item in front. Moving a group of items only changes one number, and a
 * jammed line costs nothing.
 * <p>Items leave through the {@link Sink} at the end and queue up if it does not accept them. All values are integers
 * and the behavior is deterministic, which {@link BeltReplica} relies on.
 * <p>On a {@link #setRigid rigid} line all items move together and keep their spacing. Used for lifts, where {@link
 * #travelled} gives the position of the trays.
 */
public final class TransportLine {
    public static final int UNITS_PER_BLOCK = 240;
    /** Min distance between two items. Speeds should divide it, otherwise throughput is lost between lines. */
    public static final int ITEM_SPACING = UNITS_PER_BLOCK;

    /** Receives items at the end of the line. */
    @FunctionalInterface
    public interface Sink {
        /**
         * Returns false to keep the item on the line.
         * @param overshoot remaining movement in this tick, continued on the next line
         */
        boolean accept(int item, int overshoot);

        /**
         * Space the front item has to keep to the end, based on the last item of the next line. Called again after each
         * item that leaves.
         */
        default int reserve() {
            return 0;
        }
    }

    @FunctionalInterface
    public interface ItemVisitor {
        /**
         * @param distance distance to the end of the line
         * @param way      distance moved since {@link TransportLine#remember}, 0 if that was never called
         */
        void visit(int item, int distance, int way);
    }

    private final int length;
    private int[] items = new int[8];
    private int[] gaps = new int[8];
    /** Positions at the last {@link #remember}. */
    private int[] before = new int[8];
    private int head;
    private int count;
    /** First item that can move. All items before it are queued up. */
    private int firstMoving;
    /** Distance from the end of the line to the last item, i.e. the sum of all gaps. */
    private int tailDistance;
    /** See {@link #limit()}. */
    private int limit;
    /** See {@link #setRigid}. */
    private boolean rigid;
    /** Chain position within one spacing, 0 for normal lines. */
    private int travelled;
    /** Distance moved in the last {@link #advance}. */
    private int lastStep;

    /** @param length in units */
    public TransportLine(int length) {
        this.length = length;
    }

    /**
     * Creates a line with items. Items closer than the spacing are moved back, even beyond the start of the line.
     * @param lineItems front first
     * @param distances distances to the end, ascending
     */
    public TransportLine(int length, int[] lineItems, int[] distances) {
        this(length);
        allocate(lineItems.length);
        count = lineItems.length;
        for (int i = 0; i < count; i++) {
            items[i] = lineItems[i];
            gaps[i] = i == 0 ? distances[0] : Math.max(distances[i] - distances[i - 1], ITEM_SPACING);
            tailDistance += gaps[i];
        }
    }

    /** Restores a line exactly from its saved state. */
    public static TransportLine restored(int length, int[] lineItems, int[] lineGaps) {
        return restored(length, lineItems, lineGaps, false, 0);
    }

    /** Restores a line exactly from its saved state. */
    public static TransportLine restored(int length, int[] lineItems, int[] lineGaps, boolean rigid, int travelled) {
        TransportLine line = new TransportLine(length);
        line.rigid = rigid;
        line.travelled = travelled;
        line.allocate(lineItems.length);
        line.count = lineItems.length;
        for (int i = 0; i < line.count; i++) {
            line.items[i] = lineItems[i];
            line.gaps[i] = lineGaps[i];
            line.tailDistance += lineGaps[i];
            line.before[i] = line.tailDistance;
        }
        return line;
    }

    private void allocate(int size) {
        int capacity = Math.max(items.length, Integer.highestOneBit(Math.max(1, size)) << 1);
        items = new int[capacity];
        gaps = new int[capacity];
        before = new int[capacity];
    }

    public int length() {
        return length;
    }

    /** On a rigid line all items move together and stop together. An empty one runs at full speed. */
    public void setRigid(boolean rigid) {
        this.rigid = rigid;
    }

    public boolean rigid() {
        return rigid;
    }

    /** Chain position within one spacing, 0 for normal lines. */
    public int travelled() {
        return travelled;
    }

    /** Continues the chain of another line. */
    public void setTravelled(int travelled) {
        this.travelled = Math.floorMod(travelled, ITEM_SPACING);
    }

    /** Distance the chain moved in the last {@link #advance}, for interpolation. 0 for normal lines. */
    public int lastStep() {
        return lastStep;
    }

    public int count() {
        return count;
    }

    public boolean canInsert() {
        return count == 0 || length - tailDistance >= ITEM_SPACING;
    }

    /** Adds an item at the start. Returns false if there is no space. */
    public boolean insert(int item) {
        return insert(item, 0, 0);
    }

    /**
     * Adds an item {@code overshoot} units after the start, or less if there is not enough space. Returns false if the
     * start is blocked.
     * @param way total distance moved in this tick, including the previous line
     */
    public boolean insert(int item, int overshoot, int way) {
        if (!canInsert()) {
            return false;
        }
        if (count == items.length) {
            growRing();
        }
        int place = Math.max(length - overshoot, count == 0 ? 0 : tailDistance + ITEM_SPACING);
        int index = index(count);
        items[index] = item;
        gaps[index] = place - tailDistance;
        before[index] = place + way;
        count++;
        tailDistance = place;
        return true;
    }

    /** 0 if the line is empty. */
    public int tailDistance() {
        return tailDistance;
    }

    /**
     * Runs one tick. Items move by up to {@code speed} units and leave if they reach the end and the sink accepts them.
     * Usually only one gap changes, regardless of the number of items.
     * @return false if nothing moved, in which case the line can sleep until the sink has space
     */
    public boolean advance(int speed, Sink sink) {
        limit = 0;
        boolean moved = false;
        int left = speed;
        // items already waiting at the end continue with the full distance
        while (count > 0 && gaps[head] == 0 && sink.accept(items[head], left)) {
            leaveFront();
            moved = true;
        }
        if (count > 0) {
            int reserve = sink.reserve();
            if (gaps[head] - reserve > 0) {
                // the front can move again, and so can everything behind it
                firstMoving = 0;
            } else {
                limit = reserve;
            }
        }
        // movement passed on to the current item by the ones in front
        int carried = 0;
        for (int position = firstMoving; position < count && (left > 0 || carried > 0); position++) {
            int index = index(position);
            if (position > 0 && carried > 0 && gaps[index] < ITEM_SPACING) {
                // too close, wait until the spacing is restored
                int give = Math.min(ITEM_SPACING - gaps[index], carried);
                gaps[index] += give;
                tailDistance += give;
                carried -= give;
                left += give;
            }
            int free;
            if (position == 0) {
                int reserve = sink.reserve();
                free = gaps[index] - reserve;
                limit = free < left ? reserve : 0;
            } else {
                // rigid items never close up
                free = rigid ? 0 : gaps[index] - ITEM_SPACING;
            }
            int step = Math.min(free, left);
            if (step > 0) {
                gaps[index] -= step;
                tailDistance -= step;
                left -= step;
                carried += step;
                moved = true;
            }
            if (step == free && position == firstMoving) {
                firstMoving = position + 1;
            }
            if (position == 0 && gaps[index] == 0 && sink.accept(items[index], left)) {
                // reached the end with some movement left
                leaveFront();
                moved = true;
                position = -1;
            }
        }
        if (rigid) {
            // the chain moves as far as its front, an empty one moves freely
            lastStep = count == 0 ? speed : speed - left;
            travelled = (travelled + lastStep) % ITEM_SPACING;
        }
        return moved;
    }

    /**
     * The {@link Sink#reserve() reserve} that stopped the front item in the last {@link #advance}, or 0. Clients only
     * need the reserve when it actually stops something.
     */
    public int limit() {
        return limit;
    }

    /** Ignores the spacing. */
    public void insertAt(int item, int distance) {
        if (count == items.length) {
            growRing();
        }
        int position = 0;
        int behind = 0;
        while (position < count && behind + gaps[index(position)] < distance) {
            behind += gaps[index(position)];
            position++;
        }
        for (int p = count; p > position; p--) {
            copy(index(p - 1), index(p));
        }
        int index = index(position);
        items[index] = item;
        gaps[index] = distance - behind;
        before[index] = distance;
        if (position < count) {
            gaps[index(position + 1)] -= distance - behind;
        } else {
            tailDistance = distance;
        }
        count++;
        firstMoving = 0;
    }

    /** Removes an item, all others keep their position. */
    public void removeAt(int position) {
        int gap = gaps[index(position)];
        for (int p = position; p < count - 1; p++) {
            copy(index(p + 1), index(p));
        }
        count--;
        if (position < count) {
            gaps[index(position)] += gap;
        } else {
            tailDistance = count == 0 ? 0 : tailDistance - gap;
        }
        firstMoving = 0;
    }

    /** Removes the last item. */
    public void leaveTail() {
        if (count == 0) {
            return;
        }
        count--;
        tailDistance = count == 0 ? 0 : tailDistance - gaps[index(count)];
        firstMoving = Math.min(firstMoving, count);
    }

    private void copy(int from, int to) {
        items[to] = items[from];
        gaps[to] = gaps[from];
        before[to] = before[from];
    }

    private void leaveFront() {
        head = index(1);
        count--;
        firstMoving = 0;
        if (count == 0) {
            tailDistance = 0;
        }
    }

    /** Replaces the front item. */
    public void replaceFront(int item) {
        if (count > 0) {
            items[head] = item;
        }
    }

    public int item(int position) {
        return items[index(position)];
    }

    /** Distance to the end of the line. Adds up all gaps before it. */
    public int distance(int position) {
        int distance = 0;
        for (int i = 0; i <= position; i++) {
            distance += gaps[index(i)];
        }
        return distance;
    }

    /** Front first. */
    public int[] itemsInOrder() {
        int[] copy = new int[count];
        for (int i = 0; i < count; i++) {
            copy[i] = items[index(i)];
        }
        return copy;
    }

    /** Front first. */
    public int[] gapsInOrder() {
        int[] copy = new int[count];
        for (int i = 0; i < count; i++) {
            copy[i] = gaps[index(i)];
        }
        return copy;
    }

    public boolean sameCargo(TransportLine other) {
        if (count != other.count) {
            return false;
        }
        for (int i = 0; i < count; i++) {
            if (items[index(i)] != other.items[other.index(i)] || gaps[index(i)] != other.gaps[other.index(i)]) {
                return false;
            }
        }
        return true;
    }

    /** Checksum of items, positions and chain position. */
    public int hash() {
        int hash = count;
        for (int i = 0; i < count; i++) {
            hash = 31 * (31 * hash + items[index(i)]) + gaps[index(i)];
        }
        return 31 * hash + travelled;
    }

    /** Stores the current positions for {@link #forEachItem}. Visits all items, so only clients use it. */
    public void remember() {
        int distance = 0;
        for (int i = 0; i < count; i++) {
            int index = index(i);
            distance += gaps[index];
            before[index] = distance;
        }
    }

    /** How far each item came in the last step, front first. For a line that takes over items which were already moving. */
    void setWays(int[] ways) {
        int distance = 0;
        for (int i = 0; i < count; i++) {
            int index = index(i);
            distance += gaps[index];
            before[index] = distance + ways[i];
        }
    }

    /** Front first. */
    public void forEachItem(ItemVisitor visitor) {
        int distance = 0;
        for (int i = 0; i < count; i++) {
            int index = index(i);
            distance += gaps[index];
            visitor.visit(items[index], distance, Math.max(0, before[index] - distance));
        }
    }

    private int index(int position) {
        return (head + position) & (items.length - 1);
    }

    private void growRing() {
        int[] nextItems = new int[items.length * 2];
        int[] nextGaps = new int[items.length * 2];
        int[] nextBefore = new int[items.length * 2];
        for (int i = 0; i < count; i++) {
            nextItems[i] = items[index(i)];
            nextGaps[i] = gaps[index(i)];
            nextBefore[i] = before[index(i)];
        }
        items = nextItems;
        gaps = nextGaps;
        before = nextBefore;
        head = 0;
    }
}
