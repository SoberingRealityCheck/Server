package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.DoubleBinaryOperator;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * One stretch of the fallen tether, between two places of its course: five strands wound round an open core, held by rings
 * of jaws. It came down slack, so it wanders and here and there lies in a loop. It is stiff: it bridges hollows, and where a
 * loop comes back over itself the later part stands up as an arch. Nothing of it hangs in the air: every strand runs on to
 * its torn end, the skin is only what still clings to a strand, and no break is near an arch.
 *
 * <p>Neighbouring stretches meet at the places of the course with the same position, direction, height and winding.
 */
final class Tether {
    /** Farthest any part of it is from its middle line. */
    static final int REACH = 32;
    private static final int STRANDS = 5;
    private static final double RING = 11.2, THICK = 5.6, TURN = 1 / 75.0, INNER = 14.2, OUTER = 15.7;
    /** Trench and thrown bank reach this far from the middle line; a stretch higher over the ground than LOW left none. */
    private static final int SCAR = 100, LOW = 24;
    /** The straight lead at both ends, where neighbours meet. */
    private static final int LEAD = 170;
    private static final int CELL = 32, TILE = 64, GRAIN = 4, KEPT = 2500;

    private static BlockState block(String name) { return BuiltInRegistries.BLOCK.getValue(Identifier.withDefaultNamespace(name)).defaultBlockState(); }
    private static final BlockState[] HULL = {block("deepslate_tiles"), block("polished_deepslate"), block("cracked_deepslate_tiles"), block("deepslate_bricks")};
    private static final BlockState BAND = block("polished_blackstone"), CORE = block("polished_basalt"), SKIN = block("smooth_basalt"), SKIN_WORN = block("tuff"),
            JAW = block("polished_blackstone_bricks"), JAW_EDGE = block("polished_tuff"), RUST = block("brown_terracotta"), RUST_PALE = block("granite"),
            MOSS = Blocks.MOSS_BLOCK.defaultBlockState(), TURF = Blocks.GRASS_BLOCK.defaultBlockState(), DIRT = Blocks.COARSE_DIRT.defaultBlockState(),
            GRASS = Blocks.SHORT_GRASS.defaultBlockState(), FERN = Blocks.FERN.defaultBlockState(), DEAD_BUSH = Blocks.DEAD_BUSH.defaultBlockState(), CARPET = Blocks.MOSS_CARPET.defaultBlockState();

    /** An arch: the place along the line where it is highest, how far it reaches each way, its height and lean. */
    record Arch(int at, double half, double height, double lean) {}
    record Break(double at, double half) {}

    /** The middle line, about a block apart, and across and up from it. */
    final double[] x, y, z;
    private final double[] sx, sz, ux, uy, uz, tx, ty, tz, ground;
    final List<Arch> arches = new ArrayList<>();
    final List<Break> breaks = new ArrayList<>();
    private final int[] clamps;
    /** Where along the line there is more to it than its plain tube: at rings and tears. */
    private final boolean[] plain;
    private final double wound;
    private final long seed;
    private final int salt;
    private final Decay decay;
    final double west, north, east, south;
    private final ConcurrentHashMap<Long, IntArrayList> cells = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, float[]> scars = new ConcurrentHashMap<>();
    private record Cube(Tether of, long at) {}
    /** Cubes made lately, of all stretches together: some 40 MB at the most. */
    private static final ConcurrentHashMap<Cube, BlockState[]> CUBES = new ConcurrentHashMap<>();
    private static final BlockState[] EMPTY = new BlockState[0];

    /** Where two stretches meet: position, height of the middle line, direction in radians from east towards south. */
    record End(double x, double y, double z, double heading, boolean torn) {}

