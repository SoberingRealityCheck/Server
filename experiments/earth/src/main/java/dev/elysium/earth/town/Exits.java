package dev.elysium.earth.town;

import dev.elysium.earth.gen.Noise;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.PriorityQueue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A station's ways up. Passages leave the ticket halls on different sides, find their way round other tunnels, and climb to
 * the street: to sidewalks and squares, and into the ground floors of large buildings. They come up far from each other. The
 * first two are always clear from the platform to the open air; the others may be choked. Where the sea stands in the streets
 * they come up through a stone island that keeps the water out.
 */
final class Exits {
    static final int REACH = 110, SIZE = 2 * REACH + 1, SLOT = 8;
    /** The most steps a flight has. */
    private static final int LONGEST = 60;
    /** How deep the water in a street may be for an island, and where a station would have no other way up. */
    private static final int DEEPEST = 5, DROWNED = 15;
    static final int SIDEWALK = 0, BUILDING = 1, GROUND = 2;

    /**
     * A flight of stairs, three wide. @param foot where it is walked at the bottom, one step before the first stair
     * @param steps of one block each; the last is level with the ground, or with the island's top
     * @param sea the water's surface round the island, or {@link Towns#NOTHING} on dry land
     */
    record Flight(BlockPos foot, Direction up, int steps, int kind, boolean choked, long seed, int sea) {}

    private record Way(int[] from, byte[] step, float[] far) {}
    private record Mouth(int x, int z, int dir, int kind, int ground, double worth, int sea) {}

    private final Towns towns;
    private final Towns.Land land;
    private final Subways subways;
    private final Noise noise;
    private final Station st;
    private final int level;
    private final boolean[] shut = new boolean[SIZE * SIZE];
    final List<Flight> flights = new ArrayList<>();
    private Drawing d;

    Exits(Towns towns, Towns.Land land, Subways subways, Noise noise, Station st) { this.towns = towns; this.land = land; this.subways = subways; this.noise = noise; this.st = st; level = st.bed + Station.DECK; }

    private static final int[][] FOUR = {{1, 0}, {0, 1}, {-1, 0}, {0, -1}};
    private static final Direction[] WAYS = {Direction.EAST, Direction.SOUTH, Direction.WEST, Direction.NORTH};
    private int at(int x, int z) { int i = x - st.x + REACH, j = z - st.z + REACH; return i < 0 || j < 0 || i >= SIZE || j >= SIZE ? -1 : j * SIZE + i; }

    /** Finds the ways, without drawing. The same answer whatever has been drawn. */
    void plan() {
        plan(false);
        // Where the streets leave too few places, any open ground will do, and closer together.
        if (few()) { flights.clear(); plan(true); }
        if (few()) { deepest = DROWNED; flights.clear(); plan(true); }
        if (few()) { crowded = true; flights.clear(); plan(true); }
    }

    private boolean few() { return flights.stream().filter(f -> f.kind != BUILDING).count() < 2; }
    private int deepest = DEEPEST;
    private boolean crowded;
    private List<Station> others = List.of();

    /** Whether a place is nearer to this station than to any other: two stations' stairs would come up in each other's way. */
    private boolean ours(int x, int z) {
        double own = Math.hypot(x - st.x, z - st.z);
        for (Station o : others) if (Math.hypot(x - o.x, z - o.z) < own + 5) return false;
        return true;
    }

