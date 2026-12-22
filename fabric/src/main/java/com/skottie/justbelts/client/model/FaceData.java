package com.skottie.justbelts.client.model;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.jspecify.annotations.Nullable;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;

import net.minecraft.core.Direction;
import net.minecraft.util.GsonHelper;

/**
 * The {@code "neoforge_data"} of a model element or face: vertex color (ARGB), light emission and ambient occlusion.
 * NeoForge handles it natively ({@code ExtraFaceData}), on Fabric it is applied when baking.
 */
public record FaceData(int color, int lightEmission, boolean ambientOcclusion) {
    public static final FaceData DEFAULT = new FaceData(0xFFFFFFFF, 0, true);
    private static final String KEY = "neoforge_data";

    /** Face data per element, null if the model has none. */
    public static @Nullable List<Map<Direction, FaceData>> ofElements(JsonObject model) {
        if (!model.has("elements")) {
            return null;
        }
        List<Map<Direction, FaceData>> elements = new ArrayList<>();
        boolean any = false;
        for (JsonElement entry : GsonHelper.getAsJsonArray(model, "elements")) {
            JsonObject element = entry.getAsJsonObject();
            FaceData whole = element.has(KEY) ? read(element.get(KEY)) : DEFAULT;
            any |= element.has(KEY);
            Map<Direction, FaceData> faces = new EnumMap<>(Direction.class);
            JsonObject faceObjects = GsonHelper.getAsJsonObject(element, "faces", new JsonObject());
            for (Map.Entry<String, JsonElement> face : faceObjects.entrySet()) {
                Direction direction = Direction.byName(face.getKey());
                JsonObject faceObject = face.getValue().getAsJsonObject();
                if (direction != null) {
                    faces.put(direction, faceObject.has(KEY) ? read(faceObject.get(KEY)) : whole);
                    any |= faceObject.has(KEY);
                }
            }
            elements.add(faces);
        }
        return any ? elements : null;
    }

    /**
     * Format: {@code {"color": "AARRGGBB" or int, "light_emission": 0..15, "ambient_occlusion": bool}}. All optional.
     */
    static FaceData read(JsonElement json) {
        JsonObject object = json.getAsJsonObject();
        int color = DEFAULT.color();
        if (object.has("color")) {
            JsonElement value = object.get("color");
            color = value.getAsJsonPrimitive().isNumber() ? value.getAsInt() : (int) Long.parseLong(value.getAsString(), 16);
        }
        int lightEmission = GsonHelper.getAsInt(object, "light_emission", 0);
        if (lightEmission < 0 || lightEmission > 15) {
            throw new JsonParseException("light_emission must be 0 to 15: " + lightEmission);
        }
        return new FaceData(color, lightEmission, GsonHelper.getAsBoolean(object, "ambient_occlusion", true));
    }
}
