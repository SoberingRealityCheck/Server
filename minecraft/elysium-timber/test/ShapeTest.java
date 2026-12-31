package dev.elysium.timber;

import java.nio.file.*;
import java.util.*;

/**
 * Runs TreeShape over every tree model of elysium_flora without the game: alone on flat and sloping ground, in pairs whose
 * crowns meet, and beside log cabins. args: trees.txt and bare_trees.txt from tools/models.py.
 */
public final class ShapeTest {
    record Model(String name, int[] cells) {}                 // x, y, z, cell
    static final Random R = new Random(7);
    static List<TreeShape.Bare> bare;

    /** A patch of land: cells, and which tree (or cabin, -1) each log came from. */
    static final class Land implements TreeShape.Cells {
        final Map<Integer, Integer> cell = new HashMap<>(), from = new HashMap<>();
        final int sx, sz; int cx, cy, cz;                     // rise per 8 blocks; the cut
        Land(int sx, int sz) { this.sx = sx; this.sz = sz; }
        int ground(int x, int z) { return Math.floorDiv(x * sx + z * sz, 8); }
        int get(int x, int y, int z) { return y < ground(x, z) ? TreeShape.SOLID : cell.getOrDefault(TreeShape.pack(x, y, z), 0); }
        public int at(int x, int y, int z) { return get(x + cx, y + cy, z + cz); }
        void put(int x, int y, int z, int c, int who) { int p = TreeShape.pack(x, y, z); cell.put(p, c); from.put(p, who); }

        /** The same rules as TemplateTreeFeature. */
        boolean grow(Model m, int ox, int oz, int turn, int who) {
            int oy = ground(ox, oz); int[] c = m.cells;
            for (int i = 0; i < c.length; i += 4) if (c[i] == 0 && c[i + 2] == 0 && log(c[i + 3]) && !free(get(ox, oy + c[i + 1], oz))) return false;
            for (int i = 0; i < c.length; i += 4) {
                int x = c[i], z = c[i + 2], s = c[i + 3];
                for (int t = 0; t < turn; t++) { int k = x; x = -z; z = k; s = turn(s); }
                x += ox; z += oz; int y = oy + c[i + 1], old = get(x, y, z);
                if (!free(old) || !log(s) && (old & 7) == TreeShape.LEAF) continue;
                put(x, y, z, s, who);
                if (log(s) && c[i + 1] == 0) for (int d = 1; d <= 5 && free(get(x, y - d, z)); d++) put(x, y - d, z, s, who);
            }
            return true;
        }

        /** Log walls, plank floor and roof, as a player builds them. */
        void cabin(int ox, int oz, int w) {
            int oy = ground(ox, oz);
            for (int x = 0; x < w; x++) for (int z = 0; z < w; z++) for (int y = -3; y < 5; y++) {
                boolean wall = x == 0 || z == 0 || x == w - 1 || z == w - 1;
                int c = y < 0 || y == 4 ? TreeShape.BUILT : !wall ? TreeShape.NONE : TreeShape.full(z == 0 || z == w - 1 ? 0 : 2);
                if (y < 0 && !free(get(ox + x, oy + y, oz + z))) continue;
                put(ox + x, oy + y, oz + z, c, -1);
            }
        }
        TreeShape.Found cut(int p) { cx = TreeShape.x(p); cy = TreeShape.y(p); cz = TreeShape.z(p); return TreeShape.find(this, bare); }
        List<Integer> logs(int who) {
            List<Integer> l = new ArrayList<>();
            for (var e : cell.entrySet()) if (log(e.getValue()) && from.get(e.getKey()) == who) l.add(e.getKey());
            Collections.sort(l); return l;
        }
        /** Leaf distances as the game keeps them. */
        void settle() {
            List<Integer> now = new ArrayList<>(); Set<Integer> in = new HashSet<>();
            for (var e : cell.entrySet()) if (log(e.getValue())) now.add(e.getKey());
            for (var e : cell.entrySet()) if ((e.getValue() & 7) == TreeShape.LEAF) e.setValue(TreeShape.leaf(7));
            for (int d = 1; d < 7; d++) {
                List<Integer> next = new ArrayList<>();
                for (int p : now) for (int[] f : TreeShape.FACES) {
                    int q = TreeShape.pack(TreeShape.x(p) + f[0], TreeShape.y(p) + f[1], TreeShape.z(p) + f[2]);
                    if ((cell.getOrDefault(q, 0) & 7) == TreeShape.LEAF && in.add(q)) { cell.put(q, TreeShape.leaf(d)); next.add(q); }
                }
                now = next;
            }
        }
    }

