package com.skottie.linecore;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.skottie.linecore.BeltGraph.Taker;
import com.skottie.linecore.Junction.Feeder;
import com.skottie.linecore.Junction.JunctionInlet;

import static com.skottie.linecore.BeltGraph.END_MARGIN;
import static com.skottie.linecore.BeltGraph.HALF_BLOCK;
import static com.skottie.linecore.BeltGraph.offset;
import static com.skottie.linecore.BeltGraph.offsets;

/**
 * Rebuilds the lines of a {@link BeltGraph} after a change. Lines starting at the same cell keep their segment id. Runs
 * in linear time.
 */
final class LineBuilder {
    private final BeltGraph graph;

    LineBuilder(BeltGraph graph) {
        this.graph = graph;
    }

    void rebuild() {
        graph.dirty = false;
        int high = graph.ids.high();
        int[] starts = new int[high + 2];
        int total = graph.lines.stream().mapToInt(line -> line.belt.count()).sum();
        int[] owners = new int[total];
        int[] distances = new int[total];
        int[] cargo = new int[total];
        int kept = collect(owners, distances, cargo, starts);
        List<Runnable> waiting = new ArrayList<>();
        Map<Long, Line> previous = new HashMap<>();
        for (Line line : graph.lines) {
            waiting.addAll(line.waiters);
            if (line.id >= 0) {
                previous.put(line.positions[0], line);
            }
        }
        graph.lines.clear();
        Arrays.fill(graph.lineOf, null);
        for (int cell = 0; cell < high; cell++) {
            if (graph.dead[cell]) {
                graph.dead[cell] = false;
                graph.ids.release(cell);
            }
        }
        graph.splitters.values().forEach(Junction::clear);

        for (int i = 2; i <= high + 1; i++) {
            starts[i] += starts[i - 1];
        }
        int[] sortedDistances = new int[kept];
        int[] sortedCargo = new int[kept];
        int[] filled = Arrays.copyOf(starts, high + 1);
        for (int i = 0; i < kept; i++) {
            int place = filled[owners[i]]++;
            sortedDistances[place] = distances[i];
            sortedCargo[place] = cargo[i];
        }
        // cargo moved over from a neighboring cell may be out of order
        for (int cell = 0; cell < high; cell++) {
            for (int i = starts[cell] + 1; i < starts[cell + 1]; i++) {
                for (int j = i; j > starts[cell] && sortedDistances[j - 1] > sortedDistances[j]; j--) {
                    int distance = sortedDistances[j - 1];
                    sortedDistances[j - 1] = sortedDistances[j];
                    sortedDistances[j] = distance;
                    int item = sortedCargo[j - 1];
                    sortedCargo[j - 1] = sortedCargo[j];
                    sortedCargo[j] = item;
                }
            }
        }

        int[] targets = new int[high];
        boolean[] lineStart = new boolean[high];
        link(targets, lineStart);
        boolean[] walked = new boolean[high];
        Line[] byStart = new Line[high];
        int[] chain = new int[graph.cellAt.size()];
        for (int cell = 0; cell < high; cell++) {
            if (graph.ids.isLive(cell) && lineStart[cell]) {
                byStart[cell] = walk(cell, targets, lineStart, walked, chain, starts, sortedDistances, sortedCargo);
            }
        }
        // the remaining cells form loops, split them anywhere
        for (int cell = 0; cell < high; cell++) {
            if (graph.ids.isLive(cell) && !walked[cell]) {
                lineStart[cell] = true;
                byStart[cell] = walk(cell, targets, lineStart, walked, chain, starts, sortedDistances, sortedCargo);
            }
        }
        connect(targets, byStart);
        graph.splitters.values().forEach(Junction::restoreTurns);
        adopt(previous);

        graph.awake = new Line[graph.lines.size()];
        graph.spare = new Line[graph.lines.size()];
        graph.awakeCount = 0;
        for (Line line : graph.lines) {
            if (line.belt.count() > 0 || (line.belt.rigid() && line.speed > 0)) {
                graph.wake(line);
            }
        }
        waiting.forEach(Runnable::run);
    }

