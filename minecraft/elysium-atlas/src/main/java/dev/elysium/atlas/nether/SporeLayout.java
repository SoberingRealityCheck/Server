package dev.elysium.atlas.nether;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * What grows in one spore field, drawn from the world seed: one elder in a hollow with a stair to its crown,
 * stands of giant mushrooms of four kinds, saplings, rings of launch puffs, springy buttons, mooshroom herds.
 * Positions are picked by rejection sampling with spacing rules, sizes from ranges, so no two fields match.
 */
public final class SporeLayout {
    public enum Kind { PARASOL, DOME, BELL, SHELF }

    /**
     * One giant mushroom. (x, z) is its foot, height the stem, cap the cap radius; lean shifts the crown by
     * (lx, lz). stair gives it bracket steps to the top, spring a bouncy patch on the crown.
     */
    public record Shroom(Kind kind, int x, int z, int height, double cap, double stem, double lx, double lz,
                         int tone, double phase, boolean stair, boolean spring, boolean elder) {
        /** The furthest column from the foot that this mushroom can touch. */
        public double reach() { return cap * 1.25 + Math.hypot(lx, lz) + stem * 1.5 + 5; }

        /** The stem's radius a fraction t of the way up: flared at the foot, waisted, ragged-skirted on big parasols. */
        public double girth(double t, double angle) {
            double r = stem * (1 + (elder ? 0.4 : 0.9) * Math.pow(Math.max(0, 1 - t * 4), 2) - 0.2 * Math.sin(Math.PI * Math.min(1, t)));
            if ((kind == Kind.PARASOL || kind == Kind.DOME) && height >= 18) {
                int above = (int) (height * (0.6 + 0.15 * Math.sin(phase))) - (int) Math.round(t * height);
                if (above >= 0 && above <= 2) r += above * 0.9 + 0.6 * Math.sin(5 * angle + phase);
            }
            return r;
        }
    }

    public record Spot(int x, int z) {}

    /** A glowing thread of mycelium between two mushroom feet; bend and phase make it wander. */
    public record Thread(Spot a, Spot b, double bend, double phase) {
        /** Whether this column lies on the thread. It breaks up and thins here and there. */
        public boolean covers(int x, int z) {
            double vx = b.x() - a.x(), vz = b.z() - a.z(), len = Math.hypot(vx, vz);
            if (len < 1) return false;
            double t = ((x - a.x()) * vx + (z - a.z()) * vz) / (len * len);
            if (t < 0 || t > 1) return false;
            double across = ((z - a.z()) * vx - (x - a.x()) * vz) / len;
            double wander = bend * Math.sin(Math.PI * t) + 2.2 * Math.sin(t * len / 5.0 + phase) * Math.sin(Math.PI * t);
            return Math.abs(across - wander) < 0.62 && Math.sin(t * len / 7.0 + 2 * phase) > -0.55;
        }
    }

    public final List<Thread> threads = new ArrayList<>();

    /** A swell of ground (rise above zero) or a sinkhole (below). */
    public record Swell(int x, int z, double radius, double rise, double phase) {
        /** Distance from the centre, 1 at the wavy edge. */
        public double depth(int bx, int bz) {
            double a = Math.atan2(bz - z, bx - x);
            return Math.hypot(bx - x, bz - z) / (radius * (1 + 0.16 * Math.sin(3 * a + phase) + 0.09 * Math.sin(5 * a - phase)));
        }
    }

    /** A fallen trunk from one point to another: a bridge over a sinkhole, or a wall to clamber over. */
    public record Trunk(int x1, int z1, int x2, int z2, double radius) {}

    /** One foothold of the way up a stem; y counts from the mushroom's foot. */
    public record Ledge(double x, double z, int y, double size, double path) {}

    public final List<Swell> swells = new ArrayList<>();
    public final List<Trunk> trunks = new ArrayList<>();

    /** How far the ground here is lifted or sunk. */
    public double relief(int x, int z) {
        double sum = 0;
        for (Swell w : swells) {
            double d = w.depth(x, z);
            if (d >= 1) continue;
            // mounds are round; sinkholes have a flat bottom and steep sides
            double shape = w.rise() > 0 ? (1 - d * d) * (1 - d * d) : Math.min(1, (1 - d) * 2.6);
            sum += w.rise() * shape;
        }
        return sum;
    }