    /** @param slack how much line came down here for the way it covers, 0..1: next to none lies straight for miles */
    Tether(End a, End b, double slack, long seed, DoubleBinaryOperator land, Decay decay) {
        this.seed = seed;
        this.decay = decay;
        salt = (int) (seed ^ seed >>> 32);
        RandomSource r = RandomSource.create(seed);
        double chord = Math.hypot(b.x - a.x, b.z - a.z), heading = Math.atan2(b.z - a.z, b.x - a.x);
        // Runs, and loops between them: often none, two where it is slack, seldom three.
        int loops = (int) Math.clamp(2.7 * slack - 0.75 + r.nextDouble(), 0, 3);
        double spare = chord - 2 * 340;
        double[] share = new double[loops + 1];
        double sum = 0;
        for (int i = 0; i <= loops; i++) sum += share[i] = 0.35 + r.nextDouble();
        var bends = new it.unimi.dsi.fastutil.doubles.DoubleArrayList();
        int side = r.nextBoolean() ? 1 : -1;
        for (int i = 0; i <= loops; i++) {
            int run = (int) (spare * share[i] / sum) + (i == 0 ? 340 : 0) + (i == loops ? 340 : 0);
            for (int k = 0; k < run; k++) bends.add(0);
            if (i == loops) break;
            double radius = 95 + 80 * r.nextDouble(), oval = 0.25 + 0.35 * r.nextDouble(), egg = 0.1 + 0.35 * r.nextDouble(), p = 6 * r.nextDouble(), q = 6 * r.nextDouble();
            if (r.nextInt(3) > 0) side = -side;
            int n = (int) (2 * Math.PI * radius);
            for (int k = 0; k < n; k++) {
                double u = 2 * Math.PI * k / n;
                bends.add(side / radius * (1 + oval * Math.sin(2 * u + p) + egg * Math.sin(u + q)) * (2 * Math.PI * radius / n));
            }
        }
        int n = bends.size();
        double[] bend = ease(bends.toDoubleArray(), 28), sway = new double[n];
        for (int i = 0; i < n; i++) sway[i] = r.nextGaussian();
        sway = ease(sway, 75);
        double turn = 0, swing = 0, from = Math.IEEEremainder(a.heading - heading, 2 * Math.PI), to = Math.IEEEremainder(b.heading - heading, 2 * Math.PI);
        x = new double[n]; z = new double[n]; y = new double[n]; ground = new double[n];
        double px = 0, pz = 0;
        for (int i = 0; i < n; i++) {
            double hold = step((i - 60) / 200.0) * step((n - 61 - i) / 200.0);
            turn += bend[i];
            swing = swing * 0.9985 + sway[i] * 0.022;
            double t = heading + turn + swing * hold + from * (1 - step(i / 340.0)) + to * (1 - step((n - 1 - i) / 340.0));
            x[i] = px; z[i] = pz;
            px += Math.cos(t); pz += Math.sin(t);
        }
        double offX = b.x - a.x - x[n - 1], offZ = b.z - a.z - z[n - 1];
        for (int i = 0; i < n; i++) {
            double t = step((i - LEAD * 0.5) / (n - LEAD));
            x[i] += a.x + offX * t; z[i] += a.z + offZ * t;
        }
        lay(a, b, land, r);
        tx = new double[n]; ty = new double[n]; tz = new double[n]; sx = new double[n]; sz = new double[n]; ux = new double[n]; uy = new double[n]; uz = new double[n];
        for (int i = 0; i < n; i++) {
            int i0 = Math.max(0, i - 2), i1 = Math.min(n - 1, i + 2);
            double dx = x[i1] - x[i0], dy = y[i1] - y[i0], dz = z[i1] - z[i0], l = Math.sqrt(dx * dx + dy * dy + dz * dz), flat = Math.hypot(dx, dz);
            tx[i] = dx / l; ty[i] = dy / l; tz[i] = dz / l;
            sx[i] = -dz / flat; sz[i] = dx / flat;
            ux[i] = -ty[i] * dx / flat; uy[i] = flat / l; uz[i] = -ty[i] * dz / flat;
        }
        // Whole fifths of a turn between two places, so that neighbours' strands meet.
        double fifth = 2 * Math.PI / STRANDS;
        wound = Math.round((n - 1) * TURN / fifth) * fifth / (n - 1);
        if (a.torn) breaks.add(new Break(-4, 4));
        if (b.torn) breaks.add(new Break(n + 3, 4));
        int tears = r.nextInt(3);
        for (int k = 0; k < 40 && tears > 0; k++) {
            double at = 260 + r.nextDouble() * (n - 520), half = 20 + 35 * r.nextDouble();
            boolean clear = true;
            for (Arch arch : arches) clear &= Math.abs(at - arch.at) > arch.half + half + 80;
            for (Break other : breaks) clear &= Math.abs(at - other.at) > 330;
            if (!clear) continue;
            breaks.add(new Break(at, half));
            tears--;
        }
        IntArrayList rings = new IntArrayList();
        for (int at = 60 + r.nextInt(110); at < n - 40; at += 165 + r.nextInt(80)) if (whole(at) > 24 && bend(at) < 0.2) rings.add(at);
        clamps = rings.toIntArray();
        plain = new boolean[n];
        for (int i = 0; i < n; i++) {
            plain[i] = whole(i) > 132;
            for (int c : clamps) plain[i] &= Math.abs(c - i) > 11;
        }
        double w = Double.MAX_VALUE, nn = w, e = -w, s = -w;
        for (int i = 0; i < n; i++) {
            w = Math.min(w, x[i]); e = Math.max(e, x[i]); nn = Math.min(nn, z[i]); s = Math.max(s, z[i]);
            cells.computeIfAbsent(key(Math.floorDiv((int) Math.floor(x[i]), CELL), 0, Math.floorDiv((int) Math.floor(z[i]), CELL)), k -> new IntArrayList()).add(i);
        }
        west = w; east = e; north = nn; south = s;
    }