    /**
     * Collects the cargo of the old lines and counts it per cell into {@code starts[cell + 1]}. Cargo in a half cell
     * that the line no longer covers is moved to the neighboring cell, so it does not overlap other cargo.
     */
    private int collect(int[] owners, int[] distances, int[] cargo, int[] starts) {
        int[] kept = new int[1];
        for (Line line : graph.lines) {
            line.visit((cell, onOld, item) -> {
                if (graph.dead[cell]) {
                    // a splitter placed on a belt takes its cargo
                    Junction splitter = graph.splitters.get(graph.pos[cell]);
                    if (splitter == null || !splitter.hold(item)) {
                        graph.lost.visit(graph.pos[cell], onOld, item);
                    }
                    return;
                }
                // keep the relative position if the length changed
                int was = line.lengthOf(cell);
                int now = graph.cellLength[cell];
                int distance = was == now ? onOld : onOld > was ? onOld - was + now : onOld > 0 ? (int) ((long) onOld * now / was) : onOld;
                int owner = cell;
                int at = distance;
                if (distance < -lead(cell)) {
                    Integer ahead = graph.cellAt.get(graph.next[cell]);
                    if (ahead != null && !graph.dead[ahead]) {
                        owner = ahead;
                        at = distance + graph.cellLength[ahead];
                    }
                } else if (distance > now + tail(cell)) {
                    Integer behind = graph.cellAt.get(graph.from[cell]);
                    if (behind != null && !graph.dead[behind] && graph.next[behind] == graph.pos[cell]) {
                        owner = behind;
                        at = distance - now;
                    }
                }
                owners[kept[0]] = owner;
                distances[kept[0]] = at;
                cargo[kept[0]] = item;
                kept[0]++;
                starts[owner + 1]++;
            });
        }
        return kept[0];
    }

    /** Finds the target of each cell and the start of each line. */
    private void link(int[] targets, boolean[] lineStart) {
        int[] inputs = new int[targets.length];
        Arrays.fill(targets, -1);
        for (int cell : graph.cellAt.values()) {
            Integer target = graph.cellAt.get(graph.next[cell]);
            // two belts facing each other are not connected
            if (target != null && graph.next[target] != graph.pos[cell]) {
                targets[cell] = target;
                inputs[target]++;
            }
        }
        for (int cell : graph.cellAt.values()) {
            lineStart[cell] |= inputs[cell] != 1 || graph.feedPoints.containsKey(graph.pos[cell]) || graph.splitters.containsKey(graph.from[cell]);
            if (targets[cell] >= 0 && (graph.takers.containsKey(graph.pos[cell]) || graph.speed[cell] != graph.speed[targets[cell]]
                    || graph.region.applyAsLong(graph.pos[cell]) != graph.region.applyAsLong(graph.pos[targets[cell]]))) {
                lineStart[targets[cell]] = true;
            }
        }
    }

