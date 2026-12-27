package dev.elysium.forage.client;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;
import net.minecraft.util.Mth;

import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;

/**
 * A raven from raven.json (tools/raven.py). It has two pairs of wings and shows one: folded along its flanks on the ground,
 * spread with loose fingers at the tips in the air. In flight the neck draws in, the tail opens and the feet tuck up.
 */
final class RavenModel extends EntityModel<RavenRenderer.State> {
    private static final JsonObject SHAPE = read();
    /** The middle of the body, which it turns about in the air. */
    private static final float MIDDLE = -10;

    final float scale = SHAPE.get("scale").getAsFloat();
    private final Map<String, ModelPart> parts = new HashMap<>();
    private final ModelPart bird, body, neck, head, jaw, tail;

    RavenModel() {
        super(bake());
        for (String name : SHAPE.getAsJsonObject("parts").keySet()) parts.put(name, find(name));
        bird = parts.get("bird");
        body = parts.get("body");
        neck = parts.get("neck");
        head = parts.get("head");
        jaw = parts.get("jaw");
        tail = parts.get("tail");
    }

    private static JsonObject read() {
        try (var in = new InputStreamReader(RavenModel.class.getResourceAsStream("/elysium_forage/raven.json"), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(in).getAsJsonObject();
        } catch (Exception e) {
            throw new IllegalStateException("elysium_forage: cannot read raven.json", e);
        }
    }

    private static float at(JsonObject o, String list, int i) { return o.getAsJsonArray(list).get(i).getAsFloat(); }

    private static ModelPart bake() {
        MeshDefinition mesh = new MeshDefinition();
        Map<String, PartDefinition> made = new HashMap<>();
        for (var e : SHAPE.getAsJsonObject("parts").entrySet()) {
            JsonObject p = e.getValue().getAsJsonObject();
            boolean first = p.get("parent").isJsonNull();
            CubeListBuilder boxes = CubeListBuilder.create();
            for (JsonElement el : p.getAsJsonArray("boxes")) {
                JsonObject b = el.getAsJsonObject();
                boxes.texOffs((int) at(b, "uv", 0), (int) at(b, "uv", 1)).mirror(b.get("mirror").getAsBoolean())
                        .addBox(at(b, "from", 0), at(b, "from", 1), at(b, "from", 2), at(b, "size", 0), at(b, "size", 1), at(b, "size", 2));
            }
            made.put(e.getKey(), (first ? mesh.getRoot() : made.get(p.get("parent").getAsString())).addOrReplaceChild(e.getKey(), boxes,
                    PartPose.offsetAndRotation(at(p, "at", 0), at(p, "at", 1) + (first ? 24 : 0), at(p, "at", 2), at(p, "turn", 0), at(p, "turn", 1), at(p, "turn", 2))));
        }
        JsonArray size = SHAPE.getAsJsonArray("texture");
        return LayerDefinition.create(mesh, size.get(0).getAsInt(), size.get(1).getAsInt()).bakeRoot();
    }

    private ModelPart find(String name) {
        JsonElement parent = SHAPE.getAsJsonObject("parts").getAsJsonObject(name).get("parent");
        return (parent.isJsonNull() ? root() : parts.get(parent.getAsString())).getChild(name);
    }

    /** To the tip of the bill. */
    void toBill(PoseStack pose) {
        bird.translateAndRotate(pose);
        head.translateAndRotate(pose);
        pose.translate(0, -0.6f / 16, -7.4f / 16);
    }

    @Override
    public void setupAnim(RavenRenderer.State s) {
        super.setupAnim(s);
        for (String side : new String[]{"left_", "right_"}) {
            parts.get(side + "folded").visible = !s.flying;
            parts.get(side + "arm").visible = s.flying;
        }
        if (!s.heldItem.isEmpty()) jaw.xRot = 0.16f;
        float yaw = Mth.clamp(s.yRot, -65, 65) * Mth.DEG_TO_RAD, pitch = Mth.clamp(s.xRot, -30, 35) * Mth.DEG_TO_RAD;
        if (s.flying) fly(s, yaw, pitch); else stand(s, yaw, pitch);
    }

    private void stand(RavenRenderer.State s, float yaw, float pitch) {
        float age = s.ageInTicks + s.own * 400;
        head.yRot = yaw;
        head.xRot = pitch * 0.7f;
        head.zRot = tilt(age) * (1 - s.peck);                      // it looks at things with its head on one side
        body.xRot += 0.012f * Mth.sin(age * 0.09f);
        tail.xRot += 0.03f * Mth.sin(age * 0.05f);
        float step = Math.min(1, s.walkAnimationSpeed * 1.6f), stride = s.walkAnimationPos * 1.6f;
        parts.get("left_leg").xRot = Mth.cos(stride) * step * 0.75f;
        parts.get("right_leg").xRot = -Mth.cos(stride) * step * 0.75f;
        bird.zRot = Mth.sin(stride) * step * 0.09f;                // the swagger
        head.z -= Math.abs(Mth.sin(stride)) * step * 0.9f;
        // Down to the ground: the whole bird tips over its feet.
        body.xRot += s.peck * 0.62f;
        neck.xRot += s.peck * 1.1f;
        neck.y += s.peck * 4;
        neck.z -= s.peck * 1.5f;
        head.xRot += s.peck * 0.85f;
        head.y += s.peck * 6.5f;
        head.z -= s.peck * 3;
    }

    /** Every couple of seconds another angle, reached in a quick jerk. */
    private static float tilt(float age) {
        float beat = age / 46;
        int n = Mth.floor(beat);
        return Mth.lerp(Mth.clamp((beat - n) * 9, 0, 1), angle(n - 1), angle(n));
    }

    private static float angle(int n) {
        int h = Mth.murmurHash3Mixer(n) & 7;
        return h == 0 ? 0.45f : h == 1 ? -0.45f : h == 2 ? 0.2f : h == 3 ? -0.2f : 0;
    }

    private void fly(RavenRenderer.State s, float yaw, float pitch) {
        float beat = (s.ageInTicks * 0.15f + s.own) * Mth.TWO_PI, flap = 1 - s.glide;
        float up = Mth.sin(beat), rising = Math.max(0, Mth.cos(beat)) * flap;
        // A soaring raven holds its wings flat or a little raised, and trims them all the time.
        float lift = 0.1f + 0.62f * up * flap + 0.03f * Mth.sin(s.ageInTicks * 0.11f + s.own * 9) * s.glide;
        float lag = -0.08f * s.glide + 0.45f * Mth.sin(beat - 1.1f) * flap;
        for (int side = 1; side >= -1; side -= 2) {
            String name = side > 0 ? "left_" : "right_";
            ModelPart arm = parts.get(name + "arm"), hand = parts.get(name + "hand"), leg = parts.get(name + "leg");
            arm.zRot = -side * lift + s.bank * 0.1f;
            arm.yRot = side * (0.14f + 0.12f * rising);
            arm.xRot = 0.12f * Mth.cos(beat) * flap;               // the leading edge dips on the way down
            hand.zRot = -side * lag;
            hand.yRot = -side * (0.18f + 0.3f * rising);
            for (int i = 0; i < 5; i++) parts.get(name + "finger" + i).zRot = -side * (0.1f + 0.03f * (4 - i)) * (0.4f + s.glide * 0.6f);
            float fan = 0.6f + 0.4f * Math.abs(s.bank) + 0.4f * s.glide;
            parts.get(name + "tail1").yRot = side * 0.15f * fan;
            parts.get(name + "tail2").yRot = side * 0.32f * fan;
            leg.xRot = 1.5f;
            leg.y -= 1.6f;
            leg.z += 1.5f;
        }
        body.xRot = 0;
        neck.xRot = 0.95f;
        neck.y += 3.6f;
        neck.z -= 1.6f;
        head.y += 5.2f;
        head.z -= 3.6f;
        head.yRot = yaw * 0.4f;
        head.xRot = 0.1f + pitch * 0.2f - s.climb * 0.5f;
        head.zRot = -s.bank * 0.6f;
        tail.xRot = -s.climb * 0.3f;
        tail.zRot = -s.bank * 0.5f;                                // a raven steers by twisting its tail
        bird.xRot = s.climb * 0.8f;
        bird.zRot = s.bank;
        bird.y += MIDDLE * (1 - Mth.cos(bird.xRot) * Mth.cos(s.bank)) - 0.35f * up * flap;
        bird.x += MIDDLE * Mth.sin(s.bank);
        bird.z -= MIDDLE * Mth.sin(bird.xRot);
    }
}
