package dev.elysium.walkers;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * Looks ahead for the whole body: how far it could go this way or that before its hull meets something solid or its feet run out of ground,
 * standing as it is, lower or higher. It knows the hull by its outline, a block at a time, and the land by its solid shapes.
 */
final class Way {
    /** A column of the hull's outline: how far forward and to the left of the connector, and from where to where. */
    private record Edge(double f, double s, double low, double high) {}
    /** A way to go: how far to turn aside, how much higher or lower to carry the hull, and how far it is free. */
    record Pick(double turn, double rise, double free, double climb) {}

    private static final double[] TURNS = {0, 12, -12, 25, -25, 40, -40, 58, -58, 80, -80, 105, -105};

    private final Land land;
    private final BlockPos core;
    private final Vector3d fore, side;
    private final List<Limb> legs;
    private final double size, tall;
    private List<Edge> hull = List.of();
    private double out;
    /** How high the lowest part of the hull is over the feet, and how far it reaches forward and to the side. */
    private double belly = 99, far = 1, broad = 1, low = -20, high = 20;
    /** How steeply the way just looked at goes up or down at its steepest. */
    private double climb;
    String why = "";
    /** Solid blocks of a column of land, from {@code bed} up; kept for a while. */
    private final Long2LongOpenHashMap seen = new Long2LongOpenHashMap();
    private int bed, age;

    Way(Land land, BlockPos core, Vector3d fore, Vector3d side, List<Limb> legs, double size, double tall) {
        this.land = land; this.core = core; this.fore = fore; this.side = side; this.legs = legs; this.size = size; this.tall = tall;
    }

    /** Takes the outline of the body, which the first {@code own} blocks are, and of its arms and the upper half of its legs, as they were built. */
    void measure(List<Vector3d> blocks, int own) {
        Map<Long, double[]> columns = new HashMap<>();
        for (Vector3d b : blocks) {
            double f = b.dot(fore), s = b.dot(side);
            double[] c = columns.computeIfAbsent(BlockPos.asLong((int) Math.round(f), 0, (int) Math.round(s)), k -> new double[]{f, s, 99, -99});
            c[2] = Math.min(c[2], b.y - 0.5); c[3] = Math.max(c[3], b.y + 0.5);
        }
        List<Edge> all = new ArrayList<>();
        out = 0;
        for (double[] c : columns.values()) {
            boolean edge = false;
            for (int k = 0; k < 4 && !edge; k++) {
                double[] o = columns.get(BlockPos.asLong((int) Math.round(c[0]) + (k == 0 ? 1 : k == 1 ? -1 : 0), 0, (int) Math.round(c[1]) + (k == 2 ? 1 : k == 3 ? -1 : 0)));
                edge = o == null || o[2] > c[2] || o[3] < c[3];
            }
            if (edge) all.add(new Edge(c[0], c[1], c[2], c[3]));
            out = Math.max(out, Math.hypot(c[0], c[1]));
        }
        hull = all;
        belly = far = broad = 1;
        low = 99; high = -99;
        for (int i = 0; i < blocks.size(); i++) {
            Vector3d b = blocks.get(i);
            low = Math.min(low, b.y); high = Math.max(high, b.y);
            if (i >= own) continue;
            belly = i == 0 ? b.y - 0.5 + tall : Math.min(belly, b.y - 0.5 + tall);
            far = Math.max(far, Math.abs(b.dot(fore))); broad = Math.max(broad, Math.abs(b.dot(side)));
        }
    }

    /** How much the hull leans along with a slope: what its legs can't take up, and as much as it takes for a low belly not to touch. {@code spread}: how far from the middle the feet stand. */
    double lean(double grade, double spread, boolean sideways, boolean two) {
        double left = Mth.clamp((Math.abs(grade) * spread / size - 0.1) / 0.3, 0, 1);
        double lean = Math.min(0.35, (sideways && two ? 0.2 : 0.75) * left * Math.atan(Math.abs(grade))), need = Math.atan(Math.abs(grade) - 0.6 * belly / (sideways ? broad : far));
        return Math.copySign(Math.min(0.65, Math.max(lean, need)), grade);
    }

    private long column(int x, int z) {
        long key = BlockPos.asLong(x, 0, z), got = seen.get(key);
        if (got != Long.MIN_VALUE) return got;
        got = 0;
        for (int y = Math.max(0, 22 + Mth.floor(low)); y < Math.min(62, 44 + Mth.ceil(high)); y++) if (land.solid(x, bed + y, z)) got |= 1L << y;
        seen.put(key, got);
        return got;
    }

    private boolean hits(double x, double low, double high, double z) {
        int a = Mth.clamp(Mth.floor(low) - bed, 0, 61), b = Mth.clamp(Mth.floor(high) - bed, 0, 61);
        long band = (-1L >>> (63 - b)) & (-1L << a);
        return (column(Mth.floor(x), Mth.floor(z)) & band) != 0;
    }

