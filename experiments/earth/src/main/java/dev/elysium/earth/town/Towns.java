package dev.elysium.earth.town;

import dev.elysium.earth.gen.Noise;
import dev.elysium.earth.gen.TileCache;
import dev.elysium.earth.gen.TileSource;
import dev.elysium.earth.town.TownFiles.Outlines;
import io.github.pirut.chunks3.CubeLight;
import io.github.pirut.chunks3.gen.Built;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Every town of the map, in ruins. The outlines and heights of real buildings, the real streets, bridges and railway
 * tunnels come from {@link TownFiles}; what became of them is worked out here from their place, size and use, so no town
 * is listed or tuned anywhere. {@link Ruins} says what stands in a column.
 */
public final class Towns implements Built {
    /** What a town asks about the land it stands in. */
    public interface Land {
        /**
         * Metres above the sea: the ground, or the water's surface. What takes a level is answered from map tiles of that
         * level (1 = 4 m, 2 = 16 m). A town seen from afar must ask for coarse ones: the finer lie by the thousand in the view.
         */
        double ground(int level, double x, double z);
        /** The same without its small steps, for tunnels. */
        double smooth(double x, double z);
        /** The top solid block as the world is made, and the top water block or {@link Integer#MIN_VALUE}. */
        int surfaceY(int x, int z);
        int waterY(int x, int z);
        boolean wet(double x, double z);
        /** The water's surface from the map alone, or {@link Integer#MIN_VALUE}. {@link #waterY} would wait for the very tile that asks. */
        int tide(double x, double z);
        Decay decay(double x, double z);
        /** Whether something came down on whatever stood here and reached up to {@code top}, and left nothing of it. */
        default boolean crushed(double x, double z, double top) { return false; }
        /** How badly that shook the place, 0..1. */
        default double shaken(double x, double z) { return 0; }
        /** The bare earth of desert country, which the wind carries into its ruins; null where turf covers the ground. */
        BlockState soil(int level, double x, double z);
        /** What the ecoregion here grows. */
        Flora flora(int level, double x, double z);
        /** How near a gate to the Nether is: 0 far off, 1 beside it. */
        default double dark(double x, double z) { return 0; }
        /** Whether players had been within some metres of a place before this world had a kind of thing, which then keeps out. */
        default boolean older(String kind, double x, double z, int reach) { return false; }
    }

    private static final int SIZE = Tile.SIZE, M = 12;
    /** Half widths in metres of the paving by street class, as gather.py lists them. */
    private static final double[] HALF = {6.5, 5.5, 6.5, 5.5, 4.5, 4, 4, 3.5, 3, 2.2, 2.2, 2.2, 2.5};
    private static final int RAIL = 9, SUBWAY = 12;

    private final TownFiles files;
    private final Land land;
    final Noise noise;
    private final long seed;
    private final TileCache<TownFiles.Block> blocks = new TileCache<>(24);
    private final TileCache<TownFiles.Far> fars = new TileCache<>(80, (level, cx, cz) -> files(cx, cz));
    private final TileCache<Fates> fates = new TileCache<>(24, this::fatesOf);
    private final TileCache<Tile> tiles = new TileCache<>(72, (level, tx, tz) -> make(level, tx * (SIZE << 2 * level), tz * (SIZE << 2 * level)));
    private final Ruins ruins;
    private final Held held;
    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private final Finds finds;
    private final TileCache<Finds.Found> found = new TileCache<>(64);

    final Subways subways;

    /** Whether people had been within so many blocks of a place before there was anything to brush out of the ground. */
    public interface Known { boolean at(int x, int z, int reach); }
    Known known = (x, z, reach) -> false;
    public void known(Known by) { known = by; }

    public Towns(TileSource source, Land land, long seed) {
        files = new TownFiles(source);
        this.land = land;
        this.seed = seed;
        noise = new Noise(seed ^ 0x544F574EL);
        ruins = new Ruins(this, land, noise);
        held = new Held(this, ruins, land);
        finds = new Finds(this, ruins, held, noise);
        subways = new Subways(this, land, noise);
    }

    // Where towns are ----------------------------------------------------------------------------

    private TownFiles.Far far(int x, int z) {
        int cx = Math.floorDiv(x, TownFiles.CELL), cz = Math.floorDiv(z, TownFiles.CELL);
        return fars.get(0, cx, cz);
    }

    private static int farAt(int x, int z) { return Math.floorMod(z, TownFiles.CELL) / TownFiles.FAR * TownFiles.FAR_SIZE + Math.floorMod(x, TownFiles.CELL) / TownFiles.FAR; }

    /** Whether a place lies inside a town, within its ragged edge. */
    @Override public boolean covers(int x, int z) { return inside(x, z) > 1; }

    /** How far inside a town: 1 at its edge, more towards the middle, near 0 in open country. */
    public double inside(int x, int z) {
        // The edge follows the 64 m squares of the map, so it is frayed between them.
        int px = x + (int) (40 * noise.at(x, z, 45, 90)), pz = z + (int) (40 * noise.at(x, z, 45, 91));
        TownFiles.Far far = far(px, pz);
        return far == null ? 0 : Math.pow(2, ((far.town()[farAt(px, pz)] & 255) - 64) / 16.0);
    }

    /** Share of the ground that was under roofs, 0..1, by 64 m squares. */
    public double roofs(int x, int z) {
        TownFiles.Far far = far(x, z);
        return far == null ? 0 : (far.roofs()[farAt(x, z)] & 255) / 255.0;
    }

    // Tiles --------------------------------------------------------------------------------------

    /** The tile of a level (0 = 1 m, 1 = 4 m, 2 = 16 m and tall buildings only) at a place. */
    Tile tile(int level, int x, int z) {
        int width = SIZE << 2 * level, tx = Math.floorDiv(x, width), tz = Math.floorDiv(z, width);
        return tiles.get(level, tx, tz);
    }

    private Tile make(int level, int x0, int z0) {
        if (far(x0, z0) == null) return Tile.EMPTY;
        if (level == 2) return tall(x0, z0);
        int bx = Math.floorDiv(x0, TownFiles.BLOCK), bz = Math.floorDiv(z0, TownFiles.BLOCK);
        TownFiles.Block block = blocks.get(0, bx, bz, () -> files.block(bx, bz));
        if (block == null) return Tile.EMPTY;
        Tile t = new Tile(level, x0, z0);
        t.decay = land.decay(x0 + (SIZE << 2 * level) / 2.0, z0 + (SIZE << 2 * level) / 2.0);
        t.flora = land.flora(Math.max(1, level), x0 + (SIZE << 2 * level) / 2.0, z0 + (SIZE << 2 * level) / 2.0);
        houses(t, block.houses());
        if (level == 0) edges(t);
        ways(t, block);
        t.ready();
        return t;
    }

    private Tile tall(int x0, int z0) {
        Tile t = new Tile(2, x0, z0);
        houses(t, far(x0, z0).tall());
        return t;
    }