    private void plan(boolean anywhere) {
        for (int n = 0; n < shut.length; n++) {
            int x = st.x - REACH + n % SIZE, z = st.z - REACH + n / SIZE, u = st.u(x, z), v = st.v(x, z);
            shut[n] = Math.abs(u) < st.half + 5 && Math.abs(v) < st.wide(u) + 4;
        }
        subways.near(st.x - REACH, st.z - REACH, st.x + REACH, st.z + REACH, (rails, laid, n) -> {
            double y = laid.y[n];
            if (y + 8.5 <= level - 2 || y - 1 >= level + 6) return;
            block(laid.x[n], laid.z[n], 11);
        });
        for (Station o : subways.stationsNear(st.x, st.z, REACH + 60)) if (o != st && o.bed - 2 < level + 6 && o.bed + o.crown() + 2 > level - 2)
            for (int u = -o.half - 4; u <= o.half + 4; u += 3) for (int v = -14; v <= 14; v += 7) block(o.wx(u, v), o.wz(u, v), 6);
        List<Way> ways = new ArrayList<>();
        for (Station.Deck k : st.decks) for (int line : k.lines()) for (int side = -1; side <= 1; side += 2) {
            int u = (line + (k.lines().length == 2 ? line < 0 ? k.a() : k.b() : k.a() < 0 ? k.a() : k.b())) / 2;
            ways.add(walk(u, side));
        }
        List<Mouth> mouths = mouths(anywhere);
        int most = 3 + (int) (4 * st.roll(80)), used = 0;
        List<Mouth> chosen = new ArrayList<>();
        List<int[]> paths = new ArrayList<>();
        boolean inside = false;
        int open = 0;
        while (chosen.size() < most) {
            Mouth best = null; Way way = null;
            double top = -1e9;
            for (Mouth m : mouths) {
                // Two under the open sky first; after them one in a building, if there is a large one.
                if (chosen.size() < 2 && m.kind == BUILDING || chosen.size() == 2 && !inside && m.kind != BUILDING && mouths.stream().anyMatch(o -> o.kind == BUILDING)) continue;
                if (inside && m.kind == BUILDING && chosen.size() < 5) continue;
                double apart = 200;
                for (Mouth o : chosen) apart = Math.min(apart, Math.hypot(o.x - m.x, o.z - m.z));
                if (apart < (anywhere ? 14 : 28)) continue;
                int[] f = FOUR[m.dir];
                int steps = m.ground + 1 - level, foot = at(m.x - f[0] * steps, m.z - f[1] * steps);
                if (foot < 0) continue;
                for (int w = 0; w < ways.size(); w++) {
                    double far = ways.get(w).far[foot];
                    if (far > 105) continue;
                    double worth = m.worth + 0.5 * Math.min(apart, 90) - 0.35 * far - ((used >> w & 1) != 0 ? 45 : 0);
                    if (worth > top) { top = worth; best = m; way = ways.get(w); }
                }
            }
            if (best == null) { if (chosen.size() == 2 && !inside) { inside = true; continue; } break; }
            used |= 1 << ways.indexOf(way);
            chosen.add(best);
            inside |= best.kind == BUILDING;
            int[] f = FOUR[best.dir];
            int steps = best.ground + 1 - level, k = chosen.size() - 1;
            boolean choked = k >= 2 && noise.hash(st.id, k, 571) < 0.4;
            flights.add(new Flight(new BlockPos(best.x - f[0] * steps, level, best.z - f[1] * steps), WAYS[best.dir], steps, best.kind, choked, (long) (noise.hash(st.id, k, 572) * (1L << 53)), best.sea));
            paths.add(path(way, flights.get(k).foot));
        }
        passages = paths;
    }
    private List<int[]> passages = List.of();

    private void block(double x, double z, int r) {
        for (int j = -r; j <= r; j++) for (int i = -r; i <= r; i++) if (i * i + j * j <= r * r) { int n = at((int) Math.floor(x) + i, (int) Math.floor(z) + j); if (n >= 0) shut[n] = true; }
    }