    /** Heights: it lies on the land, bridging what is narrow, and stands up in an arch where it crosses itself. */
    private void lay(End a, End b, DoubleBinaryOperator land, RandomSource r) {
        int n = x.length;
        for (int i = 0; i < n; i += 4) ground[i] = land.applyAsDouble(x[i], z[i]);
        for (int i = 0; i < n; i++) if (i % 4 != 0) {
            int k = i - i % 4;
            ground[i] = k + 4 < n ? ground[k] + (ground[k + 4] - ground[k]) * (i % 4) / 4 : ground[k];
        }
        double[] lie = ground.clone();
        for (int k = 0; k < 3; k++) {
            lie = ease(lie, 60);
            for (int i = 0; i < n; i++) lie[i] = Math.max(lie[i], ground[i] - 5);
        }
        lie = ease(lie, 14);
        double sunk = 2 + 5 * r.nextDouble();
        for (int i = 0; i < n; i++) {
            double at = lie[i] + sunk, p = 1 - step(i / (double) LEAD), q = 1 - step((n - 1 - i) / (double) LEAD);
            y[i] = at * (1 - p - q) + a.y * p + b.y * q;
        }
        // Every crossing lifts its later part. Two close together share an arch.
        for (int j = 200; j < n - LEAD - 90; j += 4) {
            boolean under = false;
            for (int i = 0; i < j - 180 && !under; i += 4) under = Math.abs(x[i] - x[j]) < 3 && Math.abs(z[i] - z[j]) < 3;
            if (!under) continue;
            Arch last = arches.isEmpty() ? null : arches.getLast();
            if (last != null && j - last.at < 130) continue;
            double half = Math.min(150 + 110 * r.nextDouble(), n - 60 - j);
            arches.add(new Arch(j, half, half * (0.48 + 0.14 * r.nextDouble()), 0.7 * r.nextDouble() - 0.35));
        }
        double[] rise = new double[n];
        for (Arch arch : arches) for (int i = Math.max(0, (int) (arch.at - arch.half)); i <= Math.min(n - 1, arch.at + arch.half); i++) {
            double u = (i - arch.at) / arch.half;
            u += arch.lean * (1 - u * u);
            rise[i] = Math.max(rise[i], arch.height * (1 - u * u));
        }
        rise = ease(rise, 16);
        for (int i = 0; i < n; i++) y[i] += rise[i];
    }

    private static double step(double t) { t = Math.clamp(t, 0, 1); return t * t * (3 - 2 * t); }

    /** Gaussian smoothing; past its ends a line goes on as it ended. */
    private static double[] ease(double[] line, double size) {
        int reach = (int) (3 * size), n = line.length;
        double[] weight = new double[reach + 1], out = new double[n];
        double total = 0;
        for (int k = 0; k <= reach; k++) total += (weight[k] = Math.exp(-k * k / (2 * size * size))) * (k == 0 ? 1 : 2);
        for (int i = 0; i < n; i++) {
            double sum = weight[0] * line[i];
            for (int k = 1; k <= reach; k++) sum += weight[k] * (line[Math.max(0, i - k)] + line[Math.min(n - 1, i + k)]);
            out[i] = sum / total;
        }
        return out;
    }