    /** The sinkhole holding this column, or null. */
    public Swell pit(int x, int z) {
        for (Swell w : swells) if (w.rise() < 0 && w.depth(x, z) < 1) return w;
        return null;
    }

    /** The footholds of a mushroom that has them, lowest first. */
    public static List<Ledge> ledges(Shroom s) {
        Random r = new Random(StarCaverns.mix(s.x() * 0x9E3779B97F4A7C15L ^ s.z() * 0xC2B2AE3D27D4EB4FL ^ 0x1ED6EL));
        List<Ledge> out = new ArrayList<>();
        double a = s.phase();
        for (int n = 1; n <= s.height() + 3; n++) {
            double t = Math.min(1, n / (double) s.height());
            double cx = s.x() + s.lx() * t * t, cz = s.z() + s.lz() * t * t;
            // the path stands clear of whatever the stem does at this height
            double path = s.girth(t, a) + 1.3;
            a += (2.4 + 0.6 * r.nextDouble()) / path;
            path = s.girth(t, a) + 1.3;
            out.add(new Ledge(cx + path * Math.cos(a), cz + path * Math.sin(a), n, 1.5 + 0.6 * r.nextDouble(), path));
        }
        return out;
    }

    /** Sinkholes and mounds come first, so that nothing is rooted in a hole. */
    private void shape(Random r, SporeFields.Field f, double area) {
        int pits = (int) Math.round((2 + r.nextInt(4)) * area);
        for (int k = 0, tries = 0; k < pits && tries < 40; tries++) {
            Spot c = pick(r, f, 0, 0.95);
            double radius = 9 + r.nextDouble() * 12;
            if (swells.stream().anyMatch(w -> Math.hypot(c.x() - w.x(), c.z() - w.z()) < w.radius() + radius + 6)) continue;
            swells.add(new Swell(c.x(), c.z(), radius, -(6 + r.nextDouble() * 6), r.nextDouble() * 6.3));
            k++;
            double a = r.nextDouble() * Math.PI;
            // the quick way out, to one side of the trunk if there is one
            puffs.add(new Spot(c.x() - (int) (Math.sin(a) * radius * 0.5), c.z() + (int) (Math.cos(a) * radius * 0.5)));
            if (r.nextDouble() < 0.65) {
                double reach = radius * 1.3;
                int dx = (int) (Math.cos(a) * reach), dz = (int) (Math.sin(a) * reach);
                trunks.add(new Trunk(c.x() - dx, c.z() - dz, c.x() + dx, c.z() + dz, 1.6 + r.nextDouble() * 1.4));
            }
        }
        int mounds = (int) Math.round((5 + r.nextInt(6)) * area);
        for (int k = 0, tries = 0; k < mounds && tries < 60; tries++) {
            Spot c = pick(r, f, 0, 0.95);
            double radius = 9 + r.nextDouble() * 17;
            if (swells.stream().anyMatch(w -> w.rise() < 0 && Math.hypot(c.x() - w.x(), c.z() - w.z()) < w.radius() * 1.3 + radius)) continue;
            swells.add(new Swell(c.x(), c.z(), radius, 3 + r.nextDouble() * radius * 0.35, r.nextDouble() * 6.3));
            k++;
        }
    }

    public final List<Shroom> shrooms = new ArrayList<>();
    public final List<Spot> puffs = new ArrayList<>(), buttons = new ArrayList<>(), herds = new ArrayList<>();