    /** The shortest ways from one side of a ticket hall to everywhere at its level, with few turns. */
    private Way walk(int u, int side) {
        float[] far = new float[SIZE * SIZE];
        byte[] step = new byte[SIZE * SIZE];
        Arrays.fill(far, 1e9f);
        int out = (int) st.wide(u + 0.5) + 5;
        int[] from = {u, side * ((int) st.wide(u + 0.5) - 2), side * out};
        int start = at(st.wx(u, side * out), st.wz(u, side * out));
        PriorityQueue<long[]> queue = new PriorityQueue<>((a, b) -> Long.compare(a[0], b[0]));
        far[start] = 5;
        step[start] = -1;
        queue.add(new long[]{5000, start});
        while (!queue.isEmpty()) {
            long[] p = queue.poll();
            int n = (int) p[1], i = n % SIZE, j = n / SIZE;
            if (p[0] > far[n] * 1000 + 1) continue;
            for (int k = 0; k < 8; k++) {
                int a = i + Rails.EIGHT[k][0], b = j + Rails.EIGHT[k][1];
                if (a < 3 || b < 3 || a >= SIZE - 3 || b >= SIZE - 3) continue;
                int m = b * SIZE + a;
                if (shut[m]) continue;
                int turn = step[n] < 0 ? 0 : Math.abs((k - step[n] + 12 & 7) - 4);
                float cost = far[n] + (k % 2 == 0 ? 1 : 1.42f) + turn * 1.5f + (turn > 2 ? 20 : 0);
                if (cost < far[m] - 1e-3f && cost < 130) { far[m] = cost; step[m] = (byte) k; queue.add(new long[]{(long) (cost * 1000), m}); }
            }
        }
        return new Way(from, step, far);
    }

    private int[] path(Way way, BlockPos foot) {
        it.unimi.dsi.fastutil.ints.IntArrayList cells = new it.unimi.dsi.fastutil.ints.IntArrayList();
        int n = at(foot.getX(), foot.getZ());
        for (int guard = 0; guard < 400; guard++) {
            cells.add(st.x - REACH + n % SIZE); cells.add(st.z - REACH + n / SIZE);
            int k = way.step[n];
            if (k < 0) break;
            n -= Rails.EIGHT[k][1] * SIZE + Rails.EIGHT[k][0];
        }
        int side = Integer.signum(way.from[2]);
        for (int v = way.from[2]; v * side >= way.from[1] * side; v -= side) { cells.add(st.wx(way.from[0], v)); cells.add(st.wz(way.from[0], v)); }
        return cells.toIntArray();
    }

    /** Everywhere a flight could come up. */
    private List<Mouth> mouths(boolean anywhere) {
        List<Mouth> found = new ArrayList<>();
        others = crowded ? List.of() : subways.stationsNear(st.x, st.z, 2 * REACH).stream().filter(o -> o != st && o.id != st.id).toList();
        for (int kind = SIDEWALK; kind <= GROUND; kind++) {
            // Bare ground only where a station has no two sidewalks.
            if (kind == GROUND && !anywhere && found.stream().filter(m -> m.kind == SIDEWALK).count() > 12) break;
            for (int j = -96; j <= 96; j += 2) for (int i = -96; i <= 96; i += 2) {
                int x = st.x + i, z = st.z + j;
                if (Math.hypot(i, j) > 96 || !ours(x, z)) continue;
                Tile t = towns.tile(0, x, z);
                int at = t.at(x, z);
                boolean built = t.building(at) != null, walk = t.way != null && (t.way[at] == Tile.SIDEWALK || t.way[at] == Tile.PLAZA);
                if (kind == BUILDING ? !built : built || walk != (kind == SIDEWALK)) continue;
                for (int dir = 0; dir < 4; dir++) {
                    double worth = kind == BUILDING ? inside(x, z, dir) : street(x, z, dir, kind);
                    if (worth < 0) continue;
                    int ground = land.surfaceY(x, z), sea = land.waterY(x, z);
                    boolean wet = sea != Towns.NOTHING;
                    if (wet && (kind == BUILDING || sea - ground > deepest)) continue;
                    int top = wet ? sea + 1 : ground, steps = top + 1 - level;
                    if (steps < 5 || steps > LONGEST || wet && ground - level < 5) continue;
                    if (ours(x - FOUR[dir][0] * steps, z - FOUR[dir][1] * steps) && level(x, z, dir, ground, steps, wet)) found.add(new Mouth(x, z, dir, kind, top, worth - (kind == GROUND ? 40 : 0) - (wet ? 30 : 0) + 6 * noise.hash(x, z, 573), sea));
                }
            }
        }
        return found;
    }