    /** Picks the best of the ways round {@code course}, now that the nose points to {@code yaw}; {@code last} is the turn it is on. {@code bold}: it has been held up, so it looks further round. */
    Pick pick(Vector3dc at, double yaw, double course, double last, double rise, int back, double look, boolean bold) {
        if (hull.isEmpty()) return new Pick(0, 0, look, 0);
        int floor = Mth.floor(at.y()) - 32;
        if (--age < 0 || Math.abs(floor - bed) > 6) { seen.clear(); seen.defaultReturnValue(Long.MIN_VALUE); bed = floor; age = 12; }
        Pick best = null;
        double most = -99;
        for (double deg : TURNS) {
            if (Math.abs(deg) > (bold ? 110 : 60)) break;
            double turn = Math.toRadians(deg);
            for (double up : new double[]{0, -0.12, 0.08, -0.24}) {
                double free = free(at, yaw, course + turn, rise + up * size, back, look);
                double worth = free / look * Math.max(0.15, Math.cos(turn)) - 0.1 * Math.abs(turn) - 0.35 * Math.abs(turn - last) - 0.15 * Math.abs(up);
                if (worth > most + 1e-6) { most = worth; best = new Pick(turn, up * size, free, climb); }
                if (free >= look) break;
                if (deg != 0 && up == 0 && free < 0.5 * look) break; // only the better ones are worth ducking for
            }
            if (deg == 0 && best.free >= look && Math.abs(last) < 0.05) break;
        }
        return best;
    }

    /** How far it is free towards {@code goal}, turning there as it goes. */
    private double free(Vector3dc at, double yaw, double goal, double rise, int back, double look) {
        double step = Math.min(1, 0.25 * size), x = at.x(), z = at.z(), first = 0;
        climb = 0;
        double[] feet = new double[legs.size()];
        for (int i = 0; i < feet.length; i++) { Limb l = legs.get(i); feet[i] = l.planted ? l.at.y : l.swinging ? l.to.y : at.y() + l.foot.y; }
        // The feet carry the body up over what they can stand on, which is in the ground's height already. What else reaches above the belly stops it.
        double give = 0.35;
        double f0 = legs.stream().mapToDouble(l -> l.foot.dot(fore)).average().orElse(0), s0 = legs.stream().mapToDouble(l -> l.foot.dot(side)).average().orElse(0);
        double most = 0.55 * step / Math.max(1, 0.5 * size);
        for (double d = step; d <= look; d += step) {
            double left = Math.IEEEremainder(goal - yaw, 2 * Math.PI);
            yaw += Mth.clamp(left, -2 * most, 2 * most);
            double c = Math.cos(yaw), n = Math.sin(yaw), fx = fore.x * c + fore.z * n, fz = fore.z * c - fore.x * n, sx = side.x * c + side.z * n, sz = side.z * c - side.x * n;
            x += back * step * fx; z += back * step * fz;
            // The ground under each foot
            double mean = 0, bed = 0, along = 0, over = 0, ff = 0, ss = 0;
            int lost = 0;
            for (int i = 0; i < feet.length; i++) {
                Limb l = legs.get(i);
                double f = l.foot.dot(fore), s = l.foot.dot(side), px = x + f * fx + s * sx, pz = z + f * fz + s * sz, y = Double.NaN;
                for (int k = 0; k < 3 && Double.isNaN(y); k++) { double o = k == 0 ? 0 : k == 1 ? 0.25 * size : -0.25 * size; y = land.top(px + o * sx, pz + o * sz, feet[i] + 0.65 * size, feet[i] - 0.65 * size); }
                if (Double.isNaN(y)) lost++; else feet[i] = y;
                mean += feet[i] - l.foot.y; bed += feet[i];
                along += (f - f0) * (feet[i] - l.foot.y); over += (s - s0) * (feet[i] - l.foot.y); ff += (f - f0) * (f - f0); ss += (s - s0) * (s - s0);
            }
            if (lost > 0.5 * feet.length) { why = "feet"; return d - step; }
            mean /= feet.length; bed /= feet.length;
            if (d <= step) first = mean;
            else if (d >= size && d < size + 4 * step) climb = Math.max(climb, Math.abs(mean - first) / (d - step));
            // It takes up part of a slope with its legs and leans along with the rest.
            int n0 = feet.length;
            double nose = ff > 1 ? Math.tan(lean(along / ff, Math.sqrt(ff / n0), false, n0 == 2)) : 0, lean = ss > 0.5 ? Math.tan(lean(over / ss, Math.sqrt(ss / n0), true, n0 == 2)) : 0;
            double y = mean + rise;
            for (Edge e : hull) {
                double up = nose * (e.f - f0) + lean * (e.s - s0);
                if (hits(x + e.f * fx + e.s * sx, Math.max(y + e.low, bed) + up + give, y + up + e.high - 0.3, z + e.f * fz + e.s * sz)) { why = String.format("%.0f,%.0f,%.1f", e.f, e.s, e.low); return d - step; }
            }
        }
        return look;
    }

    double reach() { return out; }
}
