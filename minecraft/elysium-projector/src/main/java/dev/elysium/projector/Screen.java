package dev.elysium.projector;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.List;

/**
 * Where the light lands. A ray goes out through every dot of the picture; the dot becomes a small square on the face
 * the ray meets, cut by the same rays, so that the picture lies over pipes and corners as thrown light does. The rays
 * are felt out a few hundred a tick and then gone over again slowly, so a wall that is built or broken shows.
 */
public final class Screen {
    /** Half the picture's width and height at one block's distance, and how far it carries. */
    private static final double WIDE = 1.35, TALL = 0.86;
    private static final int THROW = 64, FIRST = 260, AFTER = 40;

    final Direction way;
    private final Vec3 lens, ahead, right;
    /** Twelve numbers a dot: four corners, from the block's own corner. */
    public final float[] corners = new float[Picture.W * Picture.H * 12];
    /** How far along its ray each dot lands (0: nowhere), and which way the face looks, as a direction's number. */
    private final float[] reach = new float[Picture.W * Picture.H];
    public final byte[] face = new byte[Picture.W * Picture.H];
    /** The block each dot lands on, or none; and how many times all the rays have been gone over. */
    private static final long NONE = Long.MIN_VALUE;
    private final long[] on = new long[Picture.W * Picture.H];
    private final BlockPos pos;
    private int next, felt;
    public int passes;

    Screen(BlockPos pos, Direction way) {
        this.pos = pos;
        this.way = way;
        ahead = way.getUnitVec3();
        right = way.getClockWise().getUnitVec3();
        lens = Vec3.atCenterOf(pos).add(ahead.scale(0.4));
    }

    private Vec3 ray(double px, double py) {
        double u = (px / Picture.W * 2 - 1) * WIDE, v = (1 - py / Picture.H * 2) * TALL;
        return new Vec3(ahead.x + right.x * u, v, ahead.z + right.z * u);
    }

    /** Which dot a place in the world lies behind, or null if it is not in front of the lens. */
    double[] spot(Vec3 at) {
        Vec3 to = at.subtract(lens);
        double far = to.dot(ahead);
        if (far < 0.5) return null;
        double px = (to.dot(right) / far / WIDE + 1) / 2 * Picture.W, py = (1 - to.y / far / TALL) / 2 * Picture.H;
        return px < 0 || py < 0 || px > Picture.W || py > Picture.H ? null : new double[]{px, py};
    }

    void feel(Level level) {
        int all = reach.length;
        for (int n = felt < all ? FIRST : AFTER; n > 0; n--) {
            // Out of order, so the picture comes up evenly all over.
            int i = (int) (next * 7919L % all);
            next = (next + 1) % all;
            if (next == 0) passes++;
            if (felt < all) felt++;
            cast(level, i);
        }
    }

    private void cast(Level level, int i) {
        int x = i % Picture.W, y = i / Picture.W;
        Vec3 ray = ray(x + 0.5, y + 0.5);
        BlockHitResult hit = level.clip(new ClipContext(lens, lens.add(ray.scale(THROW)), ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty()));
        reach[i] = 0;
        on[i] = NONE;
        if (hit.getType() != HitResult.Type.BLOCK || hit.isInside()) return;
        on[i] = hit.getBlockPos().asLong();
        Direction.Axis axis = hit.getDirection().getAxis();
        double plane = hit.getLocation().get(axis) - lens.get(axis) + hit.getDirection().getAxisDirection().getStep() * 0.012;
        double middle = plane / ray.get(axis);
        for (int k = 0; k < 4; k++) {
            Vec3 edge = ray(x + (k == 1 || k == 2 ? 1 : 0), y + (k >= 2 ? 1 : 0));
            double t = plane / edge.get(axis);
            // Along a face seen nearly edge on, a dot would smear out for ever.
            if (!(t > middle * 0.8 && t < middle * 1.25)) return;
            corners[i * 12 + k * 3] = (float) (lens.x + edge.x * t - pos.getX());
            corners[i * 12 + k * 3 + 1] = (float) (lens.y + edge.y * t - pos.getY());
            corners[i * 12 + k * 3 + 2] = (float) (lens.z + edge.z * t - pos.getZ());
        }
        reach[i] = (float) middle;
        face[i] = (byte) hit.getDirection().get3DDataValue();
    }

    /** Every block the light falls on. */
    public it.unimi.dsi.fastutil.longs.LongOpenHashSet lands() {
        var all = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        for (long p : on) if (p != NONE) all.add(p);
        return all;
    }

    /**
     * How strongly plain light from the lens falls on a place that faces a given way: none from behind, less off to
     * the side and further away, and fading to nothing at the edges of the picture.
     */
    public float falls(double x, double y, double z, double nx, double ny, double nz) {
        double tx = x - lens.x, ty = y - lens.y, tz = z - lens.z, far = tx * ahead.x + tz * ahead.z, d = Math.sqrt(tx * tx + ty * ty + tz * tz);
        if (far < 0.1) return 0;
        double facing = -(tx * nx + ty * ny + tz * nz) / d;
        if (facing <= 0) return 0;
        double u = (tx * right.x + tz * right.z) / far / WIDE, v = ty / far / TALL, edge = Math.clamp((1.05 - Math.max(Math.abs(u), Math.abs(v))) * 3, 0, 1);
        return (float) ((0.25 + 0.75 * facing) * edge / (1 + d * d / 900));
    }

    /** The lit dots that land somewhere, less those that fall on someone standing in the light. */
    ProjectorEntity.Frame catches(Picture picture, float power, List<AABB> inTheWay) {
        float[] light = picture.light;
        int n = 0;
        int[] dots = new int[light.length];
        float[] bright = new float[light.length];
        // Each body shades the block of dots its corners span; only those are asked one by one.
        List<double[]> shades = inTheWay.stream().map(this::shade).filter(s -> s != null).toList();
        dots:
        for (int i = 0; i < light.length; i++) {
            if (light[i] < 0.04f || reach[i] == 0) continue;
            int x = i % Picture.W, y = i / Picture.W;
            for (double[] s : shades) if (x >= s[0] && x <= s[2] && y >= s[1] && y <= s[3] && reach[i] > s[4]) continue dots;
            dots[n] = i;
            // Thinner the further it has to go.
            bright[n++] = light[i] * Math.min(1, 1.15f - reach[i] / 75f);
        }
        return new ProjectorEntity.Frame(this, java.util.Arrays.copyOf(dots, n), java.util.Arrays.copyOf(bright, n), power);
    }

    private double[] shade(AABB box) {
        double[] s = {1e9, 1e9, -1e9, -1e9, 1e9};
        for (int k = 0; k < 8; k++) {
            Vec3 to = new Vec3((k & 1) == 0 ? box.minX : box.maxX, (k & 2) == 0 ? box.minY : box.maxY, (k & 4) == 0 ? box.minZ : box.maxZ).subtract(lens);
            double far = to.dot(ahead);
            if (far < 0.3) return null;
            double px = (to.dot(right) / far / WIDE + 1) / 2 * Picture.W, py = (1 - to.y / far / TALL) / 2 * Picture.H;
            s[0] = Math.min(s[0], px); s[1] = Math.min(s[1], py); s[2] = Math.max(s[2], px); s[3] = Math.max(s[3], py); s[4] = Math.min(s[4], far);
        }
        return s;
    }
}
