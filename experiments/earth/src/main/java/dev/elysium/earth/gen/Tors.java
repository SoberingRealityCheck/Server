package dev.elysium.earth.gen;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.elysium.earth.WorldFrame;
import it.unimi.dsi.fastutil.HashCommon;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Boulder piles of weathered granite deserts, as at Joshua Tree and Cataviña. Lidar holds the real ones, which only need
 * their rock; where the survey is too coarse for them, seeded ones stand in. Loose boulders lie about in both.
 * Which regions have them, and how many of what size: data/tors.json.
 */
final class Tors {
    /** What the generator knows about a place. */
    interface Place {
        double ground(double x, double z);
        /** Rise per block over some 30 blocks. */
        double slope(double x, double z);
        /** Metres between the survey's points. */
        double survey(double x, double z);
        int ecoregion(int x, int z);
        /** Whether nothing may be put here: water, roads, towns. */
        boolean taken(int x, int z);
    }

    record Kind(double[][] fields, double country, double steep, double hills, double piles, double[] radius, double[] height, double[] stone, double loose, double[] outcrop, double above, BlockState[] blocks) {}

    /** One rounded block: half-lengths along and across its joint, which points along (cos, sin), and its flat-topped dome. */
    private record Stone(double x, double z, double along, double across, double cos, double sin, double foot, double rise) {
        double top(double px, double pz) {
            double dx = px - x, dz = pz - z, u = (dx * cos + dz * sin) / along, v = (dz * cos - dx * sin) / across;
            double d = u * u + v * v;
            return d >= 1 ? Double.NEGATIVE_INFINITY : foot + rise * Math.pow(1 - Math.pow(d, 1.4), 0.45);
        }
    }

    private static final int CELL = 128;
    private static final Stone[] NONE = {};

    private final it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<Kind> kinds = new it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap<>();
    private final Noise noise;
    private final Place place;
    private final ConcurrentHashMap<Long, Stone[]> cells = new ConcurrentHashMap<>();

    Tors(Noise noise, Place place) {
        this.noise = noise;
        this.place = place;
        try (var in = new InputStreamReader(Tors.class.getResourceAsStream("/elysium_earth/tors.json"), StandardCharsets.UTF_8)) {
            JsonObject all = JsonParser.parseReader(in).getAsJsonObject();
            for (String id : all.keySet()) {
                if (!all.get(id).isJsonObject()) continue;
                JsonObject o = all.getAsJsonObject(id);
                kinds.put(Integer.parseInt(id), new Kind(fields(o.getAsJsonArray("fields")), o.get("country").getAsDouble(), Math.tan(Math.toRadians(o.get("steep").getAsDouble())), o.get("hills").getAsDouble(), o.get("piles").getAsDouble(), numbers(o, "radius"), numbers(o, "height"),
                        numbers(o, "stone"), o.get("loose").getAsDouble(), numbers(o, "outcrop"), o.get("above").getAsDouble(), LayeredRock.blocks(o.getAsJsonArray("blocks"))));
            }
        } catch (IOException broken) {
            throw new UncheckedIOException(broken);
        }
    }

    /** In blocks: x, z, radius. */
    private static double[][] fields(JsonArray list) {
        double[][] all = new double[list.size()][];
        for (int i = 0; i < all.length; i++) {
            double[] f = LayeredRock.numbers(list.get(i).getAsJsonArray()), at = WorldFrame.toBlock(f[1], f[0]);
            all[i] = new double[]{at[0], at[1], 1000 * f[2]};
        }
        return all;
    }

    /** How much of a place is bouldery granite, 0..1. Bodies are some kilometres wide and thin out at their edges. */
    private double body(Kind kind, double x, double z) {
        double most = Math.clamp((kind.country - noise.even(x, z, 3800, 80)) / 0.12 + 0.5, 0, 1);
        return Math.max(most, body(kind.fields, x, z));
    }

    /** How far into a real boulder field a place is, 0..1; the edges are ragged. */
    private double body(double[][] fields, double x, double z) {
        double most = 0;
        for (double[] f : fields) most = Math.max(most, Math.clamp(3.5 * (1 - Math.hypot(x - f[0], z - f[1]) / f[2] + 0.35 * noise.at(x, z, 2800, 83)), 0, 1));
        return most;
    }

    private static double[] numbers(JsonObject o, String key) { return LayeredRock.numbers(o.getAsJsonArray(key)); }

    Kind kind(int ecoregion) { return kinds.get(ecoregion); }

    BlockState block(Kind kind, int x, int y, int z) {
        return kind.blocks[(int) (Math.min(0.999, noise.even(x + 0.6 * y, z - 0.6 * y, 24, 88)) * kind.blocks.length)];
    }

    /** The top of the highest boulder over a spot, or negative infinity. */
    double top(double x, double z) {
        double top = Double.NEGATIVE_INFINITY;
        // Stones stay within half a cell of the cell that made them.
        int i = (int) Math.floor(x / CELL - 0.5), j = (int) Math.floor(z / CELL - 0.5);
        for (int n = 0; n < 4; n++) for (Stone s : cell(i + (n & 1), j + (n >> 1))) top = Math.max(top, s.top(x, z));
        return top;
    }

    private Stone[] cell(int i, int j) {
        long key = HashCommon.mix((long) i << 32 | j & 0xFFFFFFFFL);
        Stone[] known = cells.get(key);
        if (known != null) return known;
        Stone[] made = make(i, j);
        if (cells.size() > 32768) cells.clear();
        cells.put(key, made);
        return made;
    }