    private static long key(int a, int b, int c) { return net.minecraft.core.BlockPos.asLong(a, b, c); }

    private double hash(int a, int b, int c) {
        long h = seed + a * 0x9E3779B97F4A7C15L + b * 0xC2B2AE3D27D4EB4FL + c * 0x165667B19E3779F9L;
        h = (h ^ h >>> 30) * 0xBF58476D1CE4E5B9L;
        h = (h ^ h >>> 27) * 0x94D049BB133111EBL;
        return ((h ^ h >>> 31) >>> 11) * 0x1.0p-53;
    }

    /** Smooth noise in space, 0..1. */
    private double noise(double px, double py, double pz, double size) {
        px /= size; py /= size; pz /= size;
        int i = (int) Math.floor(px), j = (int) Math.floor(py), k = (int) Math.floor(pz);
        double f = step(px - i), g = step(py - j), h = step(pz - k), sum = 0;
        for (int n = 0; n < 8; n++) sum += hash(i + (n & 1), j + (n >> 1 & 1), k + (n >> 2)) * ((n & 1) == 1 ? f : 1 - f) * ((n >> 1 & 1) == 1 ? g : 1 - g) * (n >> 2 == 1 ? h : 1 - h);
        return sum;
    }

    /** How far it turns within a ring's width of a place, in radians: a ring does not sit on a sharp bend. */
    private double bend(int at) {
        int i = Math.max(0, at - 12), j = Math.min(x.length - 1, at + 12);
        return Math.acos(Math.clamp(tx[i] * tx[j] + ty[i] * ty[j] + tz[i] * tz[j], -1, 1));
    }

    /** Blocks along the line to the nearest tear; negative inside one. */
    private double whole(double at) {
        double best = 1e9;
        for (Break b : breaks) best = Math.min(best, Math.abs(at - b.at) - b.half);
        return best;
    }

    // The ground ---------------------------------------------------------------------------------

    /** Blocks from the middle line to a column, where the tether lies low enough to have marked the land; SCAR where farther. */
    double away(int px, int pz) {
        if (px < west - SCAR || px > east + SCAR || pz < north - SCAR || pz > south + SCAR) return SCAR;
        int cx = Math.floorDiv(px, GRAIN), cz = Math.floorDiv(pz, GRAIN);
        double u = Math.floorMod(px, GRAIN) / (double) GRAIN, v = Math.floorMod(pz, GRAIN) / (double) GRAIN;
        return (mark(cx, cz) * (1 - u) + mark(cx + 1, cz) * u) * (1 - v) + (mark(cx, cz + 1) * (1 - u) + mark(cx + 1, cz + 1) * u) * v;
    }

    /** Whether it came down on something that stood at a column and reached up to {@code top}. */
    boolean hits(double px, double pz, double top) {
        if (px < west - 19 || px > east + 19 || pz < north - 19 || pz > south + 19) return false;
        for (int i : near(px - 19, pz - 19, px + 19, pz + 19))
            if ((x[i] - px) * (x[i] - px) + (z[i] - pz) * (z[i] - pz) < 19 * 19 && y[i] - 17 < top && whole(i) > 0) return true;
        return false;
    }

    /** Whether its middle line passes within so many blocks of a place, give or take a few. */
    boolean passes(int px, int pz, int reach) {
        return px > west - reach && px < east + reach && pz > north - reach && pz < south + reach && !near(px - reach, pz - reach, px + reach, pz + reach).isEmpty();
    }

    private float mark(int cx, int cz) {
        int side = TILE / GRAIN, i = Math.floorDiv(cx, side), j = Math.floorDiv(cz, side);
        return Squares.of(scars, key(i, 0, j), k -> scar(i * TILE, j * TILE))[Math.floorMod(cz, side) * side + Math.floorMod(cx, side)];
    }