    /** Whether the ground is level round the opening, and the way down to the foot free. */
    private boolean level(int x, int z, int dir, int ground, int steps, boolean wet) {
        int[] f = FOUR[dir];
        for (int k = 0; k <= steps + 1; k++) { int n = at(x - f[0] * k, z - f[1] * k); if (n < 0 || shut[n]) return false; }
        for (int k = -2; k <= SLOT - 2; k += 2) for (int o = -2; o <= 2; o += 2) {
            int a = x - f[0] * k + f[1] * o, b = z - f[1] * k + f[0] * o;
            if (Math.abs(land.surfaceY(a, b) - ground) > (wet ? 2 : k <= 0 ? 0 : 1)) return false;
        }
        return true;
    }

    /** How well a place on a street suits, or -1: the opening keeps off the roadway and out of buildings, and nothing has fallen on it. */
    private double street(int x, int z, int dir, int kind) {
        int[] f = FOUR[dir];
        int good = 0, all = 0, mouth = 0, road = 0;
        for (int k = -3; k <= SLOT - 2; k++) for (int o = -2; o <= 2; o++) {
            int a = x - f[0] * k + f[1] * o, b = z - f[1] * k + f[0] * o;
            Tile t = towns.tile(0, a, b);
            if (t.level < 0) return -1;
            int at = t.at(a, b);
            if (t.building(at) != null || t.wreck(at) != null || t.deck != null && t.deck[at] != Short.MIN_VALUE) return -1;
            int way = t.way == null ? Tile.NONE : t.way[at];
            if (way == Tile.RAIL) return -1;
            boolean walk = way == Tile.SIDEWALK || way == Tile.PLAZA;
            all++;
            if (walk) { good++; if (k <= 0 && Math.abs(o) < 2) mouth++; }
            if (way == Tile.ROADWAY) road++;
        }
        // Streets seldom run along the grid: the opening may take a strip of the roadway, and is paved round, but never the lanes.
        if (kind == SIDEWALK ? mouth < 8 || road > all * 0.3 : road > 0) return -1;
        return 45.0 * good / all;
    }

    /** The same for the ground floor of a large building: whole, and clear of its walls. */
    private double inside(int x, int z, int dir) {
        int[] f = FOUR[dir];
        Building whole = null;
        for (int k = -3; k <= SLOT; k++) for (int o = -2; o <= 2; o += 2) {
            int a = x - f[0] * k + f[1] * o, b = z - f[1] * k + f[0] * o;
            Tile t = towns.tile(0, a, b);
            int at = t.at(a, b);
            Building one = t.building(at);
            if (one == null || t.wreck(at) != null || t.edge == null || t.edge[at] < 5) return -1;
            if (whole == null) whole = one.whole;
            if (one.whole != whole || whole.area < 700 || whole.height < 14 || whole.hold != null || whole.state != Building.State.FRAME) return -1;
        }
        return 20 + Math.min(20, whole.height / 8);
    }

    // Drawing ------------------------------------------------------------------------------------

    void draw(Drawing on) {
        d = on;
        for (int n = 0; n < flights.size(); n++) passage(passages.get(n), n);
        for (int n = 0; n < flights.size(); n++) flight(flights.get(n), n);
    }

    /** Where lichen may grow on the ways up: at the foot of every open flight, half way up a long one, and here and there in the passages. */
    void lit(Glow glow) {
        for (int n = 0; n < flights.size(); n++) {
            Flight f = flights.get(n);
            int[] p = passages.get(n);
            for (int c = 16 + 2 * (int) (12 * noise.hash(st.id, n, 576)); c + 1 < p.length; c += 24 + 2 * (int) (10 * noise.hash(st.id * 7L + n, c, 577)))
                glow.from(p[c], level + 1, p[c + 1], WAYS[(int) (4 * noise.hash(st.id * 7L + n, c, 578))], 0.8);
            if (f.choked) continue;
            Direction side = noise.hash(st.id, n, 579) < 0.5 ? f.up.getClockWise() : f.up.getCounterClockWise();
            glow.from(f.foot.getX(), level + 1, f.foot.getZ(), side, 1);
            int half = f.steps / 2;
            if (f.steps >= 10) glow.from(f.foot.getX() + f.up.getStepX() * half, level + half + 1, f.foot.getZ() + f.up.getStepZ() * half, side.getOpposite(), 0.9);
        }
    }

