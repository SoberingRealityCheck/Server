package dev.elysium.netherlife.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import dev.elysium.netherlife.Acting;
import dev.elysium.netherlife.Netherlife;
import dev.elysium.netherlife.Serpent;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry;
import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.state.level.QuadParticleRenderState;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.util.LightCoordsUtil;
import net.minecraft.util.Mth;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import java.util.function.Predicate;

public final class NetherlifeClient implements ClientModInitializer {
    private interface Reading<T> { void read(T e, Rig.State s, float partial); }

    private static Identifier skin(String name) { return Netherlife.id("textures/entity/" + name + ".png"); }

    private static class Look<T extends Mob> extends MobRenderer<T, Rig.State, Rig> {
        private final Identifier[] skins;
        private final Reading<T> reading;

        Look(EntityRendererProvider.Context c, String name, Rig.Pose pose, float shadow, Reading<T> reading, String glow, Predicate<Rig.State> when) { this(c, name, pose, shadow, reading, new String[]{name}, new String[]{glow}, when); }

        /** One skin and one glow for each kind; a null glow is none. */
        Look(EntityRendererProvider.Context c, String name, Rig.Pose pose, float shadow, Reading<T> reading, String[] skins, String[] glows, Predicate<Rig.State> when) {
            super(c, new Rig(name, pose), shadow);
            this.skins = Arrays.stream(skins).map(NetherlifeClient::skin).toArray(Identifier[]::new);
            this.reading = reading;
            RenderType[] types = Arrays.stream(glows).map(g -> g == null ? null : RenderTypes.eyes(skin(g))).toArray(RenderType[]::new);
            if (types.length > 0) addLayer(new RenderLayer<>(this) {
                @Override
                public void submit(PoseStack pose, SubmitNodeCollector out, int light, Rig.State s, float yaw, float pitch) {
                    RenderType type = types[Math.min(s.kind, types.length - 1)];
                    if (type != null && when.test(s) && !s.isInvisible) out.order(1).submitModel(getParentModel(), s, pose, type, light, OverlayTexture.NO_OVERLAY, -1, null, s.outlineColor, null);
                }
            });
        }

        @Override public Rig.State createRenderState() { return new Rig.State(); }
        @Override public void extractRenderState(T e, Rig.State s, float partial) { super.extractRenderState(e, s, partial); reading.read(e, s, partial); }
        @Override public Identifier getTextureLocation(Rig.State s) { return skins[Math.min(s.kind, skins.length - 1)]; }
    }

    /** What every Acting creature shows: its three poses, its last blow, its kind. */
    private static <T extends Mob> void read(T e, Rig.State s, float t) {
        var act = ((Acting) e).act();
        s.a = act.poses[0].at(t);
        s.b = act.poses[1].at(t);
        s.c = act.poses[2].at(t);
        s.d = Math.clamp(1 - (e.tickCount + t - act.swiped) / 10, 0, 1);
        s.e = Math.clamp(1 - (e.tickCount + t - act.twitched) / 16, 0, 1);
        s.kind = ((Acting) e).mark();
        s.ground = e.onGround();
        s.ridden = e.isVehicle();
    }

    @SuppressWarnings("unchecked")
    private static void look(String name, Rig.Pose pose, float shadow, String[] skins, String... glows) {
        EntityRendererRegistry.register((EntityType<Mob>) Netherlife.KINDS.get(name), c -> new Look<>(c, name, pose, shadow, NetherlifeClient::read, skins, glows, s -> true));
    }
    private static void look(String name, Rig.Pose pose, float shadow, boolean glows) { look(name, pose, shadow, new String[]{name}, glows ? new String[]{name + "_glow"} : new String[0]); }