    private float[] scar(int x0, int z0) {
        int side = TILE / GRAIN;
        float[] out = new float[side * side];
        IntArrayList near = near(x0 - SCAR, z0 - SCAR, x0 + TILE + SCAR, z0 + TILE + SCAR);
        for (int k = 0; k < out.length; k++) {
            double px = x0 + k % side * GRAIN, pz = z0 + k / side * GRAIN, best = SCAR * (double) SCAR;
            for (int m = 0; m < near.size(); m += 3) {
                int i = near.getInt(m);
                if (y[i] - ground[i] > LOW) continue;
                best = Math.min(best, (x[i] - px) * (x[i] - px) + (z[i] - pz) * (z[i] - pz));
            }
            out[k] = (float) Math.sqrt(best);
        }
        return out;
    }

    private IntArrayList near(double x0, double z0, double x1, double z1) {
        IntArrayList out = new IntArrayList();
        for (int j = Math.floorDiv((int) Math.floor(z0), CELL); j <= Math.floorDiv((int) Math.ceil(z1), CELL); j++)
            for (int i = Math.floorDiv((int) Math.floor(x0), CELL); i <= Math.floorDiv((int) Math.ceil(x1), CELL); i++) {
                IntArrayList cell = cells.get(key(i, 0, j));
                if (cell != null) out.addAll(cell);
            }
        return out;
    }

    /** The trench it struck and the banks thrown up beside it, long since softened. */
    double level(int px, int pz, double height, Noise land) {
        double d = away(px, pz);
        if (d >= SCAR) return height;
        double trench = d / 26, bank = (d - 48) / 17, uneven = land.at(px, pz, 45, 7301 + (salt & 7)), fade = 1 - step((d - 70) / 30);
        return height + fade * (-8 * Math.exp(-trench * trench) + (5.5 + 3.5 * uneven) * Math.exp(-bank * bank));
    }

    // Its blocks ----------------------------------------------------------------------------------

    private static final int NONE = 0, STRAND = 1, SHEET = 2, HOOP = 3, EDGE = 4, HEART = 5, CLAW = 6;

    /** What is at a place {@code u} across and {@code v} up from the line at {@code at}. */
    private int part(double at, double u, double v) {
        double q = Math.hypot(u, v);
        if (q > REACH) return NONE;
        double e = whole(at);
        if (e < -14) return NONE;
        int found = NONE;
        int torn = 0;
        if (e < 80) for (int k = 0; k < breaks.size(); k++) if (Math.abs(Math.abs(at - breaks.get(k).at) - breaks.get(k).half - e) < 1e-6) torn = k * 2 + (at > breaks.get(k).at ? 1 : 0);
        double a = Math.atan2(v, u);
        for (int k = 0; k < STRANDS; k++) {
            double turned = at * wound + k * 2 * Math.PI / STRANDS, left = 1e9, splay = 0;
            if (e < 130) {
                // Each strand tore at its own place, and springs outward there.
                left = e - 45 * hash(k, torn, 11);
                double open = Math.max(0, 1 - left / 60);
                splay = open * open * (3 + 8 * hash(k, torn, 12));
            }
            double cu = (RING + splay) * Math.cos(turned), cv = (RING + splay) * Math.sin(turned) - splay * 0.7, d = Math.hypot(u - cu, v - cv);
            if (left < 16) {
                // The strand comes apart into its wires, each of its own length.
                double open = Math.max(0, 1 - left / 16);
                for (int w = 0; w < 7; w++) {
                    double wa = w * Math.PI / 3 + turned, out = w == 0 ? 0 : 3.3 + 2.6 * open * hash(k * 7 + w, torn, 13), thin = 2.15 - 0.3 * Math.min(1, open);
                    if (left > -13 * hash(k * 7 + w, torn, 14) && Math.hypot(u - cu - out * Math.cos(wa), v - cv - out * Math.sin(wa)) < thin) found = w == 0 ? HEART : STRAND;
                }
                continue;
            }
            if (d < THICK) {
                found = d < 2.2 ? HEART : d > 4.3 && Math.floorMod((int) Math.floor(at / 2) + k * 4, 13) == 0 ? HOOP : STRAND;
                break;
            }
            // Skin clings to the strands, reaching out from each as far as it has lasted there.
            if (q > INNER && q < OUTER && left > 62) {
                double off = Math.IEEEremainder(a - turned, 2 * Math.PI);
                double lasts = 1.7 * noise(at, k * 40 + (off > 0 ? 20 : 0), 0, 34) - 0.62 + 0.35 * (noise(at, k * 40 + (off > 0 ? 20 : 0), 9, 7) - 0.5);
                if (Math.abs(off) < 0.3 + Math.max(0, lasts)) found = SHEET;
            }
        }
        if (found == NONE || found == SHEET) for (int c = 0; c < clamps.length; c++) {
            double along = Math.abs(at - clamps[c]);
            if (along > 9) continue;
            double sector = (a + Math.PI) / (2 * Math.PI) * 6 + hash(c, 0, 21), across = Math.abs(sector - Math.floor(sector) - 0.5);
            int jaw = Math.floorMod((int) Math.floor(sector), 6);
            // The ring itself, and six jaws on it, some of them gone. Their tips are blunt, so that no block of one stands alone.
            if (along < 2.6 && q > 14.4 && q < 17.6) found = EDGE;
            if (hash(jaw, c, 22) > 0.24 && across < 0.45) {
                double tall = 17.5 + Math.min(10, 12 * Math.max(0, 1 - Math.pow(across * 2.1, 1.4))) * (1 - 0.75 * Math.max(0, along - 1.5) / 7.5);
                if (q > 14.5 && q < tall) found = across > 0.33 || along > 7 ? EDGE : CLAW;
            }
        }
        return found;
    }