    private double grain(int x, int y, int z, int salt) { return noise.hash(x + 911L * y, z, 580 + salt); }

    private BlockState floor(int x, int z, boolean border) {
        double r = grain(x, 0, z, 1);
        return r < 0.08 ? Blocks.COBBLESTONE.defaultBlockState() : r < 0.16 ? Blocks.CRACKED_STONE_BRICKS.defaultBlockState() : border ? st.look.trim() : (x + z & 1) == 0 ? st.look.tile() : st.look.floor();
    }

    /** An arched passage, five wide, with a rib every few steps. */
    private void passage(int[] cells, int n) {
        int gap = 6 + (int) (3 * noise.hash(st.id, n, 574));
        for (int pass = 0; pass < 2; pass++) for (int c = 0; c + 1 < cells.length; c += 2) for (int j = -3; j <= 3; j++) for (int i = -3; i <= 3; i++) {
            double e = Math.hypot(i, j);
            if (e > 2.6) continue;
            int x = cells[c] + i, z = cells[c + 1] + j, high = e < 1.1 ? 4 : e < 2.1 ? 4 : 3;
            if (pass == 0) { for (int h = 0; h < high; h++) if (!own(x, z) || d.get(x, level + h, z) == null) d.dig(x, level + h, z); }
            else if (d.get(x, level - 1, z) == null) d.set(x, level - 1, z, floor(x, z, e > 2.1));
        }
        // Ribs where the way runs straight along the grid.
        for (int c = 2 * gap; c + 14 < cells.length; c += 2 * gap) {
            int x = cells[c], z = cells[c + 1], dx = cells[c + 6] - cells[c - 6], dz = cells[c + 7] - cells[c - 5];
            if (dx != 0 && dz != 0 || own(x, z)) continue;
            Direction side = dx == 0 ? Direction.EAST : Direction.SOUTH;
            for (int s = -1; s <= 1; s += 2) {
                int a = x + side.getStepX() * 2 * s, b = z + side.getStepZ() * 2 * s;
                if (!d.open(a, level, b) || !d.open(a, level + 2, b) || d.open(a + side.getStepX() * s, level, b + side.getStepZ() * s)) continue;
                for (int h = 0; h < 3; h++) d.set(a, level + h, b, h == 2 ? st.look.rib() : st.look.pillar());
                int p = x + side.getStepX() * s, q = z + side.getStepZ() * s;
                if (d.open(p, level + 3, q)) d.set(p, level + 3, q, Look.under(st.look.stairs(), s > 0 ? side : side.getOpposite()));
            }
            if (d.open(x, level + 3, z)) d.set(x, level + 3, z, Look.upper(st.look.slab()));
        }
    }

    private boolean own(int x, int z) { int u = st.u(x, z); return Math.abs(u) <= st.half && Math.abs(st.v(x, z)) < st.wide(u + 0.5); }

    /** The ground as the stairs meet it: the street, or the top of the island where the street is under water. */
    private int ground(Flight f, int x, int z) { int y = land.surfaceY(x, z); return f.sea == Towns.NOTHING ? y : Math.max(y, f.sea + 1); }

