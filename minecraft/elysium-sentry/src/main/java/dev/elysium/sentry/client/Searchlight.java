package dev.elysium.sentry.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.elysium.sentry.Drone;
import dev.elysium.sentry.ElysiumSentry;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SubmitNodeCollector;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.client.renderer.block.dispatch.BlockStateModelPart;
import net.minecraft.client.renderer.rendertype.RenderType;
import net.minecraft.client.renderer.rendertype.RenderTypes;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.resources.model.geometry.BakedQuad;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.WeakHashMap;

/**
 * The night searchlight out of a drone's eye. Nothing is sent by the server: it follows the body's facing, and
 * everything that differs between drones is seeded from {@link Drone#look()}, so all players see much the same beam.
 *
 * Drawn with vanilla's "eyes" render type, so it needs no shader of its own. The beam is a soft ribbon turned to the
 * camera. The patch it lights is the real block faces under it, redrawn with their own textures in lamp colour and
 * found by casting rays, so it wraps walls and ledges and leaves shadows behind them.
 */
final class Searchlight {
    private static final RenderType BEAM = RenderTypes.eyes(ElysiumSentry.id("textures/entity/searchlight.png"));
    private static final RenderType SPOT = RenderTypes.eyes(TextureAtlas.LOCATION_BLOCKS);

    /** Shared by all lamps, so a swarm can't cost more per tick than a few drones: casts left this tick. */
    private static long budgetTick;
    private static int budget;

    /** Blocks. Past these the beam, then the lit patch, are left out. */
    private static final double SEEN = 144, PATCH_SEEN = 96;
    private static final float REACH = 48;

    private static final Map<Drone, Searchlight> LAMPS = new WeakHashMap<>();

    // what makes this lamp this lamp
    private final float half, warmth, dusk, pace, phase;
    private final int stutter;
    private final Random jitter = new Random();

    private long cast = Long.MIN_VALUE;
    private double length = REACH;
    private boolean hit;
    private Map<Long, Face[]> faces = new HashMap<>();

    /** One lit block quad, in world coordinates. */
    private record Face(double[] x, double[] y, double[] z, float[] u, float[] v, int tint, Direction dir) {}

    /** What one frame draws; worked out in extractRenderState and held on the render state. */
    static final class Frame {
        Vec3 eye, dir;
        double length;
        float power, half, red, green, blue;
        boolean hit;
        List<Face> patch = List.of();
    }

    private Searchlight(int look) {
        Random r = new Random(look * 0x9E3779B97F4A7C15L);
        half = 8f + r.nextFloat() * 3f;       // narrow, with a soft edge
        warmth = r.nextFloat();
        dusk = (r.nextFloat() - 0.5f) * 0.08f;          // they don't all switch on together
        pace = 0.6f + r.nextFloat() * 0.8f;
        phase = r.nextFloat() * 100;
        stutter = r.nextFloat() < 0.3f ? 90 + r.nextInt(160) : 500 + r.nextInt(900);
    }

    static Searchlight of(Drone drone) {
        return LAMPS.computeIfAbsent(drone, d -> new Searchlight(d.look()));
    }

    /** 0 by day, 1 at night, sliding over dusk and dawn. */
    private float night(Drone k) {
        if (!(k.level() instanceof ClientLevel level) || !level.dimensionType().hasSkyLight()) return 0;
        float angle = level.environmentAttributes().getValue(EnvironmentAttributes.SUN_ANGLE, k.position());
        float high = Mth.cos(angle * Mth.DEG_TO_RAD);   // 1 at noon, 0 on the horizon, -1 at midnight
        float t = Mth.clamp((0.14f + dusk - high) / 0.24f, 0, 1);
        return t * t * (3 - 2 * t);
    }

    /** A slow breathing, and now and then a few ticks where the old lamp nearly goes out. */
    private float flicker(float age) {
        float f = 0.94f + 0.04f * Mth.sin(age * 0.13f * pace + phase) + 0.02f * Mth.sin(age * 0.71f + phase * 3);
        long window = (long) ((age + phase * 37) / 7);
        jitter.setSeed(window * 31 + (long) (phase * 1000));
        jitter.nextInt();
        if (jitter.nextInt(Math.max(2, stutter / 7)) == 0 && ((long) age & 1) == 0) f *= 0.25f + jitter.nextFloat() * 0.4f;
        return f;
    }