    private void houses(Tile t, Outlines o) {
        int s = 1 << 2 * t.level, m = t.level == 0 ? M : 0, w = SIZE + 2 * m;
        int x0 = t.x0 - m * s, z0 = t.z0 - m * s, x1 = x0 + w * s, z1 = z0 + w * s;
        List<Building> made = new ArrayList<>();
        List<int[]> spans = new ArrayList<>();
        Building whole = null;
        boolean stays = false;
        for (int i = 0; i < o.count; i++) {
            int from = o.start[i], to = o.start[i + 1];
            boolean part = o.part[i] != 0 && whole != null;
            int lowX = Integer.MAX_VALUE, highX = Integer.MIN_VALUE, lowZ = Integer.MAX_VALUE, highZ = Integer.MIN_VALUE;
            for (int k = from; k < to; k++) { lowX = Math.min(lowX, o.x[k]); highX = Math.max(highX, o.x[k]); lowZ = Math.min(lowZ, o.z[k]); highZ = Math.max(highZ, o.z[k]); }
            boolean here = highX / 2 >= x0 && lowX / 2 <= x1 && highZ / 2 >= z0 && lowZ / 2 <= z1;
            boolean parts = !part && i + 1 < o.count && o.part[i + 1] != 0;
            if (!here && !part && !parts) { whole = null; continue; }
            if (part && (!stays || !here)) continue;
            Building b = build(o, i, part ? whole : null);
            if (!part && b.height >= 45) {
                Wreck k = wreck(b);
                hold(b);
                if (k != null && k.how == Wreck.How.SLUMPED) b.slumped = true; else if (k != null) b.stump = Math.max(1, k.stump);
            }
            if (!part) { whole = b; stays = stays(b) && !crushed(b, o, from, to); }
            if (!stays || !here) { if (!part && stays) settle(t, b, o, from, to); continue; }
            if (part) b.like(whole);
            else settle(t, b, o, from, to);
            made.add(b);
            spans.add(new int[]{from, to});
        }
        List<Wreck> over = new ArrayList<>();
        for (Wreck k : fates(t.x0, t.z0).wrecks) if (k.near(t.x0 + SIZE * s / 2.0, t.z0 + SIZE * s / 2.0, SIZE * s / 2.0) && over.size() < 127) over.add(k);
        if (made.isEmpty() && over.isEmpty()) return;
        Integer[] order = new Integer[made.size()];
        Arrays.setAll(order, i -> i);
        Arrays.sort(order, (a, b) -> {
            int c = Double.compare(made.get(a).height, made.get(b).height);
            return c != 0 ? c : Long.compare(made.get(a).key, made.get(b).key);
        });
        char[] who = new char[w * w];
        for (int i : order) fill(who, w, x0, z0, s, o, spans.get(i)[0], spans.get(i)[1], (char) (i + 1));
        if (!over.isEmpty()) {
            t.wrecks = over.toArray(Wreck[]::new);
            t.wreck = new byte[SIZE * SIZE];
            for (int n = 0; n < t.wrecks.length; n++) for (Wreck.Length l : t.wrecks[n].lengths) {
                int reach = (int) l.reach() + 1, c0 = Math.max(0, Math.floorDiv((int) l.hx - reach - t.x0, s)), c1 = Math.min(SIZE - 1, Math.floorDiv((int) l.hx + reach - t.x0, s));
                int r0 = Math.max(0, Math.floorDiv((int) l.hz - reach - t.z0, s)), r1 = Math.min(SIZE - 1, Math.floorDiv((int) l.hz + reach - t.z0, s));
                for (int r = r0; r <= r1; r++) for (int c = c0; c <= c1; c++)
                    if (t.wreck[r * SIZE + c] == 0 && l.span(t.x0 + (c + 0.5) * s, t.z0 + (r + 0.5) * s, Wreck.SPILL) != null) t.wreck[r * SIZE + c] = (byte) (n + 1);
            }
        }
        t.buildings = made.toArray(Building[]::new);
        t.who = who;
    }

    /** The held towers that may reach into a square. */
    List<Building> heldNear(int x0, int z0, int size) {
        List<Building> out = new ArrayList<>();
        for (int k = 0; k < 4; k++)
            for (Building h : fates(k % 2 == 0 ? x0 - 128 : x0 + size + 128, k / 2 == 0 ? z0 - 128 : z0 + size + 128).holds)
                if (h.cx > x0 - 128 && h.cz > z0 - 128 && h.cx < x0 + size + 128 && h.cz < z0 + size + 128 && !out.contains(h)) out.add(h);
        return out;
    }

    /** The towers of a map cell that something befell. */
    private record Fates(List<Wreck> wrecks, List<Building> holds) {}

    /** The failed towers of a map cell, and those the after age held. They are found from the cell's tall buildings alone, so every tile agrees on them. */
    private Fates fates(int x, int z) {
        int cx = Math.floorDiv(x, TownFiles.CELL), cz = Math.floorDiv(z, TownFiles.CELL);
        return fates.get(0, cx, cz);
    }

    private TownFiles.Far files(int cx, int cz) { return files.far(cx, cz); }

    private Fates fatesOf(int level, int cx, int cz) {
        TownFiles.Far far = far(cx * TownFiles.CELL, cz * TownFiles.CELL);
        List<Wreck> found = new ArrayList<>();
        if (far == null) return new Fates(found, List.of());
        Outlines o = far.tall();
        for (int i = 0; i < o.count; i++) {
            if (o.part[i] != 0 || i + 1 < o.count && o.part[i + 1] != 0 || o.height[i] < 450) continue;
            Building b = build(o, i, null);
            if (crushed(b, o, o.start[i], o.start[i + 1])) continue;
            settle(null, b, o, o.start[i], o.start[i + 1]);
            int self = i;
            int[][] near = new int[1][];
            Wreck w = Wreck.of(b, b.decay.toll(), land, (px, pz) -> tallest(o, near[0] != null ? near[0] : (near[0] = around(o, self, b.cx, b.cz)), px, pz));
            // One that would reach another cell stands: its tiles would not know of it.
            if (w == null || !within(w, cx, cz) || tallest(o, near[0] != null ? near[0] : around(o, self, b.cx, b.cz), b.cx, b.cz) > 0) continue;
            w.upright = build(o, i, b);
            w.upright.like(b);
            if (w.how == Wreck.How.SLUMPED) b.slumped = true; else b.stump = Math.max(1, w.stump);
            found.add(w);
        }
        List<Building> holds = holds(o, found);
        found.removeIf(w -> holds.stream().anyMatch(w::is));
        return new Fates(found, holds);
    }

    /**
     * The after age held the tallest tower of each city: one with none taller within {@link Hold#APART} metres, of those that
     * a hall fits in. Masts and spires do not count. A tower that something fell on was given up, and one that players of an
     * older world have been near stays as they saw it.
     */
    private List<Building> holds(Outlines o, List<Wreck> wrecks) {
        List<Building> tall = new ArrayList<>(), holds = new ArrayList<>();
        for (int i = 0; i < o.count; i++) if (o.part[i] == 0 && o.height[i] >= 10 * Hold.LEAST) { Building b = build(o, i, null); if (Hold.fits(b) && !bridgeTower(b) && !crushed(b, o, o.start[i], o.start[i + 1])) tall.add(b); }
        tall.sort((a, b) -> above(a, b) ? -1 : 1);
        for (int n = 0; n < tall.size(); n++) {
            Building b = tall.get(n);
            boolean highest = true;
            for (int k = 0; k < n && highest; k++) highest = Math.hypot(tall.get(k).cx - b.cx, tall.get(k).cz - b.cz) > Hold.APART;
            // Those just over the edge of the cell are read only where it matters.
            int cx = Math.floorDiv((int) b.cx, TownFiles.CELL), cz = Math.floorDiv((int) b.cz, TownFiles.CELL);
            for (int k = 0; k < 9 && highest; k++) {
                int x = cx + k % 3 - 1, z = cz + k / 3 - 1;
                double dx = Math.max(0, Math.max(x * (double) TownFiles.CELL - b.cx, b.cx - (x + 1.0) * TownFiles.CELL)), dz = Math.max(0, Math.max(z * (double) TownFiles.CELL - b.cz, b.cz - (z + 1.0) * TownFiles.CELL));
                if (k == 4 || Math.hypot(dx, dz) > Hold.APART) continue;
                TownFiles.Far far = far(x * TownFiles.CELL, z * TownFiles.CELL);
                if (far == null) continue;
                Outlines p = far.tall();
                for (int i = 0; i < p.count && highest; i++) {
                    if (p.part[i] != 0 || p.height[i] < 10 * b.height - 1 || Math.hypot(p.x[p.start[i]] / 2.0 - b.cx, p.z[p.start[i]] / 2.0 - b.cz) > Hold.APART + 200) continue;
                    Building other = build(p, i, null);
                    highest = !(Hold.fits(other) && !bridgeTower(other) && above(other, b) && Math.hypot(other.cx - b.cx, other.cz - b.cz) <= Hold.APART);
                }
            }
            if (!highest) continue;
            boolean struck = false, fallen = false;
            for (Wreck w : wrecks) if (w.is(b)) fallen = true; else if (w.swept()) for (Wreck.Length l : w.lengths) struck |= Math.hypot(l.endX - b.cx, l.endZ - b.cz) < b.long_ / 2 + 30 || Math.hypot((l.endX + l.hx) / 2 - b.cx, (l.endZ + l.hz) / 2 - b.cz) < b.long_ / 2 + 30;
            if (!struck && !land.older("holds", b.cx, b.cz, (int) (b.long_ / 2 + (fallen ? b.height : 400)))) { b.decay = land.decay(b.cx, b.cz); holds.add(b); }
        }
        return holds;
    }

    private static boolean above(Building a, Building b) { return a.height != b.height ? a.height > b.height : a.key > b.key; }

