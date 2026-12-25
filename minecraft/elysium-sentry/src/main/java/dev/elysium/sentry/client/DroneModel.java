package dev.elysium.sentry.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * Built from drone_model.json (tools/gen_model.py). Names drive behaviour: "gun_r" and "gun_l" swivel on their
 * own toward the target, "eye" tips up and down, and parts marked optional are on or off per drone.
 */
public class DroneModel extends EntityModel<DroneState> {
    private record Piece(String name, ModelPart part, boolean optional) {}

    private final List<Piece> pieces = new ArrayList<>();

    private DroneModel(ModelPart root, JsonArray parts) {
        super(root);
        for (JsonElement e : parts) {
            JsonObject p = e.getAsJsonObject();
            String name = p.get("name").getAsString();
            pieces.add(new Piece(name, root.getChild(name), p.get("optional").getAsBoolean()));
        }
    }

    static DroneModel load() {
        try (InputStream in = DroneModel.class.getResourceAsStream("/assets/elysium_sentry/drone_model.json");
             Reader r = new InputStreamReader(in, StandardCharsets.UTF_8)) {
            JsonObject m = JsonParser.parseReader(r).getAsJsonObject();
            MeshDefinition mesh = new MeshDefinition();
            for (JsonElement e : m.getAsJsonArray("parts")) {
                JsonObject p = e.getAsJsonObject();
                CubeListBuilder cubes = CubeListBuilder.create();
                for (JsonElement b : p.getAsJsonArray("boxes")) {
                    float[] f = new float[8];
                    for (int i = 0; i < 8; i++) f[i] = b.getAsJsonArray().get(i).getAsFloat();
                    cubes.texOffs((int) f[6], (int) f[7]).addBox(f[0], f[1], f[2], f[3], f[4], f[5]);
                }
                JsonArray at = p.getAsJsonArray("pivot");
                mesh.getRoot().addOrReplaceChild(p.get("name").getAsString(), cubes,
                        PartPose.offset(at.get(0).getAsFloat(), at.get(1).getAsFloat(), at.get(2).getAsFloat()));
            }
            LayerDefinition layer = LayerDefinition.create(mesh, m.get("textureWidth").getAsInt(), m.get("textureHeight").getAsInt());
            return new DroneModel(layer.bakeRoot(), m.getAsJsonArray("parts"));
        } catch (IOException e) {
            throw new UncheckedIOException("drone_model.json", e);
        }
    }

    @Override
    public void setupAnim(DroneState s) {
        super.setupAnim(s);
        Random r = new Random(s.look);
        float pitch = s.xRot * ((float) Math.PI / 180);
        for (Piece p : pieces) {
            p.part().visible = !p.optional() || r.nextFloat() < 0.5f;
            int gun = p.name().equals("gun_r") ? 0 : p.name().equals("gun_l") ? 1 : -1;
            if (gun >= 0) {
                p.part().xRot = s.gunPitch[gun];
                p.part().yRot = s.gunYaw[gun];
                // a shudder while the warning sounds
                if (s.charging) p.part().xRot += 0.04f * (float) Math.sin(s.ageInTicks * 3 + gun);
            }
            if (p.name().equals("eye")) {                 // by night it shows exactly where the lamp points
                p.part().xRot = s.light == null ? pitch * 0.4f : s.eyeTilt * ((float) Math.PI / 180);
                p.part().yRot = s.light == null ? 0 : s.eyeTurn * ((float) Math.PI / 180);
            }
        }
    }
}