    /** Bark that lights up and fades, flat on the face it lies on. */
    private static final class Glow extends SingleQuadParticle {
        private final Quaternionf out, in;
        Glow(ClientLevel level, double x, double y, double z, Vector3f way, TextureAtlasSprite sprite, float luck) {
            super(level, x, y, z, sprite);
            out = new Quaternionf().rotationTo(new Vector3f(0, 0, 1), way).rotateZ((int) (luck * 4) * Mth.HALF_PI);
            in = new Quaternionf(out).rotateY(Mth.PI);
            quadSize = 0.5f;
            lifetime = 26 + (int) (luck * 20);
            hasPhysics = false;
            alpha = 0;
            xd = yd = zd = 0;
        }
        @Override public void tick() { if (age++ >= lifetime) remove(); }
        @Override public void extract(QuadParticleRenderState to, Camera camera, float t) {
            float at = (age + t) / lifetime;
            alpha = Math.clamp(Math.min(at * 6, (1 - at) * 1.5f), 0, 1);
            extractRotatedQuad(to, camera, out, t);
            extractRotatedQuad(to, camera, in, t);
        }
        @Override public int getLightCoords(float t) { return LightCoordsUtil.FULL_BRIGHT; }
        @Override protected Layer getLayer() { return Layer.TRANSLUCENT; }
    }

    /** The head is the creature; its back is drawn joint by joint along the way the head has come. */
    private static final class Snake extends Look<Serpent> {
        private static final int JOINTS = 11;
        private static final double APART = 0.92;
        private final Rig joint = new Rig("serpent_body", (r, s) -> {});
        private final RenderType mid = RenderTypes.entityCutout(skin("serpent_body")), tail = RenderTypes.entityCutout(skin("serpent_tail"));

        Snake(EntityRendererProvider.Context c) { super(c, "serpent", Poses::serpent, 0, NetherlifeClient::read, new String[]{"serpent"}, new String[0], s -> true); }

        @Override
        public void extractRenderState(Serpent e, Rig.State s, float t) {
            super.extractRenderState(e, s, t);
            Vec3 head = e.getPosition(t), at = head;
            s.spine = new Vec3[JOINTS];
            double need = APART * e.getScale(), left = need;
            int n = 0;
            // along the track, one joint every so far; where the track ends, straight on
            for (int i = 0; i < e.been.length && e.been[i] != null && n < JOINTS; i++) {
                Vec3 to = e.been[i];
                double far = at.distanceTo(to);
                if (far < 1e-3) continue;
                while (far >= left && n < JOINTS) { at = at.lerp(to, left / far); s.spine[n++] = at.subtract(head); far = at.distanceTo(to); left = need; }
                left -= far;
                at = to;
            }
            double yaw = Math.toRadians(s.bodyRot);
            while (n < JOINTS) { Vec3 last = n == 0 ? Vec3.ZERO : s.spine[n - 1]; s.spine[n++] = last.add(Math.sin(yaw) * need, 0, -Math.cos(yaw) * need); }
            Vec3 v = e.been[1] == null ? Vec3.ZERO : e.been[0].subtract(e.been[1]);
            s.a = (float) Math.toDegrees(Math.atan2(v.y, Math.max(0.05, v.horizontalDistance())));
        }