    static boolean log(int c) { return (c & 7) == TreeShape.FULL || (c & 7) == TreeShape.THIN; }
    static boolean free(int c) { return (c & 7) == TreeShape.NONE || (c & 7) == TreeShape.LEAF; }
    static int turn(int s) {
        if ((s & 7) == TreeShape.FULL) { int a = s >> 3 & 3; return TreeShape.full(a == 1 ? 1 : 2 - a); }
        if ((s & 7) != TreeShape.THIN) return s;
        int a = s >> 5; // north -> east -> south -> west
        return TreeShape.thin(a & 3 | (a >> 2 & 1) << 5 | (a >> 5 & 1) << 3 | (a >> 3 & 1) << 4 | (a >> 4 & 1) << 2);
    }

    static final class Tally {
        final String what; int cuts, whole, none, most; double left, took; final Map<String, Integer> bad = new TreeMap<>();
        Tally(String what) { this.what = what; }
        void add(Land land, int who, int p, String name) {
            var f = land.cut(p); cuts++;
            if (!f.tree()) { none++; bad.merge(name + ": " + f.why().split(":")[0], 1, Integer::sum); return; }
            int own = 0; Map<Integer, Integer> other = new HashMap<>();
            for (int q : f.logs()) { int w = land.from.get(TreeShape.pack(TreeShape.x(q) + land.cx, TreeShape.y(q) + land.cy, TreeShape.z(q) + land.cz)); if (w == who) own++; else other.merge(w, 1, Integer::sum); }
            double total = land.logs(who).size(), worst = 0;
            for (var e : other.entrySet()) worst = Math.max(worst, e.getValue() / (double) land.logs(e.getKey()).size());
            if (own >= total * .95) whole++; left += 1 - own / total; took += worst;
            if (own < total * .8) bad.merge(name + ": left " + (int) (100 - 100 * own / total) + "%", 1, Integer::sum);
            if (worst > .5) { most++; bad.merge(name + ": felled the other", 1, Integer::sum); }
        }
        void print() {
            System.out.printf("%-22s cuts %5d  whole tree down %.3f  not felled %.3f  left standing %.3f  neighbour felled %.4f  wood taken from it %.4f%n", what, cuts, whole / (double) cuts, none / (double) cuts, left / cuts, most / (double) cuts, took / cuts);
            bad.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(6).forEach(e -> System.out.println("      " + e.getValue() + "  " + e.getKey()));
        }
    }

    /** Where a player would cut: within reach of the ground. */
    static int low(Land l, int who) {
        List<Integer> logs = l.logs(who); logs.removeIf(p -> TreeShape.y(p) - l.ground(TreeShape.x(p), TreeShape.z(p)) > 3);
        return logs.isEmpty() ? pick(l.logs(who)) : pick(logs);
    }

