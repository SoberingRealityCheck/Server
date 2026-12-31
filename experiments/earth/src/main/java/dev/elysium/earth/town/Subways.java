package dev.elysium.earth.town;

import dev.elysium.earth.gen.Noise;
import dev.elysium.earth.gen.TileCache;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReferenceArray;
import java.util.zip.GZIPInputStream;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Subways that trains can run in, where bake/subway has laid out a city's lines (data/subways.gz). Lines run in vaulted
 * tunnels, meet the street through {@link Station}s and their {@link Exits}, and pass over and under each other.
 *
 * Planned when a cube is made, never while a town's tile is: finding the exits looks at both the town and the ground.
 */
final class Subways {
    interface Sample { void at(Rails rails, Rails.Laid laid, int n); }
    record Built(Station station, Exits exits, Drawing drawing) {}
    /** One line across a square of 16: per column how far from the middle (right is positive), how far along, and the bed. */
    private record Strip(Rails rails, Rails.Laid laid, double[] across, double[] s, double[] bed, boolean[] straight) {}
    private record Square(int cx, int cz, Strip[] strips) {}

    private static final int CELL = 128;
    private static final double REACH = 9;
    private static final BlockState AIR = Blocks.AIR.defaultBlockState(), BRICK = Blocks.STONE_BRICKS.defaultBlockState(), CRACKED = Blocks.CRACKED_STONE_BRICKS.defaultBlockState(), MOSSY = Blocks.MOSSY_STONE_BRICKS.defaultBlockState();

    private final Towns towns;
    private final Towns.Land land;
    private final Noise noise;
    private final List<int[]> cities = new ArrayList<>();
    private final List<Station> stations = new ArrayList<>();
    private final Long2ObjectOpenHashMap<List<Rails>> cells = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<List<Station>> stops = new Long2ObjectOpenHashMap<>();
    private final TileCache<Rails.Laid> laid = new TileCache<>(48);
    private final TileCache<Built> built = new TileCache<>(40);
    private final TileCache<Exits> plans = new TileCache<>(200);
    private final AtomicReferenceArray<Square> squares = new AtomicReferenceArray<>(1024);
    private final ConcurrentHashMap<Long, Boolean> old = new ConcurrentHashMap<>();
    private final List<Rails> lines = new ArrayList<>();

