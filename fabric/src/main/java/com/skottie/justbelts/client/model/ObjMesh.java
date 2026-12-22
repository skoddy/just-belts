package com.skottie.justbelts.client.model;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.joml.Vector4fc;
import org.jspecify.annotations.Nullable;

import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.mojang.math.Transformation;

import net.minecraft.core.Direction;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.Mth;

/**
 * Parses {@code "loader": "neoforge:obj"} models and their MTL files and converts them to quads, matching NeoForge's
 * OBJ loader. Used on Fabric.
 * <p>Supports {@code v}, {@code vt}, {@code vn}, {@code vc} (vertex colors, NeoForge extension), triangles and quads,
 * {@code mtllib} and {@code usemtl}. Groups are ignored, faces without a material are skipped. Material properties
 * used: {@code map_Kd}, {@code Kd}, {@code Ka} (emission, {@code (r + g + b) * 5}) and {@code neoforge_TintIndex}.
 */
public final class ObjMesh {
    public static final String LOADER = "neoforge:obj";
    private static final Vector4fc WHITE = new Vector4f(1, 1, 1, 1);
    /** UVs per corner for faces without {@code vt}. */
    private static final float[][] DEFAULT_UVS = {{0, 0}, {0, 1}, {1, 1}, {1, 0}};

    /** Options from the model JSON, with the same names and defaults as in NeoForge. */
    public record Settings(Identifier model, boolean automaticCulling, boolean shadeQuads, boolean flipV, boolean emissiveAmbient,
            @Nullable String mtlOverride) {
        /** Null if the JSON is not an OBJ model. */
        public static @Nullable Settings of(JsonObject json) {
            if (!LOADER.equals(GsonHelper.getAsString(json, "loader", ""))) {
                return null;
            }
            if (!json.has("model")) {
                throw new JsonParseException("An OBJ model needs a 'model' key naming its .obj file");
            }
            return new Settings(Identifier.parse(GsonHelper.getAsString(json, "model")),
                    GsonHelper.getAsBoolean(json, "automatic_culling", true), GsonHelper.getAsBoolean(json, "shade_quads", true),
                    GsonHelper.getAsBoolean(json, "flip_v", false), GsonHelper.getAsBoolean(json, "emissive_ambient", true),
                    GsonHelper.getAsString(json, "mtl_override", null));
        }
    }

    /** {@code texture} is a texture slot like {@code #name}, {@code tintIndex} is -1 if there is none. */
    public record Material(String texture, Vector4fc diffuse, Vector4fc ambient, int tintIndex) {
    }

    /**
     * A finished quad in block coordinates (0 to 1). {@code colors} is {@code Kd} times the vertex color, UVs are
     * relative to the sprite, {@code cullFace} is null if the quad is never culled.
     */
    public record Quad(String texture, int tintIndex, Vector3f[] positions, Vector3f[] normals, int[] colors, float[] u, float[] v,
            @Nullable Direction cullFace, Direction direction, int lightEmission, boolean shade) {
    }

    @FunctionalInterface
    public interface Opener {
        BufferedReader open(Identifier location) throws IOException;
    }

    /** Indices of position, UV, normal and color per corner, -1 if missing. */
    private record Face(Material material, int[][] corners) {
    }

    private final Settings settings;
    private final List<Vector3f> positions = new ArrayList<>();
    private final List<float[]> texCoords = new ArrayList<>();
    private final List<Vector3f> normals = new ArrayList<>();
    private final List<Vector4f> colors = new ArrayList<>();
    private final List<Face> faces = new ArrayList<>();

    private ObjMesh(Settings settings) {
        this.settings = settings;
    }

    public static ObjMesh read(Settings settings, Opener opener) throws IOException {
        ObjMesh mesh = new ObjMesh(settings);
        Map<String, Material> library = Map.of();
        if (settings.mtlOverride() != null) {
            library = readMaterials(opener, mesh.relative(settings.mtlOverride()));
        }
        Material material = null;
        try (BufferedReader reader = opener.open(settings.model())) {
            String[] line;
            while ((line = tokens(reader)) != null) {
                switch (line[0]) {
                    case "mtllib" -> {
                        if (settings.mtlOverride() == null) {
                            library = readMaterials(opener, mesh.relative(line[1]));
                        }
                    }
                    case "usemtl" -> {
                        String name = String.join(" ", Arrays.copyOfRange(line, 1, line.length));
                        material = library.get(name);
                        if (material == null) {
                            throw new NoSuchElementException("The material was not found in the library: " + name);
                        }
                    }
                    case "v" -> {
                        Vector4f position = vector4(line);
                        mesh.positions.add(new Vector3f(position.x() / position.w(), position.y() / position.w(), position.z() / position.w()));
                    }
                    case "vt" -> mesh.texCoords.add(new float[] {line.length > 1 ? Float.parseFloat(line[1]) : 0,
                            line.length > 2 ? Float.parseFloat(line[2]) : 0});
                    case "vn" -> mesh.normals.add(new Vector3f(line.length > 1 ? Float.parseFloat(line[1]) : 0,
                            line.length > 2 ? Float.parseFloat(line[2]) : 0, line.length > 3 ? Float.parseFloat(line[3]) : 0));
                    case "vc" -> mesh.colors.add(vector4(line));
                    case "f" -> {
                        if (material != null) {
                            mesh.faces.add(new Face(material, mesh.corners(line)));
                        }
                    }
                    default -> {
                        // groups, objects and smoothing are not needed
                    }
                }
            }
        }
        return mesh;
    }

