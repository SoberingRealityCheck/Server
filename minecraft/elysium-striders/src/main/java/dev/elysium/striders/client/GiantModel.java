package dev.elysium.striders.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;
import org.joml.Matrix3f;
import org.joml.Vector3f;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The shape from geo/strider.json (see tools/make.py). Each leg is bent to where its foot is; the rest sways. */
final class GiantModel extends EntityModel<GiantState> {
    private static final float GROUND = 24.016f, THIGH = 48, SHIN = 58, ANKLE = 2;
    /** From the top of the saddle down to the middle of the body, and from there to a hip. */
    private static final float MIDDLE = 16.8f, HIP_X = 11, HIP_Y = 2, HIP_FRONT = -23, HIP_BACK = 24;
    private static final String[] LEGS = {"fl", "fr", "bl", "br"};

    private final Map<String, ModelPart> parts = new HashMap<>();
    private final Map<String, List<ModelPart>> chains = new HashMap<>();
    private final Matrix3f turn = new Matrix3f();

    GiantModel() { this(read()); }

    private GiantModel(JsonObject all) {
        super(bake(all));
        name(root, List.of(root), all.getAsJsonArray("parts"));
    }

    private ModelPart p(String name) { return parts.get(name); }

    @Override
    public void setupAnim(GiantState s) {
        super.setupAnim(s);
        float age = s.ageInTicks + (s.seed & 1023), shiver = s.cold ? Mth.sin(age * 1.9f) * 0.012f : 0;
        ModelPart body = p("body");
        // Dying, it folds its legs and lies down.
        float down = s.deathTime > 0 ? Mth.clamp(s.deathTime / 16, 0, 1) : 0;
        down = down * down * (3 - 2 * down);
        float middle = Mth.lerp(down, s.height * 16 - MIDDLE, 12) + s.lift * 16;
        body.y = GROUND - middle;
        body.zRot = s.roll + shiver;
        body.xRot = s.pitch;

        for (int i = 0; i < 4; i++) leg(i, body, s);

        float walk = Math.min(1, s.walk), slow = Mth.sin(age * 0.031f), slower = Mth.sin(age * 0.019f + 1);
        ModelPart neck = p("neck"), head = p("head"), jaw = p("jaw");
        neck.xRot += slow * 0.05f + s.xRot * Mth.DEG_TO_RAD * 0.35f - s.pitch;
        neck.yRot += s.yRot * Mth.DEG_TO_RAD * 0.35f + slower * 0.05f;
        head.xRot += s.xRot * Mth.DEG_TO_RAD * 0.4f + slower * 0.04f + down * 0.2f;
        head.yRot += s.yRot * Mth.DEG_TO_RAD * 0.45f;
        head.zRot += slower * 0.03f - s.roll;
        jaw.xRot += 0.03f + 0.03f * Mth.sin(age * 0.045f);
        scale(head, s.isBaby ? 1.45f : 1.12f);
        boolean hot = s.heat > 0.5f;
        float horn = s.isBaby ? 0.4f : 0.88f + ((s.seed >> 8) & 7) * 0.035f, curl = (((s.seed >> 11) & 3) - 1.5f) * 0.05f;
        for (int k = 0; k < 2; k++) {
            String side = k == 0 ? "l" : "r";
            scale(p("horn0" + side), horn);
            for (int i = 1; i < 7; i++) p("horn" + i + side).xRot += curl;
            scale(p("antler" + side), s.isBaby ? 0.3f : 0.85f + ((s.seed >> 13 + 2 * k) & 3) * 0.06f);
            p("antler" + side).zRot += (((s.seed >> 17 + 2 * k) & 3) - 1.5f) * 0.07f;
            p("antler" + side).xRot += (((s.seed >> 21) & 3) - 1.5f) * 0.08f;
            p("brow" + side).visible = !s.isBaby;
            for (int i = 0; i < 6; i++) {
                ModelPart eye = p("eye" + i + side);
                // Molten, every eye blinks out of step with the others; calm, they close together, slowly.
                float at = hot ? (age * 1.7f + i * 53 + k * 31) % (70 + i * 17) : (age + k) % 190, shut = hot ? 5 : 12;
                eye.yScale = s.deathTime > 0 ? Math.max(0.1f, 1 - down) : at < shut ? Math.max(0.1f, Math.abs(at / shut * 2 - 1)) : s.cold ? 0.55f : 1;
            }
            // The chains hang straight down whatever the body does, and swing after it.
            p("ladder0" + side).zRot += (k == 0 ? 0.06f : -0.06f) - body.zRot;
            for (int i = 0; i < 5; i++) {
                p("ladder" + i + side).zRot += Mth.sin(age * 0.09f - i * 0.5f + k) * (0.006f + 0.02f * walk);
                p("ladder" + i + side).xRot += Mth.sin(age * 0.11f - i * 0.6f + k) * (0.006f + 0.035f * walk) - (i == 0 ? body.xRot : 0);
            }
        }
        for (int i = 0; i < 3; i++) p("tail" + (i + 1)).yRot += Mth.sin(age * 0.04f - i * 0.7f) * (0.10f + 0.05f * i);
        p("tail1").xRot += slow * 0.05f;
        for (int i = 0; i < 6; i++) hang("lock" + i, age, i, walk, body.zRot);
        for (int i = 0; i < 3; i++) hang("beard" + i, age, i + 9, i == 2 ? walk : 0, 0);
        for (int i = 0; i < 7; i++) {
            // A plate lifts a little as it breathes, more as it boils.
            p("plate" + i).xRot += Mth.sin(age * (hot ? 0.13f : 0.045f) - i * (hot ? 1.7f : 0.5f)) * (hot ? 0.022f : 0.008f);
            for (int k = 0; k < 2; k++) {
                ModelPart c = p("crest" + i + (k == 0 ? "l" : "r"));
                c.visible = !(s.saddled && (i == 3 || i == 4));
                if (hot) { c.yScale = 1.15f + 0.25f * Mth.sin(age * 0.45f + i * 2.1f + k * 1.3f) + 0.12f * Mth.sin(age * 0.83f + i); c.xRot += 0.15f * Mth.sin(age * 0.31f + i + k); }
                else c.xRot += Mth.sin(age * 0.06f + i * 0.6f) * 0.04f;
            }
        }
        for (int i = 0; i < 16; i++) {
            // Each bubble swells, strains and bursts in its own time.
            ModelPart bubble = p("bubble" + i);
            float at = (age / (38 + (i * 13 + s.seed & 31)) + i * 0.37f) % 1, size = at < 0.9f ? Mth.sqrt(at / 0.9f) * (1 + (at > 0.7f ? 0.06f * Mth.sin(age * 1.5f) : 0)) : 0;
            bubble.visible = s.heat > 0.02f && size > 0.05f && (s.seed >> i & 3) != 0;
            scale(bubble, size * s.heat * 1.15f);
        }
        p("charm").visible = s.charmed;
        p("saddle").visible = s.saddled && !s.isBaby;
    }