    /** This frame's beam, or null by day or far off. */
    Frame frame(Drone k, Vec3 feet, float headYaw, float headPitch, float age, double distanceSq) {
        float power = night(k);
        if (power <= 0.01f || distanceSq > SEEN * SEEN || k.isInvisible()) return null;
        if (k.deathTime > 0) power *= Math.max(0, 1 - k.deathTime / 14f) * ((k.deathTime & 2) == 0 ? 1 : 0.3f);
        power *= flicker(age);

        Frame f = new Frame();
        f.dir = Vec3.directionFromRotation(headPitch, headYaw);
        // the eye sits forward, a little up and to the drone's right on the ball, and turns with the head
        Vec3 up = Vec3.directionFromRotation(headPitch - 90, headYaw);
        Vec3 right = Vec3.directionFromRotation(0, headYaw + 90);
        float t = age + Math.floorMod(k.look(), 97);
        f.eye = feet.add(0, 0.65 + 0.05 * Mth.sin(t * 0.11f), 0)
                .add(f.dir.scale(0.82)).add(up.scale(0.31)).add(right.scale(0.375));
        f.power = power;
        f.half = half;
        f.red = 1.0f;
        f.green = 0.88f - 0.09f * warmth;
        f.blue = 0.52f - 0.14f * warmth;

        long now = k.level().getGameTime();
        boolean near = distanceSq < PATCH_SEEN * PATCH_SEEN;
        if (cast == Long.MIN_VALUE || now - cast >= (distanceSq < 48 * 48 ? 3 : 8)) {
            if (now != budgetTick) {
                budgetTick = now;
                budget = 6;
            }
            if (budget <= 0) return finish(f, near);       // many drones about: this one waits its turn
            budget--;
            cast = now;
            cast(k, f.eye, f.dir, near ? distanceSq < 48 * 48 ? 40 : 20 : 1);
        }
        return finish(f, near);
    }

    private Frame finish(Frame f, boolean near) {
        f.length = length;
        f.hit = hit;
        if (near) {
            List<Face> all = new ArrayList<>();
            for (Face[] a : faces.values()) for (Face face : a) all.add(face);
            f.patch = all;
        }
        return f;
    }

    /** Rays spread through the cone: the middle one sets the beam's length, all of them find the lit faces. */
    private void cast(Drone k, Vec3 eye, Vec3 dir, int rays) {
        ClientLevel level = (ClientLevel) k.level();
        Vec3 side = dir.cross(new Vec3(0, 1, 0)).normalize(), over = side.cross(dir);
        double spread = Math.tan(half * Mth.DEG_TO_RAD);
        Map<Long, Face[]> found = new HashMap<>();
        BlockPos.MutableBlockPos near = new BlockPos.MutableBlockPos();
        for (int i = 0; i < rays; i++) {
            // a sunflower spiral covers the disc evenly with any number of rays
            double r = i == 0 ? 0 : Math.sqrt((i + 0.5) / rays) * 0.97 * spread, a = i * 2.399963;
            Vec3 to = eye.add(dir.add(side.scale(Math.cos(a) * r)).add(over.scale(Math.sin(a) * r)).normalize().scale(REACH));
            BlockHitResult h = level.clip(new ClipContext(eye, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, k));
            boolean missed = h.getType() == HitResult.Type.MISS;
            if (i == 0) {
                hit = !missed;
                length = missed ? REACH : h.getLocation().distanceTo(eye);
            }
            if (missed || rays == 1) continue;
            Direction d = h.getDirection();
            add(level, found, h.getBlockPos(), d);
            // and the eight round it in the same plane, so a thin spread of rays leaves no holes
            Direction.Axis axis = d.getAxis();
            for (int u = -1; u <= 1; u++) {
                for (int w = -1; w <= 1; w++) {
                    if (u == 0 && w == 0) continue;
                    BlockPos p = h.getBlockPos();
                    near.set(p.getX() + (axis == Direction.Axis.X ? 0 : u), p.getY() + (axis == Direction.Axis.Y ? 0 : axis == Direction.Axis.X ? u : w),
                            p.getZ() + (axis == Direction.Axis.Z ? 0 : w));
                    if (!level.getBlockState(near.relative(d)).isSolidRender()) add(level, found, near.immutable(), d);
                }
            }
        }
        faces = found;
    }