    public SporeLayout(long seed, SporeFields.Field f) {
        Random r = new Random(StarCaverns.mix(seed ^ f.x() * 0x9E3779B97F4A7C15L ^ f.z() * 0xC2B2AE3D27D4EB4FL));
        // each field has a character: a favourite shape and colour that most of its groves share
        Kind favourite = Kind.values()[r.nextInt(3)];          // shelves are too busy to dominate
        int colour = r.nextInt(4);
        double loyalty = 0.35 + r.nextDouble() * 0.35;
        double area = 1.6 * f.radius() * f.radius() / (150.0 * 150.0);     // counts scale with the field

        shape(r, f, area);
        // the elder, somewhere near the middle and on firm ground
        Spot e = pick(r, f, 0, 0.25);
        for (int tries = 0; tries < 30 && inPit(e, 9); tries++) e = pick(r, f, 0, 0.35);
        Spot heart = e;
        double cap = 24 + r.nextInt(8);
        shrooms.add(new Shroom(r.nextBoolean() ? Kind.PARASOL : Kind.DOME, heart.x(), heart.z(), room(f, heart, 18) - r.nextInt(5),
                cap, 6 + r.nextDouble() * 1.5, r.nextDouble() * 6 - 3, r.nextDouble() * 6 - 3, r.nextInt(4),
                r.nextDouble() * 6.3, true, true, true));

        // stands: each has one main kind and colour, so the field reads as groves and clearings
        int stands = (int) Math.round((5 + r.nextInt(4)) * area);
        for (int s = 0; s < stands; s++) {
            Spot c = pick(r, f, 0, 0.98);
            Kind kind = r.nextDouble() < loyalty ? favourite : Kind.values()[r.nextInt(Kind.values().length)];
            int tone = r.nextDouble() < loyalty ? colour : r.nextInt(4);
            int n = 2 + r.nextInt(5);
            double tall = 0.3 + r.nextDouble() * 0.6;
            if (r.nextDouble() < 0.3) cluster(r, f, c, kind, tone);
            for (int k = 0, tries = 0; k < n && tries < 30; tries++) {
                Spot p = new Spot(c.x() + (int) (r.nextGaussian() * 17), c.z() + (int) (r.nextGaussian() * 17));
                Kind mine = r.nextDouble() < 0.8 ? kind : Kind.values()[r.nextInt(Kind.values().length)];
                int top = room(f, p, 12);
                int h = (int) Math.round(Math.max(8, top * Math.min(1, tall * (0.6 + r.nextDouble() * 0.8))));
                double size = switch (mine) {
                    case PARASOL -> 8 + r.nextDouble() * 8;
                    case DOME -> 6 + r.nextDouble() * 7;
                    case BELL -> 4 + r.nextDouble() * 4;
                    case SHELF -> 4 + r.nextDouble() * 5;
                };
                double stem = 1.2 + h / 22.0 + r.nextDouble();
                if (top < 8 || crowded(p, stem + 6)) continue;
                double lean = mine == Kind.BELL ? h * 0.22 : h * 0.1;
                double a = r.nextDouble() * 6.3;
                shrooms.add(new Shroom(mine, p.x(), p.z(), h, size, stem, Math.cos(a) * lean * r.nextDouble(),
                        Math.sin(a) * lean * r.nextDouble(), r.nextDouble() < 0.85 ? tone : r.nextInt(4), r.nextDouble() * 6.3,
                        r.nextDouble() < 0.22, mine != Kind.BELL && r.nextDouble() < 0.45, false));
                k++;
            }
        }
        // young ones filling the gaps unevenly
        int young = (int) Math.round((25 + r.nextInt(25)) * area);
        for (int k = 0; k < young; k++) {
            Spot p = pick(r, f, 0, 1);
            if (crowded(p, 4)) continue;
            Kind kind = Kind.values()[r.nextInt(3)];
            int h = 3 + r.nextInt(6);
            shrooms.add(new Shroom(kind, p.x(), p.z(), h, 2 + r.nextDouble() * 2.5, 0.6 + r.nextDouble() * 0.5,
                    r.nextDouble() * 2 - 1, r.nextDouble() * 2 - 1, r.nextInt(4), r.nextDouble() * 6.3, false, false, false));
        }
        // fairy rings of puffs: step on one to be thrown up
        int rings = 3 + r.nextInt(4);
        for (int k = 0, tries = 0; k < rings && tries < 60; tries++) {
            Spot c = pick(r, f, 0, 0.98);
            double radius = 3 + r.nextDouble() * 5;
            if (crowded(c, radius + 2)) continue;
            int n = 4 + r.nextInt(6);
            double turn = r.nextDouble() * 6.3;
            for (int i = 0; i < n; i++) {
                double a = turn + 2 * Math.PI * i / n + r.nextDouble() * 0.3;
                puffs.add(new Spot(c.x() + (int) Math.round(radius * Math.cos(a)), c.z() + (int) Math.round(radius * Math.sin(a))));
            }
            k++;
        }
        int clumps = (int) Math.round((10 + r.nextInt(10)) * area);
        for (int k = 0; k < clumps; k++) {
            Spot c = pick(r, f, 0, 1);
            if (!crowded(c, 3)) buttons.add(c);
        }
        int n = 3 + r.nextInt(4);
        for (int k = 0, tries = 0; k < n && tries < 60; tries++) {
            Spot c = pick(r, f, 0, 0.95);
            if (crowded(c, 4)) continue;
            herds.add(c);
            k++;
        }
        thread(r);
    }

