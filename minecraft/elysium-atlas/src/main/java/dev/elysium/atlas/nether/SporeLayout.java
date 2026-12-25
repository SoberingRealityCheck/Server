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
        public double reach() { return cap * 1.25 + Math.hypot(lx, lz) + stem + 4; }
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

    public final List<Shroom> shrooms = new ArrayList<>();
    public final List<Spot> puffs = new ArrayList<>(), buttons = new ArrayList<>(), herds = new ArrayList<>();

    public SporeLayout(long seed, SporeFields.Field f) {
        Random r = new Random(StarCaverns.mix(seed ^ f.x() * 0x9E3779B97F4A7C15L ^ f.z() * 0xC2B2AE3D27D4EB4FL));
        // each field has a character: a favourite shape and colour that most of its groves share
        Kind favourite = Kind.values()[r.nextInt(Kind.values().length)];
        int colour = r.nextInt(4);
        double loyalty = 0.35 + r.nextDouble() * 0.35;
        double area = f.radius() * f.radius() / (150.0 * 150.0);     // counts scale with the field

        // the elder, somewhere near the middle
        Spot e = pick(r, f, 0, 0.25);
        double cap = 24 + r.nextInt(8);
        shrooms.add(new Shroom(r.nextBoolean() ? Kind.PARASOL : Kind.DOME, e.x(), e.z(), room(f, e, 9) - r.nextInt(5),
                cap, 6 + r.nextDouble() * 1.5, r.nextDouble() * 6 - 3, r.nextDouble() * 6 - 3, r.nextInt(4),
                r.nextDouble() * 6.3, true, true, true));

        // stands: each has one main kind and colour, so the field reads as groves and clearings
        int stands = (int) Math.round((5 + r.nextInt(4)) * area);
        for (int s = 0; s < stands; s++) {
            Spot c = pick(r, f, 0.1, 0.72);
            Kind kind = r.nextDouble() < loyalty ? favourite : Kind.values()[r.nextInt(Kind.values().length)];
            int tone = r.nextDouble() < loyalty ? colour : r.nextInt(4);
            int n = 2 + r.nextInt(5);
            double tall = 0.3 + r.nextDouble() * 0.6;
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
                if (top < 8 || f.depth(p.x(), p.z()) + (size + 6) / f.radius() > 0.93 || crowded(p, stem + 6)) continue;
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
            Spot p = pick(r, f, 0, 0.9);
            if (crowded(p, 4)) continue;
            Kind kind = Kind.values()[r.nextInt(3)];
            int h = 3 + r.nextInt(6);
            shrooms.add(new Shroom(kind, p.x(), p.z(), h, 2 + r.nextDouble() * 2.5, 0.6 + r.nextDouble() * 0.5,
                    r.nextDouble() * 2 - 1, r.nextDouble() * 2 - 1, r.nextInt(4), r.nextDouble() * 6.3, false, false, false));
        }
        // fairy rings of puffs: step on one to be thrown up
        int rings = 3 + r.nextInt(4);
        for (int k = 0, tries = 0; k < rings && tries < 60; tries++) {
            Spot c = pick(r, f, 0, 0.75);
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
            Spot c = pick(r, f, 0, 0.85);
            if (!crowded(c, 3)) buttons.add(c);
        }
        int n = 3 + r.nextInt(4);
        for (int k = 0, tries = 0; k < n && tries < 60; tries++) {
            Spot c = pick(r, f, 0, 0.7);
            if (crowded(c, 4)) continue;
            herds.add(c);
            k++;
        }
        thread(r);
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
        for (Shroom s : shrooms)
            if (Math.hypot(p.x() - s.x(), p.z() - s.z()) < s.stem() + gap) return true;
        return false;
    }
}