    /** Gives a building its hall if it is one that was held. */
    private void hold(Building b) {
        if (b.height < Hold.LEAST - 1) return;
        for (Building h : fates((int) b.cx, (int) b.cz).holds) if (Math.abs(b.height - h.height) < 0.2 && Math.abs(b.cx - h.cx) < 3 && Math.abs(b.cz - h.cz) < 3) {
            b.decay = h.decay;
            b.held(new Hold(b, noise, () -> land.dark(h.cx, h.cz)));
        }
    }

    /** What became of a building, or null while it stands. Outlines in the far view are a little simpler, so their towers are known by place and height. */
    private Wreck wreck(Building b) {
        for (Wreck k : fates((int) b.cx, (int) b.cz).wrecks) if (k.is(b)) return k;
        return null;
    }

    /** The buildings of a list within reach of one, itself left out. */
    private static int[] around(Outlines o, int self, double x, double z) {
        return java.util.stream.IntStream.range(0, o.count).filter(i -> i != self && Math.abs(o.x[o.start[i]] / 2.0 - x) < 450 && Math.abs(o.z[o.start[i]] / 2.0 - z) < 450).toArray();
    }

    private static double tallest(Outlines o, int[] of, double x, double z) {
        double best = 0;
        for (int i : of) if (o.height[i] > best * 10 && room(o, o.start[i], o.start[i + 1], x, z) >= 0) best = o.height[i] / 10.0;
        return best;
    }

    private static boolean within(Wreck w, int cx, int cz) {
        int edge = 64;
        if (!inCell(w.tower.cx, w.tower.cz, cx, cz, edge + w.tower.long_)) return false;
        for (Wreck.Length l : w.lengths) if (!inCell(l.hx, l.hz, cx, cz, edge) || !inCell(l.endX, l.endZ, cx, cz, edge + w.tower.long_)) return false;
        return true;
    }
    private static boolean inCell(double x, double z, int cx, int cz, double edge) {
        double u = x - (double) cx * TownFiles.CELL, v = z - (double) cz * TownFiles.CELL;
        return u > edge && v > edge && u < TownFiles.CELL - edge && v < TownFiles.CELL - edge;
    }

    private Building build(Outlines o, int i, Building whole) {
        int from = o.start[i], to = o.start[i + 1], density = o.density[i] & 255;
        double x = 0, z = 0;
        for (int k = from; k < to; k++) { x += o.x[k] / 2.0; z += o.z[k] / 2.0; }
        x /= to - from; z /= to - from;
        double toll = land.decay(x, z).toll();
        Building b = new Building(whole, o.x, o.z, from, to, o.height[i], o.kind[i], o.look[i], density, o.wall[i], o.roof[i], noise, worn(x, z, density / 255.0) + toll);
        return b;
    }

    /** Neighbourhoods differ: some quarters have come down much further than the next. */
    private double worn(double x, double z, double density) {
        return 0.62 + 0.3 * noise.at(x, z, 420, 1) + 0.14 * noise.at(x, z, 110, 2) - 0.22 * Math.min(1, density * 1.5) + 0.5 * land.shaken(x, z);
    }

    /** Most small houses at the edges of towns have left nothing to see; they go by the street rather than one by one. */
    private boolean stays(Building b) {
        if (bridgeTower(b)) return false;
        if (b.kind != Building.HOUSE && b.kind != Building.SHED && b.kind != Building.SHOP || b.height > 11) return true;
        double share = b.density == 0 ? 0.75 : Math.min(1, 0.3 + 1.5 * b.density) * (b.kind == Building.SHED ? 0.5 : 1);
        return 0.6 * noise.even(b.cx, b.cz, 260, 3) + 0.4 * b.roll(40) < share;
    }

    /** Whether the fallen tether lies on any part of a building. Asked from the coarse map, so that near and far agree. */
    private boolean crushed(Building b, Outlines o, int from, int to) {
        if (land.shaken(b.cx, b.cz) == 0 && b.long_ < 90) return false;
        double top = land.ground(2, b.cx, b.cz) + b.height;
        if (land.crushed(b.cx, b.cz, top)) return true;
        for (int i = from, j = to - 1; i < to; j = i++) {
            double ax = o.x[j] / 2.0, az = o.z[j] / 2.0, dx = o.x[i] / 2.0 - ax, dz = o.z[i] / 2.0 - az;
            int steps = 1 + (int) (Math.hypot(dx, dz) / 12);
            for (int k = 0; k < steps; k++) if (land.crushed(ax + dx * k / steps, az + dz * k / steps, top)) return true;
        }
        return false;
    }

    private void settle(Tile t, Building b, Outlines o, int from, int to) {
        // The ground floor lies at the middling height of the ground around the outline.
        int n = Math.min(8, to - from);
        double[] at = new double[n + 1];
        int level = t == null ? 1 : Math.max(1, t.level);
        for (int k = 0; k < n; k++) { int p = from + k * (to - from) / n; at[k] = land.ground(level, o.x[p] / 2.0, o.z[p] / 2.0); }
        at[n] = land.ground(level, b.cx, b.cz);
        Arrays.sort(at);
        b.base = (int) Math.round(at[(n + 1) / 2]);
        b.decay = land.decay(b.cx, b.cz);
        b.soil = land.soil(level, b.cx, b.cz);
        b.flora = land.flora(level, b.cx, b.cz);
        if (b.decay.salt() > 0.02) b.tide = land.tide(b.cx, b.cz);
        // Fire takes whole quarters and jumps a house here and there.
        b.burnt = b.decay.fire() > 0 && 0.8 * noise.even(b.cx, b.cz, 380, 6) + 0.2 * b.roll(41) < 0.5 * b.decay.fire();
        b.growth = Math.clamp(b.decay.green() * (0.75 + 0.5 * noise.even(b.cx, b.cz, 240, 4)), 0, 1);
        b.coreX = (int) b.cx; b.coreZ = (int) b.cz;
        b.palette = Palette.of(b);
        // The stairs go where there is most room about them. Small buildings have none, and from afar they do not show.
        if (t == null || t.level > 0 || b.state != Building.State.FRAME || b.storeys < 2 || b.wide < 9) return;
        double lowX = 1e18, highX = -1e18, lowZ = 1e18, highZ = -1e18, best = 0;
        for (int k = from; k < to; k++) { lowX = Math.min(lowX, o.x[k] / 2.0); highX = Math.max(highX, o.x[k] / 2.0); lowZ = Math.min(lowZ, o.z[k] / 2.0); highZ = Math.max(highZ, o.z[k] / 2.0); }
        for (int j = 1; j < 8; j++) for (int i = 1; i < 8; i++) {
            double x = lowX + (highX - lowX) * i / 8, z = lowZ + (highZ - lowZ) * j / 8, d = room(o, from, to, x, z);
            // In a hall they stand clear of the nave.
            if (b.hold != null) { d = Math.min(d, b.hold.out(b.hold.p(b.u(x, z), b.v(x, z)), b.hold.q(b.u(x, z), b.v(x, z)))); if (d < 4) continue; }
            d = Math.min(d, 9) + 0.3 * noise.hash(b.key + i, j, 5);
            if (d > best) { best = d; b.coreX = (int) Math.floor(x); b.coreZ = (int) Math.floor(z); }
        }
        b.coreRoom = (int) best;
    }

    /** Metres from a point to the outline, or -1 outside it. */
    private static double room(Outlines o, int from, int to, double x, double z) {
        double best = 1e18;
        boolean in = false;
        for (int i = from, j = to - 1; i < to; j = i++) {
            double ax = o.x[j] / 2.0, az = o.z[j] / 2.0, bx = o.x[i] / 2.0, bz = o.z[i] / 2.0;
            if (az > z != bz > z && x < (bx - ax) * (z - az) / (bz - az) + ax) in = !in;
            double dx = bx - ax, dz = bz - az, l2 = dx * dx + dz * dz, f = l2 == 0 ? 0 : Math.clamp(((x - ax) * dx + (z - az) * dz) / l2, 0, 1), ex = x - ax - f * dx, ez = z - az - f * dz;
            best = Math.min(best, ex * ex + ez * ez);
        }
        return in ? Math.sqrt(best) : -1;
    }