    /** Asked about a place and the room something needs about it. */
    public interface Room { boolean at(int x, int z, double margin); }

    /** Drops whatever has no room where it was drawn, and the elder where this grove is to have none. */
    public void keep(Room room, boolean elder) {
        shrooms.removeIf(s -> s.elder() && !elder || !room.at(s.x(), s.z(), s.height() < 9 ? 5 : s.cap() + 10));
        swells.removeIf(w -> !room.at(w.x(), w.z(), w.radius() + 10));
        puffs.removeIf(p -> !room.at(p.x(), p.z(), 10));
        buttons.removeIf(p -> !room.at(p.x(), p.z(), 5));
        herds.removeIf(p -> !room.at(p.x(), p.z(), 12));
        trunks.removeIf(t -> pit((t.x1() + t.x2()) / 2, (t.z1() + t.z2()) / 2) == null);
        threads.removeIf(t -> !room.at(t.a().x(), t.a().z(), 12) || !room.at(t.b().x(), t.b().z(), 12));
    }

    /** Several caps from one foot, leaning apart like a candelabrum. */
    private void cluster(Random r, SporeFields.Field f, Spot foot, Kind kind, int tone) {
        int top = room(f, foot, 18);
        if (top < 14 || crowded(foot, 8)) return;
        int heads = 3 + r.nextInt(4);
        double turn = r.nextDouble() * 6.3;
        for (int i = 0; i < heads; i++) {
            double a = turn + 2 * Math.PI * i / heads + r.nextDouble() * 0.6;
            int h = (int) (top * (0.3 + 0.7 * (i + r.nextDouble()) / heads));
            double out = 5 + r.nextDouble() * 9;
            shrooms.add(new Shroom(kind == Kind.SHELF ? Kind.DOME : kind, foot.x(), foot.z(), Math.max(7, h), 4 + r.nextDouble() * 5,
                    1.0 + r.nextDouble(), Math.cos(a) * out, Math.sin(a) * out, tone, r.nextDouble() * 6.3, false, false, false));
        }
    }

    private boolean inPit(Spot p, double gap) {
        for (Swell w : swells) if (w.rise() < 0 && Math.hypot(p.x() - w.x(), p.z() - w.z()) < w.radius() * 1.2 + gap) return true;
        return false;
    }

    /** Each grown mushroom reaches for one or two neighbours, which is what makes the floor read as one living thing. */
    private void thread(Random r) {
        List<Shroom> grown = shrooms.stream().filter(sh -> sh.height() >= 8).toList();
        for (int i = 0; i < grown.size(); i++) {
            Shroom from = grown.get(i);
            int links = 1 + (r.nextDouble() < 0.35 ? 1 : 0);
            for (int k = 0; k < links; k++) {
                Shroom best = null;
                double near = 90;
                for (int j = 0; j < grown.size(); j++) {
                    Shroom to = grown.get(j);
                    double d = Math.hypot(to.x() - from.x(), to.z() - from.z()) * (0.6 + r.nextDouble());
                    if (i != j && d < near) { near = d; best = to; }
                }
                if (best != null) threads.add(new Thread(new Spot(from.x(), from.z()), new Spot(best.x(), best.z()),
                        r.nextDouble() * 14 - 7, r.nextDouble() * 6.3));
            }
        }
    }

    /** Height a mushroom may reach at this spot, leaving headroom under the vault. */
    private static int room(SporeFields.Field f, Spot p, int headroom) {
        return Math.min(56, f.ceiling(p.x(), p.z()) - 40 - headroom);
    }

    private static Spot pick(Random r, SporeFields.Field f, double from, double to) {
        double a = r.nextDouble() * 2 * Math.PI, d = Math.sqrt(from * from + r.nextDouble() * (to * to - from * from)) * f.radius();
        return new Spot(f.x() + (int) (d * Math.cos(a)), f.z() + (int) (d * Math.sin(a)));
    }

    private boolean crowded(Spot p, double gap) {
        if (inPit(p, 0)) return true;
        for (Shroom s : shrooms)
            if (Math.hypot(p.x() - s.x(), p.z() - s.z()) < s.stem() + gap) return true;
        return false;
    }
}
