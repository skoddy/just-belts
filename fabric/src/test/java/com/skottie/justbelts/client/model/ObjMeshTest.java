package com.skottie.justbelts.client.model;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;

import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.junit.jupiter.api.Test;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.math.Transformation;

import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;

class ObjMeshTest {
    /** Relative to the Fabric project. */
    private static final Path ASSETS = Path.of("../common/src/main/resources/assets");
    private static final Identifier OBJ = Identifier.fromNamespaceAndPath("test", "models/block/test.obj");
    private static final String MTL = """
            # a comment
            newmtl side
            map_Kd #side
            Kd 0.8 0.8 0.8
            newmtl glow
            map_Kd #glow
            Kd 1 1 1
            Ka 1 1 1
            neoforge_TintIndex 2
            """;

    private static ObjMesh mesh(String obj, boolean automaticCulling, boolean flipV) throws IOException {
        ObjMesh.Settings settings = new ObjMesh.Settings(OBJ, automaticCulling, true, flipV, true, null);
        return ObjMesh.read(settings, location -> new BufferedReader(new StringReader(
                location.equals(OBJ) ? obj : location.getPath().equals("models/block/test.mtl") ? MTL : "")));
    }

    /** A quad on the west side with material {@code side}, and an emissive triangle inside the block. */
    private static final String FACES = """
            mtllib test.mtl
            v 0 0 0
            v 0 0 1
            v 0 1 1
            v 0 1 0
            v 0.5 0.5 0.5
            vt 0 0
            vt 1 0
            vt 1 1
            vt 0 1
            vn -1 0 0
            vn 0 1 0
            usemtl side
            f 1/1/1 2/2/1 3/3/1 4/4/1
            usemtl glow
            f 5/1/2 2/2/2 3/3/2
            """;

    @Test
    void readsMaterials() throws IOException {
        Map<String, ObjMesh.Material> materials = ObjMesh.readMaterials(new BufferedReader(new StringReader(MTL)));
        assertEquals(Set.of("side", "glow"), materials.keySet());
        assertEquals("#side", materials.get("side").texture());
        assertEquals(0.8F, materials.get("side").diffuse().x(), 1e-6);
        assertEquals(-1, materials.get("side").tintIndex());
        assertEquals(1F, materials.get("glow").ambient().y(), 1e-6);
        assertEquals(2, materials.get("glow").tintIndex());
    }

    @Test
    void bakesQuadsAsNeoForge() throws IOException {
        List<ObjMesh.Quad> quads = mesh(FACES, true, false).quads(Transformation.IDENTITY);
        assertEquals(2, quads.size());
        ObjMesh.Quad side = quads.get(0);
        assertEquals("#side", side.texture());
        assertEquals(Direction.WEST, side.cullFace(), "on the west side and looking out: culled with it");
        assertEquals(Direction.WEST, side.direction());
        assertEquals(0, side.lightEmission());
        assertTrue(side.shade());
        // floor(0.8 * 255) = 204
        assertEquals(0xFFCCCCCC, side.colors()[0]);
        assertArrayEquals(new float[] {0, 1, 1, 0}, side.u());
        assertArrayEquals(new float[] {0, 0, 1, 1}, side.v());

        ObjMesh.Quad glow = quads.get(1);
        assertEquals(15, glow.lightEmission(), "Ka 1 1 1 glows at 15");
        assertFalse(glow.shade(), "a glowing quad is lit as if facing up");
        assertEquals(2, glow.tintIndex());
        assertNull(glow.cullFace());
        assertEquals(glow.positions()[2], glow.positions()[3], "a triangle repeats its last corner");
        assertEquals(Direction.UP, glow.direction());
    }

    @Test
    void cullsOnlyWithAutomaticCulling() throws IOException {
        assertNull(mesh(FACES, false, false).quads(Transformation.IDENTITY).getFirst().cullFace());
    }

    @Test
    void flipsV() throws IOException {
        assertArrayEquals(new float[] {1, 1, 0, 0}, mesh(FACES, true, true).quads(Transformation.IDENTITY).getFirst().v());
    }

    @Test
    void turnsAboutTheBlocksMiddle() throws IOException {
        // y = 270 in a block state, moves the west side to the south
        Transformation turn = new Transformation(null, new Quaternionf().rotateY((float) Math.toRadians(90)), null, null);
        ObjMesh.Quad side = mesh(FACES, true, false).quads(turn).getFirst();
        for (Vector3f position : side.positions()) {
            assertEquals(1, position.z(), 1e-5, "on the south side");
        }
        assertEquals(Direction.SOUTH, side.cullFace());
        assertEquals(1, side.normals()[0].z(), 1e-5);
    }

    @Test
    void leavesFacesWithoutMaterialOut() throws IOException {
        assertTrue(mesh("v 0 0 0\nv 1 0 0\nv 1 1 0\nf 1 2 3\n", true, false).quads(Transformation.IDENTITY).isEmpty());
    }

    /** Also checks that all texture slots are defined in the JSON, since child models only replace the textures. */
    @Test
    void readsEveryObjModelOfTheMod() throws IOException {
        List<Path> files;
        try (Stream<Path> walk = Files.walk(ASSETS.resolve("justbelts/models"))) {
            files = walk.filter(path -> path.toString().endsWith(".json")).toList();
        }
        int read = 0;
        Set<String> problems = new HashSet<>();
        for (Path file : files) {
            JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            ObjMesh.Settings settings = ObjMesh.Settings.of(json);
            if (settings == null) {
                continue;
            }
            ObjMesh mesh = ObjMesh.read(settings, location -> Files.newBufferedReader(
                    ASSETS.resolve(location.getNamespace()).resolve(location.getPath())));
            List<ObjMesh.Quad> quads = mesh.quads(Transformation.IDENTITY);
            assertFalse(quads.isEmpty(), file + " has quads");
            JsonObject textures = json.getAsJsonObject("textures");
            for (ObjMesh.Quad quad : quads) {
                if (!textures.has(quad.texture().substring(1))) {
                    problems.add(file.getFileName() + " " + quad.texture());
                }
            }
            read++;
        }
        assertEquals(183, read, "the mod's OBJ models");
        assertTrue(problems.isEmpty(), "slots without a texture: " + problems);
    }

    /**
     * None of our cuboid models use NeoForge's face data on 26.3, they use {@code shade_direction_override}. The reader
     * still supports it.
     */
    @Test
    void readsFaceData() throws IOException {
        List<String> colored = new ArrayList<>();
        try (Stream<Path> walk = Files.walk(ASSETS.resolve("justbelts/models"))) {
            for (Path file : walk.filter(path -> path.toString().endsWith(".json")).toList()) {
                JsonObject json = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
                List<Map<Direction, FaceData>> elements = FaceData.ofElements(json);
                if (elements != null) {
                    colored.add(file.getFileName().toString());
                    for (Map<Direction, FaceData> faces : elements) {
                        for (FaceData data : faces.values()) {
                            assertTrue(data.equals(FaceData.DEFAULT) || data.color() == 0xFFCCCCCC, file + ": " + data);
                        }
                    }
                }
            }
        }
        assertEquals(0, colored.size(), "models with face data: " + colored);
        FaceData read = FaceData.read(
                JsonParser.parseString("{\"color\": \"FF808080\", \"light_emission\": 7, \"ambient_occlusion\": false}"));
        assertEquals(new FaceData(0xFF808080, 7, false), read);
        assertNotNull(FaceData.read(JsonParser.parseString("{}")));
    }
}