    /** A stone island round the opening, round at the back, with steps down into the water before its mouth. */
    private void island(Flight f, int dx, int dz, int sx, int sz) {
        // From the first step under open sky, as flight() finds it, and back to where the arch is under the street.
        int top = f.sea + 1, back = Math.max(1, top - 2 - level) - 1;
        back -= Math.max(0, top - land.surfaceY(f.foot.getX() + dx * back, f.foot.getZ() + dz * back) - 1);
        for (int i = back - 4; i <= f.steps + 4; i++) for (int o = -4; o <= 4; o++) {
            double end = i < back ? Math.hypot(i - back, o) : i > f.steps ? Math.hypot((i - f.steps) * 0.7, o) : Math.abs(o);
            if (end > 4.3) continue;
            int x = f.foot.getX() + dx * i + sx * o, z = f.foot.getZ() + dz * i + sz * o, bed = land.surfaceY(x, z);
            // Its rim is worn, and lies a step lower; two rows of steps lead down before the mouth.
            boolean rim = end > 3.3, way = i > f.steps + 2 && Math.abs(o) < 3;
            int high = way ? top - (i - f.steps - 3) : rim ? top - (grain(x, 0, z, 8) < 0.3 ? 2 : 1) : top;
            for (int y = bed; y <= high; y++) {
                if (d.get(x, y, z) != null) continue;
                double q = grain(x, y, z, 9);
                BlockState s = y == high && way ? Look.step(st.look.stairs(), f.up.getOpposite()) : y == high && !rim ? floor(x, z, end > 2.6) : q < 0.3 ? Blocks.MOSSY_STONE_BRICKS.defaultBlockState() : q < 0.45 ? Blocks.CRACKED_STONE_BRICKS.defaultBlockState() : q < 0.55 ? Blocks.COBBLESTONE.defaultBlockState() : Blocks.STONE_BRICKS.defaultBlockState();
                d.set(x, y, z, s);
            }
            if (Math.abs(o) < 2 && i <= f.steps + 2) d.dry(x, z, f.sea);
        }
    }

    private void flight(Flight f, int n) {
        int dx = f.up.getStepX(), dz = f.up.getStepZ(), sx = -dz, sz = dx, first = -1;
        boolean built = f.kind == BUILDING;
        if (f.sea != Towns.NOTHING) island(f, dx, dz, sx, sz);
        for (int i = 1; i <= f.steps + 2; i++) {
            int cx = f.foot.getX() + dx * i, cz = f.foot.getZ() + dz * i, y = level - 1 + Math.min(i, f.steps), ground = ground(f, cx, cz);
            // Where the arch would come within a block of the street it is left open.
            boolean sky = y + 5 > ground;
            if (sky && first < 0) first = i;
            for (int o = -1; o <= 1; o++) {
                int x = cx + sx * o, z = cz + sz * o, roof = sky ? Math.max(ground, y) + 4 : y + (o == 0 ? 5 : 4);
                for (int h = y + 1; h <= roof; h++) d.dig(x, h, z);
                if (i <= f.steps) {
                    d.set(x, y, z, grain(x, y, z, 2) < 0.06 ? Blocks.COBBLESTONE_STAIRS.defaultBlockState().setValue(net.minecraft.world.level.block.StairBlock.FACING, f.up) : Look.step(st.look.stairs(), f.up));
                    if (i > 1) d.set(x, y - 1, z, st.look.trim());
                } else d.set(x, y, z, st.look.floor());
            }
            // A landing's rail post now and then on the way up.
            if (!sky && i % 6 == 3) for (int s = -2; s <= 2; s += 4) d.set(cx + sx * s, y + 2, cz + sz * s, st.colour);
        }
        if (first < 0) first = f.steps;
        surround(f, first, dx, dz, sx, sz, built, noise.hash(st.id, n, 575));
        if (f.choked) choke(f, first, dx, dz, sx, sz);
    }

