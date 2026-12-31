package com.skottie.justbelts;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import org.junit.jupiter.api.Test;

/**
 * Every model and texture that a block state, an item or a model of the mod names must exist. The game itself only logs a warning
 * and draws a purple and black block.
 */
class ModelFilesTest {
    private static final List<Path> ASSETS = List.of(Path.of("src/main/resources/assets/justbelts"), Path.of("src/generated/resources/assets/justbelts"));
    private static final Pattern MODEL = Pattern.compile("\"(?:model|parent)\"\\s*:\\s*\"justbelts:([^\"]+)\"");
    private static final Pattern TEXTURES = Pattern.compile("\"textures\"\\s*:\\s*\\{([^{}]*)}");
    private static final Pattern TEXTURE = Pattern.compile(":\\s*\"justbelts:([^\"]+)\"");

    @Test
    void everyNamedModelAndTextureExists() throws IOException {
        Set<String> missing = new TreeSet<>();
        int named = 0;
        for (Path file : files()) {
            String text = Files.readString(file);
            Set<String> paths = new TreeSet<>();
            for (Matcher model = MODEL.matcher(text); model.find();) {
                // a mesh is named by its whole path
                paths.add(model.group(1).endsWith(".obj") ? model.group(1) : "models/" + model.group(1) + ".json");
            }
            for (Matcher textures = TEXTURES.matcher(text); textures.find();) {
                for (Matcher texture = TEXTURE.matcher(textures.group(1)); texture.find();) {
                    paths.add("textures/" + texture.group(1) + ".png");
                }
            }
            named += paths.size();
            paths.stream().filter(path -> ASSETS.stream().noneMatch(assets -> Files.exists(assets.resolve(path))))
                    .forEach(path -> missing.add(path + " named by " + file.getFileName()));
        }
        assertFalse(named == 0, "nothing read");
        assertEquals(Set.of(), missing);
    }

    private static List<Path> files() throws IOException {
        List<Path> folders = ASSETS.stream().flatMap(assets -> Stream.of("blockstates", "items", "models").map(assets::resolve)).filter(Files::isDirectory).toList();
        Set<Path> files = new TreeSet<>();
        for (Path folder : folders) {
            try (Stream<Path> inside = Files.walk(folder)) {
                inside.filter(path -> path.toString().endsWith(".json")).forEach(files::add);
            }
        }
        return List.copyOf(files);
    }
}