    static Map<String, Material> readMaterials(BufferedReader reader) throws IOException {
        Map<String, Material> materials = new HashMap<>();
        String name = null;
        String texture = null;
        Vector4f diffuse = null;
        Vector4f ambient = null;
        int tintIndex = -1;
        String[] line;
        while ((line = tokens(reader)) != null) {
            if (line[0].equals("newmtl")) {
                if (name != null) {
                    materials.put(name, new Material(texture, diffuse, ambient, tintIndex));
                }
                name = String.join(" ", Arrays.copyOfRange(line, 1, line.length));
                // shows the missing texture
                texture = "#missing";
                diffuse = new Vector4f(WHITE);
                ambient = new Vector4f();
                tintIndex = -1;
                continue;
            }
            if (name == null) {
                continue;
            }
            switch (line[0]) {
                case "map_Kd" -> texture = line[line.length - 1];
                case "Kd" -> diffuse = vector4(line);
                case "Ka" -> ambient = vector4(line);
                case "neoforge_TintIndex", "forge_TintIndex" -> tintIndex = Integer.parseInt(line[1]);
                default -> {
                    // everything else is ignored, same as in NeoForge
                }
            }
        }
        if (name != null) {
            materials.put(name, new Material(texture, diffuse, ambient, tintIndex));
        }
        return materials;
    }

    private static Map<String, Material> readMaterials(Opener opener, Identifier location) throws IOException {
        try (BufferedReader reader = opener.open(location)) {
            return readMaterials(reader);
        }
    }

    /** Full resource location, or a path relative to the OBJ file. */
    private Identifier relative(String library) {
        if (library.contains(":")) {
            return Identifier.parse(library);
        }
        String path = settings.model().getPath();
        return Identifier.fromNamespaceAndPath(settings.model().getNamespace(), path.substring(0, path.lastIndexOf('/') + 1) + library);
    }

    /** Converts the 1-based indices to 0-based. */
    private int[][] corners(String[] line) {
        int[][] corners = new int[line.length - 1][];
        for (int corner = 0; corner < corners.length; corner++) {
            String[] parts = line[corner + 1].split("/");
            int[] sizes = {positions.size(), texCoords.size(), normals.size(), colors.size()};
            int[] indices = {-1, -1, -1, -1};
            for (int part = 0; part < Math.min(parts.length, indices.length); part++) {
                if (!parts[part].isEmpty()) {
                    int index = Integer.parseInt(parts[part]);
                    indices[part] = index < 0 ? sizes[part] + index : index - 1;
                }
            }
            corners[corner] = indices;
        }
        return corners;
    }

    /** {@code transformation} rotates around the block center. */
    public List<Quad> quads(Transformation transformation) {
        boolean turned = !transformation.equals(Transformation.IDENTITY);
        Matrix4f matrix = new Matrix4f().translation(0.5F, 0.5F, 0.5F).mul(transformation.getMatrix()).translate(-0.5F, -0.5F, -0.5F);
        Matrix3f normalMatrix = new Matrix3f(matrix).invert().transpose();
        List<Quad> quads = new ArrayList<>(faces.size());
        for (Face face : faces) {
            quads.add(quad(face, turned ? matrix : null, normalMatrix));
        }
        return quads;
    }