    private void add(ClientLevel level, Map<Long, Face[]> found, BlockPos pos, Direction d) {
        long key = pos.asLong() * 6 + d.ordinal();
        if (found.containsKey(key)) return;
        Face[] old = faces.get(key);
        BlockState state = level.getBlockState(pos);
        if (old != null) {
            found.put(key, state.isAir() ? new Face[0] : old);
            return;
        }
        if (state.isAir() || !state.getFluidState().isEmpty()) {
            found.put(key, new Face[0]);
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        BlockStateModel model = mc.getModelManager().getBlockStateModelSet().get(state);
        List<BlockStateModelPart> parts = new ArrayList<>();
        model.collectParts(RandomSource.create(state.getSeed(pos)), parts);
        Vec3 offset = state.getOffset(pos);
        List<Face> out = new ArrayList<>();
        for (BlockStateModelPart part : parts) {
            List<BakedQuad> quads = new ArrayList<>(part.getQuads(d));
            for (BakedQuad q : part.getQuads(null)) if (q.direction() == d) quads.add(q);   // slabs, stairs, snow
            for (BakedQuad q : quads) {
                int tint = -1;
                if (q.materialInfo().isTinted()) {
                    BlockTintSource source = mc.getBlockColors().getTintSource(state, q.materialInfo().tintIndex());
                    if (source != null) tint = source.colorInWorld(state, level, pos);
                }
                Face face = new Face(new double[4], new double[4], new double[4], new float[4], new float[4], tint, d);
                for (int i = 0; i < 4; i++) {
                    Vector3fc p = q.position(i);
                    face.x()[i] = pos.getX() + offset.x + p.x();
                    face.y()[i] = pos.getY() + offset.y + p.y();
                    face.z()[i] = pos.getZ() + offset.z + p.z();
                    face.u()[i] = net.minecraft.client.model.geom.builders.UVPair.unpackU(q.packedUV(i));
                    face.v()[i] = net.minecraft.client.model.geom.builders.UVPair.unpackV(q.packedUV(i));
                }
                out.add(face);
            }
        }
        found.put(key, out.toArray(Face[]::new));
    }

    /** The space the light takes up, so it is still drawn when its drone is off screen. */
    static AABB reach(AABB body) { return body.inflate(REACH); }

    static void submit(Frame f, Vec3 origin, CameraRenderState camera, PoseStack pose, SubmitNodeCollector out) {
        Vec3 eye = camera.pos;
        Quaternionf turn = new Quaternionf(camera.orientation);
        // Illuminate lights whatever is inside a volume we mark out; without it, the block faces are redrawn
        boolean spot = ShaderShadows.spotlights();
        // after every body: players are drawn late, and must be there to be lit
        if (spot) out.order(100).submitCustomGeometry(pose, BEAM, (p, v) -> volume(f, origin, eye, turn, p, v));
        else if (!f.patch.isEmpty()) out.submitCustomGeometry(pose, SPOT, (p, v) -> patch(f, origin, eye, p, v));
        out.submitCustomGeometry(pose, BEAM, (p, v) -> beam(f, origin, eye, !spot, p, v));
    }

    /**
     * The space the lamp could light, for Illuminate's spotlight (its eyes.fsh). Each vertex carries the lamp: apex
     * (from the camera) in uv and in red and green, half angle in blue, power as alpha.
     * The direction is packed into uv with x and y.
     * From outside it is a tapering box; with the camera inside, one quad over the whole view.
     */
    private static void volume(Frame f, Vec3 origin, Vec3 camera, Quaternionf turn, PoseStack.Pose pose, VertexConsumer out) {
        double length = REACH, spread = Math.tan(f.half * Mth.DEG_TO_RAD) * 1.05;
        Vec3 side = f.dir.cross(new Vec3(0, 1, 0)).normalize(), over = side.cross(f.dir);
        Vec3 rel = camera.subtract(f.eye);
        double along = rel.dot(f.dir), room = 0.2 + Math.max(0, along) * spread + 0.4;
        List<Vec3> quads = new ArrayList<>();
        if (along > -0.6 && along < length + 0.6 && Math.abs(rel.dot(side)) < room && Math.abs(rel.dot(over)) < room) {
            float[][] corners = {{-1, -1}, {1, -1}, {1, 1}, {-1, 1}};
            for (float[] c : corners) {
                Vector3f at = turn.transform(new Vector3f(c[0] * 0.6f, c[1] * 0.4f, -0.15f));
                quads.add(camera.add(at.x, at.y, at.z));
            }
        } else {
            Vec3[] near = new Vec3[4], far = new Vec3[4];
            for (int i = 0; i < 4; i++) {
                Vec3 out2 = side.scale(i == 0 || i == 3 ? -1 : 1).add(over.scale(i < 2 ? -1 : 1));
                near[i] = f.eye.add(out2.scale(0.2));
                far[i] = f.eye.add(f.dir.scale(length)).add(out2.scale(0.2 + length * spread));
            }
            for (int i = 0; i < 4; i++) {
                int j = (i + 1) % 4;
                quads.add(near[i]); quads.add(far[i]); quads.add(far[j]); quads.add(near[j]);
            }
            for (int i = 3; i >= 0; i--) quads.add(far[i]);      // caps wound outward, like the sides
            for (int i = 0; i < 4; i++) quads.add(near[i]);
        }
        // Iris replaces vertex normals with each face's own, so the aim can't travel there. Each uv float carries
        // a position (1/16 block, 14 bits) and an angle (10 bits). A large v is how the shader knows a volume.
        Vec3 apex = f.eye.subtract(camera);
        int z = (int) Math.round((apex.z + 512) * 64), half = Math.min(255, Math.round(f.half * 16));
        double yaw = Math.atan2(f.dir.x, f.dir.z) / (2 * Math.PI) + 0.5;
        double pitch = Math.asin(Mth.clamp(f.dir.y, -1, 1)) / Math.PI + 0.5;
        float u = packed(apex.x, yaw), v = packed(apex.y, pitch);
        for (Vec3 at : quads) {
            out.addVertex(pose, (float) (at.x - origin.x), (float) (at.y - origin.y), (float) (at.z - origin.z))
                    .setColor(z >> 8 & 255, z & 255, half, Math.round(Math.min(1, f.power) * 255))
                    .setUv(u, v)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0)
                    .setNormal(pose, 0, 1, 0);
        }
    }