    Subways(Towns towns, Towns.Land land, Noise noise) {
        this.towns = towns; this.land = land; this.noise = noise;
        try (InputStream in = Subways.class.getResourceAsStream("/elysium_earth/subways.gz")) {
            if (in != null) read(new BufferedReader(new InputStreamReader(new GZIPInputStream(in), StandardCharsets.UTF_8)));
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }

    /** "city x0 z0 x1 z1", then a line each: number x2 z2 heading y;moves;stations. */
    private void read(BufferedReader in) throws IOException {
        for (String text = in.readLine(); text != null; text = in.readLine()) {
            String[] part = text.split(";", -1), head = part[0].split(" ");
            if (head[0].equals("city")) { cities.add(new int[]{Integer.parseInt(head[1]), Integer.parseInt(head[2]), Integer.parseInt(head[3]), Integer.parseInt(head[4])}); continue; }
            String[] m = part[1].split(" ");
            Rails.Move[] moves = new Rails.Move[m.length];
            for (int n = 0; n < m.length; n++) {
                String[] v = m[n].substring(1).split(",");
                moves[n] = new Rails.Move("SCTR".indexOf(m[n].charAt(0)), Integer.parseInt(v[0]), v.length > 1 ? Integer.parseInt(v[1]) : 0);
            }
            int number = Integer.parseInt(head[0]);
            Rails r = new Rails(number, Integer.parseInt(head[1]), Integer.parseInt(head[2]), Integer.parseInt(head[3]), Integer.parseInt(head[4]), moves);
            for (String s : part[2].split(" ")) {
                if (s.isEmpty()) continue;
                String[] v = s.split(",");
                int sx = Integer.parseInt(v[0]), sz = Integer.parseInt(v[1]);
                // Told by its place, not its row: a city added later leaves every other station as it was.
                Station st = new Station(noise, (sx * 73856093 ^ sz * 19349663) & 0x3FFFFFFF, number, sx, sz, Integer.parseInt(v[2]), Integer.parseInt(v[3]), Integer.parseInt(v[4]), Integer.parseInt(v[5]));
                r.stations.add(st);
                stations.add(st);
                int b = Exits.REACH + 20;
                for (int j = Math.floorDiv(st.z - b, CELL); j <= Math.floorDiv(st.z + b, CELL); j++) for (int i = Math.floorDiv(st.x - b, CELL); i <= Math.floorDiv(st.x + b, CELL); i++)
                    stops.computeIfAbsent(Rails.flat(i, j), k -> new ArrayList<>()).add(st);
            }
            lines.add(r);
            index(r);
        }
    }

    private void index(Rails r) {
        double x = r.x2 / 2.0, z = r.z2 / 2.0;
        int h = r.heading;
        Set<Long> seen = new HashSet<>();
        for (Rails.Move m : r.moves) {
            int[] d = Rails.EIGHT[h], q = Rails.EIGHT[h + 2 & 7];
            double a, b;
            if (m.kind() == Rails.TURN) {
                int k = h + m.n() & 7; int[] e = Rails.EIGHT[k];
                double u = h % 2 == 1 ? 9.5 : 13.5, v = h % 2 == 1 ? 13.5 : 9.5;
                a = x + d[0] * (u + 2) + e[0] * (v + 2); b = z + d[1] * (u + 2) + e[1] * (v + 2); h = k;
            } else if (m.kind() == Rails.SHIFT) {
                int w = Math.abs(m.n());
                a = x + d[0] * (2 * w + 2) + q[0] * m.n(); b = z + d[1] * (2 * w + 2) + q[1] * m.n();
            } else { int n = m.kind() == Rails.SLOPE ? m.along() : m.n(); a = x + d[0] * n; b = z + d[1] * n; }
            for (int j = Math.floorDiv((int) Math.min(z, b) - 30, CELL); j <= Math.floorDiv((int) Math.max(z, b) + 30, CELL); j++) for (int i = Math.floorDiv((int) Math.min(x, a) - 30, CELL); i <= Math.floorDiv((int) Math.max(x, a) + 30, CELL); i++)
                if (seen.add(Rails.flat(i, j))) cells.computeIfAbsent(Rails.flat(i, j), k -> new ArrayList<>()).add(r);
            x = a; z = b;
        }
    }

    private List<Rails> rails(int x, int z) { return cells.getOrDefault(Rails.flat(Math.floorDiv(x, CELL), Math.floorDiv(z, CELL)), List.of()); }
    private List<Station> stops(int x, int z) { return stops.getOrDefault(Rails.flat(Math.floorDiv(x, CELL), Math.floorDiv(z, CELL)), List.of()); }
    private Rails.Laid laid(Rails r) { return laid.get(0, r.line, r.x2, () -> r.lay(noise)); }

    /** Whether the subways here are these: not where nobody has laid them out, nor in what was explored before they were. */
    boolean covers(int x, int z) {
        for (int[] c : cities) if (x >= c[0] && z >= c[1] && x < c[2] && z < c[3]) return !explored(x, z);
        return false;
    }

    private boolean explored(int x, int z) {
        int i = x >> 8, j = z >> 8;
        long key = Rails.flat(i, j);
        Boolean known = old.get(key);
        if (known == null) old.put(key, known = land.older("subways", (i << 8) + 128, (j << 8) + 128, 512));
        return known;
    }

    /** A station is kept whole or left out. */
    private boolean stands(Station s) { return !explored(s.x, s.z) && !explored(s.x - 128, s.z - 128) && !explored(s.x + 128, s.z - 128) && !explored(s.x - 128, s.z + 128) && !explored(s.x + 128, s.z + 128); }

    List<Station> stationsNear(int x, int z, int reach) {
        List<Station> near = new ArrayList<>();
        for (Station s : stations) if (Math.abs(s.x - x) <= reach && Math.abs(s.z - z) <= reach && stands(s)) near.add(s);
        return near;
    }

    /** Every metre or so of every line in a square. */
    void near(int x0, int z0, int x1, int z1, Sample to) {
        Set<Rails> seen = new HashSet<>();
        for (int j = Math.floorDiv(z0, CELL); j <= Math.floorDiv(z1, CELL); j++) for (int i = Math.floorDiv(x0, CELL); i <= Math.floorDiv(x1, CELL); i++) seen.addAll(cells.getOrDefault(Rails.flat(i, j), List.of()));
        for (Rails r : lines) if (seen.contains(r)) {
            Rails.Laid l = laid(r);
            for (int n = 0; n < l.size; n++) if (l.x[n] >= x0 && l.x[n] <= x1 && l.z[n] >= z0 && l.z[n] <= z1) to.at(r, l, n);
        }
    }

    /** The stairs of the station nearest to a place. */
    List<Exits.Flight> flights(int x, int z, int reach) {
        return stationsNear(x, z, reach).stream().min(java.util.Comparator.comparingDouble(s -> Math.hypot(s.x - x, s.z - z))).map(s -> plan(s).flights).orElse(List.of());
    }

    Exits plan(Station s) { return plans.get(0, s.id, 0, () -> { Exits e = new Exits(towns, land, this, noise, s); e.plan(); return e; }); }

    Built built(Station s) {
        return built.get(0, s.id, 0, () -> {
            // Drawn on a station of its own, for a second drawing would add to the first.
            Station st = new Station(noise, s.id, s.line, s.x, s.z, s.axis, s.bed, s.half, s.depth);
            Exits e = plan(s);
            Drawing d = new Drawing();
            st.draw(d, land, land.decay(s.x, s.z));
            e.draw(d);
            d.finish(st::facing, land::surfaceY);
            Glow.grow(d, st, e, noise);
            return new Built(st, e, d);
        });
    }

    private Square square(int cx, int cz) {
        int slot = cx * 73 + cz * 1181 & 1023;
        Square q = squares.getAcquire(slot);
        if (q != null && q.cx == cx && q.cz == cz) return q;
        List<Strip> strips = new ArrayList<>();
        for (Rails r : rails(cx << 4, cz << 4)) {
            Rails.Laid l = laid(r);
            int[] near = new int[0];
            for (int j = -1; j <= 1; j++) for (int i = -1; i <= 1; i++) {
                int[] one = l.in(cx + i, cz + j);
                if (one != null) { int n = near.length; near = java.util.Arrays.copyOf(near, n + one.length); System.arraycopy(one, 0, near, n, one.length); }
            }
            if (near.length == 0) continue;
            double[] across = new double[256], s = new double[256], bed = new double[256];
            boolean[] straight = new boolean[256];
            boolean any = false;
            for (int c = 0; c < 256; c++) {
                double px = (cx << 4) + (c & 15) + 0.5, pz = (cz << 4) + (c >> 4) + 0.5, best = REACH * REACH;
                int at = -1;
                for (int n : near) { double a = px - l.x[n], b = pz - l.z[n], e = a * a + b * b; if (e < best) { best = e; at = n; } }
                across[c] = 99;
                if (at < 0 || explored((int) px, (int) pz)) continue;
                double a = px - l.x[at], b = pz - l.z[at], side = a * -l.dz[at] + b * l.dx[at], along = a * l.dx[at] + b * l.dz[at];
                any = true;
                across[c] = side >= 0 ? Math.sqrt(best) : -Math.sqrt(best);
                // Beside the line the distance to it is what counts; past its end the tunnel closes in a round wall.
                if (at > 0 && at < l.size - 1) across[c] = side;
                s[c] = l.s[at] + along; bed[c] = l.y[at];
                straight[c] = Math.abs(l.dx[at] * l.dz[at]) < 1e-6;
            }
            if (any) strips.add(new Strip(r, l, across, s, bed, straight));
        }
        q = new Square(cx, cz, strips.toArray(new Strip[0]));
        squares.setRelease(slot, q);
        return q;
    }

    /** The highest block in a square, or nothing: never too low. */
    int top(int x0, int z0, int x1, int z1) {
        int top = Towns.NOTHING;
        for (int cz = z0 >> 4; cz <= z1 >> 4; cz++) for (int cx = x0 >> 4; cx <= x1 >> 4; cx++) {
            if (!rails(cx << 4, cz << 4).isEmpty()) for (Strip t : square(cx, cz).strips) for (int c = 0; c < 256; c++) if (t.across[c] < 90) top = Math.max(top, (int) t.bed[c] + 10);
            for (Station s : stops(cx << 4, cz << 4)) if (stands(s) && close(s, cx, cz)) top = Math.max(top, built(s).drawing.top(cx, cz));
        }
        return top;
    }

    private static boolean close(Station s, int cx, int cz) { return Math.abs((cx << 4) + 8 - s.x) < Exits.REACH + 16 && Math.abs((cz << 4) + 8 - s.z) < Exits.REACH + 16; }

    /** How high a column is kept free of the sea that stands over its street, or nothing. */
    int dry(int x, int z) {
        int top = Towns.NOTHING;
        for (Station s : stops(x, z)) if (stands(s) && close(s, x >> 4, z >> 4)) top = Math.max(top, built(s).drawing.dry(x, z));
        return top;
    }

    /** The highest block above ground in a column, or nothing. */
    int crown(int x, int z) {
        int top = Towns.NOTHING;
        for (Station s : stops(x, z)) if (stands(s) && close(s, x >> 4, z >> 4)) top = Math.max(top, built(s).drawing.crown(x, z));
        return top;
    }

    void column(int x, int z, int y0, BlockState[] out) {
        List<Rails> rails = rails(x, z);
        List<Station> stops = stops(x, z);
        if (rails.isEmpty() && stops.isEmpty()) return;
        boolean[] hollow = new boolean[16];
        int c = (z & 15) << 4 | x & 15;
        Strip[] strips = rails.isEmpty() ? new Strip[0] : square(x >> 4, z >> 4).strips;
        for (Strip t : strips) if (t.across[c] < 90 && y0 <= t.bed[c] + 10 && y0 + 15 >= t.bed[c] - 2) tunnel(t, c, x, z, y0, out, hollow);
        for (Station s : stops) if (stands(s) && close(s, x >> 4, z >> 4)) {
            Built b = built(s);
            if (y0 <= b.drawing.top(x >> 4, z >> 4)) b.drawing.column(x, z, y0, out, hollow);
        }
        for (Strip t : strips) if (t.across[c] < 90 && y0 <= t.bed[c] + 3 && y0 + 15 >= t.bed[c]) for (int n = 0; n < 16; n++) {
            Rails.Track k = t.laid.tracks.get(BlockPos.asLong(x, y0 + n, z));
            if (k != null && (hollow[n] || out[n] != null && out[n].isAir())) out[n] = k.state();
        }
    }

    /** What must be saved with the blocks of a cube: bends in the track, and chests. */
    void tagged(int cx, int cy, int cz, java.util.function.BiConsumer<BlockPos, CompoundTag> to) {
        for (Rails r : rails(cx << 4, cz << 4)) {
            Rails.Laid l = laid(r);
            for (BlockPos p : l.tagged.getOrDefault(BlockPos.asLong(cx, cy, cz), List.of())) if (!explored(p.getX(), p.getZ())) to.accept(p, l.tracks.get(p.asLong()).tag());
        }
        for (Station s : stops(cx << 4, cz << 4)) if (stands(s) && close(s, cx, cz)) for (Finds.Kept k : built(s).station.kept)
            if (k.at().getX() >> 4 == cx && k.at().getY() >> 4 == cy && k.at().getZ() >> 4 == cz) to.accept(k.at(), k.tag());
    }

    // Tunnels ------------------------------------------------------------------------------------

    private static final int TWIN = 0, WIDE = 1, TUBES = 2;

    private void tunnel(Strip t, int c, int x, int z, int y0, BlockState[] out, boolean[] hollow) {
        double d = t.across[c], s = t.s[c], bed = t.bed[c];
        int F = (int) Math.floor(bed + 0.001), line = t.rails.line, ground = land.surfaceY(x, z) - (land.waterY(x, z) != Towns.NOTHING ? 5 : 3);
        // Its making changes along the way: every few hundred metres another contractor.
        int part = Math.floorDiv((int) (s + 60 * noise.hash(line, 3, 600)), 420);
        double kind = noise.hash(line, part, 601);
        int way = kind < 0.4 ? TWIN : kind < 0.7 ? WIDE : TUBES, gap = 5 + (int) (4 * noise.hash(line, part, 602));
        int along = Math.floorMod((int) Math.floor(s), gap);
        boolean rib = along == 0;
        double shrink = rib ? 0.75 : 0;
        double top = high(way, d, shrink), low = low(way, d, shrink), topOut = high(way, d, -1.2);
        if (topOut <= 0 && top <= 0) return;
        Decay decay = decay(x, z);
        double fallen = fallen(t, d, s, x, z);
        boolean lost = d < 0 ? t.rails.gone(noise, -1, s) : t.rails.gone(noise, 1, s);
        boolean arch = way != WIDE && Math.abs(d) < 0.75 && along > 0 && along < gap - 0;
        for (int n = 0; n < 16; n++) {
            int y = y0 + n;
            double h = y - bed;
            if (y >= ground || h < -1.3 || h > topOut) continue;
            boolean in = top > 0 && h >= 0.5 && h > low && h < top;
            // Two bores: a wall between them, open in arches or only here and there.
            if (in && way != WIDE && Math.abs(d) < (way == TUBES ? 1.1 : 0.6)) {
                double e = (along - gap / 2.0) / (gap / 2.0);
                boolean through = way == TWIN ? !rib && h < 2.2 + 2.6 * Math.sqrt(Math.max(0, 1 - e * e)) : Math.floorMod((int) s, 26) < 3 && h < 4;
                in = through;
            }
            double q = noise.hash(x + 7L * y, z, 603);
            if (in) {
                hollow[n] = true;
                boolean heap = h < fallen;
                out[n] = heap ? q < 0.4 ? Blocks.COBBLESTONE.defaultBlockState() : q < 0.65 ? Blocks.GRAVEL.defaultBlockState() : q < 0.85 ? BRICK : Blocks.BRICKS.defaultBlockState()
                        : Math.abs(d) > 5.7 && h < 1.5 && way != TWIN ? BRICK : AIR;
                if (!heap && out[n] == AIR && h > top - 1 && q < 0.16 * decay.green() + 0.14 * decay.roots()) out[n] = Blocks.HANGING_ROOTS.defaultBlockState();
                continue;
            }
            if (hollow[n]) continue;
            if (y == F) {
                // The bed: ballast under the rails, a drain down the middle that still holds water in places.
                double r = noise.hash(x, z, 604);
                boolean drain = way == WIDE && Math.abs(d) < 0.5 && t.straight[c] && noise.at(x, z, 40, 605) > 0.6 && Math.abs(bed - F) < 0.01 && fallen <= 0;
                out[n] = drain ? Blocks.WATER.defaultBlockState() : Math.abs(Math.abs(d) - 3) < 1.7 ? lost && r < 0.3 ? Blocks.COARSE_DIRT.defaultBlockState() : r < 0.8 ? Blocks.GRAVEL.defaultBlockState() : Blocks.COBBLESTONE.defaultBlockState() : r < 0.3 * decay.green() ? MOSSY : r < 0.7 ? BRICK : Blocks.COBBLESTONE.defaultBlockState();
                continue;
            }
            if (h < 0) { if (Math.abs(d) < 7.4) out[n] = BRICK; continue; }
            BlockState main = way == WIDE ? rib ? Blocks.POLISHED_ANDESITE.defaultBlockState() : BRICK : way == TWIN ? rib ? BRICK : Blocks.BRICKS.defaultBlockState() : rib ? Blocks.POLISHED_DEEPSLATE.defaultBlockState() : Blocks.DEEPSLATE_BRICKS.defaultBlockState();
            out[n] = q < 0.1 ? way == TUBES ? Blocks.CRACKED_DEEPSLATE_BRICKS.defaultBlockState() : CRACKED : q < 0.1 + 0.2 * decay.green() && h < 4 ? MOSSY : q > 0.95 ? Blocks.COBBLESTONE.defaultBlockState() : main;
        }
    }

    private Decay decay(int x, int z) { return land.decay(x, z); }

    /** How high rubble lies, only where the track beside it is lost as well; it can always be climbed. */
    private double fallen(Strip t, double d, double s, int x, int z) {
        int side = d < 0 ? -1 : 1;
        if (!t.rails.gone(noise, side, s) || !t.rails.gone(noise, side, s - 2) || !t.rails.gone(noise, side, s + 2)) return 0;
        if (noise.hash(Math.floorDiv((int) s, 24), t.rails.line * 2 + side, 606) > 0.45) return 0;
        return 3.6 * noise.at(x, z, 7, 607) + 0.8 * noise.hash(x, z, 608) - 0.9;
    }

    /** The roof over a place across the tunnel, above the bed; 0 outside. A negative {@code in} gives the outside of the lining. */
    private static double high(int way, double d, double in) {
        if (way == WIDE) { double k = Math.abs(d) / (7.4 - in); return k >= 1 ? 0 : 2.6 + (6.2 - in) * Math.sqrt(1 - k * k); }
        double k = Math.abs(Math.abs(d) - 3) / (4.3 - in);
        return k >= 1 ? 0 : 3 + (4.4 - in) * Math.sqrt(1 - k * k);
    }
    private static double low(int way, double d, double in) {
        if (way == WIDE) return 0;
        double k = Math.abs(Math.abs(d) - 3) / (4.3 - in);
        return k >= 1 ? 9 : 3 - (4.4 - in) * Math.sqrt(1 - k * k);
    }

    /** For tools: what stations there are near a place. */
    List<String> describe(int x, int z, int reach) {
        List<String> all = new ArrayList<>();
        for (Station s : stationsNear(x, z, reach)) {
            Built b = built(s);
            StringBuilder t = new StringBuilder("station " + s.id + " line " + s.line + " at " + s.x + " " + s.bed + " " + s.z + " axis " + s.axis + " half " + s.half + (s.island ? " island" : " sides") + " decks " + s.decks.size() + " cubes " + b.drawing.size());
            for (Exits.Flight f : b.exits.flights) t.append("\n  exit ").append(f.foot().toShortString()).append(' ').append(f.up()).append(" steps ").append(f.steps()).append(f.kind() == 0 ? " sidewalk" : f.kind() == 1 ? " building" : " open ground").append(f.sea() != Towns.NOTHING ? " island" : "").append(f.choked() ? " choked" : "");
            all.add(t.toString());
        }
        return all;
    }
}