    /** Builds the line starting at {@code start}. */
    private Line walk(int start, int[] targets, boolean[] lineStart, boolean[] walked, int[] chain, int[] starts,
                      int[] sortedDistances, int[] sortedCargo) {
        int length = 0;
        int cargoCount = 0;
        int cell = start;
        do {
            walked[cell] = true;
            chain[length++] = cell;
            cargoCount += starts[cell + 1] - starts[cell];
            cell = targets[cell];
        } while (cell >= 0 && !lineStart[cell]);

        int lead = lead(chain[length - 1]);
        int tail = tail(start);
        int[] items = new int[cargoCount];
        int[] distances = new int[cargoCount];
        int filled = 0;
        boolean pushedBack = false;
        int last = chain[length - 1];
        int[] lengths = new int[length];
        for (int i = 0; i < length; i++) {
            lengths[i] = graph.cellLength[chain[i]];
        }
        int[] offsets = offsets(lengths);
        int cellsLength = offset(length, offsets);
        // same margin as in Line#reserve
        boolean stopsShort = targets[last] < 0 && lead >= 0 && !graph.splitters.containsKey(graph.next[last]) && !graph.takers.containsKey(graph.pos[last]);
        for (int back = 0; back < length; back++) {
            int member = chain[length - 1 - back];
            // move cargo back onto the line if its end is now shorter
            int low = back == 0 ? (stopsShort ? END_MARGIN : -lead) : 0;
            int high = back == length - 1 ? graph.cellLength[member] + tail : graph.cellLength[member];
            for (int i = starts[member]; i < starts[member + 1]; i++) {
                items[filled] = sortedCargo[i];
                distances[filled] = lead + Math.clamp(sortedDistances[i], low, high) + offset(back, offsets);
                pushedBack |= stopsShort && back == 0 && sortedDistances[i] < END_MARGIN;
                filled++;
            }
        }
        if (pushedBack) {
            // cargo behind it moves back as well, if there is space
            int lineLength = cellsLength + lead + tail;
            for (int i = 1; i < filled && distances[i] < distances[i - 1] + TransportLine.ITEM_SPACING; i++) {
                distances[i] = Math.min(distances[i - 1] + TransportLine.ITEM_SPACING, lineLength);
            }
        }
        Line line = new Line(graph, new TransportLine(cellsLength + lead + tail, items, distances),
                Arrays.copyOf(chain, length), lead, graph.speed[start]);
        for (int member : line.cells) {
            graph.lineOf[member] = line;
        }
        graph.lines.add(line);
        return line;
    }

    /**
     * Distance the line extends beyond its last cell: to the center of a junction or a cell with a feed point, or into
     * a cargo port. Negative if it ends at a taker in the center of the cell.
     */
    private int lead(int last) {
        long ahead = graph.next[last];
        if (graph.splitters.containsKey(ahead)) {
            return HALF_BLOCK;
        }
        if (graph.takers.containsKey(graph.pos[last])) {
            return graph.edges.containsKey(graph.pos[last]) ? graph.edges.get(graph.pos[last]) : -graph.cellLength[last] / 2;
        }
        return graph.cellAt.containsKey(ahead) && startsInTheMiddle(ahead) ? graph.cellLength[graph.cellAt.get(ahead)] / 2 : 0;
    }

    private boolean startsInTheMiddle(long position) {
        return graph.feedPoints.containsKey(position) && !graph.edges.containsKey(position);
    }

    /**
     * Distance the line starts before its first cell, same rules. Negative if it starts at a feed point in the center
     * of the cell.
     */
    private int tail(int first) {
        long behind = graph.from[first];
        if (graph.splitters.containsKey(behind)) {
            return HALF_BLOCK;
        }
        Integer cell = graph.cellAt.get(behind);
        if (cell != null && graph.takers.containsKey(behind) && graph.next[cell] == graph.pos[first]) {
            return graph.edges.containsKey(behind) ? graph.edges.get(behind) : graph.cellLength[cell] / 2;
        }
        if (graph.feedPoints.containsKey(graph.pos[first]) && graph.edges.containsKey(graph.pos[first])) {
            return graph.edges.get(graph.pos[first]);
        }
        return startsInTheMiddle(graph.pos[first]) ? -graph.cellLength[first] / 2 : 0;
    }