    private BlockState state(int part, int px, int py, int pz) {
        double wear = 0.65 * noise(px, py, pz, 17) + 0.35 * noise(px, py, pz, 6), grain = hash(px, py ^ 0x5555, pz);
        double rusty = 0.74 - 0.12 * decay.salt() + 0.03 * decay.dust();
        if ((part == STRAND || part == SHEET || part == HOOP) && wear > rusty) return wear > rusty + 0.07 && grain < 0.3 ? RUST_PALE : RUST;
        return switch (part) {
            case HOOP -> BAND;
            case HEART -> CORE;
            case SHEET -> grain < 0.25 + (wear - 0.45) ? SKIN_WORN : SKIN;
            case EDGE -> JAW_EDGE;
            case CLAW -> JAW;
            default -> wear < 0.42 ? HULL[1] : grain < 0.12 + 0.5 * Math.max(0, wear - 0.5) ? HULL[2] : grain > 0.93 ? HULL[3] : HULL[0];
        };
    }

    private static final int UP = 13, WIDE = 20;

    /** The blocks of a cube, by {@code (y * 16 + z) * 16 + x}, null where there is nothing of it; empty for none at all. */
    BlockState[] cube(int cx, int cy, int cz) {
        Cube key = new Cube(this, key(cx, cy, cz));
        BlockState[] made = CUBES.get(key);
        if (made != null) return made;
        made = make(cx << 4, cy << 4, cz << 4);
        if (CUBES.size() > KEPT) CUBES.clear();
        CUBES.put(key, made);
        return made;
    }

    private BlockState[] make(int x0, int y0, int z0) {
        IntArrayList close = near(x0 - REACH - 4, z0 - REACH - 4, x0 + 20 + REACH, z0 + 20 + REACH);
        boolean[] on = new boolean[x.length];
        int least = x.length, most = -1;
        for (int i : close) {
            double reach = REACH + 3;
            if (x[i] < x0 - 1 - reach || x[i] > x0 + 17 + reach || z[i] < z0 - 1 - reach || z[i] > z0 + 17 + reach || y[i] < y0 - 1 - reach || y[i] > y0 + 16 + UP + reach) continue;
            on[i] = true; least = Math.min(least, i); most = Math.max(most, i);
        }
        if (most < 0) return EMPTY;
        // Two layers about the cube on every side; more over it where creepers may hang down into it.
        boolean creepers = decay.climbers() > 0.3;
        int high = WIDE + (creepers ? UP : 0);
        byte[] parts = new byte[WIDE * WIDE * high];
        for (int from = least; from <= most; from++) {
            if (!on[from]) continue;
            int to = from;
            // In short pieces, as a tight bend can pass a cube twice in one run.
            while (to + 1 <= most && on[to + 1] && to - from < 60) to++;
            trace(parts, x0 - 2, y0 - 2, z0 - 2, high, from, to);
            from = to;
        }
        BlockState[] out = new BlockState[4096];
        boolean any = false;
        double green = decay.green(), damp = Math.max(decay.moss(), decay.roots());
        boolean mossy = damp > 0.3;
        for (int py = 0; py < 16; py++) for (int pz = 0; pz < 16; pz++) for (int px = 0; px < 16; px++) {
            int at = ((py + 2) * WIDE + pz + 2) * WIDE + px + 2, bx = x0 + px, by = y0 + py, bz = z0 + pz, over = at + WIDE * WIDE;
            BlockState state = null;
            if (parts[at] != NONE) {
                if (crumb(parts, at)) continue;
                state = state(parts[at], bx, by, bz);
                if (parts[over] == NONE) { BlockState soil = soil(bx, by, bz, green, mossy); if (soil != null) state = soil; }
            } else if (creepers && hash(bx, 77, bz) < 0.4) {
                state = vine(parts, at, bx, by, bz);
            }
            if (state != null) { out[(py << 4 | pz) << 4 | px] = state; any = true; }
        }
        return any ? out : EMPTY;
    }