    /** What stands round the opening in the street: a parapet, and over some a canopy or an arch. */
    private void surround(Flight f, int first, int dx, int dz, int sx, int sz, boolean built, double r) {
        int back = first - 1;
        // The sidewalk widens to go round it.
        if (!built && f.sea == Towns.NOTHING) for (int i = back - 2; i <= f.steps + 3; i++) for (int o = -4; o <= 4; o++) {
            int x = f.foot.getX() + dx * i + sx * o, z = f.foot.getZ() + dz * i + sz * o;
            if (Math.abs(o) == 4 && (i < back || i > f.steps + 1)) continue;
            Tile t = towns.tile(0, x, z);
            int at = t.level < 0 ? 0 : t.at(x, z), ground = ground(f, x, z);
            if (t.level < 0 || t.building(at) != null || t.way == null || t.way[at] != Tile.ROADWAY || d.get(x, ground, z) != null || Math.abs(o) < 2 && i >= back && i <= f.steps) continue;
            d.set(x, ground, z, grain(x, 0, z, 7) < 0.2 ? Blocks.COBBLESTONE.defaultBlockState() : Blocks.SMOOTH_STONE.defaultBlockState());
        }
        for (int i = back; i <= f.steps; i++) for (int o = -2; o <= 2; o++) {
            if (i > back && Math.abs(o) < 2) continue;
            int x = f.foot.getX() + dx * i + sx * o, z = f.foot.getZ() + dz * i + sz * o, ground = ground(f, x, z);
            boolean corner = Math.abs(o) == 2 && (i == back || i == f.steps);
            d.set(x, ground, z, st.look.trim());
            d.set(x, ground + 1, z, corner ? st.look.pillar() : grain(x, 0, z, 3) < 0.12 ? Look.step(st.look.stairs(), f.up) : st.look.rail());
            for (int h = 2; h <= 3; h++) if (!corner) d.dig(x, ground + h, z);
            if (corner) d.set(x, ground + 2, z, i == f.steps && r >= 0.7 ? st.colour : st.look.pillar());
        }
        if (built || r >= 0.7) return;
        // A round roof on posts, over the whole opening or only its mouth.
        int from = r < 0.4 ? back : f.steps - 2;
        BlockState roof = r < 0.4 ? Palette.block("oxidized_cut_copper") : st.look.rib(), edge = r < 0.4 ? Palette.block("oxidized_cut_copper_stairs") : st.look.stairs(), slab = r < 0.4 ? Palette.block("oxidized_cut_copper_slab") : st.look.slab();
        Direction left = f.up.getClockWise();
        int base = ground(f, f.foot.getX() + dx * f.steps, f.foot.getZ() + dz * f.steps) + 4;
        for (int i = from; i <= f.steps; i++) {
            boolean post = i == from || i == f.steps || r < 0.4 && (i - from) % 4 == 0;
            for (int o = -2; o <= 2; o++) {
                int x = f.foot.getX() + dx * i + sx * o, z = f.foot.getZ() + dz * i + sz * o;
                if (Math.abs(o) == 2) {
                    if (post) for (int h = ground(f, x, z) + 2; h < base; h++) d.set(x, h, z, r < 0.4 ? Palette.block("oxidized_copper") : st.look.pillar());
                    d.set(x, base, z, Look.step(edge, o < 0 ? left : left.getOpposite()));
                } else if (grain(x, base, z, 4) < 0.85) d.set(x, base + (o == 0 ? 1 : 0), z, o == 0 ? slab : roof);
                else if (o == 0) d.set(x, base, z, roof);
            }
            int x = f.foot.getX() + dx * i, z = f.foot.getZ() + dz * i;
            if (d.get(x, base + 1, z) != null && !d.open(x, base + 1, z)) d.set(x, base, z, roof);
        }
    }

    /** Earth and stones that fill a flight from step to roof somewhere on its way. */
    private void choke(Flight f, int first, int dx, int dz, int sx, int sz) {
        int mid = Math.max(3, Math.min(first - 2, (int) (f.steps * 0.45)));
        for (int i = mid - 4; i <= mid + 4; i++) for (int o = -1; o <= 1; o++) {
            int x = f.foot.getX() + dx * i + sx * o, z = f.foot.getZ() + dz * i + sz * o, y = level - 1 + Math.max(0, i);
            double fill = 7.5 - 2.2 * Math.max(0, Math.abs(i - mid) - 1.5) + grain(x, 0, z, 5);
            for (int h = 1; h <= fill; h++) if (d.open(x, y + h, z)) { double q = grain(x, y + h, z, 6); d.set(x, y + h, z, q < 0.35 ? Blocks.COBBLESTONE.defaultBlockState() : q < 0.6 ? Blocks.COARSE_DIRT.defaultBlockState() : q < 0.8 ? Blocks.DIRT.defaultBlockState() : Blocks.BRICKS.defaultBlockState()); }
        }
    }
}