    /** Trunks with at least one block between them; trees that share a stump can't be told apart, nor by a player. */
    static boolean apart(Land l, int who) {
        for (int p : l.logs(who)) if (TreeShape.y(p) - l.ground(TreeShape.x(p), TreeShape.z(p)) <= 1) for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) for (int z = -1; z <= 1; z++) {
            int q = TreeShape.pack(TreeShape.x(p) + x, TreeShape.y(p) + y, TreeShape.z(p) + z);
            if (l.from.getOrDefault(q, who) != who && log(l.cell.get(q))) return false;
        }
        return true;
    }

    static int pick(List<Integer> l) { return l.get(R.nextInt(l.size())); }

    public static void main(String[] a) throws Exception {
        List<Model> models = new ArrayList<>();
        for (String line : Files.readAllLines(Path.of(a[0]))) {
            String[] w = line.split(" "); int[] c = new int[(w.length - 1) * 4];
            for (int i = 1; i < w.length; i++) { String[] v = w[i].split(","); for (int k = 0; k < 4; k++) c[(i - 1) * 4 + k] = Integer.parseInt(v[k]); }
            models.add(new Model(w[0], c));
        }
        bare = BareTrees.read(Files.readAllLines(Path.of(a[1])));
        Tally flat = new Tally("alone, flat"), slope = new Tally("alone, 1 in 2 slope"), pair = new Tally("two, crowns meet"), high = new Tally("  cut anywhere on it"), woods = new Tally("five trees, slope"), near = new Tally("tree beside a cabin");
        long t0 = System.nanoTime(), worst = 0;
        for (Model m : models) for (int s = 0; s < 2; s++) {
            Land l = new Land(s * 4, 0); l.grow(m, 0, 0, R.nextInt(4), 1); l.settle(); var logs = l.logs(1);
            for (int i = 0; i < 3; i++) { long t = System.nanoTime(); (s == 0 ? flat : slope).add(l, 1, pick(logs), m.name); if (m.cells.length > 0) worst = Math.max(worst, System.nanoTime() - t); }
        }
        for (int i = 0; i < 6000; i++) {
            Model m = models.get(R.nextInt(models.size())), n = models.get(R.nextInt(models.size())); Land l = new Land(R.nextInt(5) - 2, R.nextInt(5) - 2);
            if (!l.grow(m, 0, 0, R.nextInt(4), 1)) continue;
            double an = R.nextDouble() * 6.283, d = 3 + R.nextDouble() * 6;
            if (!l.grow(n, (int) Math.round(Math.cos(an) * d), (int) Math.round(Math.sin(an) * d), R.nextInt(4), 2)) continue;
            if (!apart(l, 1)) continue; l.settle(); pair.add(l, 1, low(l, 1), m.name + " + " + n.name); high.add(l, 1, pick(l.logs(1)), m.name + " + " + n.name);
        }
        for (int i = 0; i < 1500; i++) {
            Land l = new Land(R.nextInt(5) - 2, R.nextInt(5) - 2); int who = 0; Model first = null;
            for (int k = 0; k < 5; k++) { Model m = models.get(R.nextInt(models.size())); if (l.grow(m, R.nextInt(15) - 7, R.nextInt(15) - 7, R.nextInt(4), who + 1)) { who++; if (first == null) first = m; } }
            if (!apart(l, 1)) continue; l.settle(); woods.add(l, 1, low(l, 1), first.name);
        }
        int cabins = 0, fell = 0; Map<String, Integer> why = new TreeMap<>();
        for (int i = 0; i < 3000; i++) {
            Land l = new Land(0, 0); int w = 5 + R.nextInt(5); l.cabin(1 + R.nextInt(3), -R.nextInt(w), w);
            Model m = models.get(R.nextInt(models.size())); if (!l.grow(m, 0, 0, R.nextInt(4), 1)) continue;
            l.settle(); var f = l.cut(pick(l.logs(-1))); cabins++; if (f.tree()) { fell++; why.merge(m.name, 1, Integer::sum); }
            if (apart(l, 1)) near.add(l, 1, low(l, 1), m.name);
        }
        for (Tally t : List.of(flat, slope, pair, high, woods, near)) t.print();
        System.out.printf("cabin logs cut %d, cabins felled %d %s%nslowest cut %.1f ms, all in %.1f s%n", cabins, fell, fell > 12 ? "" : why, worst / 1e6, (System.nanoTime() - t0) / 1e9);
    }
}