    /** Whether a block touches nothing, or only one that touches nothing else: a splinter of a wire's end. Both of a pair find the same. */
    private static boolean crumb(byte[] parts, int at) {
        int[] steps = {1, -1, WIDE, -WIDE, WIDE * WIDE, -WIDE * WIDE};
        int other = -1, more = 0;
        for (int s : steps) if (parts[at + s] != NONE) { if (other >= 0) return false; other = at + s; }
        if (other < 0) return true;
        for (int s : steps) if (other + s != at && parts[other + s] != NONE) more++;
        return more == 0;
    }

    /** Soil and what grows on it, on what faces up and has kept some. */
    private BlockState soil(int px, int py, int pz, double green, boolean mossy) {
        double lies = 0.7 * noise(px, py, pz, 21) + 0.3 * noise(px, py, pz, 5);
        if (lies < 0.66 - 0.24 * green) return null;
        return mossy ? MOSS : lies > 0.62 && green > 0.35 ? TURF : DIRT;
    }

    /** A plant for the open block over one of its soils, or null. */
    private BlockState plant(BlockState soil, int px, int py, int pz) {
        double pick = hash(px, py ^ 0x2222, pz);
        if (soil == MOSS) return pick < 0.18 ? CARPET : pick < 0.3 ? GRASS : pick < 0.36 ? FERN : null;
        if (soil == TURF) return pick < 0.35 ? GRASS : null;
        return soil == DIRT && pick < 0.05 + 0.1 * decay.green() ? pick < 0.03 ? DEAD_BUSH : GRASS : null;
    }

    /** Creepers down from its overhangs: each hangs from one that clings to the side of a block. */
    private BlockState vine(byte[] parts, int at, int px, int py, int pz) {
        int[] sides = {-WIDE, 1, WIDE, -1};
        net.minecraft.world.level.block.state.properties.BooleanProperty[] faces = {VineBlock.NORTH, VineBlock.EAST, VineBlock.SOUTH, VineBlock.WEST};
        for (int up = 0, here = at; up < UP && here < parts.length; up++, here += WIDE * WIDE) {
            if (parts[here] != NONE) return null;
            for (int s = 0; s < 4; s++) if (parts[here + sides[s]] != NONE) {
                double grows = noise(px, py + up, pz, 15);
                return grows > 0.94 - 0.36 * decay.climbers() && up < 1 + UP * hash(px, 78, pz) ? Blocks.VINE.defaultBlockState().setValue(faces[s], true) : null;
            }
        }
        return null;
    }

