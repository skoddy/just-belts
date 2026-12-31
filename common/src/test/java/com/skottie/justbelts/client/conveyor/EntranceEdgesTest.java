package com.skottie.justbelts.client.conveyor;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

import org.junit.jupiter.api.Test;

/** The outlines are written by hand, the models by a script. Every line of an outline must be an edge of its model. */
class EntranceEdgesTest {
    private static final Path MODELS = Path.of("src/main/resources/assets/justbelts/models/block");

    @Test
    void portFollowsItsModel() throws IOException {
        List<Float> lines = new ArrayList<>();
        EntranceEdges.port(lines, 0);
        assertOnEdges(lines, "cargo_port");
    }

    @Test
    void housingFollowsItsModel() throws IOException {
        List<Float> lines = new ArrayList<>();
        EntranceEdges.housing(lines);
        assertOnEdges(lines, "entrance_body", "entrance_side_open", "entrance_sides_plain_rest");
    }

    @Test
    void openingAndHatchFollowTheirModels() throws IOException {
        List<Float> opening = new ArrayList<>();
        EntranceEdges.mouth(opening, 0, 0);
        assertOnEdges(opening, "entrance_side_open");
        List<Float> hatch = new ArrayList<>();
        EntranceEdges.hatch(hatch, 16, 0);
        assertOnEdges(hatch, "entrance_body_hatch_up");
    }

    /** @param models the parts a block state puts together */
    private static void assertOnEdges(List<Float> lines, String... models) throws IOException {
        Set<String> edges = new TreeSet<>();
        for (String model : models) {
            edges.addAll(edges(model));
        }
        Set<String> beside = new TreeSet<>();
        for (int at = 0; at < lines.size(); at += 6) {
            String line = edge(point(lines.get(at), lines.get(at + 1), lines.get(at + 2)), point(lines.get(at + 3), lines.get(at + 4), lines.get(at + 5)));
            if (!edges.contains(line)) {
                beside.add(line);
            }
        }
        assertEquals(Set.of(), beside, "lines beside the edges of " + String.join(", ", models) + ", in pixels");
    }

    /** The edges of all faces of an OBJ model. */
    private static Set<String> edges(String model) throws IOException {
        List<String> points = new ArrayList<>();
        Set<String> edges = new TreeSet<>();
        for (String line : Files.readAllLines(MODELS.resolve(model + ".obj"))) {
            String[] parts = line.trim().split("\\s+");
            if (parts[0].equals("v")) {
                points.add(point(Float.parseFloat(parts[1]), Float.parseFloat(parts[2]), Float.parseFloat(parts[3])));
            } else if (parts[0].equals("f")) {
                for (int corner = 1; corner < parts.length; corner++) {
                    edges.add(edge(points.get(vertex(parts[corner])), points.get(vertex(parts[corner % (parts.length - 1) + 1]))));
                }
            }
        }
        return edges;
    }

    private static int vertex(String corner) {
        return Integer.parseInt(corner.split("/")[0]) - 1;
    }

    /** In pixels, rounded to a tenth. */
    private static String point(float x, float y, float z) {
        return Math.round(x * 160) / 10.0 + " " + Math.round(y * 160) / 10.0 + " " + Math.round(z * 160) / 10.0;
    }

    private static String edge(String from, String to) {
        return from.compareTo(to) < 0 ? from + " to " + to : to + " to " + from;
    }
}