        @Override
        public void submit(Rig.State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
            super.submit(s, pose, out, camera);
            for (int i = 0; i < JOINTS; i++) {
                Vec3 at = s.spine[i], on = i == 0 ? Vec3.ZERO : s.spine[i - 1], way = on.subtract(at);
                float size = s.scale * (1 - 0.035f * i);
                pose.pushPose();
                pose.translate(at.x, at.y, at.z);
                pose.mulPose(Axis.YP.rotation((float) Math.atan2(-way.x, -way.z)));
                pose.mulPose(Axis.XP.rotation((float) Math.atan2(way.y, way.horizontalDistance())));
                pose.scale(-size, -size, size);
                pose.translate(0, -1.501, 0);
                out.submitModel(joint, s, pose, i == JOINTS - 1 ? tail : mid, s.lightCoords, getOverlayCoords(s, 0), -1, null, s.outlineColor, null);
                pose.popPose();
            }
        }
        @Override protected boolean affectedByCulling(Serpent e) { return false; }
    }

    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(Netherlife.TOAD, c -> new Look<>(c, "toad", Poses::toad, 0.5f, (e, s, t) -> {
            s.a = e.tongue.at(t);
            s.b = e.sit.at(t);
            if (e.prey() != null) s.c = Math.min(8, e.distanceTo(e.prey()) / e.getScale());
        }, "toad_glow", s -> true));
        EntityRendererRegistry.register(Netherlife.MOTH, c -> new Look<>(c, "moth", Poses::moth, 0.2f, (e, s, t) -> {}, "moth_glow", s -> true));
        EntityRendererRegistry.register(Netherlife.DROPBEAR, c -> new Look<>(c, "dropbear", Poses::dropbear, 0.8f, (e, s, t) -> {
            s.a = e.upside.at(t);
            s.b = e.dazed.at(t);
            s.c = e.growl.at(t);
            s.d = Math.clamp(1 - (e.tickCount + t - e.swiped) / 10, 0, 1);
            s.e = Math.clamp(1 - (e.tickCount + t - e.twitched) / 16, 0, 1);
        }, "dropbear_glow", s -> s.b < 0.5f));
        EntityRendererRegistry.register(Netherlife.MOSQUITO, c -> new Look<>(c, "mosquito", Poses::mosquito, 0.3f, (e, s, t) -> {
            s.a = e.perched.at(t);
            s.b += (e.blood() / 4f - s.b) * 0.15f;
        }, "mosquito_blood", s -> s.b > 0.05f));

        ParticleProviderRegistry.getInstance().register(Netherlife.GLOW, sprites -> (o, level, x, y, z, dx, dy, dz, r) -> new Glow(level, x, y, z, new Vector3f((float) dx, (float) dy, (float) dz), sprites.get(r), r.nextFloat()));
        look("rootling", Poses::rootling, 0.4f, true);
        look("guard", Poses::guard, 1, true);
        look("feeler", Poses::feeler, 0.2f, false);
        look("vulture", Poses::vulture, 0.5f, true);
        look("vessel", Poses::vessel, 0.5f, true);
        look("voline", Poses::voline, 0.25f, new String[]{"voline", "voline_tired"}, "voline_glow", "voline_tired_glow");
        look("pyrno", Poses::pyrno, 0.9f, false);
        look("dwarf", Poses::dwarf, 0.8f, true);
        look("giant", Poses::giant, 1, true);
        look("cerobeetle", Poses::cerobeetle, 0.9f, false);
        look("warpbeetle", Poses::warpbeetle, 0.4f, false);
        look("whisperer", Poses::whisperer, 0.5f, new String[]{"whisperer_crimson", "whisperer_warped"});
        look("vine", Poses::vine, 0.3f, new String[]{"vine_crimson", "vine_warped"});
        look("shroomloin", Poses::shroomloin, 0.3f, new String[]{"shroomloin_crimson", "shroomloin_warped", "shroomloin_red", "shroomloin_brown"}, "shroomloin_crimson_glow", "shroomloin_warped_glow", "shroomloin_red_glow", "shroomloin_brown_glow");
        look("glowsquito", Poses::glowsquito, 0.3f, true);
        look("blindsight", Poses::blindsight, 0.5f, true);
        look("froststalker", Poses::froststalker, 0.5f, false);
        look("banshee", Poses::banshee, 0.4f, false);
        look("carcass", Poses::carcass, 0.4f, new String[]{"carcass", "carcass_risen"}, "carcass_glow");
        look("embody", Poses::embody, 0.3f, true);
        look("stampede", Poses::stampede, 0.9f, true);
        look("roller", Poses::roller, 0.8f, false);
        look("warphopper", Poses::warphopper, 0.5f, false);
        look("spectre", Poses::spectre, 0, true);
        EntityRendererRegistry.register((EntityType<Serpent>) Netherlife.KINDS.get("serpent"), Snake::new);
    }
}