    /** Marks what one run of the line, bounds included, puts in a box. */
    private void trace(byte[] parts, int x0, int y0, int z0, int high, int from, int to) {
        for (int pz = 0; pz < WIDE; pz++) for (int px = 0; px < WIDE; px++) {
            double bx = x0 + px + 0.5, bz = z0 + pz + 0.5;
            int i = -1;
            for (int py = 0; py < high; py++) {
                double by = y0 + py + 0.5;
                if (i < 0) {
                    double best = 1e18;
                    for (int k = from; k <= to; k += 3) { double d = far(k, bx, by, bz); if (d < best) { best = d; i = k; } }
                }
                double d = far(i, bx, by, bz);
                for (boolean moved = true; moved; ) {
                    moved = false;
                    if (i < to) { double e = far(i + 1, bx, by, bz); if (e < d) { d = e; i++; moved = true; continue; } }
                    if (i > from) { double e = far(i - 1, bx, by, bz); if (e < d) { d = e; i--; moved = true; } }
                }
                if (d > (REACH + 1) * (REACH + 1)) continue;
                double dx = bx - x[i], dy = by - y[i], dz = bz - z[i], along = dx * tx[i] + dy * ty[i] + dz * tz[i];
                // Past the end of the stretch its neighbour goes on.
                if (i == 0 && along < -0.6 || i == x.length - 1 && along > 0.6) continue;
                if (Math.abs(along) > 1.3) continue;
                if (plain[i] && d > 18.5 * 18.5) continue;
                int part = part(i + Math.clamp(along, -1, 1), dx * sx[i] + dz * sz[i], dx * ux[i] + dy * uy[i] + dz * uz[i]);
                if (part != NONE) parts[(py * WIDE + pz) * WIDE + px] = (byte) part;
            }
        }
    }

    private double far(int i, double px, double py, double pz) { return (x[i] - px) * (x[i] - px) + (y[i] - py) * (y[i] - py) + (z[i] - pz) * (z[i] - pz); }

    /** The plant over a block of it, if the block above is free. */
    BlockState over(BlockState below, int px, int py, int pz) { return below == null ? null : plant(below, px, py, pz); }

    /** It is no higher than this over a square of columns, bounds included; or Integer.MIN_VALUE. */
    int top(int x0, int z0, int x1, int z1) {
        double top = -1e9;
        int r = REACH + 2;
        if (x1 < west - r || x0 > east + r || z1 < north - r || z0 > south + r) return Integer.MIN_VALUE;
        for (int i : near(x0 - r, z0 - r, x1 + r, z1 + r)) if (x[i] >= x0 - r && x[i] <= x1 + r && z[i] >= z0 - r && z[i] <= z1 + r) top = Math.max(top, y[i]);
        return top < -1e8 ? Integer.MIN_VALUE : (int) Math.ceil(top) + REACH + 1;
    }

    /** Lowest it can reach over a square of columns. */
    int bottom(int x0, int z0, int x1, int z1) {
        double low = 1e9;
        int r = REACH + 2;
        for (int i : near(x0 - r, z0 - r, x1 + r, z1 + r)) if (x[i] >= x0 - r && x[i] <= x1 + r && z[i] >= z0 - r && z[i] <= z1 + r) low = Math.min(low, y[i]);
        return (int) Math.floor(low) - REACH - 1;
    }

    /** Far off: its tube, in voxels too wide for the strands. */
    void far(int v, int x0, int y0, int z0, int height, io.github.pirut.chunks3.gen.Built.Voxels out) {
        int wide = 16 * v;
        double r = Math.max(15.5, 0.6 * v);
        double green = decay.green();
        boolean mossy = Math.max(decay.moss(), decay.roots()) > 0.3;
        IntArrayList close = near(x0 - r, z0 - r, x0 + wide + r, z0 + wide + r);
        for (int m = 0; m < close.size(); m++) {
            int i = close.getInt(m);
            if (i % Math.max(2, v / 2) != 0 || whole(i) < 20) continue;
            for (int vy = Math.max(0, (int) Math.floor((y[i] - r - y0) / v)); vy <= Math.min(height - 1, (int) Math.floor((y[i] + r - y0) / v)); vy++)
                for (int vz = Math.max(0, (int) Math.floor((z[i] - r - z0) / v)); vz <= Math.min(15, (int) Math.floor((z[i] + r - z0) / v)); vz++)
                    for (int vx = Math.max(0, (int) Math.floor((x[i] - r - x0) / v)); vx <= Math.min(15, (int) Math.floor((x[i] + r - x0) / v)); vx++) {
                        double bx = x0 + (vx + 0.5) * v, by = y0 + (vy + 0.5) * v, bz = z0 + (vz + 0.5) * v;
                        if (far(i, bx, by, bz) > r * r) continue;
                        BlockState soil = by > y[i] + r - 1.2 * v - 2 ? soil((int) bx, (int) by, (int) bz, green, mossy) : null;
                        out.set(vx, vy, vz, soil != null ? soil : HULL[0]);
                    }
        }
    }
}