    /** Distance to a line and how far along it, in metres. */
    private static double[] distance(double x, double z, double ax, double az, double bx, double bz) {
        double dx = bx - ax, dz = bz - az, l2 = dx * dx + dz * dz, t = l2 == 0 ? 0 : Math.clamp(((x - ax) * dx + (z - az) * dz) / l2, 0, 1);
        return new double[]{Math.hypot(x - ax - t * dx, z - az - t * dz), t * Math.sqrt(l2)};
    }

    /** Fills an outline: every pixel whose middle lies inside. */
    private static void fill(char[] who, int w, int x0, int z0, int s, Outlines o, int from, int to, char value) {
        int lowZ = Integer.MAX_VALUE, highZ = Integer.MIN_VALUE;
        for (int k = from; k < to; k++) { lowZ = Math.min(lowZ, o.z[k]); highZ = Math.max(highZ, o.z[k]); }
        int first = Math.max(0, (int) Math.ceil((lowZ / 2.0 - z0) / s - 0.5)), last = Math.min(w - 1, (int) Math.floor((highZ / 2.0 - z0) / s - 0.5));
        double[] cross = new double[to - from];
        for (int row = first; row <= last; row++) {
            double z = z0 + (row + 0.5) * s;
            int n = 0;
            for (int i = from, j = to - 1; i < to; j = i++) {
                double az = o.z[j] / 2.0, bz = o.z[i] / 2.0;
                if (az > z != bz > z) cross[n++] = (o.x[j] / 2.0 + (o.x[i] - o.x[j]) / 2.0 * (z - az) / (bz - az) - x0) / s;
            }
            Arrays.sort(cross, 0, n);
            for (int k = 0; k + 1 < n; k += 2) {
                int a = Math.max(0, (int) Math.ceil(cross[k] - 0.5)), b = Math.min(w - 1, (int) Math.floor(cross[k + 1] - 0.5));
                for (int col = a; col <= b; col++) who[row * w + col] = value;
            }
        }
    }

    /** Distances to the nearest outer wall, then drops the margin that made them agree between tiles. */
    private void edges(Tile t) {
        if (t.who == null) return;
        int w = SIZE + 2 * M;
        char[] wide = t.who, near = wide.clone();
        float[] in = new float[w * w], out = new float[w * w];
        for (int i = 0; i < w * w; i++) {
            if (wide[i] == 0) { out[i] = M; continue; }
            Building b = t.buildings[wide[i] - 1].whole;
            int x = i % w, z = i / w;
            boolean rim = x > 0 && other(t, wide[i - 1], b) || x < w - 1 && other(t, wide[i + 1], b) || z > 0 && other(t, wide[i - w], b) || z < w - 1 && other(t, wide[i + w], b);
            in[i] = rim ? 0 : M;
        }
        for (int pass = 0; pass < 2; pass++) for (int k = 0; k < w * w; k++) {
            int i = pass == 0 ? k : w * w - 1 - k, s = pass == 0 ? -1 : 1, x = i % w, z = i / w;
            for (int n = 0; n < 4; n++) {
                int dx = n == 0 ? s : n - 2, dz = n == 0 ? 0 : s;
                if (x + dx < 0 || x + dx >= w || z + dz < 0 || z + dz >= w) continue;
                int j = (z + dz) * w + x + dx;
                float step = dx != 0 && dz != 0 ? 1.414f : 1;
                if (wide[i] == 0) { if (out[j] + step < out[i]) { out[i] = out[j] + step; near[i] = near[j]; } }
                else if (wide[j] != 0 && in[j] + step < in[i]) in[i] = in[j] + step;
            }
        }
        t.who = new char[SIZE * SIZE]; t.near = new char[SIZE * SIZE]; t.edge = new byte[SIZE * SIZE];
        for (int z = 0; z < SIZE; z++) for (int x = 0; x < SIZE; x++) {
            int i = z * SIZE + x, j = (z + M) * w + x + M;
            t.who[i] = wide[j]; t.near[i] = near[j];
            t.edge[i] = wide[j] != 0 ? (byte) Math.round(2 * in[j]) : out[j] >= M ? -128 : (byte) Math.round(-2 * out[j]);
        }
    }

    private static boolean other(Tile t, char n, Building whole) { return n == 0 || t.buildings[n - 1].whole != whole; }

    // Streets ------------------------------------------------------------------------------------

    private void ways(Tile t, TownFiles.Block block) {
        Outlines o = block.ways();
        if (o.count == 0) return;
        int s = 1 << 2 * t.level;
        for (int i = 0; i < o.count; i++) {
            int cls = o.cls[i], from = o.start[i], to = o.start[i + 1];
            double half = HALF[cls];
            if (o.flag[i] == 1) { bridge(t, o, i, half); continue; }
            if (o.flag[i] == 2) { if (t.level == 0) tunnel(t, o, i, block); continue; }
            if (t.level > 1) continue;
            if (t.way == null) { t.way = new byte[SIZE * SIZE]; t.paving = new byte[SIZE * SIZE]; }
            boolean rail = cls >= RAIL;
            double built = roofs(o.x[(from + to) / 2] / 2, o.z[(from + to) / 2] / 2);
            double walk = rail || cls <= 1 || built < 0.06 ? 0 : cls == 8 ? 0 : 2.6;
            // Busy roads were built to last; lanes at the edge of town are mostly soil again.
            double holds = Math.clamp(0.2 + 1.3 * built + (cls <= 3 ? 0.25 : 0), 0.15, 0.9);
            for (int k = from + 1; k < to; k++)
                paint(t, o.x[k - 1] / 2.0, o.z[k - 1] / 2.0, o.x[k] / 2.0, o.z[k] / 2.0, half + walk, (at, d, along) -> {
                    int what = rail ? Tile.RAIL : cls == 8 ? Tile.PLAZA : d <= half ? Tile.ROADWAY : Tile.SIDEWALK;
                    int was = t.way[at];
                    if (was == Tile.ROADWAY && what != Tile.ROADWAY && what != Tile.RAIL) return;
                    t.way[at] = (byte) what;
                    t.paving[at] = (byte) Math.max(t.paving[at] & 255, (int) (255 * holds));
                });
            if (t.level == 0 && !rail && cls >= 2 && cls <= 4 && built > 0.16) drain(t, o, from, to);
        }
        hang(t);
    }

    /** Tracks and paths laid along a hanging bridge hang with it: near its cables nothing has piers of its own. */
    private static void hang(Tile t) {
        if (t.deck == null) return;
        int reach = Math.max(1, 20 >> 2 * t.level);
        for (int row = 0; row < SIZE; row++) for (int col = 0; col < SIZE; col++) {
            if ((t.span[row * SIZE + col] & CABLE) == 0) continue;
            for (int r = Math.max(0, row - reach); r <= Math.min(SIZE - 1, row + reach); r++)
                for (int c = Math.max(0, col - reach); c <= Math.min(SIZE - 1, col + reach); c++) t.span[r * SIZE + c] &= ~PIER;
        }
    }

    private interface Pen { void at(int index, double distance, double along); }

    private static void paint(Tile t, double ax, double az, double bx, double bz, double half, Pen pen) {
        int s = 1 << 2 * t.level;
        int c0 = Math.max(0, (int) Math.floor((Math.min(ax, bx) - half - t.x0) / s)), c1 = Math.min(SIZE - 1, (int) Math.ceil((Math.max(ax, bx) + half - t.x0) / s));
        int r0 = Math.max(0, (int) Math.floor((Math.min(az, bz) - half - t.z0) / s)), r1 = Math.min(SIZE - 1, (int) Math.ceil((Math.max(az, bz) + half - t.z0) / s));
        double reach = Math.max(half, 0.5 * s), dx = bx - ax, dz = bz - az, l2 = dx * dx + dz * dz, l = Math.sqrt(l2);
        for (int row = r0; row <= r1; row++) for (int col = c0; col <= c1; col++) {
            double x = t.x0 + (col + 0.5) * s - ax, z = t.z0 + (row + 0.5) * s - az, f = l2 == 0 ? 0 : Math.clamp((x * dx + z * dz) / l2, 0, 1);
            double ex = x - f * dx, ez = z - f * dz, d2 = ex * ex + ez * ez;
            if (d2 <= reach * reach) pen.at(row * SIZE + col, Math.sqrt(d2), f * l);
        }
    }

    // Bits of Tile.span
    /** RIB: every eighth metre, where cables hang down and trusses have a post. TRUSS: a girder above the deck, else (with CABLE) below it. PHASE: metres past the last rib, three bits. */
    static final int EDGE = 1, PIER = 2, GAP = 4, LEG = 8, STEEL = 16, TRACK = 32, CABLE = 64, TRUSS = 128, RIB = 256, PHASE = 9, HIGH = 12;
    static final int GIRDER = 5;

