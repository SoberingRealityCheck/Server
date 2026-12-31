package dev.elysium.north.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.elysium.north.Grazer;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.util.Mth;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** A model from geo/(name).json, and how it moves: four stiff legs, a head that turns, grazes and nods as it walks. */
final class Shape extends EntityModel<Shape.State> {
    static final class State extends LivingEntityRenderState {
        boolean antlers, small;
        float build, graze;
        net.minecraft.resources.Identifier coat;
    }

    private final Map<String, ModelPart> parts = new HashMap<>();
    private final ModelPart head;
    private final ModelPart[] legs;
    private final List<ModelPart> antlers = new ArrayList<>();
    private final float reach;

    /** reach: how far the head turns down to graze, in radians. */
    Shape(String name, float reach) { this(read(name), reach); }

    private Shape(JsonObject all, float reach) {
        super(bake(all));
        this.reach = reach;
        name(root, all.getAsJsonArray("parts"));
        head = parts.get("head");
        legs = new ModelPart[]{parts.get("leg_fl"), parts.get("leg_fr"), parts.get("leg_bl"), parts.get("leg_br")};
        for (String s : new String[]{"antlers", "left_antler", "right_antler"}) if (parts.containsKey(s)) antlers.add(parts.get(s));
    }

    @Override
    public void setupAnim(State s) {
        super.setupAnim(s);
        for (ModelPart a : antlers) a.visible = s.antlers;
        if (s.small) for (ModelPart a : antlers) {      // a cow caribou's, drawn in towards the crown of the head
            a.xScale = a.yScale = a.zScale = 0.62f;
            a.y -= 12.6f * 0.38f;
            a.z -= 2 * 0.38f;
        }
        float swing = Math.min(1, s.walkAnimationSpeed) * 0.75f, at = s.walkAnimationPos * 0.55f;
        for (int i = 0; i < 4; i++) legs[i].xRot += Mth.cos(at + (i == 0 || i == 3 ? 0 : Mth.PI)) * swing;
        head.xRot += Mth.lerp(s.graze, s.xRot * Mth.DEG_TO_RAD * 0.6f + Mth.cos(at * 2) * 0.05f * swing, reach + Mth.sin(s.ageInTicks * 0.23f) * 0.05f);
        head.yRot += Mth.clamp(s.yRot, -50, 50) * Mth.DEG_TO_RAD * 0.8f * (1 - s.graze);
    }

    private static JsonObject read(String name) {
        try (var in = new InputStreamReader(Shape.class.getResourceAsStream("/assets/elysium_north/geo/" + name + ".json"), StandardCharsets.UTF_8)) {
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
            if (p.has("parts")) name(part, p.getAsJsonArray("parts"));
        }
    }

    /** A box is u, v, corner, size, how far each way it is drawn larger than its place on the sheet, and 1 for a mirrored one. */
    private static void build(PartDefinition into, JsonArray list) {
        for (JsonElement e : list) {
            JsonObject p = e.getAsJsonObject();
            CubeListBuilder cubes = CubeListBuilder.create();
            for (JsonElement b : p.getAsJsonArray("boxes")) {
                float[] f = numbers(b.getAsJsonArray());
                cubes.mirror(f.length > 11 && f[11] == 1).texOffs((int) f[0], (int) f[1]).addBox(f[2], f[3], f[4], f[5], f[6], f[7], new CubeDeformation(f[8], f[9], f[10]));
            }
            float[] at = numbers(p.getAsJsonArray("at")), turn = numbers(p.getAsJsonArray("turn"));
            PartDefinition made = into.addOrReplaceChild(p.get("name").getAsString(), cubes, PartPose.offsetAndRotation(at[0], at[1], at[2], turn[0], turn[1], turn[2]));
            if (p.has("parts")) build(made, p.getAsJsonArray("parts"));
        }
    }

    private static float[] numbers(JsonArray a) {
        float[] out = new float[a.size()];
        for (int i = 0; i < out.length; i++) out[i] = a.get(i).getAsFloat();
        return out;
    }
}
