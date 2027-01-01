package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/**
 * One radio dish of the old world, as the ages left it. The reflector is a true paraboloid of panels on ribs, turned to
 * where it last looked; what carries it depends on its kind and size. The seed and its place draw what it has met: it
 * stands, its head has dropped, a part has torn off, it lies beside its mount, or only the mount is left.
 */
final class Dish {
    enum Kind { ALTAZ, EQUATORIAL, OFFSET, RADOME, FIXED, TROUGH, BOWL, PAD }
    enum Fate { STANDING, NODDING, TORN, FALLEN, BARE }

    private static final BlockState AIR = Masonry.AIR, WHITE = Ruin.named("white_concrete"), CHALK = Blocks.CALCITE.defaultBlockState(), GREY = Ruin.named("light_gray_concrete"),
            DUSTY = Blocks.DIORITE.defaultBlockState(), RUST = Ruin.named("brown_terracotta"), GRANITE = Blocks.GRANITE.defaultBlockState(), STEEL = Ruin.named("gray_concrete"),
            WORKS = Blocks.POLISHED_DEEPSLATE.defaultBlockState(), PLINTH = Blocks.SMOOTH_STONE.defaultBlockState(), CRACKED = Blocks.COBBLESTONE.defaultBlockState(),
            MOSS = Blocks.MOSS_BLOCK.defaultBlockState(), SOIL = Blocks.COARSE_DIRT.defaultBlockState(), BARS = Blocks.IRON_BARS.defaultBlockState(), RUSTED_BARS = Ruin.named("waxed_exposed_copper_bars"),
            LADDER = Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, Direction.SOUTH), BARREL = Blocks.BARREL.defaultBlockState();
    private static final BooleanProperty[] SIDES = {BlockStateProperties.NORTH, BlockStateProperties.EAST, BlockStateProperties.SOUTH, BlockStateProperties.WEST};
    private static final Direction[] WAYS = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};

    final int x, z;
    final Kind kind;
    /** Metres across, and half of it. */
    final double size, R;
    final Fate fate;
    private final long key;
    private final Noise noise;
    private final Decay decay;
    /** Where it looks: degrees about and up from the level, in radians. Which way it fell. The share of its panels that are gone. */
    private final double heading, up, fall, lost, rust, lat;
    /** Focal length. */
    private final double f;
    /** How low the cup of a bowl was hung, once it is built near. */
    private double hung = Double.NaN;
    private final int ribs;

    /** @param array what the dishes of one place have in common: they worked as one, and stopped as one */
    Dish(int x, int z, Kind kind, double size, double lat, long array, double worn, Noise noise, Decay decay) {
        this.x = x; this.z = z; this.kind = kind; this.size = size; this.noise = noise; this.decay = decay; this.lat = Math.toRadians(lat);
        R = size / 2;
        key = x * 31L + z;
        // A few broke loose since and turned with the wind.
        boolean loose = roll(1) < 0.16;
        heading = 2 * Math.PI * noise.hash(array, 1, 601) + (loose ? 2 * Math.PI * roll(2) : 0.05 * (roll(2) - 0.5));
        double rise = 0.55 + 0.75 * noise.hash(array, 2, 601) + (loose ? 0.5 * (roll(3) - 0.5) : 0.04 * (roll(3) - 0.5));
        fall = 2 * Math.PI * roll(4);
        rust = Math.clamp(0.08 + 0.4 * roll(5) + 0.5 * decay.salt() - 0.22 * decay.dust(), 0.05, 0.9);
        f = size * (0.34 + 0.07 * noise.hash(array, 3, 601));
        ribs = size < 9 ? 6 : size < 20 ? 8 : size < 40 ? 12 : 16;
        double r = 0.62 * roll(6) + 0.3 * worn + 0.45 * decay.toll();
        boolean turns = kind == Kind.ALTAZ || kind == Kind.EQUATORIAL || kind == Kind.OFFSET;
        // The largest are landmarks: too much of them to be gone without a trace.
        double end = size > 60 ? Math.min(r, 0.6) : r;
        fate = !turns || end < 0.38 ? Fate.STANDING : end < 0.47 ? (kind == Kind.ALTAZ ? Fate.NODDING : Fate.STANDING) : end < 0.62 ? Fate.TORN : end < 0.8 ? Fate.FALLEN : Fate.BARE;
        up = fate == Fate.NODDING ? -0.12 + 0.3 * roll(7) : rise;
        lost = Math.clamp(0.04 + 0.5 * r * (0.5 + roll(8)), 0.04, 0.62);
    }

    private double roll(int n) { return noise.hash(key, n, 602); }
    /** How far from its foot any of it may lie. */
    int wide() { return (int) (switch (kind) { case BOWL -> 250; case TROUGH, FIXED, RADOME -> R + 12; case PAD -> 9; default -> 1.75 * size + 14; }); }
    /** How far it reaches above its foot. */
    int high() { return (int) (switch (kind) { case BOWL -> 190; case PAD -> 6; default -> 1.6 * size + 14; }); }
    /** How far round its foot the ground was kept bare, and under it little grows yet. */
    double yard() { return kind == Kind.BOWL ? 153 : kind == Kind.PAD ? 4 : kind == Kind.TROUGH ? 12 : 0.55 * size + 2; }
    String plan() { return String.format(Locale.ROOT, "%s %.0f m, %s, looks %.0f up %.0f, %.0f%% of its panels gone", kind, size, fate, Math.toDegrees(heading), Math.toDegrees(up), 100 * lost); }

    // Vectors, as x, y, z ------------------------------------------------------------------------

    private static double[] v(double a, double b, double c) { return new double[]{a, b, c}; }
    private static double[] add(double[] a, double[] d, double t) { return v(a[0] + d[0] * t, a[1] + d[1] * t, a[2] + d[2] * t); }
    private static double dot(double[] a, double[] b) { return a[0] * b[0] + a[1] * b[1] + a[2] * b[2]; }
    private static double[] cross(double[] a, double[] b) { return v(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]); }
    private static double[] unit(double[] a) { double l = Math.sqrt(dot(a, a)); return v(a[0] / l, a[1] / l, a[2] / l); }
    private static double[] look(double heading, double up) { return v(Math.cos(up) * Math.cos(heading), Math.sin(up), Math.cos(up) * Math.sin(heading)); }
    /** A level direction square to a beam. */
    private static double[] side(double[] beam, double heading) { return v(-Math.sin(heading), 0, Math.cos(heading)); }

    // Drawing ------------------------------------------------------------------------------------

    private Masonry pile;
    private Turbine.Ground ground;
    private int base;

    /** Heights come from a coarser map for the far view, which needs no ladders and vines either. */
    synchronized Masonry build(Turbine.Ground ground, boolean near) {
        this.ground = ground;
        base = (int) Math.round(ground.at(x, z));
        pile = new Masonry(base);
        switch (kind) {
            case ALTAZ, OFFSET -> { if (size < 36) pedestal(near); else alidade(near); }
            case EQUATORIAL -> polar();
            case RADOME -> radome();
            case FIXED -> fixed();
            case TROUGH -> trough();
            case BOWL -> bowl(near);
            case PAD -> pad(0.85);
        }
        if (near && kind != Kind.PAD) vines();
        connect();
        Masonry made = pile;
        pile = null; this.ground = null;
        made.sweep((px, pz) -> (int) Math.round(ground.at(px, pz)));
        return made.sorted();
    }

    private void put(double px, double py, double pz, BlockState is) { pile.put((int) Math.floor(px), (int) Math.floor(py), (int) Math.floor(pz), is); }
    private BlockState at(double px, double py, double pz) { return pile.get((int) Math.floor(px), (int) Math.floor(py), (int) Math.floor(pz)); }

    /** Painted steel: pale, with rust in long runs from the joints down. */
    private BlockState steel(double px, double py, double pz) {
        double q = noise.even(px * 1.2 + 0.6 * pz + key % 701, py / 4, 4.5, 603), speck = noise.hash((long) Math.floor(px) * 7 + (long) Math.floor(py), (long) Math.floor(pz), 604);
        if (q < 0.5 * rust) return speck < 0.8 ? RUST : GRANITE;
        if (q < 0.5 * rust + 0.06) return GRANITE;
        return q > 0.55 + 0.3 * rust ? WHITE : speck < 0.9 ? GREY : STEEL;
    }
    private BlockState bars(double px, double py, double pz) { return noise.even(px + pz, py, 4, 605) < rust ? RUSTED_BARS : BARS; }

    private interface Stuff { BlockState at(double x, double y, double z); }
    /** A straight beam. A thin one is a single file of blocks that share faces, a thick one as round as blocks allow. */
    private void beam(double[] a, double[] b, double radius, Stuff of) {
        double[] d = add(b, a, -1);
        double len = Math.max(0.5, Math.sqrt(dot(d, d)));
        if (radius < 0.9) {
            int[] was = null;
            for (double t = 0; t <= len; t += 0.2) {
                int[] c = {(int) Math.floor(a[0] + d[0] * t / len), (int) Math.floor(a[1] + d[1] * t / len), (int) Math.floor(a[2] + d[2] * t / len)};
                if (was == null) set(was = c, of);
                else for (int axis : new int[]{0, 2, 1}) while (was[axis] != c[axis]) { was[axis] += Integer.signum(c[axis] - was[axis]); set(was, of); }
            }
            return;
        }
        int r = (int) Math.ceil(radius);
        for (double t = 0; t <= len; t += 0.45) {
            double px = a[0] + d[0] * t / len, py = a[1] + d[1] * t / len, pz = a[2] + d[2] * t / len;
            for (int dy = -r; dy <= r; dy++) for (int dz = -r; dz <= r; dz++) for (int dx = -r; dx <= r; dx++) {
                double ex = Math.floor(px) + dx + 0.5 - px, ey = Math.floor(py) + dy + 0.5 - py, ez = Math.floor(pz) + dz + 0.5 - pz;
                if (ex * ex + ey * ey + ez * ez <= radius * radius) set(new int[]{(int) Math.floor(px) + dx, (int) Math.floor(py) + dy, (int) Math.floor(pz) + dz}, of);
            }
        }
    }
    private void set(int[] c, Stuff of) {
        BlockState there = pile.get(c[0], c[1], c[2]), is = of.at(c[0], c[1], c[2]);
        // Thin stuff never takes the place of thick.
        if (is == null || there != null && !there.isAir() && !(grille(there) && !grille(is))) return;
        pile.put(c[0], c[1], c[2], is);
    }
    private static boolean grille(BlockState s) { return s.is(BARS.getBlock()) || s.is(RUSTED_BARS.getBlock()); }
    private double lie(double px, double pz) { return ground.at(px, pz) + 1; }

    /** Concrete from under the ground to a height, its edge broken. */
    private void footing(double cx, double cz, double r, int top, boolean square) {
        int n = (int) Math.ceil(r);
        for (int dz = -n; dz <= n; dz++) for (int dx = -n; dx <= n; dx++) {
            double d = square ? Math.max(Math.abs(dx), Math.abs(dz)) : Math.hypot(dx, dz);
            if (d > r) continue;
            int px = (int) Math.floor(cx) + dx, pz = (int) Math.floor(cz) + dz, g = (int) Math.round(ground.at(px, pz));
            if (d > r - 1 && noise.hash(px, pz, 606) < 0.18) continue;
            for (int y = Math.min(g, top) - 1; y <= top; y++) pile.put(px, y, pz, noise.hash(px * 5L + y, pz, 607) < 0.22 ? CRACKED : PLINTH);
        }
    }

    // The reflector ------------------------------------------------------------------------------

    /** Which part of it is there, by blocks across the two ways of its face. */
    private interface Part { boolean at(double u, double w); }

    /** One reflector as it hangs or lies: its middle, its beam, and two ways across its face. */
    private final class Face {
        final double[] middle, beam, across, down;
        final double off;
        Face(double[] middle, double[] beam, double[] across) {
            this.middle = middle; this.beam = beam; this.across = across; down = cross(beam, across);
            // The arm of an offset dish hangs on its lower side, so the curve deepens away from there.
            off = kind == Kind.OFFSET ? 0.54 * size : 0;
        }
        double curve(double u, double w) { return (u * u + (w + off) * (w + off) - off * off) / (4 * (off > 0 ? 0.6 * size : f)); }
        double[] at(double u, double w, double s) { return add(add(add(middle, across, u), down, w), beam, s); }
    }

    /** How deep the ribs are behind the panels. */
    private double depth(double r) { return size < 9 ? 1.1 : 1.2 + 0.09 * size * Math.pow(Math.max(0, 1 - r / (R + 1)), 0.8); }

    private void reflect(Face face, Part part, boolean feed) {
        double off = face.off, focal = off > 0 ? 0.6 * size : f, wide = 1.2 * R + depth(0) + 3;
        int x0 = (int) Math.floor(face.middle[0] - wide), x1 = (int) Math.ceil(face.middle[0] + wide), y0 = (int) Math.floor(face.middle[1] - wide), y1 = (int) Math.ceil(face.middle[1] + wide),
                z0 = (int) Math.floor(face.middle[2] - wide), z1 = (int) Math.ceil(face.middle[2] + wide);
        double ring = Math.max(2.2, size / 11), chord = size >= 20 ? 0.62 : 0.5;
        for (int pz = z0; pz <= z1; pz++) for (int px = x0; px <= x1; px++) for (int py = y0; py <= y1; py++) {
            double dx = px + 0.5 - face.middle[0], dy = py + 0.5 - face.middle[1], dz = pz + 0.5 - face.middle[2];
            double u = dx * face.across[0] + dy * face.across[1] + dz * face.across[2], w = dx * face.down[0] + dy * face.down[1] + dz * face.down[2], r = Math.sqrt(u * u + w * w);
            if (r > R + 0.3) continue;
            double s = dx * face.beam[0] + dy * face.beam[1] + dz * face.beam[2], gu = u / (2 * focal), gw = (w + off) / (2 * focal), g = Math.sqrt(1 + gu * gu + gw * gw), dist = (s - face.curve(u, w)) / g, deep = depth(r);
            if (dist > 1 || dist < -deep - 1 || !part.at(u, w)) continue;
            double nx = (face.beam[0] - gu * face.across[0] - gw * face.down[0]) / g, ny = (face.beam[1] - gu * face.across[1] - gw * face.down[1]) / g, nz = (face.beam[2] - gu * face.across[2] - gw * face.down[2]) / g;
            double half = 0.5 * (Math.abs(nx) + Math.abs(ny) + Math.abs(nz)) * 0.86;
            BlockState there = pile.get(px, py, pz);
            if (Math.abs(dist) <= half) {
                int n = (int) (r / ring), many = Math.max(6, 6 * (1 << (int) Math.ceil(Math.log(Math.max(1, n)) / Math.log(2))));
                int m = (int) Math.floor((Math.atan2(w, u) / (2 * Math.PI) + 0.5) * many);
                double patch = noise.even(u + key % 997, w, 0.42 * size + 2, 610);
                // Panels went singly and in swathes; those near the rim went first.
                if (0.62 * patch + 0.28 * noise.hash(key + n * 131L, m, 611) + 0.1 * (1 - r / R) < lost) { if (there == null && r < R - 2) continue; continue; }
                if (there != null && !there.isAir() && !grille(there)) continue;
                pile.put(px, py, pz, panel(n, m, u, w, py, ny));
                continue;
            }
            if (dist > 0 || there != null && !there.isAir()) continue;
            // Ribs run out from the middle, tied by rings.
            double turn = Math.atan2(w, u) / (2 * Math.PI) * ribs, from = Math.abs(turn - Math.round(turn)) / ribs * 2 * Math.PI * r;
            boolean low = dist < -deep + 1.1, rib = from < chord, hoop = size >= 12 && low && (Math.abs(r - 0.34 * R) < 0.6 || Math.abs(r - 0.66 * R) < 0.6 || Math.abs(r - 0.96 * R) < 0.7);
            if (r < 0.09 * size && size >= 9) pile.put(px, py, pz, noise.hash(px, pz + 31L * py, 612) < 0.3 ? WORKS : steel(px, py, pz));
            else if (rib && (low || dist > -half - 1) || hoop) pile.put(px, py, pz, size < 12 ? bars(px, py, pz) : steel(px, py, pz));
            else if (rib && Math.floorMod((int) Math.floor(r / 2.2) + (int) Math.floor(-dist / 1.4), 2) == 0) pile.put(px, py, pz, bars(px, py, pz));
        }
        if (feed) feed(face, part);
    }

    private BlockState panel(int n, int m, double u, double w, int py, double lies) {
        double tone = noise.hash(key + n * 977L, m, 613), stain = noise.even(u * 1.6, w * 1.6, 5, 614), speck = noise.hash((long) Math.floor(u * 2) * 91 + py, (long) Math.floor(w * 2), 615);
        // What blew in lies where the bowl lies level.
        double lowest = Math.hypot(u, w) / R;
        if (lies > 0.72 && lowest < 0.75 && noise.even(u, w, 0.2 * size + 2, 616) < 0.75 * decay.green() * (1 - decay.dust()) * (1.1 - lowest)) return speck < 0.8 ? MOSS : SOIL;
        if (stain < 0.34 * rust) return speck < 0.35 ? RUST : speck < 0.6 ? GRANITE : GREY;
        if (stain > 0.88) return speck < 0.7 ? GREY : DUSTY;
        return tone < 0.72 ? WHITE : tone < 0.9 ? CHALK : GREY;
    }

    /** The legs over the face, what they hold up at the focus, and the horn in the middle. */
    private void feed(Face face, Part part) {
        double focus = 0.9 * f, thick = size >= 60 ? 1.2 : 0.5;
        if (kind == Kind.OFFSET) {
            // One great arm up from the lower edge, bent over to the focus.
            double w0 = -R + 1, top = 0.6 * size - face.off * face.off / (2.4 * size), reach = 0.3 + 0.7 * Math.min(1, 1.35 * roll(20));
            double[] foot = face.at(0, w0, face.curve(0, w0) - 1), elbow = face.at(0, -face.off - 0.12 * size, 0.5 * top), head = face.at(0, -face.off - 0.02 * size, top);
            for (double d : new double[]{-4, 4}) {
                beam(add(foot, face.across, 1.6 * d), add(elbow, face.across, d), 0.95, this::steel);
                if (reach > 0.55) beam(add(elbow, face.across, d), add(head, face.across, d), 0.95, this::steel);
            }
            for (double t = 0.1; t < (reach > 0.55 ? 2 : 1); t += 0.16) {
                double[] a = t < 1 ? add(foot, add(elbow, foot, -1), t) : add(elbow, add(head, elbow, -1), t - 1), b = t < 0.84 ? add(foot, add(elbow, foot, -1), t + 0.16) : a;
                double d = t < 1 ? 6.4 - 2.4 * t : 4;
                beam(add(a, face.across, -d), add(b, face.across, d), 0.5, this::bars);
                beam(add(a, face.across, -d), add(a, face.across, d), 0.5, this::steel);
            }
            if (reach > 0.55) {
                for (double a = -5; a <= 5; a += 0.5) for (double b = -3; b <= 3; b += 0.5) for (double c = -3; c <= 3; c += 0.5) { double[] p = add(add(add(head, face.across, a), face.down, b), face.beam, c); put(p[0], p[1], p[2], steel(p[0], p[1], p[2])); }
            }
            return;
        }
        if (size < 7 && roll(21) < 0.4) return;
        int legs = size < 9 || roll(22) < 0.3 ? 3 : 4, hold = 0;
        double r = R * (0.5 + 0.14 * roll(23)), turn = roll(24);
        double[] head = face.at(0, 0, focus);
        for (int k = 0; k < legs; k++) {
            double a = 2 * Math.PI * (k + turn) / legs, u = r * Math.cos(a), w = r * Math.sin(a);
            if (!part.at(u, w)) continue;
            double left = roll(25 + k) < 0.75 - 0.45 * lost ? 1 : 0.25 + 0.5 * roll(30 + k);
            if (left == 1) hold++;
            double[] foot = face.at(u, w, face.curve(u, w));
            beam(foot, add(foot, add(head, foot, -1), left), thick, size < 15 ? this::bars : this::steel);
        }
        double horn = Math.max(0.5, 0.035 * size);
        if (part.at(0, 0)) beam(face.at(0, 0, -1), face.at(0, 0, 0.13 * size), horn, (a, b, c) -> noise.hash((long) a * 3 + (long) b, (long) c, 617) < 0.3 ? WORKS : steel(a, b, c));
        if (hold < 2) return;
        double mirror = Math.max(0.8, 0.055 * size);
        for (double a = -mirror; a <= mirror; a += 0.5) for (double b = -mirror; b <= mirror; b += 0.5) if (a * a + b * b <= mirror * mirror) for (double c = 0; c <= (size < 20 ? 0 : 1); c += 0.5) {
            double[] p = add(add(add(head, face.across, a), face.down, b), face.beam, c);
            put(p[0], p[1], p[2], c > 0 ? steel(p[0], p[1], p[2]) : GREY);
        }
    }

    /** The edge a reflector tore along: what is on one side of it hangs, the rest lies below. */
    private boolean kept(double u, double w) {
        double a = 2 * Math.PI * roll(40), cut = R * (0.05 + 0.5 * roll(41));
        return u * Math.cos(a) + w * Math.sin(a) < cut + 0.16 * size * noise.at(u + key % 811, w, 0.2 * size + 2, 618);
    }

    /** Hangs the reflector before the point it turned on, or lays it on the ground, as its fate has it. */
    private void hang(double[] axis, double[] beam, double[] across, double out) {
        Part all = (u, w) -> true;
        if (fate == Fate.STANDING || fate == Fate.NODDING || fate == Fate.TORN) {
            double[] middle = add(axis, beam, out);
            beam(add(axis, beam, -0.06 * size), middle, Math.max(0.5, 0.055 * size), this::steel);
            Face face = new Face(middle, beam, across);
            reflect(face, fate == Fate.TORN ? this::kept : all, true);
            if (fate == Fate.TORN) {
                // The torn piece below the edge it came from, face up or over.
                double a = 2 * Math.PI * roll(40);
                double[] edge = face.at(0.7 * R * Math.cos(a), 0.7 * R * Math.sin(a), 0);
                double away = Math.atan2(edge[2] - axis[2], edge[0] - axis[0]) + 0.5 * (roll(42) - 0.5);
                ground(x + (0.35 + 0.35 * roll(43)) * size * Math.cos(away), z + (0.35 + 0.35 * roll(43)) * size * Math.sin(away), away, (u, w) -> !kept(u, w), false);
            }
        } else if (fate == Fate.FALLEN) ground(x + (0.68 + 0.2 * roll(44)) * size * Math.cos(fall), z + (0.68 + 0.2 * roll(44)) * size * Math.sin(fall), fall, all, roll(45) < 0.5);
        else {
            // Only what nobody could carry off.
            double a = fall + Math.PI * roll(46);
            ground(x + 0.7 * size * Math.cos(a), z + 0.7 * size * Math.sin(a), a, (u, w) -> u * Math.cos(a) + w * Math.sin(a) > R * (0.1 + 0.5 * roll(47)) + 0.1 * size * noise.at(u, w, 0.2 * size + 2, 619), false);
        }
    }

    /** Lays a reflector, or a piece of one, on the ground. */
    private void ground(double cx, double cz, double way, Part part, boolean feed) {
        boolean over = roll(48) < 0.45;
        double tilt = (over ? 0.1 : 0.15) + 0.3 * roll(49), up = over ? -Math.PI / 2 + tilt : Math.PI / 2 - tilt;
        // It leans back against where it came from.
        double[] beam = look(way + Math.PI + 0.8 * (roll(50) - 0.5), up), across = side(beam, Math.atan2(beam[2], beam[0]));
        Face flat = new Face(v(cx, 0, cz), beam, across);
        // Let down until a good part of its back, or of its rim, is in the ground.
        List<Double> touches = new ArrayList<>();
        double step = Math.max(1, size / 16);
        for (double u = -R; u <= R; u += step) for (double w = -R; w <= R; w += step) {
            double r = Math.hypot(u, w);
            if (r > R || !part.at(u, w)) continue;
            double[] p = flat.at(u, w, flat.curve(u, w) - (over ? 0 : 0.7 * depth(r)));
            touches.add(lie(p[0], p[2]) - p[1]);
        }
        if (touches.isEmpty()) return;
        java.util.Collections.sort(touches);
        double y = touches.get((int) ((touches.size() - 1) * (over ? 0.93 : 0.9)));
        reflect(new Face(v(cx, y, cz), beam, across), part, feed && !over);
    }

    // What carries it ----------------------------------------------------------------------------

    /** A hollow cone of steel with a ladder in it, a yoke on top and the dish between its arms. */
    private void pedestal(boolean near) {
        boolean small = size < 11;
        double foot = small ? Math.max(0.6, 0.09 * size) : 0.15 * size, head = small ? foot : 0.1 * size, high = 0.56 * size + (size < 9 ? 1.5 : 0);
        double[] beam = look(heading, up), across = side(beam, heading), axis = v(x + 0.5, base + 1 + high, z + 0.5);
        if (size > 22 && size < 28) pad(1); else footing(x, z, foot + 1.6, base, small);
        double stand = high - (small ? 0.08 : 0.2) * size, cut = fate == Fate.BARE ? stand * (0.35 + 0.6 * roll(60)) : 1e9;
        int r = (int) Math.ceil(foot), door = (int) (4 * roll(61));
        for (int y = 1; y <= stand; y++) for (int dz = -r; dz <= r; dz++) for (int dx = -r; dx <= r; dx++) {
            double d = Math.hypot(dx, dz), wide = foot + (head - foot) * y / stand + 0.3;
            if (d > wide || y > cut + 2 * noise.at(x + dx, z + dz, 2, 620)) continue;
            BlockState is = steel(x + dx, base + y, z + dz);
            if (!small) {
                if (dx == 0 && dz == 0) is = LADDER;
                else if (dx == 0 && dz == -1) is = WORKS;
                else if (d < wide - 1.15) is = AIR;
                if (y <= 2 && d > 0 && (door % 2 == 0 ? dz == 0 && dx * (door - 1) > 0 : dx == 0 && dz > 0 || door == 3 && dz == 0 && dx > 0)) is = AIR;
            }
            pile.put(x + dx, base + y, z + dz, is);
        }
        if (near && !small && roll(62) < 0.14) barrel(x + 1, base + 1, z - (r > 2 ? 1 : 0));
        if (fate == Fate.BARE && cut < stand) { hang(axis, beam, across, 0); return; }
        double arm = Math.max(small ? 0.9 : 1.6, 0.12 * size), thick = size > 18 ? 1.0 : 0.5, deck = base + 1 + stand;
        int n = (int) Math.ceil(0.15 * size);
        if (!small) for (int dz = -n; dz <= n; dz++) for (int dx = -n; dx <= n; dx++) if (Math.hypot(dx, dz) <= 0.15 * size + 0.3)
            pile.put(x + dx, (int) deck, z + dz, dx == 0 && dz == 0 ? LADDER : steel(x + dx, deck, z + dz));
        for (int k = -1; k <= 1; k += 2) {
            double[] side = add(axis, across, k * arm);
            beam(v(side[0], deck, side[2]), side, thick, this::steel);
        }
        beam(add(axis, across, -arm), add(axis, across, arm), 0.5, (a, b, c) -> WORKS);
        if (!small && (fate == Fate.STANDING || fate == Fate.NODDING || fate == Fate.TORN)) {
            // The toothed half wheel that tipped it, and the weight that balanced it.
            for (double a = 0; a < Math.PI; a += 0.06) for (double d = 0.13 * size; d < 0.17 * size + 0.5; d += 0.5) {
                double[] p = add(add(axis, beam, -d * Math.sin(a)), cross(beam, across), d * Math.cos(a));
                put(p[0], p[1], p[2], steel(p[0], p[1], p[2]));
            }
            for (int k = -1; k <= 1; k += 2) beam(add(add(axis, beam, -0.06 * size), across, k * 0.07 * size), add(add(axis, beam, -0.17 * size), across, k * 0.07 * size), 0.07 * size > 1.5 ? 1.5 : 0.5, (a, b, c) -> WORKS);
        }
        hang(axis, beam, across, small ? 1.2 : 0.06 * size + 1 + depth(0));
    }

    /** Three concrete piers for the feet of a dish that was moved by rail. */
    private void pad(double left) {
        for (int k = 0; k < 3; k++) {
            double a = 2 * Math.PI * (k + roll(70)) / 3;
            if (roll(71 + k) > left) continue;
            int g = (int) Math.round(ground.at(x + 5.2 * Math.cos(a), z + 5.2 * Math.sin(a)));
            footing(x + 5.2 * Math.cos(a), z + 5.2 * Math.sin(a), 1, kind == Kind.PAD ? g + 1 + (int) (1.6 * roll(75 + k)) : base + 1, true);
            if (kind != Kind.PAD) { double t = 0.15 * size; beam(v(x + 0.5 + t * Math.cos(a), base + 2.5, z + 0.5 + t * Math.sin(a)), v(x + 0.5 + 5.2 * Math.cos(a), base + 2.5, z + 0.5 + 5.2 * Math.sin(a)), 1, this::steel); }
        }
        if (kind != Kind.PAD) footing(x, z, 0.15 * size + 0.6, base, false);
    }

    /** The great ones ran round on a ring of track: two leaning frames that carry the axle, a room between, a shaft to climb. */
    private void alidade(boolean near) {
        double high = 0.55 * size, track = 0.33 * size, arm = 0.2 * size, thick = size > 60 ? 1.5 : 1.0;
        double[] beam = look(heading, up), across = side(beam, heading), ahead = v(Math.cos(heading), 0, Math.sin(heading)), axis = v(x + 0.5, base + 1 + high, z + 0.5);
        for (double a = 0; a < 2 * Math.PI; a += 0.4 / track) for (int k = -1; k <= 1; k++) {
            int px = (int) Math.floor(axis[0] + (track + k) * Math.cos(a)), pz = (int) Math.floor(axis[2] + (track + k) * Math.sin(a)), g = (int) Math.round(ground.at(px, pz));
            if (k != 0 && noise.hash(px, pz, 621) < 0.2) continue;
            for (int y = Math.min(g, base) - 1; y <= base; y++) pile.put(px, y, pz, k == 0 && y == base ? noise.hash(px, pz, 622) < 0.5 ? RUST : WORKS : noise.hash(px + 7L * y, pz, 623) < 0.22 ? CRACKED : PLINTH);
        }
        footing(x, z, 3.4, base, false);
        double[][] corner = new double[4][], crown = {add(axis, across, -arm), add(axis, across, arm)};
        for (int k = 0; k < 4; k++) corner[k] = add(add(v(axis[0], base + 1.5, axis[2]), across, (k < 2 ? -0.72 : 0.72) * track), ahead, (k % 2 == 0 ? -0.69 : 0.69) * track);
        boolean half = fate == Fate.BARE;
        for (int k = 0; k < 4; k++) {
            double left = half && roll(80 + k) < 0.6 ? 0.3 + 0.5 * roll(84 + k) : 1;
            double[] to = crown[k / 2];
            beam(corner[k], add(corner[k], add(to, corner[k], -1), left), thick, this::steel);
            beam(corner[k], corner[k ^ 1], 0.9, this::steel);
            beam(corner[k], corner[(k + 2) % 4], 0.9, this::steel);
            if (left == 1) {
                double[] mid = add(corner[k], add(to, corner[k], -1), 0.5), other = corner[k ^ 1];
                beam(mid, add(other, add(to, other, -1), 0.5), 0.5, this::steel);
                beam(mid, other, 0.5, this::steel);
                beam(mid, v(axis[0], mid[1], axis[2]), 0.5, this::bars);
            }
        }
        // The shaft, with a ladder, up to a room under the axle.
        int deck = base + 1 + (int) (0.5 * high), top = half ? base + 1 + (int) (high * 0.45 * roll(88)) : deck;
        for (int y = base + 1; y <= top; y++) for (int dz = -2; dz <= 2; dz++) for (int dx = -2; dx <= 2; dx++) {
            double d = Math.hypot(dx, dz);
            if (d > 2.3) continue;
            pile.put(x + dx, y, z + dz, dx == 0 && dz == 0 ? LADDER : dx == 0 && dz == -1 ? WORKS : d < 1.5 || y <= base + 2 && dz == 0 && dx > 0 ? AIR : steel(x + dx, y, z + dz));
        }
        if (!half) {
            int n = (int) Math.max(4, 0.09 * size);
            for (int dy = 0; dy <= 5; dy++) for (int dz = -n; dz <= n; dz++) for (int dx = -n; dx <= n; dx++) {
                boolean wall = Math.max(Math.abs(dx), Math.abs(dz)) == n, shut = dy == 0 || dy == 5;
                if (dx == 0 && dz == 0 && dy < 5) { pile.put(x, deck + dy, z, dy == 0 ? LADDER : AIR); continue; }
                boolean window = wall && dy >= 2 && dy <= 3 && Math.floorMod(dx + dz, 3) != 0;
                if (window || (wall || dy == 5) && noise.even(x + dx, z + dz + 5 * dy, 4, 624) < 0.25) { pile.put(x + dx, deck + dy, z + dz, AIR); continue; }
                pile.put(x + dx, deck + dy, z + dz, wall || shut ? steel(x + dx, deck + dy, z + dz) : AIR);
            }
            for (int k = -1; k <= 1; k += 2) beam(add(v(axis[0], deck, axis[2]), across, k * n), add(crown[(k + 1) / 2], v(0, 1, 0), -0.5 * (axis[1] - deck)), 0.9, this::steel);
            if (near && roll(62) < 0.12) barrel(x + n - 1, deck + 1, z + n - 1);
            beam(crown[0], crown[1], thick, (a, b, c) -> noise.hash((long) a, (long) c, 625) < 0.5 ? WORKS : steel(a, b, c));
        }
        double out = 0.05 * size + depth(0);
        if (fate != Fate.FALLEN && !half) {
            // A lattice box from the axle to the ribs, and the weights behind.
            double[] down = cross(beam, across);
            for (int k = 0; k < 4; k++) {
                double a = (k < 2 ? -0.17 : 0.17) * size, b = (k % 2 == 0 ? -0.13 : 0.13) * size;
                beam(add(axis, across, a), add(add(add(axis, across, a), down, b), beam, out - 0.3 * depth(0.2 * size)), thick, this::steel);
                beam(add(axis, across, 0.7 * a), add(add(axis, across, 0.5 * a), beam, -0.2 * size), 0.9, this::steel);
            }
            beam(add(add(axis, beam, -0.2 * size), across, -0.085 * size), add(add(axis, beam, -0.2 * size), across, 0.085 * size), 0.04 * size, (a, b, c) -> WORKS);
            for (double a = 0.1; a < Math.PI - 0.1; a += 0.8 / size) { double[] p = add(add(axis, beam, -0.24 * size * Math.sin(a)), down, 0.24 * size * Math.cos(a)); put(p[0], p[1], p[2], steel(p[0], p[1], p[2])); }
            for (int k = -1; k <= 1; k += 2) beam(add(axis, down, k * 0.24 * size), axis, 0.9, this::steel);
        }
        hang(axis, beam, across, out);
    }

    /** Turned on one axle that points at the pole of the sky, so that it followed a star by turning alone. */
    private void polar() {
        double high = 0.62 * size, out = 0.25 * size, thick = size > 36 ? 1.5 : size > 15 ? 1.0 : 0.5;
        double[] pole = v(0, Math.sin(lat), -Math.cos(lat)), axis = v(x + 0.5, base + 1 + high, z + 0.5), low = add(axis, pole, -0.2 * size), head = add(axis, pole, 0.14 * size);
        boolean half = fate == Fate.BARE;
        for (int k = 0; k < 4; k++) {
            double a = (k < 2 ? -1 : 1) * out, b = (k % 2 == 0 ? -1 : 1) * out;
            double g = ground.at(x + a, z + b);
            footing(x + a, z + b, size > 15 ? 2 : 1, (int) Math.round(Math.max(g, base)), true);
            double[] foot = v(x + 0.5 + a, Math.max(g, base) + 1, z + 0.5 + b), to = b > 0 ? low : axis;
            double left = half && roll(80 + k) < 0.5 ? 0.3 + 0.5 * roll(84 + k) : 1;
            beam(foot, add(foot, add(to, foot, -1), left), thick, this::steel);
            double[] next = v(x + 0.5 + (k % 2 == 0 ? a : -a), base + 1 + 0.4 * high, z + 0.5 + (k % 2 == 0 ? -b : b));
            if (left == 1) for (double t : new double[]{0.35, 0.7}) for (int j = 0; j < 2; j++) {
                double a2 = j == 0 ? -a : a, b2 = j == 0 ? b : -b;
                double[] of = v(x + 0.5 + a2, base + 1, z + 0.5 + b2), up2 = b2 > 0 ? low : axis;
                beam(add(foot, add(to, foot, -1), t), add(of, add(up2, of, -1), j == 0 ? t : t - 0.3), 0.5, this::steel);
            }
        }
        if (half) { hang(axis, look(heading, up), side(null, heading), 0); return; }
        beam(low, head, Math.max(0.5, 0.05 * size), (a, b, c) -> noise.hash((long) a * 3 + (long) b, (long) c, 626) < 0.35 ? WORKS : steel(a, b, c));
        // The great wheel square to the axle, toothed along the lower half.
        double wheel = 0.24 * size;
        double[] east = v(1, 0, 0), over = cross(pole, east);
        for (double a = 0; a < 2 * Math.PI; a += 0.35 / wheel) for (double r = 0; r <= wheel; r += 0.45) {
            boolean rim = r > wheel - 1.3, spoke = Math.abs(Math.sin(4 * a)) * r < 1.1;
            if (!rim && !spoke) continue;
            double[] p = add(add(low, east, r * Math.cos(a)), over, r * Math.sin(a));
            if (p[1] > base + 1) put(p[0], p[1], p[2], steel(p[0], p[1], p[2]));
        }
        // Looking down along the axle it would sit in its own frame.
        double[] beam = look(heading, Math.max(0.5, up));
        if (dot(beam, pole) < 0.1) beam = unit(add(beam, pole, 0.5));
        double[] level = unit(cross(beam, v(0, 1, 0)));
        hang(head, beam, level, 0.07 * size + depth(0));
    }

    /** A ball of many-sided panels on a round house, torn open, with the dish in it. */
    private void radome() {
        double wall = 0.11 * size + 2, r = R, low = base + 1 + wall + 0.62 * r, house = Math.sqrt(r * r - 0.62 * 0.62 * r * r);
        footing(x, z, house + 1.6, base, false);
        int n = (int) Math.ceil(r) + 1;
        for (int dz = -n; dz <= n; dz++) for (int dx = -n; dx <= n; dx++) {
            double d = Math.hypot(dx, dz);
            if (d > house + 0.6 || d < house - 0.9) continue;
            double a = Math.atan2(dz, dx);
            for (int y = 1; y <= wall + 1; y++) {
                boolean door = y <= 3 && Math.abs(Math.IEEEremainder(a - 2 * Math.PI * roll(90), 2 * Math.PI)) * house < 1.6;
                if (door || y > 1 && y < wall && noise.even(house * a, y, 5, 627) < 0.18) continue;
                pile.put(x + dx, base + y, z + dz, noise.even(house * a, y, 4, 628) < 0.3 ? CRACKED : GREY);
            }
        }
        // First the dish, for the shell to close round it.
        Dish in = new Dish(x, z, Kind.ALTAZ, 0.76 * size, Math.toDegrees(lat), key, 0.2, noise, decay);
        double[] axis = v(x + 0.5, low - 0.1 * r, z + 0.5), beam = look(in.heading, Math.max(0.35, in.up)), across = side(beam, in.heading);
        beam(v(x + 0.5, base + 1, z + 0.5), axis, 0.07 * size, this::steel);
        in.pile = pile; in.ground = ground; in.base = base;
        double[] middle = add(axis, beam, in.depth(0));
        in.reflect(in.new Face(middle, beam, across), (u, w) -> true, true);
        in.pile = null;
        int many = (int) Math.max(50, 4 * Math.PI * r * r / 17);
        double[][] points = new double[many][];
        for (int i = 0; i < many; i++) { double y = 1 - 2 * (i + 0.5) / many, s = Math.sqrt(1 - y * y), a = i * 2.399963; points[i] = v(s * Math.cos(a), y, s * Math.sin(a)); }
        for (int dy = -n; dy <= n; dy++) for (int dz = -n; dz <= n; dz++) for (int dx = -n; dx <= n; dx++) {
            double d = Math.sqrt(dx * dx + dy * dy + dz * dz), py = low + dy;
            if (py < base + 1 + wall || d < r - 1.6 || d > r + 0.6) continue;
            double half = 0.43 * (Math.abs(dx) + Math.abs(dy) + Math.abs(dz)) / d;
            if (Math.abs(d - r + 0.5) > half) continue;
            double[] to = v(dx / d, dy / d, dz / d);
            double one = -2, two = -2; int which = 0;
            for (int i = 0; i < many; i++) { double c = dot(to, points[i]); if (c > one) { two = one; one = c; which = i; } else if (c > two) two = c; }
            boolean frame = (Math.acos(Math.min(1, two)) - Math.acos(Math.min(1, one))) * r < 0.9;
            // The wind got in on one side.
            double open = 0.5 + 0.5 * dot(to, look(fall, 0.5)), gone = lost + 0.15 + 0.5 * Math.pow(open, 3);
            if (!frame && 0.5 * noise.even(points[which][0] * r + 50, points[which][2] * r + 31 * points[which][1], 0.3 * size, 629) + 0.5 * noise.hash(key, which, 630) < gone) continue;
            if (frame && noise.even(to[0] * r + 9 * to[1] * r, to[2] * r, 0.35 * size, 631) < 0.75 * (gone - 0.35)) continue;
            BlockState there = pile.get(x + dx, (int) Math.floor(py), z + dz);
            if (there != null && !there.isAir()) continue;
            double stain = noise.even(x + dx + dz, py / 4, 4, 632);
            pile.put(x + dx, (int) Math.floor(py), z + dz, frame ? steel(x + dx, py, z + dz) : stain < 0.2 ? DUSTY : stain < 0.45 ? CHALK : WHITE);
        }
    }

    /** Built into place, looking at what passed overhead: a bowl on a wood of posts. */
    private void fixed() {
        double y = base + 5 + 0.6 * depth(0);
        Face face = new Face(v(x + 0.5, y, z + 0.5), v(0, 1, 0), v(1, 0, 0));
        reflect(face, (u, w) -> true, true);
        for (int k = 0; k < ribs * 2; k++) for (double r : new double[]{0.3, 0.62, 0.93}) {
            if (r < 0.5 && k % 2 == 1) continue;
            double a = 2 * Math.PI * k / (ribs * 2), px = x + 0.5 + r * R * Math.cos(a), pz = z + 0.5 + r * R * Math.sin(a);
            if (noise.hash(key + k, (long) (100 * r), 633) < 0.1) continue;
            footing(px, pz, 1, (int) Math.round(ground.at(px, pz)), true);
            beam(v(px, lie(px, pz), pz), v(px, y + face.curve(r * R, 0), pz), 0.5, this::steel);
        }
    }

    /** A half pipe of mesh lying north to south, its walkway along the focus. */
    private void trough() {
        double wide = 0.1 * size, focal = 0.05 * size;
        int y0 = base + 3;
        for (int dz = (int) -R; dz <= R; dz++) {
            boolean rib = Math.floorMod(dz, 6) == 0;
            for (int dx = (int) -wide; dx <= wide; dx++) {
                int y = (int) Math.round(y0 + dx * dx / (4 * focal)), in = (int) Math.round(y0 + Math.pow(Math.max(0, Math.abs(dx) - 1), 2) / (4 * focal));
                int n = Math.floorDiv(dz, 6) * 8 + Math.floorDiv(dx, 5);
                boolean gone = 0.65 * noise.even(x + dx, z + dz, 14, 634) + 0.35 * noise.hash(key, n, 635) < lost + 0.08;
                for (int py = Math.min(y, in + 1); py <= y; py++) {
                    if (!gone) pile.put(x + dx, py, z + dz, panel(n, dx, dx, dz, py, 0.5));
                    if (rib) pile.put(x + dx, py - 1, z + dz, steel(x + dx, py, z + dz));
                }
                if (rib && Math.floorMod(dx, 5) == 0) {
                    footing(x + dx, z + dz, 0, (int) Math.round(ground.at(x + dx, z + dz)), true);
                    beam(v(x + dx + 0.5, lie(x + dx, z + dz), z + dz + 0.5), v(x + dx + 0.5, y - 1, z + dz + 0.5), 0.5, this::steel);
                }
            }
            double left = noise.even(z + dz, key % 499, 22, 636);
            int top = (int) (y0 + focal + 0.5);
            if (Math.floorMod(dz, 12) == 0 && left > 0.15) for (int k = -1; k <= 1; k += 2) beam(v(x + 0.5 + 0.7 * k * wide, y0 + Math.pow(0.7 * wide, 2) / (4 * focal), z + dz + 0.5), v(x + 0.5, top, z + dz + 0.5), 0.5, this::bars);
            if (left > 0.3) for (int dx = -1; dx <= 1; dx++) pile.put(x + dx, top, z + dz, dx == 0 ? steel(x, top, z + dz) : bars(x + dx, top, z + dz));
        }
    }

    /** Arecibo: a shallow cup of a great ball, hung in a hollow of the hills; three towers broken off short, and what they held up fallen through it. */
    private void bowl(boolean near) {
        double ball = 265, edge = R;
        // As deep into the hollow as the land lets it.
        List<Double> over = new ArrayList<>();
        for (int k = 0; k < 400; k++) {
            double a = k * 2.399963, r = edge * Math.sqrt((k + 0.5) / 400);
            over.add(ground.at(x + r * Math.cos(a), z + r * Math.sin(a)) - (ball - Math.sqrt(ball * ball - r * r)));
        }
        java.util.Collections.sort(over);
        double low = over.get(375) + 2;
        if (near) hung = low;
        int n = (int) edge + 3;
        double hx = x + 46 * Math.cos(fall), hz = z + 46 * Math.sin(fall);
        for (int dz = -n; dz <= n; dz++) for (int dx = -n; dx <= n; dx++) {
            double r = Math.hypot(dx, dz), a = Math.atan2(dz, dx);
            if (r > edge + 2) continue;
            int y = cup(low, r);
            if (r > edge - 1.5) {
                // The ring beam, on piers.
                int g = (int) Math.round(ground.at(x + dx, z + dz));
                boolean pier = Math.floorMod((int) (a * edge), 16) < 3;
                if (noise.even(a * edge, 3, 30, 640) < 0.16) continue;
                for (int py = pier && g < y ? g - 1 : y - 1; py <= y; py++) pile.put(x + dx, py, z + dz, noise.hash(x + dx, z + dz + 31L * py, 641) < 0.25 ? CRACKED : PLINTH);
                continue;
            }
            // Where the platform came down, and wherever else the mesh has let go.
            double hole = Math.hypot(x + dx - hx, z + dz - hz) + 14 * noise.at(x + dx, z + dz, 18, 642);
            int i = Math.floorDiv(dx, 5), j = Math.floorDiv(dz, 3);
            double gone = 0.66 * noise.even(x + dx, z + dz, 34, 643) + 0.34 * noise.hash(i, j, 644);
            boolean strand = Math.floorMod(dx, 10) == 0 || Math.floorMod(dz, 9) == 0;
            if (hole < 30 && !(strand && hole > 18 && noise.hash(i, j, 645) < 0.5)) continue;
            if (gone < lost + 0.14 && !strand) continue;
            int in = cup(low, Math.max(0, r - 1.5));
            for (int py = Math.min(y, in + 1); py <= y; py++) pile.put(x + dx, py, z + dz, gone < lost + 0.14 || hole < 30 ? steel(x + dx, py, z + dz) : sheet(i, j, dx, dz, r));
        }
        for (int dz = -144; dz <= 144; dz += 9) for (int dx = -140; dx <= 140; dx += 10) {
            double r = Math.hypot(dx, dz);
            if (r > edge - 3 || noise.hash(x + dx, z + dz, 646) < 0.12) continue;
            double g = lie(x + dx, z + dz);
            if (cup(low, r) > g) beam(v(x + dx + 0.5, g, z + dz + 0.5), v(x + dx + 0.5, cup(low, r) - 0.5, z + dz + 0.5), 0.5, this::bars);
        }
        for (int k = 0; k < 3; k++) {
            double a = 2 * Math.PI * (k / 3.0) + Math.PI / 2, tx = x + 198 * Math.cos(a), tz = z + 198 * Math.sin(a), g = ground.at(tx, tz), full = low + 48 + 92 - g, left = full * (0.55 + 0.33 * roll(100 + k));
            for (int y = -3; y <= left + 3; y++) for (int dz2 = -5; dz2 <= 5; dz2++) for (int dx2 = -5; dx2 <= 5; dx2++) {
                // Cross-shaped, in steps.
                double w = y < 0.35 * full ? 5 : y < 0.7 * full ? 4 : 3;
                if (Math.max(Math.abs(dx2), Math.abs(dz2)) > w || Math.min(Math.abs(dx2), Math.abs(dz2)) > w - 2 || y > left + 3 * noise.at(tx + dx2, tz + dz2, 2, 647)) continue;
                put(tx + dx2, g + y, tz + dz2, EarthDams.concrete(noise, dx2 + dz2, 0, (int) (g + y), decay.green()));
            }
            // Its head on the slope outside, and a cable from there down into the cup.
            double out = 14 + 10 * roll(104 + k);
            for (int m = 0; m < 26; m++) { double b = 2 * Math.PI * noise.hash(key + m, k, 648), d = 9 * noise.hash(key + m, k, 649), px = tx + out * Math.cos(a) + d * Math.cos(b), pz = tz + out * Math.sin(a) + d * Math.sin(b); for (int h = 0; h < 1 + 3 * noise.hash(key + m, k, 650); h++) put(px, lie(px, pz) + h, pz, h == 0 ? CRACKED : PLINTH); }
            double[] was = null;
            for (double t = 0; t <= 1; t += 0.03) {
                double r = 192 - (192 - 30) * t, b = a + 0.35 * t * (roll(108 + k) - 0.5), px = x + r * Math.cos(b), pz = z + r * Math.sin(b);
                double[] p = v(px, Math.max(lie(px, pz), r < edge ? cup(low, r) + 1 : -1e9), pz);
                if (was != null && noise.hash(key + k, (long) (t * 33), 651) > 0.15) beam(was, p, 0.5, (c, d, e) -> STEEL);
                was = p;
            }
        }
        platform(hx, hz, low);
    }
    /** The height of the cup over a column: no tree may have grown through it. None before it is built, or beside it. */
    int cup(int px, int pz) { double r = Math.hypot(px - x, pz - z); return Double.isNaN(hung) || r > R + 2 ? Integer.MAX_VALUE : cup(hung, r); }
    private static int cup(double low, double r) { return (int) Math.round(low + 265 - Math.sqrt(265 * 265 - Math.min(r, 156) * Math.min(r, 156))); }
    private BlockState sheet(int i, int j, int dx, int dz, double r) {
        double green = decay.green(), patch = noise.even(x + dx, z + dz, 26, 652), speck = noise.hash(x + dx, z + dz, 653);
        // The mesh let the rain through and the forest up.
        if (patch < 0.55 * green * (1.15 - 0.6 * r / R)) return speck < 0.85 ? MOSS : SOIL;
        double tone = noise.hash(i, j, 654);
        return noise.even(x + dx, z + dz, 7, 655) < 0.35 * rust ? speck < 0.5 ? GRANITE : GREY : tone < 0.4 ? GREY : tone < 0.7 ? CHALK : DUSTY;
    }

    /** The triangle that hung over Arecibo's cup, on its side in the hole it made, and the round house that hung from it. */
    private void platform(double cx, double cz, double low) {
        double turn = 2 * Math.PI * roll(110), tilt = 0.2 + 0.25 * roll(111), g = lie(cx, cz);
        double[] up = unit(v(Math.sin(tilt) * Math.cos(fall), Math.cos(tilt), Math.sin(tilt) * Math.sin(fall)));
        double[] e = unit(cross(up, v(Math.cos(turn), 0, Math.sin(turn)))), h = cross(up, e), middle = v(cx, g + 5, cz);
        double[][] c = new double[3][];
        for (int k = 0; k < 3; k++) { double a = 2 * Math.PI * k / 3; c[k] = add(add(middle, e, 28 * Math.cos(a)), h, 28 * Math.sin(a)); }
        for (int k = 0; k < 3; k++) {
            double[] a = c[k], b = c[(k + 1) % 3], a2 = add(a, up, 7), b2 = add(b, up, 7);
            beam(a, b, 1, this::steel); beam(a2, b2, 1, this::steel); beam(a, a2, 1, this::steel);
            for (int m = 0; m < 6; m++) beam(add(a, add(b, a, -1), m / 6.0), add(a2, add(b2, a2, -1), (m + 1) / 6.0), 0.5, this::steel);
            beam(add(a, add(b, a, -1), 0.5), add(a, add(c[(k + 2) % 3], a, -1), 0.5), 0.5, this::steel);
        }
        // The bow the instruments ran along, broken, and the dome.
        double way = turn + 1 + roll(112), dx = Math.cos(way), dz = Math.sin(way);
        double[] was = null;
        for (double s = 6; s < 52; s += 4) {
            double px = cx + s * dx, pz = cz + s * dz, y = Math.max(lie(px, pz), cup(low, Math.hypot(px - x, pz - z))) + 1 + 4 * Math.sin(Math.PI * s / 52);
            double[] p = v(px, y, pz);
            if (was != null) for (int k = -1; k <= 1; k += 2) { beam(v(was[0] - 2 * k * dz, was[1], was[2] + 2 * k * dx), v(px - 2 * k * dz, y, pz + 2 * k * dx), 0.9, this::steel); beam(v(was[0] - 2 * k * dz, was[1], was[2] + 2 * k * dx), v(px + 2 * k * dz, y, pz - 2 * k * dx), 0.5, this::bars); }
            was = p;
        }
        double bx = cx - 30 * dx, bz = cz - 30 * dz, by = Math.max(lie(bx, bz), cup(low, Math.hypot(bx - x, bz - z))) + 6;
        for (int py = -13; py <= 13; py++) for (int pz = -13; pz <= 13; pz++) for (int px = -13; px <= 13; px++) {
            double d = Math.sqrt(px * px + py * py * 1.5 + pz * pz);
            if (d > 12.4 || d < 11 || noise.even(bx + px + 2 * py, bz + pz - py, 6, 656) < 0.32) continue;
            put(bx + px, by + py, bz + pz, noise.hash(px + 40L * py, pz, 657) < 0.6 ? WHITE : GREY);
        }
    }

    // Small things -------------------------------------------------------------------------------

    private void barrel(int px, int y, int pz) {
        BlockState there = pile.get(px, y, pz);
        if (there == null || !there.isAir()) return;
        pile.put(px, y, pz, BARREL);
        CompoundTag tag = new CompoundTag();
        tag.putString("id", "minecraft:barrel");
        tag.putString("LootTable", Turbine.LOOT);
        tag.putLong("LootTableSeed", (long) (roll(63) * (1L << 53)));
        pile.tag(px, y, pz, tag);
    }

    /** Creepers up whatever stands, as far as the climate lets them. */
    private void vines() {
        double share = Math.clamp(decay.climbers() + 0.3 * decay.green() - 0.6 * decay.dust(), 0, 1);
        if (share < 0.15) return;
        List<int[]> on = new ArrayList<>();
        pile.each((px, y, pz, state) -> {
            if (!state.isSolidRender() || y > base + 32 * share * noise.even(px * 3, pz * 3, 5, 660)) return;
            for (Direction d : Direction.Plane.HORIZONTAL) if (pile.get(px + d.getStepX(), y, pz + d.getStepZ()) == null && noise.even(px + pz, y / 2.0, 5, 661) < 0.45 * share) on.add(new int[]{px + d.getStepX(), y, pz + d.getStepZ(), d.getOpposite().get3DDataValue()});
        });
        for (int[] v : on) if (v[1] > Math.round(ground.at(v[0], v[2]))) pile.put(v[0], v[1], v[2], Blocks.VINE.defaultBlockState().setValue(VineBlock.getPropertyForFace(Direction.from3DDataValue(v[3])), true));
    }

    /** Joins bars to what is beside them. */
    private void connect() {
        List<long[]> all = new ArrayList<>();
        pile.each((px, y, pz, state) -> { if (grille(state)) all.add(new long[]{px, y, pz}); });
        for (long[] p : all) {
            BlockState is = pile.get((int) p[0], (int) p[1], (int) p[2]);
            for (int k = 0; k < 4; k++) {
                BlockState by = pile.get((int) p[0] + WAYS[k].getStepX(), (int) p[1], (int) p[2] + WAYS[k].getStepZ());
                is = is.setValue(SIDES[k], by != null && (grille(by) || by.isSolidRender()));
            }
            pile.put((int) p[0], (int) p[1], (int) p[2], is);
        }
    }
}