    private static void scale(ModelPart p, float by) { p.xScale = p.yScale = p.zScale = by; }

    /** Where a part sits once the model is posed, in blocks, in the space the model is drawn in. */
    Vector3f at(String name) {
        PoseStack pose = new PoseStack();
        for (ModelPart p : chains.get(name)) p.translateAndRotate(pose);
        return pose.last().pose().getTranslation(new Vector3f());
    }

    private void hang(String name, float age, int i, float walk, float roll) {
        ModelPart d = p(name);
        d.xRot += Mth.sin(age * 0.07f + i * 1.3f) * (0.06f + 0.05f * walk) + 0.15f * walk;
        d.zRot += Mth.cos(age * 0.055f + i) * 0.06f - roll * 1.5f;
    }

    private void leg(int i, ModelPart body, GiantState s) {
        float side = i % 2 == 0 ? 1 : -1, end = i < 2 ? -1 : 1;
        turn.rotationZYX(body.zRot, body.yRot, body.xRot);
        Vector3f hip = turn.transform(new Vector3f(side * HIP_X, HIP_Y, i < 2 ? HIP_FRONT : HIP_BACK)).add(body.x, body.y, body.z);
        Vector3f foot = new Vector3f(s.soles[i][0], GROUND - s.soles[i][1] - ANKLE, s.soles[i][2]);
        Vector3f way = new Vector3f(foot).sub(hip);
        float far = way.length(), most = (THIGH + SHIN) * 0.995f;
        if (far > most) {      // out of reach: it comes along
            way.mul(most / far);
            far = most;
            foot.set(hip).add(way);
        }
        far = Math.max(far, 12);
        way.normalize();
        // The knee stands outward and a little to its own end, higher the more the leg is folded.
        Vector3f pole = new Vector3f(side * 0.28f, -0.2f, end);
        pole.sub(new Vector3f(way).mul(pole.dot(way))).normalize();
        float along = (THIGH * THIGH - SHIN * SHIN + far * far) / (2 * far);
        along = Mth.clamp(along, -THIGH * 0.99f, THIGH * 0.99f);
        float off = (float) Math.sqrt(THIGH * THIGH - along * along);
        Vector3f knee = new Vector3f(hip).add(new Vector3f(way).mul(along)).add(new Vector3f(pole).mul(off));
        bone(p("thigh_" + LEGS[i]), hip, knee, pole);
        bone(p("shin_" + LEGS[i]), knee, foot, pole);
        ModelPart f = p("foot_" + LEGS[i]);
        f.setPos(foot.x, foot.y, foot.z);
        // In the air the toes hang.
        float air = s.steps[i] < 1 ? Mth.sin(Mth.PI * s.steps[i]) : 0;
        f.setRotation(air * 0.7f, i < 2 ? -side * 0.15f : -side * 0.3f, 0);
    }