    private static float packed(double position, double angle) {
        return (float) (Mth.clamp(Math.round((position + 512) * 16), 0, 16383) * 1024 + Math.round(angle * 1023));
    }

    private static void patch(Frame f, Vec3 origin, Vec3 camera, PoseStack.Pose pose, VertexConsumer out) {
        double cosOuter = Math.cos(f.half * 1.02 * Mth.DEG_TO_RAD), cosInner = Math.cos(f.half * 0.45 * Mth.DEG_TO_RAD);
        float[] alpha = new float[4];
        for (Face face : f.patch) {
            Direction d = face.dir();
            double nx = d.getStepX(), ny = d.getStepY(), nz = d.getStepZ();
            if ((f.eye.x - face.x()[0]) * nx + (f.eye.y - face.y()[0]) * ny + (f.eye.z - face.z()[0]) * nz <= 0) continue;
            boolean any = false;
            for (int i = 0; i < 4; i++) {
                double dx = face.x()[i] - f.eye.x, dy = face.y()[i] - f.eye.y, dz = face.z()[i] - f.eye.z;
                double len = Math.max(0.01, Math.sqrt(dx * dx + dy * dy + dz * dz));
                double on = (dx * f.dir.x + dy * f.dir.y + dz * f.dir.z) / len;
                float edge = (float) Mth.clamp((on - cosOuter) / (cosInner - cosOuter), 0, 1);
                float incidence = (float) (-(dx * nx + dy * ny + dz * nz) / len);
                float far = (float) Mth.clamp((REACH - len) / (REACH * 0.5), 0, 1);      // gone before the rays run out
                alpha[i] = 0.55f * f.power * edge * edge * (3 - 2 * edge) * far * (0.45f + 0.55f * incidence);
                any |= alpha[i] > 0.01f;
            }
            if (!any) continue;
            float red = f.red * (face.tint() >> 16 & 255) / 255f, green = f.green * (face.tint() >> 8 & 255) / 255f,
                    blue = f.blue * (face.tint() & 255) / 255f;
            for (int i = 0; i < 4; i++) {
                // lifted a hair off the block, more the further away, so it never fights with the face it lies on
                double lift = 0.002 + 0.0004 * camera.distanceTo(new Vec3(face.x()[i], face.y()[i], face.z()[i]));
                vertex(out, pose, face.x()[i] + nx * lift - origin.x, face.y()[i] + ny * lift - origin.y,
                        face.z()[i] + nz * lift - origin.z, red, green, blue, alpha[i], face.u()[i], face.v()[i]);
            }
        }
    }