    private void bridge(Tile t, Outlines o, int i, double half) {
        int from = o.start[i], to = o.start[i + 1], cls = o.cls[i];
        int lowX = Integer.MAX_VALUE, highX = Integer.MIN_VALUE, lowZ = Integer.MAX_VALUE, highZ = Integer.MIN_VALUE;
        double length = 0;
        for (int k = from; k < to; k++) {
            lowX = Math.min(lowX, o.x[k]); highX = Math.max(highX, o.x[k]); lowZ = Math.min(lowZ, o.z[k]); highZ = Math.max(highZ, o.z[k]);
            if (k > from) length += Math.hypot(o.x[k] - o.x[k - 1], o.z[k] - o.z[k - 1]) / 2;
        }
        int width = SIZE << 2 * t.level;
        if (highX / 2 + 12 < t.x0 || lowX / 2 - 12 > t.x0 + width || highZ / 2 + 12 < t.z0 || lowZ / 2 - 12 > t.z0 + width || length < 6) return;
        // A bridge the tether came down on fell with it.
        for (int k = from + 1; k < to; k++) {
            double ax = o.x[k - 1] / 2.0, az = o.z[k - 1] / 2.0, dx = o.x[k] / 2.0 - ax, dz = o.z[k] / 2.0 - az;
            int steps = 1 + (int) (Math.hypot(dx, dz) / 12);
            for (int n = 0; n <= steps; n++) if (land.shaken(ax + dx * n / steps, az + dz * n / steps) > 0 && land.crushed(ax + dx * n / steps, az + dz * n / steps, land.ground(2, ax + dx * n / steps, az + dz * n / steps) + 12)) return;
        }
        double[] end = new double[2];
        boolean grounded = true;
        for (int e = 0; e < 2; e++) {
            float[] share = o.ends[i];
            int[] at = o.at[i];
            for (int k = 0; k < 2; k++) if (share[e * 3 + 1 + k] > 0) end[e] += share[e * 3 + 1 + k] * land.ground(Math.max(1, t.level), at[e * 4 + k * 2] / 2.0, at[e * 4 + k * 2 + 1] / 2.0);
            if (share[e * 3] != 0) { end[e] += 7; grounded = false; }
        }
        // Over wide water long bridges rise to let ships through, and hang from towers; over land they are viaducts.
        int wet = 0, parts = 24;
        double walked = 0, shore = length, farShore = 0;
        if (length > 90) for (int k = from + 1; k < to; k++) {
            double ax = o.x[k - 1] / 2.0, az = o.z[k - 1] / 2.0, step = Math.hypot(o.x[k] / 2.0 - ax, o.z[k] / 2.0 - az);
            for (int n = 1; n < parts; n++) {
                double f = (n * length / parts - walked) / Math.max(0.01, step);
                if (f >= 0 && f < 1 && crossing(ax, az, o.x[k] / 2.0 - ax, o.z[k] / 2.0 - az, f, step)) { wet++; shore = Math.min(shore, (n - 0.5) * length / parts); farShore = Math.max(farShore, (n + 0.5) * length / parts); }
            }
            walked += step;
        }
        double open = wet * length / parts;
        boolean water = open > 200 || wet >= 12;
        double rise = grounded || water ? Math.min(water ? 28 : 5, Math.max(0, length - 60) * 0.03) : 0, whole = length;
        long key = (long) o.x[from] * 31_000_003L + o.z[from];
        boolean great = open > 200 && length > 420 && cls <= 3, track = cls >= RAIL, steel = track || great || open > 60 || noise.hash(key, 1, 60) < 0.35;
        // Few and stout piers in a wide river, many thin ones on land.
        double reach = open > 200 ? 90 + 50 * noise.hash(key, 2, 60) : (open > 60 ? 40 : 26) + 18 * noise.hash(key, 2, 60), stout = open > 60 ? 2.4 : 1.3;
        int spans = Math.max(1, (int) Math.round(length / reach));
        double span = length / spans;
        double[] towers = great ? towers(o, i, key, length, half, shore, farShore) : null;
        double tower = great ? towers[towers.length - 1] : 0, near = great ? towers[0] : 0, farther = great ? towers[towers.length - 2] : 0;
        // The cables come down on land half a main span behind the towers, or at the ends of the bridge.
        double back = great ? Math.max(60, 0.5 * (farther - near) / (towers.length - 2)) : 0, held = Math.max(0, near - back), let = Math.min(length, farther + back);
        // Other long spans over water carry their load in a steel girder on either side.
        boolean truss = !great && open > 60 && half > 2 && (track ? noise.hash(key, 5, 60) < 0.75 : noise.hash(key, 5, 60) < 0.3);
        boolean afloat = great || open > 60;
        double lost = 0.1 + 0.16 * noise.hash(key, 3, 60);
        if (t.deck == null) { t.deck = new short[SIZE * SIZE]; t.span = new int[SIZE * SIZE]; Arrays.fill(t.deck, Short.MIN_VALUE); }
        double done = 0;
        for (int k = from + 1; k < to; k++) {
            boolean first = k == from + 1;
            double before = done, ax = o.x[k - 1] / 2.0, az = o.z[k - 1] / 2.0, bx = o.x[k] / 2.0, bz = o.z[k] / 2.0;
            paint(t, ax, az, bx, bz, half + (great ? 2.2 : 1), (at, d, along) -> {
                double p = before + along, f = p / whole;
                int y = (int) Math.round(end[0] * (1 - f) + end[1] * f + rise * 4 * f * (1 - f));
                if (t.deck[at] > y) return;
                // At a bend the round end of this piece lies over the deck of the last one; its edge must not cross it.
                if (along <= 0 && !first && t.deck[at] >= y - 1) return;
                int leg = 0;
                if (great) for (int n = 0; n < towers.length - 1; n++) if (Math.abs(p - towers[n]) < 3) leg = 1;
                if (d > half + 1 && leg == 0) return;
                double in = p / span - Math.floor(p / span), foot = Math.min(in, 1 - in) * span;
                int bits = (d > half - 0.6 ? EDGE : 0) | (steel ? STEEL : 0) | (track ? TRACK : 0), high = 0;
                boolean main = great && p > near && p < farther;
                if (foot < stout && d < half * 0.75 && !main && p > 4 && p < whole - 4) bits |= PIER;
                int phase = Math.floorMod((int) Math.floor(p), 8);
                bits |= phase << PHASE | (phase < Math.min(4, 1 << 2 * t.level) ? RIB : 0);
                if (leg != 0) { high = (int) tower; bits |= d > half - 0.8 ? LEG : 0; }
                else if (great && d > half - 0.6 && p >= held && p <= let) {
                    double c = p < near ? (p - held) / Math.max(1, near - held) : p > farther ? (let - p) / Math.max(1, let - farther) : 0;
                    for (int n = 0; n + 2 < towers.length; n++) if (p >= towers[n] && p <= towers[n + 1]) c = 2 * (p - towers[n]) / (towers[n + 1] - towers[n]) - 1;
                    high = (int) Math.round(2 + (tower - 2) * c * c);
                    bits |= CABLE;
                } else if (truss && d > half - 0.6 && foot > 1.5) { high = GIRDER; bits |= TRUSS; }
                int number = (int) Math.floor(p / span);
                // Over open water a deck has holes torn in it, from one side or the other, and always a way round them.
                if (afloat && leg == 0 && noise.even(p, key & 1023, 16, 62) < 0.30 && d > half * (0.2 + 0.5 * noise.hash((long) (p / 3), key, 63)) && d < half - 0.6
                        && ((bx - ax) * (t.z0 + (at / SIZE + 0.5) * (1 << 2 * t.level) - az) - (bz - az) * (t.x0 + (at % SIZE + 0.5) * (1 << 2 * t.level) - ax) > 0) == noise.even(p, key & 1023, 40, 64) > 0.5) bits |= GAP;
                if (!afloat && number > 0 && number < spans - 1 && noise.hash(key + number, 4, 60) < lost && foot > 2 + 2.5 * noise.hash(at, y, 61)) bits |= GAP;
                // Carriageways overlap: a hole in one leaves the other's deck standing.
                if ((bits & GAP) != 0 && t.deck[at] >= y - 1 && (t.span[at] & GAP) == 0) return;
                t.deck[at] = (short) y;
                t.span[at] = bits | high << HIGH;
            });
            done += Math.hypot(bx - ax, bz - az);
        }
    }

