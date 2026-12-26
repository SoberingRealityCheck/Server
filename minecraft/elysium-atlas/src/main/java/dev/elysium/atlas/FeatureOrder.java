package dev.elysium.atlas;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/**
 * Makes every biome list its features in one common order, before Minecraft sorts them.
 *
 * <p>The game merges all biomes' feature lists into one order per step and refuses loops
 * (biome A: grass then bush, biome B: bush then grass, or longer chains through several
 * biomes). Mod biomes disagree like this. With thousands of biomes the game spends about a
 * minute naming the culprits and Biolith's fallback sorter another, on the first new chunk.
 *
 * <p>Rule: the order most biomes use wins. Pairs are taken from the most to the least
 * common, and a pair that would close a loop is ignored. Only lists that used an ignored
 * pair are rearranged. The game's own placement order already is one merged list, so a
 * biome still gets exactly its own features.
 */
public final class FeatureOrder {
    private FeatureOrder() {}

    /**
     * @param biomes per biome, per step, the features in listed order (compared by identity)
     * @return the same shape in a loop-free order, or {@code null} if there is no loop
     */
    public static <T> List<List<List<T>>> resolve(List<List<List<T>>> biomes) {
        // Number each (step, feature) by first appearance, and count neighbouring pairs.
        List<Map<T, Integer>> ids = new ArrayList<>();
        List<Map<Integer, Integer>> next = new ArrayList<>();
        for (var steps : biomes) {
            for (int s = 0; s < steps.size(); s++) {
                while (ids.size() <= s) ids.add(new IdentityHashMap<>());
                int previous = -1;
                for (T feature : steps.get(s)) {
                    Integer id = ids.get(s).get(feature);
                    if (id == null) {
                        id = next.size();
                        ids.get(s).put(feature, id);
                        next.add(new HashMap<>());
                    }
                    if (previous >= 0 && previous != id) next.get(previous).merge(id, 1, Integer::sum);
                    previous = id;
                }
            }
        }
        int[] loop = loops(next);
        if (loop == null) return null;

        // Keep every pair outside a loop; inside one, add the common pairs first.
        List<List<Integer>> kept = new ArrayList<>();
        for (int i = 0; i < next.size(); i++) kept.add(new ArrayList<>());
        List<int[]> contested = new ArrayList<>();
        for (int a = 0; a < next.size(); a++) {
            for (var e : next.get(a).entrySet()) {
                if (loop[a] == loop[e.getKey()]) contested.add(new int[] {a, e.getKey(), e.getValue()});
                else kept.get(a).add(e.getKey());
            }
        }
        contested.sort((x, y) -> x[2] != y[2] ? Integer.compare(y[2], x[2])
                : x[0] != y[0] ? Integer.compare(x[0], y[0]) : Integer.compare(x[1], y[1]));
        for (int[] e : contested) {
            if (!reaches(kept, loop, e[1], e[0])) kept.get(e[0]).add(e[1]);
        }

        // Topological order, earliest first appearance first.
        int[] waiting = new int[next.size()];
        for (var out : kept) for (int b : out) waiting[b]++;
        PriorityQueue<Integer> ready = new PriorityQueue<>();
        for (int i = 0; i < waiting.length; i++) if (waiting[i] == 0) ready.add(i);
        int[] rank = new int[next.size()];
        for (int r = 0; !ready.isEmpty(); r++) {
            int a = ready.poll();
            rank[a] = r;
            for (int b : kept.get(a)) if (--waiting[b] == 0) ready.add(b);
        }

        List<List<List<T>>> result = new ArrayList<>(biomes.size());
        for (var steps : biomes) {
            List<List<T>> ordered = new ArrayList<>(steps.size());
            for (int s = 0; s < steps.size(); s++) {
                Map<T, Integer> stepIds = ids.get(s);
                List<T> list = new ArrayList<>(steps.get(s));
                list.sort((x, y) -> Integer.compare(rank[stepIds.get(x)], rank[stepIds.get(y)]));
                ordered.add(list);
            }
            result.add(ordered);
        }
        return result;
    }

    /** Tarjan's strongly connected components; null if every component is a single node. */
    private static int[] loops(List<Map<Integer, Integer>> next) {
        int n = next.size();
        int[] index = new int[n], low = new int[n], component = new int[n], stack = new int[n];
        boolean[] open = new boolean[n];
        Arrays.fill(index, -1);
        List<java.util.Iterator<Integer>> pending = new ArrayList<>();
        int[] path = new int[n];
        int count = 0, top = 0, components = 0;
        boolean found = false;
        for (int root = 0; root < n; root++) {
            if (index[root] >= 0) continue;
            int depth = 0;
            int node = root;
            while (true) {
                if (node >= 0) { // first visit
                    index[node] = low[node] = count++;
                    stack[top++] = node;
                    open[node] = true;
                    path[depth++] = node;
                    pending.add(next.get(node).keySet().iterator());
                }
                int a = path[depth - 1];
                node = -1;
                var edges = pending.get(depth - 1);
                while (edges.hasNext() && node < 0) {
                    int b = edges.next();
                    if (index[b] < 0) node = b;
                    else if (open[b]) low[a] = Math.min(low[a], index[b]);
                }
                if (node >= 0) continue;
                pending.remove(--depth);
                if (depth > 0) low[path[depth - 1]] = Math.min(low[path[depth - 1]], low[a]);
                if (low[a] == index[a]) {
                    int size = 0, m;
                    do {
                        m = stack[--top];
                        open[m] = false;
                        component[m] = components;
                        size++;
                    } while (m != a);
                    components++;
                    found |= size > 1;
                }
                if (depth == 0) break;
            }
        }
        return found ? component : null;
    }

    /** Whether {@code to} can be reached from {@code from} without leaving their loop. */
    private static boolean reaches(List<List<Integer>> kept, int[] loop, int from, int to) {
        boolean[] seen = new boolean[kept.size()];
        int[] todo = new int[kept.size()];
        int size = 0;
        todo[size++] = from;
        seen[from] = true;
        while (size > 0) {
            int a = todo[--size];
            if (a == to) return true;
            for (int b : kept.get(a)) {
                if (!seen[b] && loop[b] == loop[from]) {
                    seen[b] = true;
                    todo[size++] = b;
                }
            }
        }
        return false;
    }
}
