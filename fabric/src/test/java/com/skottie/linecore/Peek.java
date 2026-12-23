package com.skottie.linecore;

import java.util.Set;
import java.util.TreeSet;

/** What the simulation really uses at a junction. */
public final class Peek {
    public static Set<Long> inputs(BeltGraph graph, long pos) {
        graph.flush();
        Set<Long> keys = new TreeSet<>();
        graph.junctions.get(pos).inlets.forEach(inlet -> keys.add(inlet.side.key));
        return keys;
    }

    /** Packages that wait in the gates of lifts. */
    public static int gates(BeltGraph graph) {
        graph.flush();
        return (int) graph.gates.values().stream().filter(gate -> gate.holding).count();
    }

    public static Set<Long> outputs(BeltGraph graph, long pos) {
        graph.flush();
        Set<Long> keys = new TreeSet<>();
        graph.junctions.get(pos).outlets.forEach(outlet -> keys.add(outlet.side.key));
        return keys;
    }
}