    /** Sets a part at a, its y running to b, its back to the pole. */
    private void bone(ModelPart part, Vector3f a, Vector3f b, Vector3f pole) {
        Vector3f y = new Vector3f(b).sub(a).normalize();
        Vector3f z = new Vector3f(pole).sub(new Vector3f(y).mul(pole.dot(y))).normalize().negate();
        Vector3f x = new Vector3f(y).cross(z);
        part.setPos(a.x, a.y, a.z);
        // A part turns by z, then y, then x: read those back from the three axes.
        part.yRot = (float) Math.asin(Mth.clamp(-x.z, -1, 1));
        part.xRot = (float) Math.atan2(y.z, z.z);
        part.zRot = (float) Math.atan2(x.y, x.x);
    }

    private static JsonObject read() {
        try (var in = new InputStreamReader(GiantModel.class.getResourceAsStream("/assets/elysium_striders/geo/strider.json"), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(in).getAsJsonObject();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static ModelPart bake(JsonObject all) {
        MeshDefinition mesh = new MeshDefinition();
        build(mesh.getRoot(), all.getAsJsonArray("parts"));
        JsonArray size = all.getAsJsonArray("size");
        return LayerDefinition.create(mesh, size.get(0).getAsInt(), size.get(1).getAsInt()).bakeRoot();
    }

    private void name(ModelPart of, List<ModelPart> above, JsonArray list) {
        for (JsonElement e : list) {
            JsonObject p = e.getAsJsonObject();
            ModelPart part = of.getChild(p.get("name").getAsString());
            parts.put(p.get("name").getAsString(), part);
            List<ModelPart> chain = new ArrayList<>(above);
            chain.add(part);
            chains.put(p.get("name").getAsString(), chain);
            name(part, chain, p.getAsJsonArray("parts"));
        }
    }

    /** A box is u, v, corner, size, how much larger it is drawn than its place on the sheet, and 1 for a mirrored one. */
    private static void build(PartDefinition into, JsonArray list) {
        for (JsonElement e : list) {
            JsonObject p = e.getAsJsonObject();
            CubeListBuilder cubes = CubeListBuilder.create();
            for (JsonElement b : p.getAsJsonArray("boxes")) {
                float[] f = numbers(b.getAsJsonArray());
                cubes.mirror(f[9] == 1).texOffs((int) f[0], (int) f[1]).addBox(f[2], f[3], f[4], f[5], f[6], f[7], new CubeDeformation(f[8]));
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