    private Stone[] make(int i, int j) {
        double mx = (i + 0.5) * CELL, mz = (j + 0.5) * CELL;
        Kind kind = kinds.get(place.ecoregion((int) mx, (int) mz));
        double body = kind == null ? 0 : body(kind, mx, mz);
        if (body == 0) return NONE;
        Dice dice = new Dice(i, j);
        double share = body * CELL * CELL / 1e6, joint = 1.6 * noise.at(mx, mz, 2600, 81);
        List<Stone> stones = new ArrayList<>();
        // Piles gather in swarms with open flats between; the known fields have no wide gaps.
        double gather = noise.even(mx, mz, 700, 82), swarm = body(kind.fields, mx, mz) * (0.35 + 0.9 * gather) + (1 - body(kind.fields, mx, mz)) * 2.6 * gather * gather, coarse = Math.clamp((place.survey(mx, mz) - 1.5) / 5, 0, 1);
        double px = Double.NaN, pz = 0, reach = 0;
        for (int n = dice.count(kind.piles * share * swarm * coarse); n > 0; n--) {
            double size = Math.pow(dice.roll(), 2.2), radius = between(kind.radius, size) * dice.about(0.2);
            double room = CELL * 0.98 - radius - kind.stone[1] * 1.6;
            double x = mx + (dice.roll() * 2 - 1) * Math.max(0, room) * 0.5, z = mz + (dice.roll() * 2 - 1) * Math.max(0, room) * 0.5;
            double slope = place.slope(x, z);
            // Where bare hills are the source of the boulders, the flats between keep few.
            if (dice.roll() < kind.hills * (0.85 - 4 * slope)) continue;
            if (slope > kind.steep || place.taken((int) x, (int) z)) continue;
            pile(stones, dice, kind, x, z, radius, between(kind.height, size) * dice.about(0.35), joint + 0.25 * (dice.roll() - 0.5));
            px = x; pz = z; reach = radius;
        }
        for (int n = dice.count(kind.loose * share * (0.25 + swarm)); n > 0; n--) {
            double turn = dice.roll() * 2 * Math.PI, off = reach + 14 * dice.roll() * dice.roll() + 1;
            boolean near = !Double.isNaN(px) && dice.roll() < 0.6;
            double x = near ? px + off * Math.cos(turn) : mx + (dice.roll() - 0.5) * CELL, z = near ? pz + off * Math.sin(turn) : mz + (dice.roll() - 0.5) * CELL;
            double half = 1.1 + 0.55 * kind.stone[1] * Math.pow(dice.roll(), 4);
            if (Math.abs(x - mx) > CELL * 0.95 || Math.abs(z - mz) > CELL * 0.95 || place.slope(x, z) > 1.8 * kind.steep || place.taken((int) x, (int) z)) continue;
            stones.add(stone(dice, x, z, half, joint, place.ground(x, z) - 0.25 * half));
        }
        return stones.toArray(NONE);
    }

    /** Boulders heaped highest in the middle, in rows along the joints, with gaps down to the pile's core. */
    private void pile(List<Stone> stones, Dice dice, Kind kind, double x, double z, double radius, double height, double joint) {
        double narrow = 0.45 + 0.5 * dice.roll(), cos = Math.cos(joint), sin = Math.sin(joint), foot = place.ground(x, z);
        double usual = between(kind.stone, 0.25 + 0.5 * dice.roll()), step = usual * 1.25;
        for (double u = -radius; u <= radius; u += step) for (double v = -radius * narrow; v <= radius * narrow; v += step) {
            double a = u + (dice.roll() - 0.5) * step * 0.9, b = v + (dice.roll() - 0.5) * step * 0.9;
            double out = Math.hypot(a / radius, b / (radius * narrow)) + 0.35 * (dice.roll() - 0.5);
            if (out >= 1) continue;
            double sx = x + a * cos - b * sin, sz = z + a * sin + b * cos, half = usual * (0.65 + 0.8 * dice.roll() * dice.roll());
            double lift = height * (1 - out * out) * (0.45 + 0.55 * dice.roll()) - 1.5 * half;
            stones.add(stone(dice, sx, sz, half, joint, Math.max(place.ground(sx, sz) - 0.3 * half, Math.min(foot, place.ground(sx, sz)) + lift)));
        }
        // The core under them, so that gaps are cracks and not wells.
        stones.add(new Stone(x, z, radius * 0.8, radius * narrow * 0.8, cos, sin, foot - 1, height * 0.25));
    }

    private Stone stone(Dice dice, double x, double z, double half, double joint, double foot) {
        double turn = joint + (dice.roll() < 0.3 ? Math.PI / 2 : 0) + 0.7 * (dice.roll() - 0.5);
        return new Stone(x, z, half * (1 + 0.5 * dice.roll()), half * (0.75 + 0.3 * dice.roll()), Math.cos(turn), Math.sin(turn), foot, half * (1.1 + 0.8 * dice.roll()));
    }

    private static double between(double[] range, double t) { return range[0] + (range[1] - range[0]) * t; }

    private final class Dice {
        private final int i, j;
        private int n = 1000;
        Dice(int i, int j) { this.i = i; this.j = j; }
        double roll() { return noise.hash(i, j, n++); }
        double about(double spread) { return 1 + spread * (2 * roll() - 1); }
        int count(double mean) { return (int) (mean * (0.5 + roll()) + roll()); }
    }
}
