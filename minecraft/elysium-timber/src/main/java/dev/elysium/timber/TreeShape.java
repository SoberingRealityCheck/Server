package dev.elysium.timber;

import it.unimi.dsi.fastutil.ints.Int2IntOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntArrayList;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import java.util.List;

/**
 * Which logs belong to the same tree as the one being cut. Knows nothing of the game, so test/ShapeTest runs it over every
 * tree model without a server. Positions are relative to the cut log.
 *
 * Trees are told apart by how their wood is joined. A thin log's arms are the path its limb grew along, so two crowns
 * that merely touch have no arm between them. Full logs carry no such mark: where they touch, each limb goes to the
 * trunk it is fewest touches from.
 */
public final class TreeShape {
    public static final int NONE = 0, SOLID = 1, FULL = 2, THIN = 3, LEAF = 4, BUILT = 5;

    /** What stands at a place: a kind, with the axis of a full log, the arms of a thin log, or a leaf's distance to wood. */
    public interface Cells {
        int at(int x, int y, int z);
    }

    /** Axis: 0 x, 1 y, 2 z. */
    public static int full(int axis) { return FULL | axis << 3; }
    /** One bit for each face, in the order of FACES. */
    public static int thin(int arms) { return THIN | arms << 5; }
    public static int leaf(int distance) { return LEAF | distance << 11; }

    /** A dead tree model: x, y, z of each log, counted from one that stands on the ground. */
    public record Bare(String name, int[] logs) {}

    /** The tree's logs, nearest the cut first; empty when this is no tree, and then why. */
    public record Found(int[] logs, String why) {
        static Found no(String why) { return new Found(new int[0], why); }
        public boolean tree() { return logs.length > 0; }
    }