    /** Whether a bridge crosses water here: a road along a shore has water on one side only. */
    private boolean crossing(double ax, double az, double dx, double dz, double f, double step) {
        double x = ax + f * dx, z = az + f * dz, sx = -dz / step * 45, sz = dx / step * 45;
        return land.wet(x, z) && land.wet(x + sx, z + sz) && land.wet(x - sx, z - sz);
    }

    private final java.util.concurrent.ConcurrentHashMap<Long, double[]> standing = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * Where along a hanging bridge its towers stand, and last how high they rise over the deck. The map has the towers
     * of many great bridges as tall, slender buildings in the water; the others get two, or more on very long ones.
     */
    private double[] towers(Outlines o, int i, long key, double length, double half, double shore, double farShore) {
        return standing.computeIfAbsent(key, none -> {
            int from = o.start[i], to = o.start[i + 1];
            java.util.TreeMap<Double, Double> found = new java.util.TreeMap<>();
            java.util.Set<TownFiles.Far> cells = new java.util.HashSet<>();
            for (int k = from; k < to; k++) { TownFiles.Far far = far(o.x[k] / 2, o.z[k] / 2); if (far != null) cells.add(far); }
            for (TownFiles.Far far : cells) {
                Outlines tall = far.tall();
                for (int n = 0; n < tall.count; n++) {
                    if (tall.height[n] < 450) continue;
                    double x = 0, z = 0, done = 0;
                    int a = tall.start[n], b = tall.start[n + 1];
                    for (int k = a; k < b; k++) { x += tall.x[k] / 2.0 / (b - a); z += tall.z[k] / 2.0 / (b - a); }
                    if (Math.hypot(tall.x[a] / 2.0 - x, tall.z[a] / 2.0 - z) > 32) continue;
                    double best = half + 16, where = -1;
                    for (int k = from + 1; k < to; k++) {
                        double ax = o.x[k - 1] / 2.0, az = o.z[k - 1] / 2.0, bx = o.x[k] / 2.0, bz = o.z[k] / 2.0;
                        double[] d = distance(x, z, ax, az, bx, bz);
                        if (d[0] < best) { best = d[0]; where = done + d[1]; }
                        done += Math.hypot(bx - ax, bz - az);
                    }
                    if (where < 40 || where > length - 40 || !land.wet(x, z)) continue;
                    Double beside = found.floorKey(where + 80);
                    if (beside == null || beside < where - 80) found.put(where, tall.height[n] / 10.0);
                }
            }
            if (found.size() >= 2) {
                double[] made = new double[found.size() + 1];
                int n = 0;
                double high = 0;
                for (var one : found.entrySet()) { made[n++] = one.getKey(); high = Math.max(high, one.getValue()); }
                made[n] = Math.clamp(high - 35, 20, 160);
                return made;
            }
            // Towers stand near the shores of a river, and farther out where nearly the whole bridge is over water.
            double wide = farShore - shore, in = 0.04 + 0.23 * Math.clamp((wide / length - 0.4) / 0.5, 0, 1), main = wide * (1 - 2 * in);
            int spans = 1 + (int) (main / 1500);
            double[] made = new double[spans + 2];
            for (int n = 0; n <= spans; n++) made[n] = shore + wide * in + main * n / spans;
            made[spans + 1] = Math.min(150, 18 + 0.16 * main / spans);
            return made;
        });
    }

    /** Whether a building is really the tower of a bridge: tall and slender, with water around it. */
    private boolean bridgeTower(Building b) { return b.height > 45 && b.long_ < Math.min(64, b.height) && land.wet(b.cx, b.cz); }

    // Under the streets --------------------------------------------------------------------------

    static final int SUBWAY_DEPTH = 15, DRAIN_DEPTH = 8;

    private void under(Tile t) {
        if (t.under == null) { t.under = new byte[SIZE * SIZE]; t.floor = new short[SIZE * SIZE]; }
    }

    private void tunnel(Tile t, Outlines o, int i, TownFiles.Block block) {
        int from = o.start[i], to = o.start[i + 1], cls = o.cls[i];
        boolean deep = cls == SUBWAY;
        double length = 0, half = deep ? 2.6 : HALF[cls];
        for (int k = from + 1; k < to; k++) length += Math.hypot(o.x[k] - o.x[k - 1], o.z[k] - o.z[k - 1]) / 2;
        double a = deep ? 0 : land.ground(1, o.x[from] / 2.0, o.z[from] / 2.0), b = deep ? 0 : land.ground(1, o.x[to - 1] / 2.0, o.z[to - 1] / 2.0), whole = Math.max(1, length), done = 0;
        for (int k = from + 1; k < to; k++) {
            double ax = o.x[k - 1] / 2.0, az = o.z[k - 1] / 2.0, bx = o.x[k] / 2.0, bz = o.z[k] / 2.0, before = done;
            paint(t, ax, az, bx, bz, deep ? 6 : half, (at, d, along) -> {
                int x = t.x0 + at % SIZE, z = t.z0 + at / SIZE;
                boolean hall = false;
                if (deep) for (int m = 0; m < block.mark().length && !hall; m++) if (block.mark()[m] == 0) hall = Math.hypot(block.markX()[m] / 2.0 - x, block.markZ()[m] / 2.0 - z) < 55;
                if (d > (hall ? 6 : half) || deep && subways.covers(x, z)) return;
                under(t);
                if (t.under[at] == Tile.HALL && !hall) return;
                t.under[at] = (byte) (hall ? Tile.HALL : Tile.BORE);
                double f = (before + along) / whole;
                t.floor[at] = (short) Math.floor(deep ? land.smooth(x, z) - SUBWAY_DEPTH : a * (1 - f) + b * f + 1);
            });
            done += Math.hypot(bx - ax, bz - az);
        }
        if (deep) for (int m = 0; m < block.mark().length; m++) if (block.mark()[m] == 0) stairs(t, o, from, to, block.markX()[m] / 2.0, block.markZ()[m] / 2.0);
    }

    /** A flight from the nearest point of a line up to the street, eastward. */
    private void stairs(Tile t, Outlines o, int from, int to, double x, double z) {
        double best = 40, sx = 0, sz = 0;
        for (int k = from + 1; k < to; k++) {
            double ax = o.x[k - 1] / 2.0, az = o.z[k - 1] / 2.0, bx = o.x[k] / 2.0, bz = o.z[k] / 2.0;
            double[] d = distance(x, z, ax, az, bx, bz);
            if (d[0] >= best) continue;
            best = d[0];
            double f = d[1] / Math.max(0.01, Math.hypot(bx - ax, bz - az));
            sx = ax + (bx - ax) * f; sz = az + (bz - az) * f;
        }
        if (best >= 40) return;
        int x0 = (int) Math.floor(sx) + 2, z0 = (int) Math.floor(sz), floor = (int) Math.floor(land.smooth(x0, z0) - SUBWAY_DEPTH);
        for (int step = 0; step < 40; step++) {
            int px = x0 + step;
            if (step > 3 && floor + step > land.ground(1, px, z0) + 1) break;
            for (int dz = -1; dz <= 1; dz++) {
                int col = px - t.x0, row = z0 + dz - t.z0;
                if (col < 0 || row < 0 || col >= SIZE || row >= SIZE || subways.covers(px, z0 + dz)) continue;
                under(t);
                t.under[row * SIZE + col] = Tile.STAIRS;
                t.floor[row * SIZE + col] = (short) (floor + step);
            }
        }
    }

    private void drain(Tile t, Outlines o, int from, int to) {
        for (int k = from + 1; k < to; k++)
            paint(t, o.x[k - 1] / 2.0, o.z[k - 1] / 2.0, o.x[k] / 2.0, o.z[k] / 2.0, 1.6, (at, d, along) -> {
                under(t);
                if (t.under[at] != 0) return;
                t.under[at] = Tile.DRAIN;
                t.floor[at] = (short) Math.floor(land.smooth(t.x0 + at % SIZE, t.z0 + at / SIZE) - DRAIN_DEPTH);
            });
    }

    // What the land asks -------------------------------------------------------------------------

