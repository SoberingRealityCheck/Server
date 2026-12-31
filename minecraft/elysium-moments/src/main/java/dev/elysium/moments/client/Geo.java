package dev.elysium.moments.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** A model from geo/(name).json (tools/models.py), with its parts by name. Elysium Mounts reads its own with it too. */
public final class Geo {
    public final ModelPart root;
    private final Map<String, ModelPart> parts = new HashMap<>();

    public Geo(String name) { this("elysium_moments", name); }

    public Geo(String mod, String name) {
        try (var in = new InputStreamReader(Geo.class.getResourceAsStream("/assets/" + mod + "/geo/" + name + ".json"), StandardCharsets.UTF_8)) {
            JsonObject all = JsonParser.parseReader(in).getAsJsonObject();
            MeshDefinition mesh = new MeshDefinition();
            int size = all.get("size").getAsInt();
            build(mesh.getRoot(), all.getAsJsonArray("parts"));
            root = LayerDefinition.create(mesh, size, size).bakeRoot();
            name(root, all.getAsJsonArray("parts"));
        } catch (IOException e) {
            throw new UncheckedIOException(name, e);
        }
    }

    public ModelPart part(String name) {
        ModelPart p = parts.get(name);
        if (p == null) throw new IllegalArgumentException("no part " + name);
        return p;
    }

    private void name(ModelPart of, JsonArray list) {
        for (JsonElement e : list) {
            JsonObject p = e.getAsJsonObject();
            ModelPart part = of.getChild(p.get("name").getAsString());
            parts.put(p.get("name").getAsString(), part);
            if (p.has("parts")) name(part, p.getAsJsonArray("parts"));
        }
    }

    private static void build(PartDefinition into, JsonArray list) {
        for (JsonElement e : list) {
            JsonObject p = e.getAsJsonObject();
            CubeListBuilder cubes = CubeListBuilder.create();
            for (JsonElement b : p.getAsJsonArray("boxes")) {
                float[] f = numbers(b.getAsJsonArray());
                // The sheet is laid out in whole pixels, so a box of 2.6 is one of 3 drawn in by 0.2 on each side.
                float w = (float) Math.ceil(f[5] - 1e-4), h = (float) Math.ceil(f[6] - 1e-4), d = (float) Math.ceil(f[7] - 1e-4);
                float gx = (f[5] - w) / 2, gy = (f[6] - h) / 2, gz = (f[7] - d) / 2;
                cubes.texOffs((int) f[0], (int) f[1]).addBox(f[2] + gx, f[3] + gy, f[4] + gz, w, h, d, new CubeDeformation(gx, gy, gz));
            }
            float[] at = numbers(p.getAsJsonArray("at")), turn = numbers(p.getAsJsonArray("turn"));
            PartDefinition made = into.addOrReplaceChild(p.get("name").getAsString(), cubes,
                    PartPose.offsetAndRotation(at[0], at[1], at[2], turn[0], turn[1], turn[2]));
            if (p.has("parts")) build(made, p.getAsJsonArray("parts"));
        }
    }

    private static float[] numbers(JsonArray a) {
        float[] out = new float[a.size()];
        for (int i = 0; i < out.length; i++) out[i] = a.get(i).getAsFloat();
        return out;
    }
}
