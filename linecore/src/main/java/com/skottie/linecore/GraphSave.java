package com.skottie.linecore;

import java.util.Arrays;
import java.util.Map;
import java.util.function.LongToIntFunction;

import com.skottie.linecore.BeltGraph.Saved;

import static com.skottie.linecore.BeltGraph.HALF_BLOCK;

/** Converts a {@link BeltGraph} to its {@link Saved} form and back. */
final class GraphSave {
    private GraphSave() {
    }

    static Saved save(BeltGraph graph) {
        graph.flush();
        int[] rowOf = new int[graph.ids.high()];
        int rows = graph.cellAt.size();
        long[] savedPos = new long[rows];
        long[] savedNext = new long[rows];
        long[] savedFrom = new long[rows];
        int row = 0;
        for (int cell : graph.cellAt.values()) {
            rowOf[cell] = row;
            savedPos[row] = graph.pos[cell];
            savedNext[row] = graph.next[cell];
            savedFrom[row] = graph.from[cell];
            row++;
        }
        int total = graph.lines.stream().mapToInt(line -> line.belt.count()).sum();
        int[] cargoCells = new int[total];
        int[] cargoDistances = new int[total];
        int[] cargo = new int[total];
        int[] filled = new int[1];
        for (Line line : graph.lines) {
            line.visit((cell, distance, item) -> {
                cargoCells[filled[0]] = rowOf[cell];
                cargoDistances[filled[0]] = distance;
                cargo[filled[0]] = item;
                filled[0]++;
            });
        }
        int filters = graph.junctions.values().stream().mapToInt(junction -> junction.filters.size()).sum();
        long[] savedJunctions = graph.junctions.values().stream().mapToLong(junction -> junction.pos).toArray();
        long[] filterJunctions = new long[filters];
        long[] filterOutputs = new long[filters];
        int[] filterCargo = new int[filters];
        int held = graph.junctions.values().stream().mapToInt(junction -> junction.held.size()).sum();
        long[] bufferJunctions = new long[held];
        int[] bufferCargo = new int[held];
        long[] bufferSides = new long[held];
        int filterRow = 0;
        int heldRow = 0;
        for (Junction junction : graph.junctions.values()) {
            for (Map.Entry<Long, Integer> filter : junction.filters.entrySet()) {
                filterJunctions[filterRow] = junction.pos;
                filterOutputs[filterRow] = filter.getKey();
                filterCargo[filterRow] = filter.getValue();
                filterRow++;
            }
            for (Junction.Held inside : junction.held) {
                bufferJunctions[heldRow] = junction.pos;
                bufferCargo[heldRow] = inside.cargo();
                bufferSides[heldRow] = inside.from().key;
                heldRow++;
            }
        }
        long[] heldGates = graph.gates.entrySet().stream().filter(gate -> gate.getValue().holding).mapToLong(Map.Entry::getKey).toArray();
        int[] heldCargo = Arrays.stream(heldGates).mapToInt(gate -> graph.gates.get(gate).cargo).toArray();
        long[] phaseGates = graph.gates.entrySet().stream().filter(gate -> gate.getValue().onBeat).mapToLong(Map.Entry::getKey).toArray();
        int[] gatePhases = Arrays.stream(phaseGates).mapToInt(gate -> graph.gates.get(gate).phase()).toArray();
        return new Saved(savedPos, savedNext, savedFrom, cargoCells, cargoDistances, cargo, savedJunctions, filterJunctions,
                filterOutputs, filterCargo, bufferJunctions, bufferCargo, heldGates, heldCargo, phaseGates, gatePhases, graph.ticks, bufferSides);
    }

    static void load(BeltGraph graph, Saved saved, LongToIntFunction speeds, LongToIntFunction lengths) {
        // chains depend on the tick count
        graph.ticks = saved.ticks();
        for (int row = 0; row < saved.pos().length; row++) {
            long position = saved.pos()[row];
            graph.setBelt(position, saved.next()[row], saved.from()[row], speeds.applyAsInt(position), lengths.applyAsInt(position));
        }
        for (long junction : saved.junctions()) {
            graph.addJunction(junction);
        }
        int cargoCount = saved.cargo().length;
        for (int first = 0, end; first < cargoCount; first = end) {
            int row = saved.cargoCells()[first];
            end = first;
            while (end < cargoCount && saved.cargoCells()[end] == row) {
                end++;
            }
            int cell = graph.cellAt.get(saved.pos()[row]);
            // temporary single-cell line, replaced when the lines are rebuilt
            int lead = graph.junctions.containsKey(graph.next[cell]) ? HALF_BLOCK : 0;
            int tail = graph.junctions.containsKey(graph.from[cell]) ? HALF_BLOCK : 0;
            int[] distances = Arrays.copyOfRange(saved.cargoDistances(), first, end);
            for (int i = 0; i < distances.length; i++) {
                distances[i] += lead;
            }
            graph.lines.add(new Line(graph, new TransportLine(graph.cellLength[cell] + lead + tail,
                    Arrays.copyOfRange(saved.cargo(), first, end), distances), new int[] {cell}, lead, graph.speed[cell]));
        }
        for (int row = 0; row < saved.filterCargo().length; row++) {
            graph.junctions.get(saved.filterJunctions()[row]).filters.put(saved.filterOutputs()[row], saved.filterCargo()[row]);
        }
        for (int row = 0; row < saved.bufferCargo().length; row++) {
            Junction junction = graph.junctions.get(saved.bufferJunctions()[row]);
            // older saves do not know where it came from
            junction.stow(saved.bufferCargo()[row], junction.side(row < saved.bufferSides().length ? saved.bufferSides()[row] : BeltGraph.NOWHERE));
        }
        for (int row = 0; row < saved.heldCargo().length; row++) {
            graph.gates.get(saved.heldGates()[row]).hold(saved.heldCargo()[row], graph.ticks);
        }
        for (int row = 0; row < saved.gatePhases().length; row++) {
            Gate gate = graph.gates.get(saved.phaseGates()[row]);
            if (gate != null) {
                gate.phase = saved.gatePhases()[row];
            }
        }
    }
}
