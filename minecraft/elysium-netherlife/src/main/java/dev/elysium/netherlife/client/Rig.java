package dev.elysium.netherlife.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.*;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/** A model from geo/(name).json and a {@link Poses} that moves it. The verbs are those the models were animated with. */
final class Rig extends EntityModel<Rig.State> {
    /** a, b, c: how far into its poses a creature is; what each means is the pose's own business. */
    static final class State extends LivingEntityRenderState {
        float a, b, c, d;
        /** How much it stirs, asleep: 1 to 0. */
        float e;
        /** Which of its skins it wears. */
        int kind;
        boolean ground, ridden;
        /** A serpent's back, joint by joint, as seen from its head. */
        net.minecraft.world.phys.Vec3[] spine;
    }

    interface Pose { void set(Rig rig, State s); }

    private final Map<String, ModelPart> parts = new HashMap<>();
    private final Pose pose;

    Rig(String name, Pose pose) { this(read(name), pose); }

    private Rig(JsonObject all, Pose pose) {
        super(bake(all));
        this.pose = pose;
        name(root, all.getAsJsonArray("parts"));
    }

    @Override public void setupAnim(State s) { super.setupAnim(s); pose.set(this, s); }

    ModelPart part(String name) { return parts.get(name); }

    /** Turns the head the way it looks; share: how much of it, and sign where the model hangs the other way. */
    Rig look(String name, State s, float share) { ModelPart p = part(name); p.yRot += s.yRot * share * Mth.DEG_TO_RAD; p.xRot += s.xRot * share * Mth.DEG_TO_RAD; return this; }

    Rig turn(String name, float k, double x, double y, double z) {
        ModelPart p = part(name);
        p.xRot += (float) Math.toRadians(x) * k; p.yRot += (float) Math.toRadians(y) * k; p.zRot += (float) Math.toRadians(z) * k;
        return this;
    }

    Rig shift(String name, float k, float x, float y, float z) {
        ModelPart p = part(name);
        p.x += x * k; p.y += y * k; p.z += z * k;
        return this;
    }

    private static float wave(float at, float speed, float degree, boolean flip, float offset, float lean, float much) {
        float r = Mth.cos(at * speed + offset) * degree * much + lean * much;
        return flip ? -r : r;
    }

    Rig walk(String n, float speed, float degree, boolean flip, float offset, float lean, float at, float much) { part(n).xRot += wave(at, speed, degree, flip, offset, lean, much); return this; }
    Rig swing(String n, float speed, float degree, boolean flip, float offset, float lean, float at, float much) { part(n).yRot += wave(at, speed, degree, flip, offset, lean, much); return this; }
    Rig flap(String n, float speed, float degree, boolean flip, float offset, float lean, float at, float much) { part(n).zRot += wave(at, speed, degree, flip, offset, lean, much); return this; }
    Rig bob(String n, float speed, float degree, float at, float much) { part(n).y += Mth.sin(at * speed) * much * degree - much * degree; return this; }
    void size(String n, float x, float y, float z) { ModelPart p = part(n); p.xScale = x; p.yScale = y; p.zScale = z; }

    private static JsonObject read(String name) {
        try (var in = new InputStreamReader(Rig.class.getResourceAsStream("/assets/elysium_netherlife/geo/" + name + ".json"), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(in).getAsJsonObject();
        } catch (IOException e) {
            throw new UncheckedIOException(name, e);
        }
    }

    private static ModelPart bake(JsonObject all) {
        MeshDefinition mesh = new MeshDefinition();
        build(mesh.getRoot(), all.getAsJsonArray("parts"));
        JsonArray size = all.getAsJsonArray("size");
        return LayerDefinition.create(mesh, size.get(0).getAsInt(), size.get(1).getAsInt()).bakeRoot();
    }

    private void name(ModelPart of, JsonArray list) {
        for (JsonElement e : list) {
            JsonObject p = e.getAsJsonObject();
            ModelPart part = of.getChild(p.get("name").getAsString());
            parts.put(p.get("name").getAsString(), part);
            name(part, p.getAsJsonArray("parts"));
        }
    }

    /** A box is u, v, corner, size, how far each way it is drawn larger than its place on the sheet, and 1 for a mirrored one. */
    private static void build(PartDefinition into, JsonArray list) {
        for (JsonElement e : list) {
            JsonObject p = e.getAsJsonObject();
            CubeListBuilder cubes = CubeListBuilder.create();
            for (JsonElement b : p.getAsJsonArray("boxes")) {
                float[] f = numbers(b.getAsJsonArray());
                cubes.mirror(f[11] == 1).texOffs((int) f[0], (int) f[1]).addBox(f[2], f[3], f[4], f[5], f[6], f[7], new CubeDeformation(f[8], f[9], f[10]));
            }
            float[] at = numbers(p.getAsJsonArray("at")), turn = numbers(p.getAsJsonArray("turn"));
            build(into.addOrReplaceChild(p.get("name").getAsString(), cubes, PartPose.offsetAndRotation(at[0], at[1], at[2], turn[0], turn[1], turn[2])), p.getAsJsonArray("parts"));
        }
    }

    private static float[] numbers(JsonArray a) {
        float[] out = new float[a.size()];
        for (int i = 0; i < out.length; i++) out[i] = a.get(i).getAsFloat();
        return out;
    }
}