    /** The top of a building's ground floor where one stands, else {@link #NOTHING}: the land is levelled to it. */
    public int floor(int x, int z) {
        Tile t = tile(0, x, z);
        Building b = t.who == null ? null : t.building(t.at(x, z));
        return b == null ? NOTHING : b.base;
    }

    /** What covers a column that no building stands on, or null to leave it to the land. */
    public BlockState cover(int x, int z, int voxel, boolean drowned) {
        if (voxel > 4 && inside(x, z) < 1.5) return null;
        // Streets are narrower than the wide voxels, and their outlines are a download for every 2 km.
        return voxel > 8 ? ruins.yard(x, z, 1.5 * roofs(x, z), drowned ? Decay.DROWNED : land.decay(x, z))
                : ruins.cover(tile(voxel <= 2 ? 0 : 1, x, z), x, z, voxel, drowned);
    }

    /** How much of the usual trees may stand in a column: none in a building, few on paving. */
    public double trees(int x, int z) {
        Tile t = tile(0, x, z);
        int at = t.level < 0 ? 0 : t.at(x, z);
        if (t.who != null && t.who[at] != 0 || t.wreck(at) != null) return 0;
        if (t.deck != null && t.deck[at] != Short.MIN_VALUE) return 0;
        // Crowns need room beside a wall.
        if (t.edge != null && t.edge[at] < 0 && t.edge[at] > -5) return 0;
        return t.way == null || t.way[at] == 0 ? 1 : t.way[at] == Tile.ROADWAY ? 0.35 : 0.6;
    }

    /** Whether something is built within a chunk column, so that large plants and vanilla structures keep out. */
    public boolean built(int x, int z) {
        Tile t = tile(0, x, z);
        return t.level == 0 && (t.wreck(t.at(x, z)) != null || t.edge != null && t.edge[t.at(x, z)] != -128 || t.way != null && t.way[t.at(x, z)] != 0);
    }

    private Finds.Found found(int x, int z) {
        int bx = Math.floorDiv(x, TownFiles.BLOCK), bz = Math.floorDiv(z, TownFiles.BLOCK);
        if (inside(x, z) <= 1 && far(x, z) == null) return Finds.NONE;
        return found.get(0, bx, bz, () -> {
            TownFiles.Block block = blocks.get(0, bx, bz, () -> files.block(bx, bz));
            return block == null ? Finds.NONE : finds.in(block, bx, bz);
        });
    }

    private final java.util.concurrent.ConcurrentHashMap<Long, java.util.concurrent.CompletableFuture<List<int[]>>> guards = new java.util.concurrent.ConcurrentHashMap<>();

    /**
     * The tall buildings with guards in the 2,048 m block of a place: x, y and z of the foot, radius to circle at, height.
     * Never waits, so the server thread may ask: empty while it is being worked out, and after a failure asked anew.
     */
    public List<int[]> guarded(int x, int z) {
        long key = (long) Math.floorDiv(x, TownFiles.BLOCK) << 32 | Math.floorDiv(z, TownFiles.BLOCK) & 0xFFFFFFFFL;
        var asked = guards.computeIfAbsent(key, k -> java.util.concurrent.CompletableFuture.supplyAsync(() -> {
            List<int[]> out = new ArrayList<>();
            for (Finds.Guarded g : found(x, z).guarded()) out.add(new int[]{g.foot().getX(), g.foot().getY(), g.foot().getZ(), g.radius(), g.height()});
            return out;
        }));
        if (asked.isCompletedExceptionally()) { guards.remove(key, asked); return List.of(); }
        return asked.getNow(List.of());
    }

    /** Whether a spot is open ground, well away from any building, street or bridge. Works out the town there, so not for the server thread. */
    public boolean open(int x, int z) { return finds.open(x, z); }

    /** Where the stashes in the 2,048 m block of a place are. For checks. */
    public List<BlockPos> stashes(int x, int z) { return found(x, z).stashes().stream().map(Finds.Stash::at).toList(); }

    /** What lies buried in cellars, lobbies, stations and parks in the 2,048 m block of a place. For checks. */
    public List<dev.elysium.earth.gen.Buried> silt(int x, int z) { Finds.Found f = found(x, z); int bx = Math.floorDiv(x, TownFiles.BLOCK) * TownFiles.BLOCK, bz = Math.floorDiv(z, TownFiles.BLOCK) * TownFiles.BLOCK; return finds.buried(f, bx, bz, bx + TownFiles.BLOCK - 1, bz + TownFiles.BLOCK - 1); }

    // Built --------------------------------------------------------------------------------------

    @Override public int skyTop(int x, int z) {
        Tile t = tile(0, x, z);
        int over = t.level < 0 ? NOTHING : subways.crown(x, z);
        if (over != NOTHING && over <= land.surfaceY(x, z)) over = NOTHING;
        if (t.sky == null && over == NOTHING) return NOTHING;
        int at = t.at(x, z), known = t.sky == null ? Tile.UNKNOWN : t.sky.getPlain(at);
        if (known != Tile.UNKNOWN) return known;
        int top = Math.max(over, ruins.top(t, at)), found = NOTHING;
        if (top != NOTHING) {
            BlockState[] column = new BlockState[16];
            int ground = land.surfaceY(x, z);
            for (int y0 = top >> 4 << 4; y0 + 15 > ground && found == NOTHING; y0 -= 16) {
                Arrays.fill(column, null);
                ruins.column(t, x, z, y0, column);
                for (int i = 15; i >= 0 && found == NOTHING; i--) if (y0 + i > ground && column[i] != null && CubeLight.opacity(column[i]) > 0 && held.at(x, y0 + i, z) != null) found = y0 + i;
            }
        }
        if (t.sky != null) t.sky.setPlain(at, found);
        return found;
    }

    @Override public int top(int x0, int z0, int x1, int z1) {
        int width = x1 - x0 + 1, level = width <= 64 ? 0 : width <= 128 ? 1 : 2, s = 1 << 2 * level, top = NOTHING;
        for (int tz = Math.floorDiv(z0, SIZE * s); tz <= Math.floorDiv(z1, SIZE * s); tz++) for (int tx = Math.floorDiv(x0, SIZE * s); tx <= Math.floorDiv(x1, SIZE * s); tx++) {
            Tile t = tile(level, tx * SIZE * s, tz * SIZE * s);
            if (t.who == null && t.deck == null && t.under == null && t.way == null && t.wreck == null) continue;
            int c0 = Math.max(0, (x0 - t.x0) / s), c1 = Math.min(SIZE - 1, (x1 - t.x0) / s), r0 = Math.max(0, (z0 - t.z0) / s), r1 = Math.min(SIZE - 1, (z1 - t.z0) / s);
            for (int r = r0; r <= r1; r++) for (int c = c0; c <= c1; c++) {
                int at = r * SIZE + c;
                top = Math.max(top, ruins.top(t, at));
                if (level == 0 && t.under != null && t.under[at] != 0) top = Math.max(top, t.floor[at] + 8);
            }
        }
        if (level == 0) top = Math.max(top, subways.top(x0, z0, x1, z1));
        // Two more, for the wild plants that lose their ground to it.
        return top == NOTHING ? NOTHING : top + 2;
    }