    private static void beam(Frame f, Vec3 origin, Vec3 camera, boolean ribbon, PoseStack.Pose pose, VertexConsumer out) {
        double spread = Math.tan(f.half * Mth.DEG_TO_RAD);
        int cuts = 10;
        Vec3[] mid = new Vec3[cuts + 1], wide = new Vec3[cuts + 1];
        float[] alpha = new float[cuts + 1];
        for (int i = 0; i <= cuts; i++) {
            double k = (double) i / cuts, along = f.length * k;
            mid[i] = f.eye.add(f.dir.scale(along));
            Vec3 view = camera.subtract(mid[i]);
            Vec3 across = f.dir.cross(view);
            double width = 0.07 + along * spread;
            wide[i] = across.lengthSqr() < 1e-8 ? Vec3.ZERO : across.normalize().scale(width);
            // thin out along its length, when seen end on, and where the camera is inside it
            double sine = across.length() / Math.max(1e-4, view.length());
            double inside = Mth.clamp(view.length() / (width * 3 + 1), 0, 1);
            double fall = f.hit ? 1 - 0.75 * k : (1 - k) * (1 - k);
            alpha[i] = (float) (0.17 * f.power * fall * Mth.clamp(sine * 1.6, 0, 1) * inside);
        }
        for (int i = 0; ribbon && i < cuts; i++) {
            corner(out, pose, mid[i].subtract(wide[i]), origin, f, alpha[i], 0, 0.5f);
            corner(out, pose, mid[i].add(wide[i]), origin, f, alpha[i], 1, 0.5f);
            corner(out, pose, mid[i + 1].add(wide[i + 1]), origin, f, alpha[i + 1], 1, 0.5f);
            corner(out, pose, mid[i + 1].subtract(wide[i + 1]), origin, f, alpha[i + 1], 0, 0.5f);
        }
        // the lens itself, brighter the more it is turned your way
        Vec3 view = camera.subtract(f.eye).normalize();
        double facing = Math.max(0, view.dot(f.dir));
        float glare = (float) (f.power * (0.3 + 0.28 * Math.pow(facing, 12)));
        double size = 0.16 + 0.55 * Math.pow(facing, 24);
        Vec3 side = view.cross(new Vec3(0, 1, 0)).normalize().scale(size), up = side.cross(view).normalize().scale(size);
        Vec3 at = f.eye.add(view.scale(0.08));
        corner(out, pose, at.subtract(side).subtract(up), origin, f, glare, 0, 0);
        corner(out, pose, at.add(side).subtract(up), origin, f, glare, 1, 0);
        corner(out, pose, at.add(side).add(up), origin, f, glare, 1, 1);
        corner(out, pose, at.subtract(side).add(up), origin, f, glare, 0, 1);
    }

    private static void corner(VertexConsumer out, PoseStack.Pose pose, Vec3 at, Vec3 origin, Frame f, float a, float u, float v) {
        vertex(out, pose, at.x - origin.x, at.y - origin.y, at.z - origin.z, f.red, f.green, f.blue, a, u, v);
    }

    private static void vertex(VertexConsumer out, PoseStack.Pose pose, double x, double y, double z,
                               float r, float g, float b, float a, float u, float v) {
        out.addVertex(pose, (float) x, (float) y, (float) z).setColor(r, g, b, a).setUv(u, v)
                .setOverlay(OverlayTexture.NO_OVERLAY).setLight(0xF000F0).setNormal(pose, 0, 1, 0);
    }
}