    private Quad quad(Face face, @Nullable Matrix4f matrix, Matrix3f normalMatrix) {
        int[][] corners = face.corners();
        // use the face normal if any corner has none
        boolean faceNormal = Arrays.stream(corners).anyMatch(corner -> corner[2] < 0) || normals.isEmpty();
        Vector3f normal0 = faceNormal ? faceNormal(corners) : null;
        Material material = face.material();
        Vector3f[] quadPositions = new Vector3f[4];
        Vector3f[] quadNormals = new Vector3f[4];
        int[] quadColors = new int[4];
        float[] u = new float[4];
        float[] v = new float[4];
        for (int vertex = 0; vertex < 4; vertex++) {
            int[] corner = corners[Math.min(vertex, corners.length - 1)];
            Vector4f position = new Vector4f(positions.get(corner[0]), 1);
            float[] uv = corner[1] >= 0 && !texCoords.isEmpty() ? texCoords.get(corner[1]) : DEFAULT_UVS[vertex];
            Vector3f normal = new Vector3f(faceNormal ? normal0 : normals.get(corner[2]));
            Vector4fc color = corner[3] >= 0 && !colors.isEmpty() ? colors.get(corner[3]) : WHITE;
            if (matrix != null) {
                matrix.transform(position);
                normalMatrix.transform(normal).normalize();
            }
            Vector4fc diffuse = material.diffuse();
            quadPositions[vertex] = new Vector3f(position.x(), position.y(), position.z());
            quadNormals[vertex] = normal;
            quadColors[vertex] = ARGB.colorFromFloat(color.w() * diffuse.w(), color.x() * diffuse.x(), color.y() * diffuse.y(),
                    color.z() * diffuse.z());
            u[vertex] = uv[0];
            v[vertex] = settings.flipV() ? 1 - uv[1] : uv[1];
        }
        Vector3f first = quadNormals[0];
        Direction direction = Direction.getApproximateNearest(first.x(), first.y(), first.z());
        Direction cull = settings.automaticCulling() ? cullFace(quadPositions, first) : null;
        Vector4fc ambient = material.ambient();
        int lightEmission = settings.emissiveAmbient() ? (int) ((ambient.x() + ambient.y() + ambient.z()) * 15 / 3.0F) : 0;
        // emissive quads are not shaded
        boolean shade = settings.shadeQuads() && lightEmission == 0;
        return new Quad(material.texture(), material.tintIndex(), quadPositions, quadNormals, quadColors, u, v, cull, direction,
                lightEmission, shade);
    }

    private Vector3f faceNormal(int[][] corners) {
        Vector3f a = positions.get(corners[0][0]);
        Vector3f ab = new Vector3f(positions.get(corners[1][0])).sub(a);
        Vector3f ac = new Vector3f(positions.get(corners[2][0])).sub(a);
        return ab.cross(ac).normalize();
    }

    /** Block side the quad lies on, or null if it is inside the block. */
    private static @Nullable Direction cullFace(Vector3f[] positions, Vector3f normal) {
        if (onPlane(positions, 0, 0) && normal.x() < 0) {
            return Direction.WEST;
        }
        if (onPlane(positions, 0, 1) && normal.x() > 0) {
            return Direction.EAST;
        }
        if (onPlane(positions, 2, 0) && normal.z() < 0) {
            return Direction.NORTH;
        }
        if (onPlane(positions, 2, 1) && normal.z() > 0) {
            return Direction.SOUTH;
        }
        if (onPlane(positions, 1, 0) && normal.y() < 0) {
            return Direction.DOWN;
        }
        if (onPlane(positions, 1, 1) && normal.y() > 0) {
            return Direction.UP;
        }
        return null;
    }

    private static boolean onPlane(Vector3f[] positions, int axis, float at) {
        for (Vector3f position : positions) {
            if (!Mth.equal(position.get(axis), at)) {
                return false;
            }
        }
        return true;
    }

    private static Vector4f vector4(String[] line) {
        return new Vector4f(line.length > 1 ? Float.parseFloat(line[1]) : 0, line.length > 2 ? Float.parseFloat(line[2]) : 0,
                line.length > 3 ? Float.parseFloat(line[3]) : 0, line.length > 4 ? Float.parseFloat(line[4]) : line.length > 1 ? 1 : 0);
    }

    /**
     * Next line split at whitespace, null at the end of the file. Skips comments and empty lines and joins lines ending
     * with a backslash.
     */
    static String @Nullable [] tokens(BufferedReader reader) throws IOException {
        String line;
        while ((line = reader.readLine()) != null) {
            if (line.startsWith("#")) {
                continue;
            }
            List<String> tokens = new ArrayList<>();
            boolean goesOn;
            do {
                goesOn = line.endsWith("\\");
                for (String token : (goesOn ? line.substring(0, line.length() - 1) : line).split("[\t ]+")) {
                    if (!token.isEmpty()) {
                        tokens.add(token);
                    }
                }
                if (goesOn) {
                    line = reader.readLine();
                    if (line == null || line.isEmpty() || line.startsWith("#")) {
                        break;
                    }
                }
            } while (goesOn);
            if (!tokens.isEmpty()) {
                return tokens.toArray(String[]::new);
            }
        }
        return null;
    }
}