    @Override public void place(LevelChunkSection section, int cx, int cy, int cz, List<CompoundTag> blockEntities, List<CompoundTag> entities) {
        int x0 = cx << 4, y0 = cy << 4, z0 = cz << 4;
        Tile t = tile(0, x0, z0);
        if (t.level < 0) return;
        BlockState[] column = new BlockState[16];
        for (int lz = 0; lz < 16; lz++) for (int lx = 0; lx < 16; lx++) {
            held.column(x0 + lx, y0, z0 + lz, column);
            for (int ly = 0; ly < 16; ly++) if (column[ly] == null) {
                BlockState wild = section.getBlockState(lx, ly, lz);
                if (wild.isAir() || !Held.plant(wild)) continue;
                boolean half = ly > 0 && Held.upper(wild) && !section.getBlockState(lx, ly - 1, lz).is(wild.getBlock());
                if (half || !held.spares(wild, x0 + lx, y0 + ly, z0 + lz)) column[ly] = AIR;
            }
            int water = land.waterY(x0 + lx, z0 + lz);
            if (water >= y0) {
                int ground = land.surfaceY(x0 + lx, z0 + lz), dry = subways.dry(x0 + lx, z0 + lz);
                // The turf of a drowned street is long dead; left green it would die block by block for minutes, each redrawn.
                int at = ground - y0;
                if (at >= 0 && at < 16 && ground < water && dry < ground && column[at] != null && column[at].is(Blocks.GRASS_BLOCK) && !land.older("drowned turf", x0 + lx, z0 + lz, 0)) column[at] = Blocks.DIRT.defaultBlockState();
                soak(column, y0, water, Math.max(ground, dry));
            }
            for (int ly = 0; ly < 16; ly++) if (column[ly] != null) section.setBlockState(lx, ly, lz, column[ly], false);
        }
        subways.tagged(cx, cy, cz, (at, tag) -> {
            BlockState there = section.getBlockState(at.getX() & 15, at.getY() & 15, at.getZ() & 15);
            if (there.hasBlockEntity()) blockEntities.add(tag.copy());
        });
        for (Finds.Kept k : found(x0, z0).kept()) {
            BlockPos at = k.at();
            if (at.getX() >> 4 != cx || at.getY() >> 4 != cy || at.getZ() >> 4 != cz) continue;
            section.setBlockState(at.getX() & 15, at.getY() & 15, at.getZ() & 15, k.state(), false);
            blockEntities.add(k.tag().copy());
        }
        for (Finds.Stash s : found(x0, z0).stashes()) {
            BlockPos at = s.at();
            if (at.getX() >> 4 != cx || at.getY() >> 4 != cy || at.getZ() >> 4 != cz) continue;
            section.setBlockState(at.getX() & 15, at.getY() & 15, at.getZ() & 15, s.box(), false);
            blockEntities.add(Finds.tag(s));
        }
        List<dev.elysium.earth.gen.Buried> buried = finds.buried(found(x0, z0), x0, z0, x0 + 15, z0 + 15);
        dev.elysium.earth.gen.Buried.spread(buried, noise, section, cx, cy, cz);
        dev.elysium.earth.gen.Buried.lay(buried, noise, section, cx, cy, cz, blockEntities);
    }

    /** Below the water's surface air is water, open blocks hold water, and what grows on land is gone. */
    private static void soak(BlockState[] column, int y0, int water, int ground) {
        for (int n = 0; n < 16 && y0 + n <= water; n++) {
            BlockState s = column[n];
            if (s == null || y0 + n <= ground) continue;
            if (s.isAir()) column[n] = Blocks.WATER.defaultBlockState();
            else if (s.hasProperty(BlockStateProperties.WATERLOGGED)) column[n] = s.setValue(BlockStateProperties.WATERLOGGED, true);
            else if (s.is(Blocks.GRASS_BLOCK)) column[n] = Blocks.DIRT.defaultBlockState();
            else if (s.canBeReplaced() || s.is(Blocks.MOSS_CARPET)) column[n] = null;
        }
    }

    /** For checks: middle, ground floor and half the length of the hall in the tower at a place, or null. */
    public int[] hall(int x, int z) {
        Tile t = tile(0, x, z);
        Building b = t.level < 0 ? null : t.building(t.at(x, z));
        return b == null || b.whole.hold == null ? null : new int[]{(int) b.whole.cx, b.whole.base, (int) b.whole.cz, (int) (b.whole.long_ / 2) + 4};
    }

    /** For checks: whether a place is in a held tower. */
    public boolean held(int x, int z) {
        Tile t = tile(0, x, z);
        Building b = t.level < 0 ? null : t.building(t.at(x, z));
        return b != null && b.whole.hold != null;
    }

    /** For checks: middle, ground floor, half the length and height of each hall of the map cell of a place. */
    public List<int[]> halls(int x, int z) {
        List<int[]> out = new ArrayList<>();
        for (Building h : fates(x, z).holds) {
            int[] at = hall((int) h.cx, (int) h.cz);
            if (at != null) out.add(new int[]{at[0], at[1], at[2], at[3], tile(0, at[0], at[2]).building(tile(0, at[0], at[2]).at(at[0], at[2])).whole.hold.high});
        }
        return out;
    }

    /** For checks: the chests and trial spawners of the hall in the tower with its middle there. */
    public List<BlockPos> kept(int x, int z) {
        List<BlockPos> out = new ArrayList<>();
        for (int q = 0; q < 4; q++) for (Finds.Kept k : found(x + (q % 2 * 2 - 1) * 1024, z + (q / 2 * 2 - 1) * 1024).kept())
            if (Math.abs(k.at().getX() - x) < 128 && Math.abs(k.at().getZ() - z) < 128) out.add(k.at());
        return out;
    }

    /** For checks: the held towers of the map cell of a place, in words. */
    public List<String> holds(int x, int z) {
        List<String> out = new ArrayList<>();
        for (Building h : fates(x, z).holds) {
            Tile t = tile(0, (int) h.cx, (int) h.cz);
            Building b = t.building(t.at((int) h.cx, (int) h.cz));
            if (b == null || b.whole.hold == null) { out.add(String.format(java.util.Locale.ROOT, "tower %d %d of %.0f m has lost its hall", (int) h.cx, (int) h.cz, h.height)); continue; }
            Hold k = b.whole.hold;
            int[] door = k.at(k.mid() + k.halfP + 14, 0), in = k.at(k.mid() + k.halfP - 6, 2), hearth = k.at(k.round, 0);
            StringBuilder s = new StringBuilder(String.format(java.util.Locale.ROOT, "tower %d %d of %.0f m, hall %.0f by %.0f and %d high, nave %.0f, gallery %d, gloom %.2f, floor %d, door towards %d %d, view from %d %d to the hearth at %d %d, stairs %d %d room %d", (int) h.cx, (int) h.cz, h.height, 2 * k.halfP, 2 * k.halfQ, k.high, 2 * k.nave, k.gallery, k.gloom(), b.base, door[0], door[1], in[0], in[1], hearth[0], hearth[1], b.whole.coreX, b.whole.coreZ, b.whole.coreRoom));
            for (BlockPos at : kept((int) h.cx, (int) h.cz)) s.append("; kept ").append(at.toShortString());
            out.add(s.toString());
        }
        return out;
    }

    /** For checks: the tunnel under a place and its floor. */
    public String under(int x, int z) {
        Tile t = tile(0, x, z);
        int at = t.level < 0 ? 0 : t.at(x, z);
        return t.under == null || t.under[at] == 0 ? "" : new String[]{"", "bore", "hall", "drain", "stairs"}[t.under[at]] + " " + t.floor[at];
    }

    /** For checks: sixteen blocks of a column from y0 up, null where the land is left alone. */
    public void look(int x, int y0, int z, BlockState[] out) {
        Tile t = tile(0, x, z);
        if (t.level >= 0) held.column(x, y0, z, out);
    }

    /** For tools: the subway stations near a place. */
    public List<String> subways(int x, int z, int reach) { return subways.describe(x, z, reach); }
    @Override public void far(int level, int x0, int y0, int z0, int height, Voxels out) {
        ruins.far(level, x0, y0, z0, height, out);
    }

    private static final String[] KINDS = {"unknown", "house", "flats", "office", "works", "civic", "church", "shed", "shop"};

    /** For checks: the building at a place, in words. */
    public String describe(BlockPos at) {
        Tile t = tile(0, at.getX(), at.getZ());
        Building b = t.who == null ? null : t.building(t.at(at.getX(), at.getZ()));
        Wreck k = t.level < 0 ? null : t.wreck(t.at(at.getX(), at.getZ()));
        if (k == null && b != null && b.slumped) k = wreck(b);
        if (k != null) {
            StringBuilder s = new StringBuilder(String.format(java.util.Locale.ROOT, "wreck %s of %.0f m at %.0f %.0f, %.0f by %.0f, stump of %d m", k.how, k.tower.height, k.tower.cx, k.tower.cz, k.tower.alongU, k.tower.alongV, k.stump * k.tower.storey));
            for (Wreck.Length l : k.lengths) s.append(String.format(java.util.Locale.ROOT, "; %.0f m from %.0f %.0f %.0f to %.0f %.0f %.0f", l.to - l.from, l.hx, l.hy, l.hz, l.endX, l.endY, l.endZ));
            return s.toString();
        }
        return b == null ? "" : String.format(java.util.Locale.ROOT, "%s %s of %.0f m, %d storeys of %d and %d cellars, %.0f m2, wear %.2f, stairs at %d %d", KINDS[b.kind], b.state, b.height, b.storeys, b.storey, b.whole.cellars, b.area, b.wear, b.whole.coreX, b.whole.coreZ);
    }
}
