package dev.elysium.fauna.client;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.elysium.fauna.ElysiumFauna;
import dev.elysium.fauna.Passage;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** Draws the birds of a {@link Passage} with their own renderer and coat. They are in no world: they only hold a pose. */
final class PassageRenderer extends EntityRenderer<Passage, PassageRenderer.State> {
    static final class State extends EntityRenderState { final List<Seen> birds = new ArrayList<>(); }
    private record Seen(EntityRenderState bird, Vec3 at) {}

    PassageRenderer(EntityRendererProvider.Context context) { super(context); }

    @Override public State createRenderState() { return new State(); }
    @Override public boolean shouldRender(Passage e, Frustum frustum, double x, double y, double z) { return e.shouldRender(x, y, z); }
    @Override protected boolean affectedByCulling(Passage e) { return false; }

    @Override
    public void extractRenderState(Passage e, State s, float partial) {
        super.extractRenderState(e, s, partial);
        s.birds.clear();
        List<LivingEntity> birds = birds(e);
        Vec3 origin = new Vec3(s.x, s.y, s.z), eye = entityRenderDispatcher.camera.position();
        double seconds = e.seconds(partial);
        for (int i = 0; i < birds.size(); i++) {
            LivingEntity b = birds.get(i);
            Vec3 at = e.at(i, seconds), way = e.at(i, seconds + 0.1).subtract(at);
            if (at.distanceToSqr(eye) > 230 * 230) continue;
            float yaw = (float) Math.toDegrees(Mth.atan2(way.z, way.x)) - 90;
            if (e.leaving() && seconds < 0.8) yaw = e.turned() + Mth.wrapDegrees(yaw - e.turned()) * (float) (seconds / 0.8);
            b.setPos(at);
            b.xo = b.xOld = at.x; b.yo = b.yOld = at.y; b.zo = b.zOld = at.z;
            b.setYRot(yaw); b.yRotO = yaw;
            b.yBodyRot = b.yBodyRotO = b.yHeadRot = b.yHeadRotO = yaw;
            b.tickCount = e.tickCount + (e.seed() + i * 37 & 255);
            b.setOnGround(false);
            s.birds.add(new Seen(entityRenderDispatcher.extractEntity(b, partial), at.subtract(origin)));
        }
    }

    @SuppressWarnings("unchecked")
    private static List<LivingEntity> birds(Passage e) {
        if (e.drawn instanceof List<?> had) return (List<LivingEntity>) had;
        String form = ElysiumFauna.form(e);
        var type = BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.parse(e.kind().isEmpty() ? "none" : e.kind())).orElse(null);
        if (type == null || form == null) return List.of();                 // not here yet
        List<LivingEntity> out = new ArrayList<>();
        for (int i = 0; i < e.birds(); i++) {
            Entity b = type.create(e.level(), EntitySpawnReason.LOAD);
            if (!(b instanceof LivingEntity bird)) return List.of();
            bird.setId(-1 - i);                                            // the renderers ask for one
            bird.setUUID(new UUID(e.seed() * 0x9E3779B97F4A7C15L + i * 0x632BE59BD9B4E019L, i * 0xC2B2AE3D27D4EB4FL >>> 7));
            ((AttachmentTarget) bird).setAttached(ElysiumFauna.FORM, form);
            out.add(bird);
        }
        e.drawn = out;
        return out;
    }

    @Override
    public void submit(State s, PoseStack pose, SubmitNodeCollector out, CameraRenderState camera) {
        for (Seen b : s.birds) entityRenderDispatcher.submit(b.bird, camera, b.at.x, b.at.y, b.at.z, pose, out);
    }
}