    /** Down, up, north, south, west, east. */
    static final int[][] FACES = {{0, -1, 0}, {0, 1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};
    private static final int[][] AROUND = around();

    /** The biggest model has 974 logs; a wood of touching trunks can chain far beyond one tree. */
    private static final int MOST_LOGS = 4000, REACH = 48;
    /** A broken-off piece with no ground of its own that goes down with the tree it leans on. */
    private static final int PIECE = 48;
    private static final int FEWEST_LEAVES = 4;
    private static final float LEAVES_PER_LOG = 0.3f;

    private final Cells cells;
    private final List<Bare> bare;
    private final Int2IntOpenHashMap seen = new Int2IntOpenHashMap();

    private TreeShape(Cells cells, List<Bare> bare) {
        this.cells = cells;
        this.bare = bare;
        this.seen.defaultReturnValue(-1);
    }

    public static Found find(Cells cells, List<Bare> bare) {
        return new TreeShape(cells, bare).find();
    }

    public static int pack(int x, int y, int z) { return x + 512 | y + 512 << 10 | z + 512 << 20; }
    public static int x(int p) { return (p & 1023) - 512; }
    public static int y(int p) { return (p >> 10 & 1023) - 512; }
    public static int z(int p) { return (p >> 20 & 1023) - 512; }

    private Found find() {
        int cut = pack(0, 0, 0);
        if (!log(at(cut))) return Found.no("no log");
        IntArrayList wood = joined(cut, MOST_LOGS);
        IntOpenHashSet tree = ownTree(wood, cut);
        addPieces(tree);

        int built = 0, builtNear = 0, near = 0;
        for (int p : tree) {
            boolean close = Math.max(Math.abs(x(p)), Math.max(Math.abs(y(p)), Math.abs(z(p)))) <= 3;
            if (close) near++;
            for (int[] d : FACES) {
                if ((at(step(p, d)) & 7) != BUILT) continue;
                built++;
                if (close) builtNear++;
            }
        }
        if (built >= 3 && built * 12 > tree.size() || builtNear >= 3 && builtNear * 6 > near) return Found.no("part of a building");
        int leaves = leaves(tree);
        if ((leaves < FEWEST_LEAVES || leaves < tree.size() * LEAVES_PER_LOG) && !deadTree(tree)) return Found.no("too few leaves: " + leaves + " on " + tree.size() + " logs");

        // out from the cut along any touching wood, then whatever that missed
        IntArrayList order = new IntArrayList(tree.size());
        IntOpenHashSet left = new IntOpenHashSet(tree);
        left.remove(cut);
        order.add(cut);
        for (int i = 0; i < order.size(); i++) {
            for (int[] d : AROUND) {
                int q = step(order.getInt(i), d);
                if (left.remove(q)) order.add(q);
            }
        }
        order.addAll(left);
        return new Found(order.toIntArray(), "tree");
    }

    /** All wood joined to this log, a neighbour's too where full logs touch. */
    private IntArrayList joined(int start, int most) {
        IntArrayList out = new IntArrayList();
        IntOpenHashSet in = new IntOpenHashSet();
        out.add(start);
        in.add(start);
        for (int i = 0; i < out.size() && out.size() < most; i++) {
            int p = out.getInt(i);
            for (int[] d : AROUND) {
                int q = step(p, d);
                if (!in.contains(q) && joint(p, q, d) > 0) {
                    in.add(q);
                    out.add(q);
                }
            }
        }
        return out;
    }

    /** 0 apart, 1 touching, perhaps by chance, 2 grown together. */
    private int joint(int p, int q, int[] d) {
        int a = at(p), b = at(q);
        if (!log(a) || !log(b)) return 0;
        boolean thinA = (a & 7) == THIN, thinB = (b & 7) == THIN;
        int face = face(d);
        if (face < 0) return thinA || thinB ? 0 : 1;
        // a limb that ran into another tree's wood keeps its arm, but nothing reaches back
        if (thinA && thinB) return arm(a, face) && arm(b, face ^ 1) ? 2 : arm(a, face) || arm(b, face ^ 1) ? 1 : 0;
        if (thinA || thinB) return arm(thinA ? a : b, thinA ? face : face ^ 1) ? 1 : 0;
        int along = d[0] != 0 ? 0 : d[1] != 0 ? 1 : 2;
        return (a >> 3 & 3) == along && (b >> 3 & 3) == along ? 2 : 1;
    }

    /**
     * The part of the joined wood that stands on the same trunk as the cut log. Wood that has grown together is one limb;
     * limbs with a foot on the ground are trunks, and every other limb belongs to the trunk it is fewest touches from.
     */
    private IntOpenHashSet ownTree(IntArrayList wood, int cut) {
        int n = wood.size();
        Int2IntOpenHashMap index = new Int2IntOpenHashMap(n);
        index.defaultReturnValue(-1);
        for (int i = 0; i < n; i++) index.put(wood.getInt(i), i);
        int[] limb = new int[n];
        for (int i = 0; i < n; i++) limb[i] = i;
        for (int i = 0; i < n; i++) {
            for (int f = 1; f < 6; f += 2) {
                int j = index.get(step(wood.getInt(i), FACES[f]));
                if (j >= 0 && joint(wood.getInt(i), wood.getInt(j), FACES[f]) == 2) join(limb, i, j);
            }
        }
        IntArrayList feet = new IntArrayList();
        for (int i = 0; i < n; i++) if (upright(wood.getInt(i)) && ground(wood.getInt(i))) feet.add(i);
        // feet side by side are one trunk
        for (int i = 0; i < feet.size(); i++) {
            int p = wood.getInt(feet.getInt(i));
            for (int j = 0; j < i; j++) {
                int q = wood.getInt(feet.getInt(j));
                if (Math.abs(x(p) - x(q)) <= 1 && Math.abs(z(p) - z(q)) <= 1 && Math.abs(y(p) - y(q)) <= 4) join(limb, feet.getInt(i), feet.getInt(j));
            }
        }
        IntArrayList[] logs = new IntArrayList[n];
        for (int i = 0; i < n; i++) {
            int l = root(limb, i);
            if (logs[l] == null) logs[l] = new IntArrayList();
            logs[l].add(wood.getInt(i));
        }

        int[] trunk = new int[n];
        java.util.Arrays.fill(trunk, -1);
        IntArrayList open = new IntArrayList();
        for (int i : feet) trunk[root(limb, i)] = root(limb, i);
        int trunks = 0;
        for (int l = 0; l < n; l++) {
            if (logs[l] == null) continue;
            if (trunk[l] >= 0) trunks++; else open.add(l);
        }
        if (trunks <= 1) return new IntOpenHashSet(wood);
        // out from the trunks, a ring of limbs at a time; corners only where no face touches
        while (!open.isEmpty()) {
            Int2IntOpenHashMap found = new Int2IntOpenHashMap();
            for (int reach = 6; reach <= AROUND.length && found.isEmpty(); reach += 20) {
                for (int l : open) {
                    int best = best(logs[l], reach, index, limb, trunk);
                    if (best >= 0) found.put(l, best);
                }
            }
            if (found.isEmpty()) break;
            for (var e : found.int2IntEntrySet()) trunk[e.getIntKey()] = e.getIntValue();
            open.removeIf((int l) -> trunk[l] >= 0);
        }
        int mine = trunk[root(limb, index.get(cut))];
        IntOpenHashSet tree = new IntOpenHashSet();
        for (int i = 0; i < n; i++) if (trunk[root(limb, i)] == mine) tree.add(wood.getInt(i));
        return tree;
    }

    /**
     * The trunk a limb grew from, of those it touches. A limb can also have run into a neighbour's wood, so more touches
     * count for a trunk, and touches far above the limb's lower end count against it: limbs rise from where they start.
     */
    private int best(IntArrayList logs, int reach, Int2IntOpenHashMap index, int[] limb, int[] trunk) {
        int low = Integer.MAX_VALUE;
        for (int p : logs) low = Math.min(low, y(p));
        Int2IntOpenHashMap touches = new Int2IntOpenHashMap(), height = new Int2IntOpenHashMap();
        height.defaultReturnValue(Integer.MAX_VALUE);
        for (int p : logs) {
            for (int f = 0; f < reach; f++) {
                int j = index.get(step(p, AROUND[f]));
                if (j < 0) continue;
                int t = trunk[root(limb, j)];
                if (t < 0 || joint(p, step(p, AROUND[f]), AROUND[f]) == 0) continue;
                touches.addTo(t, 1);
                height.put(t, Math.min(height.get(t), y(p) - low));
            }
        }
        int best = -1, most = Integer.MIN_VALUE;
        for (var e : touches.int2IntEntrySet()) {
            int score = Math.min(e.getIntValue(), 4) * 2 - height.get(e.getIntKey());
            if (score > most || score == most && e.getIntKey() < best) {
                most = score;
                best = e.getIntKey();
            }
        }
        return best;
    }

    /** Loose limbs caught in the crown, with no trunk or ground of their own: left behind they would hang in the air. */
    private void addPieces(IntOpenHashSet tree) {
        IntOpenHashSet looked = new IntOpenHashSet();
        for (int p : tree.toIntArray()) {
            for (int[] d : AROUND) {
                int q = step(p, d);
                if (tree.contains(q) || looked.contains(q) || !log(at(q))) continue;
                IntArrayList piece = joined(q, PIECE + 1);
                looked.addAll(piece);
                if (piece.size() > PIECE) continue;
                boolean loose = true;
                for (int i : piece) if (tree.contains(i) || ground(i)) loose = false;
                if (loose) tree.addAll(piece);
            }
        }
    }

    /** Leaves held up by this tree: each leaf knows its distance to the nearest wood, so a neighbour's do not count. */
    private int leaves(IntOpenHashSet tree) {
        int count = 0;
        IntOpenHashSet in = new IntOpenHashSet(tree);
        IntArrayList now = new IntArrayList(tree);
        for (int d = 1; d <= 6 && !now.isEmpty(); d++) {
            IntArrayList next = new IntArrayList();
            for (int p : now) {
                for (int[] f : FACES) {
                    int q = step(p, f), c = at(q);
                    if ((c & 7) == LEAF && (c >> 11) == d && in.add(q)) next.add(q);
                }
            }
            count += next.size();
            now = next;
        }
        return count;
    }

    /** A burnt or dead tree has no leaves to show for itself, so its wood has to match one of our dead models. */
    private boolean deadTree(IntOpenHashSet tree) {
        for (Bare model : bare) {
            int n = model.logs().length / 3;
            if (tree.size() < n * 0.8 || tree.size() > n * 1.4 + 8) continue;
            for (int foot : tree) {
                if (!ground(foot)) continue;
                // the model may be sunk into a slope or stand on roots that were run down it
                for (int lift = -2; lift <= 4; lift++) for (int turn = 0; turn < 4; turn++) {
                    int hit = 0, above = 0;
                    for (int i = 0; i < model.logs().length; i += 3) {
                        if (hit + n - i / 3 < n * 0.85) break;
                        int mx = model.logs()[i], mz = model.logs()[i + 2];
                        int tx = turn == 0 ? mx : turn == 1 ? -mz : turn == 2 ? -mx : mz;
                        int tz = turn == 0 ? mz : turn == 1 ? mx : turn == 2 ? -mz : -mx;
                        if (tree.contains(pack(x(foot) + tx, y(foot) + lift + model.logs()[i + 1], z(foot) + tz))) hit++;
                    }
                    if (hit < n * 0.85) continue;
                    for (int p : tree) if (y(p) >= y(foot) + lift) above++;
                    if (hit >= above * 0.85) return true;
                }
            }
        }
        return false;
    }

    /** A stem, and not a buttress, a limb that rests on the ground or the lowest course of a cabin wall. */
    private boolean upright(int p) { return (at(p) & 7) == THIN ? arm(at(p), 1) : (at(p) >> 3 & 3) == 1 && log(at(step(p, FACES[1]))); }

    private boolean ground(int p) {
        int k = at(step(p, FACES[0])) & 7;
        return k == SOLID || k == BUILT;
    }

    private int at(int p) {
        int c = seen.get(p);
        if (c >= 0) return c;
        int x = x(p), y = y(p), z = z(p);
        c = Math.abs(x) > REACH || Math.abs(z) > REACH || Math.abs(y) > 160 ? NONE : cells.at(x, y, z);
        seen.put(p, c);
        return c;
    }

    private static boolean log(int cell) { return (cell & 7) == FULL || (cell & 7) == THIN; }
    private static boolean arm(int cell, int face) { return (cell >> 5 >> face & 1) == 1; }
    private static int step(int p, int[] d) { return p + d[0] + (d[1] << 10) + (d[2] << 20); }

    private static int face(int[] d) {
        for (int i = 0; i < 6; i++) if (FACES[i][0] == d[0] && FACES[i][1] == d[1] && FACES[i][2] == d[2]) return i;
        return -1;
    }

    private static int root(int[] of, int i) {
        while (of[i] != i) i = of[i] = of[of[i]];
        return i;
    }

    private static void join(int[] of, int i, int j) { of[root(of, i)] = root(of, j); }

    private static int[][] around() {
        int[][] out = new int[26][];
        int n = 0;
        for (int[] f : FACES) out[n++] = f;
        for (int x = -1; x <= 1; x++) for (int y = -1; y <= 1; y++) for (int z = -1; z <= 1; z++) {
            if (Math.abs(x) + Math.abs(y) + Math.abs(z) > 1) out[n++] = new int[]{x, y, z};
        }
        return out;
    }
}