    /** Connects the line ends and restores the chain positions. */
    private void connect(int[] targets, Line[] byStart) {
        for (Gate gate : graph.gates.values()) {
            gate.remember();
            gate.line = null;
        }
        for (Line line : graph.lines) {
            int last = line.cells[line.cells.length - 1];
            List<Taker> here = graph.takers.get(graph.pos[last]);
            line.takers = here == null ? new Taker[0] : here.toArray(new Taker[0]);
            // a gate without a line after it is just the end of a belt
            line.gate = targets[last] >= 0 ? graph.gates.get(graph.pos[last]) : null;
            if (line.gate != null) {
                line.gate.line = line;
            }
            if (targets[last] >= 0) {
                line.next = byStart[targets[last]];
                line.next.upstream.add(line);
                if (line.gate != null) {
                    line.next.belt.setRigid(line.gate.onBeat);
                    line.next.belt.setTravelled(line.gate.phase);
                }
            } else {
                line.splitter = graph.splitters.get(graph.next[last]);
                if (line.splitter != null) {
                    line.splitter.inputs.add(line);
                    line.inlet = new Junction.LineInlet(line);
                    line.splitter.inlets.add(line.inlet);
                }
            }
            Junction feeding = graph.splitters.get(graph.from[line.cells[0]]);
            if (feeding != null) {
                feeding.outputs.add(line);
                feeding.outlets.add(new Junction.LineOutlet(line, graph.outletKey.applyAsLong(feeding.pos, line.positions[0])));
            }
        }
        connectJunctions();
        for (Junction splitter : graph.splitters.values()) {
            splitter.outputs.forEach(output -> output.upstream.addAll(splitter.inputs));
        }
        findRings();
    }

    /** Adds adjacent junctions and ports to the junctions, sorted by position to keep the order deterministic. */
    private void connectJunctions() {
        for (long from : graph.links.keySet().stream().sorted().toList()) {
            Junction source = graph.splitters.get(from);
            if (source == null) {
                continue;
            }
            for (long to : graph.links.get(from)) {
                Junction target = graph.splitters.get(to);
                if (target != null && target != source) {
                    JunctionInlet inlet = new Junction.JunctionInlet(source);
                    target.inlets.add(inlet);
                    source.outlets.add(new Junction.JunctionOutlet(target, inlet));
                }
            }
        }
        for (Map.Entry<Long, Map<Long, Taker>> here : graph.junctionTakers.entrySet()) {
            Junction junction = graph.splitters.get(here.getKey());
            if (junction != null) {
                here.getValue().entrySet().stream().sorted(Map.Entry.comparingByKey())
                        .forEach(taker -> junction.outlets.add(new Junction.TakerOutlet(taker.getKey(), taker.getValue())));
            }
        }
        for (Map.Entry<Long, Map<Long, Feeder>> here : graph.junctionFeeders.entrySet()) {
            Junction junction = graph.splitters.get(here.getKey());
            if (junction != null) {
                here.getValue().entrySet().stream().sorted(Map.Entry.comparingByKey()).forEach(feeder -> junction.inlets.add(feeder.getValue()));
            }
        }
    }

    /** Marks loops, where feeders have to leave a gap. */
    private void findRings() {
        Map<Line, Line> seenFrom = new HashMap<>();
        for (Line start : graph.lines) {
            Line line = start;
            while (line != null && !seenFrom.containsKey(line)) {
                seenFrom.put(line, start);
                line = line.next;
            }
            if (line != null && seenFrom.get(line) == start) {
                List<Line> members = new ArrayList<>();
                Line member = line;
                do {
                    members.add(member);
                    member = member.next;
                } while (member != line);
                Line[] ring = members.toArray(new Line[0]);
                members.forEach(found -> found.ring = ring);
            }
        }
    }

    /**
     * Reuses the segments of old lines starting at the same cell. If nothing else changed, clients do not notice the
     * rebuild.
     */
    private void adopt(Map<Long, Line> previous) {
        graph.lineById.clear();
        List<Line> stillTouched = new ArrayList<>();
        for (Line line : graph.lines) {
            Line old = previous.remove(line.positions[0]);
            if (old == null) {
                line.id = graph.nextSegment++;
                graph.reshaped = true;
            } else if (line.sameAs(old)) {
                line.takeOver(old);
                if (old.touched) {
                    line.touched = true;
                    stillTouched.add(line);
                }
            } else {
                line.id = old.id;
                line.version = old.version + 1;
                line.watched = old.watched;
                line.reserveSent = old.reserveSent;
                graph.changed.add(line.id);
                graph.reshaped = true;
            }
            graph.lineById.put(line.id, line);
        }
        for (Line old : previous.values()) {
            graph.gone.add(old.id);
            graph.reshaped = true;
        }
        graph.touched = stillTouched;
    }
}
