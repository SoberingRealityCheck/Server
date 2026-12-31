package dev.elysium.earth.gen;

import com.google.gson.JsonObject;
import dev.elysium.earth.town.Decay;
import io.github.pirut.chunks3.gen.Built;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.DoubleBinaryOperator;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * The land that fed a castle and what tied it together. Lanes find the easiest way over the ground from the castle to its
 * village, hall and battlefield and on to every homestead, joining where they can, and cross water and gullies on
 * {@link Bridge}s. {@link Homestead}s stand along the lane before the village's gates and farther out by their fields. The
 * fields are furlongs of open land, each with its own direction of ploughing and its own fate: strips that still show, crops
 * that seed themselves, meadow, orchard, pasture, terraces where the ground is steep, parted by hedges or dry stone.
 *
 * <p>Nothing here is laid out before the first ground of it is asked for. What stands on it is then drawn a patch at a time.
 */
final class Country extends Ruin {
    /** Blocks to a cell of the lanes' search, of a furlong, of a patch, and of the index of lanes. */
    private static final int STEP = 14, FURLONG = 76, PATCH = 64, INDEX = 32;
    /** How far from the village, and from a farm, fields go. */
    private static final int TILLED = 370, ABOUT = 130;
    private static final BlockState FARMLAND = Blocks.FARMLAND.defaultBlockState(), COARSE = Blocks.COARSE_DIRT.defaultBlockState(), PATH = Blocks.DIRT_PATH.defaultBlockState(),
            GRAVEL = Blocks.GRAVEL.defaultBlockState(), HAY = Blocks.HAY_BLOCK.defaultBlockState(), EMBER = Blocks.GILDED_BLACKSTONE.defaultBlockState();
    private static final double WET = 1e9;

    enum Use { STRIPS, CROP, MEADOW, ORCHARD, PASTURE }

    /** A furlong: its middle, the direction its strips run, what became of it, how steep it lies and how much wood has come back. */
    private record Furlong(double x, double z, double way, Use use, double steep, double wild, int salt) {}

    /** A piece of lane: ends with their heights, half its width, which lane, and how far along it begins. Off a bridge, the ground carries it. */
    private record Piece(double ax, double az, double ay, double bx, double bz, double by, double half, int lane, double from, boolean bridge) {}

    private record Tree(int x, int z, int high, double crown, boolean bare) {}
    private record Mark(int x, int z, double toward, boolean shrine) {}

    /** Everything laid out. */
    private record Plan(List<Ruin> places, Map<Long, Piece[]> lanes, Map<Long, Furlong> furlongs, Map<Long, List<Tree>> trees, List<Mark> marks, Set<Long> busy, double length) {}

    private final List<Ruin> domain;
    private final Land map;
    private final EarthCastles.Free free;
    private final JsonObject data;
    private final ThreadLocal<Land.Sample> samples = ThreadLocal.withInitial(Land.Sample::new);
    private final ConcurrentHashMap<Long, Masonry> patches = new ConcurrentHashMap<>();
    /** Whether fields are parted by hedges, or by walls where little grows. */
    private final boolean hedges;
    private volatile Plan plan;

    /** @param domain the castle and what stands about it, the castle first */
    Country(List<Ruin> domain, long seed, double gloom, boolean lived, Noise noise, Decay decay, DoubleBinaryOperator ground, Land map, EarthCastles.Free free, JsonObject data) {
        super(domain.get(0).x, domain.get(0).z, reach(domain), seed, gloom, lived, noise, decay, ground);
        this.domain = List.copyOf(domain); this.map = map; this.free = free; this.data = data;
        like(domain.get(0));
        hedges = decay.green() > 0.4 && decay.dust() < 0.45;
    }

    private static int reach(List<Ruin> domain) {
        double far = domain.get(0) instanceof WalledVillage ? 600 : 420;
        for (Ruin o : domain) far = Math.max(far, Math.hypot(o.x - domain.get(0).x, o.z - domain.get(0).z) + (o instanceof WalledVillage ? TILLED + 60 : o.wide + 60));
        return (int) far;
    }

    private Plan laid() {
        Plan known = plan;
        if (known != null) return known;
        for (int level = 1; level <= 2; level++) map.fetch(level, x - wide, z - wide, x + wide, z + wide);
        free.fetch(x, z, wide);  // no download while others wait
        synchronized (this) {
            if (plan != null) return plan;
            plan = new Surveyor().survey();
        }
        System.out.println("[castles] of " + x + " " + z + " " + plan());
        return plan;
    }

    private static long key(double a, double b, int cell) { return (long) Math.floorDiv((int) Math.floor(a), cell) << 32 | Math.floorDiv((int) Math.floor(b), cell) & 0xFFFFFFFFL; }

    // The ground -------------------------------------------------------------------------------------

    /** The lie of the land without its small bumps, or {@link #WET}. */
    private double smooth(double px, double pz) {
        Land.Sample s = samples.get();
        map.at(2, px, pz, s);
        return Double.isNaN(s.water) ? s.ground : WET;
    }

    /** Whether there is water at a place, however narrow, or its bank. */
    private boolean wet(double px, double pz) {
        Land.Sample s = samples.get();
        map.at(1, px, pz, s);
        return !Double.isNaN(s.water) || s.bank < 5;
    }

    /** What lane passes a column, and how near: distance from its middle, its height there, and how far along. */
    private static final class Near { Piece piece; double off = 1e9, level, along; }

    private Near lane(Plan plan, double px, double pz) {
        Piece[] here = plan.lanes.get(key(px, pz, INDEX));
        if (here == null) return null;
        Near best = null;
        for (Piece p : here) {
            double dx = p.bx - p.ax, dz = p.bz - p.az, long2 = dx * dx + dz * dz, t = Math.clamp(((px - p.ax) * dx + (pz - p.az) * dz) / (long2 + 1e-9), 0, 1), off = Math.hypot(px - p.ax - t * dx, pz - p.az - t * dz);
            if (off > 14 || best != null && off - p.half >= best.off - best.piece.half) continue;
            if (best == null) best = new Near();
            best.piece = p; best.off = off; best.level = p.ay + (p.by - p.ay) * t; best.along = p.from + t * Math.sqrt(long2);
        }
        return best;
    }

    /** Where a column lies among the furlongs. */
    private static final class Field { Furlong in; /** Blocks in from the boundary. */ double edge; /** Whether there is a field on the other side of it. */ boolean shared; Furlong next; }

    private Field field(Plan plan, double px, double pz) {
        int i = Math.floorDiv((int) Math.floor(px), FURLONG), j = Math.floorDiv((int) Math.floor(pz), FURLONG);
        double first = 1e9, second = 1e9, bend = 15 * noise.at(px, pz, 70, 761), bow = 15 * noise.at(px, pz, 70, 762);
        Furlong one = null, two = null;
        double ox = 0, oz = 0, tx = 0, tz = 0;
        for (int a = i - 1; a <= i + 1; a++) for (int b = j - 1; b <= j + 1; b++) {
            double fx = middle(a, b, 0), fz = middle(a, b, 1), d = Math.hypot(px + bend - fx, pz + bow - fz);
            Furlong f = plan.furlongs.get((long) a << 32 | b & 0xFFFFFFFFL);
            if (d < first) { second = first; two = one; tx = ox; tz = oz; first = d; one = f; ox = fx; oz = fz; }
            else if (d < second) { second = d; two = f; tx = fx; tz = fz; }
        }
        if (one == null) return null;
        Field found = new Field();
        // Half the difference overstates it away from the line between the middles; this is the distance to the bisector.
        found.in = one; found.next = two; found.shared = two != null;
        found.edge = (second * second - first * first) / (2 * Math.hypot(ox - tx, oz - tz));
        return found;
    }

    private double middle(int a, int b, int axis) { return (axis == 0 ? a : b) * FURLONG + FURLONG * (0.08 + 0.84 * noise.hash(a, b, 763 + axis)); }

    private boolean taken(int px, int pz) { return taken(domain, px, pz); }
    private static boolean taken(List<Ruin> by, int px, int pz) {
        for (Ruin o : by) if (o.claims(px, pz)) return true;
        return false;
    }

    /** Where a field's ground lies: terraced if it is steep. */
    private double tilled(Field f, double lie) {
        if (f.in.steep < 0.13) return lie;
        double step = f.in.steep > 0.24 ? 3 : 2, off = f.in.salt % 7 * 0.3;
        return Math.floor((lie + off) / step) * step;
    }

    @Override double ground(int px, int pz, double natural) {
        double cx = px + 0.5, cz = pz + 0.5;
        if (Math.hypot(cx - x, cz - z) > wide) return natural;
        Plan plan = laid();
        for (Ruin o : domain) if (o.claims(px, pz)) return natural;
        double height = natural;
        Field f = field(plan, cx, cz);
        if (f != null) {
            double share = f.shared ? 1 : Math.clamp(f.edge / 2.5, 0, 1), lie = share > 0 ? smooth(cx, cz) : WET;
            if (lie != WET) height = natural * (1 - share) + tilled(f, lie) * share;
        }
        for (Ruin o : plan.places) if (o.claims(px, pz)) return o.ground(px, pz, height);
        Near lane = lane(plan, cx, cz);
        if (lane != null && !lane.piece.bridge) {
            // Level across and over the verges, then up or down its bank to the land.
            double flat = lane.piece.half + 3.2, bank = Math.clamp((lane.off - flat) / Math.clamp(1.3 * Math.abs(height - lane.level), 2, 10), 0, 1);
            height = lane.level * (1 - bank) + height * bank;
        }
        return height == natural ? natural : Math.round(height);
    }

    /** The ground as it is once all is built, asked without knowing the natural height: right wherever something here has shaped it. */
    @Override protected int dug(int px, int pz) { return (int) Math.floor(ground(px, pz, land.applyAsDouble(px + 0.5, pz + 0.5)) + 1e-6); }

    // What the ground is made of ------------------------------------------------------------------------

    @Override BlockState cover(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5;
        if (Math.hypot(cx - x, cz - z) > wide) return null;
        Plan plan = laid();
        Near lane = lane(plan, cx, cz);
        for (Ruin o : domain) if (o.claims(px, pz)) {
            // Up to a gate a lane lies on ground that is the ruin's own.
            return lane != null && lane.off < lane.piece.half && !o.covers(px, pz) ? worn(lane, px, pz) : null;
        }
        if (lane != null && !lane.piece.bridge && lane.off < lane.piece.half + 0.7 * noise.at(px, pz, 5, 764)) return worn(lane, px, pz);
        for (Ruin o : plan.places) if (o.claims(px, pz)) return o.cover(px, pz);
        if (lane != null && lane.off < lane.piece.half + 3) return null;
        Field f = field(plan, cx, cz);
        if (f == null || f.edge < 2.5) return null;
        if (f.in.steep >= 0.13) {
            // The lip of a terrace is stone.
            double here = tilled(f, smooth(cx, cz));
            for (int k = 0; k < 4; k++) if (tilled(f, smooth(cx + (k - 1) % 2, cz + (k - 2) % 2)) < here) return stone.rubble();
        }
        return soil(f, px, pz);
    }

    /** A lane as it has worn: cobbled in stretches near the village, else earth and gravel, with grass down the middle. */
    private BlockState worn(Near lane, int px, int pz) {
        double mix = 0.55 * noise.even(px, pz, 5, 765) + 0.45 * noise.hash(px, pz, 766), kept = noise.even(lane.along, lane.piece.lane * 91, 55, 767), grown = (lived ? 0.5 : 1) * 0.3 + 0.35 * decay.green() * (1 - 0.5 * gloom);
        if (lane.piece.half > 2.3 && kept > 0.45) return mix < 0.72 - 0.2 * decay.green() ? paving(px, pz) : mix < 0.85 ? GRAVEL : null;
        if (lane.off < 0.7 && mix < grown) return null;
        return mix < 0.45 ? PATH : mix < 0.62 ? COARSE : mix < 0.78 ? GRAVEL : null;
    }

    private static double across(Furlong f, double px, double pz) { return -(px - f.x) * Math.sin(f.way) + (pz - f.z) * Math.cos(f.way); }

    private BlockState soil(Field f, int px, int pz) {
        double w = across(f.in, px + 0.5, pz + 0.5);
        switch (f.in.use) {
            case STRIPS -> {
                // Furrows show as lines of bare earth between ridges that have gone to grass.
                double strip = Math.floorMod((long) Math.floor(w), 5L);
                return strip == 0 && noise.even(px, pz, 9, 768) > 0.32 + 0.2 * decay.green() || noise.even(px, pz, 14, 769) > 0.86 ? COARSE : null;
            }
            case CROP -> {
                if (crop(f, px, pz) != null) return FARMLAND;
                return Math.floorMod((long) Math.floor(w), 6L) == 0 ? noise.hash(px, pz, 770) < 0.6 ? PATH : COARSE : noise.even(px, pz, 7, 771) > 0.6 ? COARSE : null;
            }
            default -> { return null; }
        }
    }

    /** What has seeded itself at a column of an old crop, or null. */
    private BlockState crop(Field f, int px, int pz) {
        if (f.in.use != Use.CROP || f.edge < 4 || Math.floorMod((long) Math.floor(across(f.in, px + 0.5, pz + 0.5)), 6L) == 0) return null;
        double stand = 0.75 * noise.even(px, pz, 13, 772) + 0.25 * noise.hash(px, pz, 773);
        if (stand < (lived ? 0.08 : 0.42) + 0.22 * gloom + 0.1 * decay.dust()) return null;
        CropBlock of = (CropBlock) (f.in.salt % 9 == 0 ? Blocks.BEETROOTS : f.in.salt % 9 == 1 ? Blocks.CARROTS : Blocks.WHEAT);
        return of.getStateForAge(Math.max(1, of.getMaxAge() - (int) (3 * noise.hash(px, pz, 774))));
    }

    @Override double trees(int px, int pz) {
        double cx = px + 0.5, cz = pz + 0.5;
        if (Math.hypot(cx - x, cz - z) > wide) return 1;
        Plan plan = laid();
        double share = 1;
        Near lane = lane(plan, cx, cz);
        if (lane != null) share = Math.clamp((lane.off - lane.piece.half - 2.5) / 5, 0, 1);
        for (Ruin o : plan.places) if (Math.hypot(o.x - px, o.z - pz) < o.wide + 20) share = Math.min(share, o.trees(px, pz));
        Field f = share > 0 ? field(plan, cx, cz) : null;
        if (f != null) share = Math.min(share, f.edge < 5 && !f.shared ? 0.8 : f.in.wild);
        return share;
    }

    @Override boolean covers(int px, int pz) {
        if (Math.hypot(px - x, pz - z) > wide) return false;
        Plan plan = laid();
        for (Ruin o : plan.places) if (o.covers(px, pz)) return true;
        Near lane = lane(plan, px + 0.5, pz + 0.5);
        return lane != null && lane.off < lane.piece.half;
    }

    @Override boolean claims(int px, int pz) { return false; }

    /** Only what stands here keeps others off, not the open land. */
    @Override boolean within(int px, int pz, int margin) {
        if (Math.hypot(px - x, pz - z) > wide + margin) return false;
        Plan plan = laid();
        for (Ruin o : plan.places) if (o.within(px, pz, margin)) return true;
        if (lane(plan, px, pz) != null) return true;
        return plan.furlongs.containsKey(key(px, pz, FURLONG));
    }

    @Override int summit() { return base + 200; }
    @Override int summit(int x0, int z0, int x1, int z1) {
        Plan plan = laid();
        int top = Built.NOTHING;
        for (Ruin o : plan.places) if (o.x + o.wide >= x0 && o.x - o.wide <= x1 && o.z + o.wide >= z0 && o.z - o.wide <= z1) top = Math.max(top, o.summit());
        for (int i = Math.floorDiv(x0, PATCH); i <= Math.floorDiv(x1, PATCH); i++) for (int j = Math.floorDiv(z0, PATCH); j <= Math.floorDiv(z1, PATCH); j++) {
            if (!plan.busy.contains((long) i << 32 | j & 0xFFFFFFFFL)) continue;
            for (int k = 0; k < 9; k++) top = Math.max(top, (int) land.applyAsDouble((i + (k % 3) / 2.0) * PATCH, (j + (k / 3) / 2.0) * PATCH) + 24);
        }
        return top;
    }

    @Override String plan() {
        Plan plan = laid();
        Map<String, Integer> uses = new java.util.TreeMap<>(), kinds = new java.util.TreeMap<>();
        for (Furlong f : plan.furlongs.values()) uses.merge(f.use.name().toLowerCase() + (f.steep >= 0.13 ? " terraced" : ""), 1, Integer::sum);
        for (Ruin o : plan.places) kinds.merge(o instanceof Homestead h ? h.trade.name().toLowerCase() : "bridge", 1, Integer::sum);
        return "country lanes " + (int) plan.length + " blocks, places " + kinds + ", furlongs " + uses + (hedges ? ", hedged" : ", walled") + ": " + plan.places.stream().map(Ruin::plan).toList();
    }

    List<Ruin> places() { return laid().places; }
    @Override protected boolean black(int px, int y, int pz) { return gloom > 0.7 && noise.even(px, pz, 15, 775) > 1.6 - 0.85 * gloom; }
    @Override protected Masonry build() { throw new UnsupportedOperationException("built in patches"); }

    // What stands on it --------------------------------------------------------------------------------

    /** The masonry that may reach into a square of the land. */
    private List<Masonry> about(int x0, int z0, int x1, int z1) {
        if (x1 < x - wide || x0 > x + wide || z1 < z - wide || z0 > z + wide) return List.of();
        Plan plan = laid();
        List<Masonry> found = new ArrayList<>(2);
        for (Ruin o : plan.places) if (o.x + o.wide >= x0 && o.x - o.wide <= x1 && o.z + o.wide >= z0 && o.z - o.wide <= z1) found.add(o.blocks());
        for (int i = Math.floorDiv(x0, PATCH); i <= Math.floorDiv(x1, PATCH); i++) for (int j = Math.floorDiv(z0, PATCH); j <= Math.floorDiv(z1, PATCH); j++) {
            long at = (long) i << 32 | j & 0xFFFFFFFFL;
            if (!plan.busy.contains(at)) continue;
            int pi = i, pj = j;
            Masonry patch = patches.get(at);
            found.add(patch != null ? patch : patches.computeIfAbsent(at, k -> patch(plan, pi, pj)));
        }
        return found;
    }

    List<Masonry> masonry(int x0, int z0, int x1, int z1) { return about(x0, z0, x1, z1); }

    @Override int roof(int px, int pz) {
        int top = Built.NOTHING;
        for (Masonry m : about(px, pz, px, pz)) top = Math.max(top, m.roof(px, pz));
        return top;
    }
    @Override void place(LevelChunkSection section, int cx, int cy, int cz, List<CompoundTag> blockEntities) {
        for (Masonry m : about(cx << 4, cz << 4, (cx << 4) + 15, (cz << 4) + 15)) m.place(section, cx, cy, cz, blockEntities);
    }
    @Override void beings(int cx, int cy, int cz, List<CompoundTag> entities) {
        if (lived) for (Masonry m : about(cx << 4, cz << 4, (cx << 4) + 15, (cz << 4) + 15)) m.beings(cx, cy, cz, entities);
    }
    @Override void far(int level, int x0, int y0, int z0, int height, Built.Voxels out) {
        // Hedges and houses show some way off; farther out the colour of the fields does it.
        if (level > 3) return;
        for (Masonry m : about(x0, z0, x0 + (16 << level) - 1, z0 + (16 << level) - 1)) m.far(level, x0, y0, z0, height, out);
    }

    private Masonry patch(Plan plan, int i, int j) {
        Masonry pile = new Masonry(base);
        int x0 = i * PATCH, z0 = j * PATCH;
        BlockState leaf = (decay.climbers() > 0.4 ? Blocks.AZALEA_LEAVES : Blocks.OAK_LEAVES).defaultBlockState().setValue(LeavesBlock.PERSISTENT, true);
        for (int px = x0; px < x0 + PATCH; px++) for (int pz = z0; pz < z0 + PATCH; pz++) {
            if (taken(px, pz) || taken(plan.places, px, pz)) continue;
            double cx = px + 0.5, cz = pz + 0.5;
            Near lane = lane(plan, cx, cz);
            if (lane != null && lane.off < lane.piece.half + 3) { verge(pile, lane, px, pz); continue; }
            Field f = field(plan, cx, cz);
            if (f == null || wet(cx, cz) || lane != null && lane.off < lane.piece.half + 5) continue;
            double line = f.shared ? f.edge : f.edge - 2.6;
            if (line >= 0 && line < 0.85) { boundary(pile, f, px, pz, leaf); continue; }
            BlockState crop = f.edge < 2.5 ? null : crop(f, px, pz);
            if (crop != null && soilHolds(f, cx, cz)) pile.put(px, dug(px, pz) + 1, pz, crop);
            else if (f.in.use == Use.MEADOW && f.edge > 8) hay(pile, f, px, pz);
            else if (lived && f.in.use == Use.PASTURE && f.edge > 12 && Math.floorMod(px, 21) == 9 && Math.floorMod(pz, 21) == 9) graze(pile, f, px, pz);
        }
        for (int a = i - 1; a <= i + 1; a++) for (int b = j - 1; b <= j + 1; b++)
            for (Tree t : plan.trees.getOrDefault((long) a << 32 | b & 0xFFFFFFFFL, List.of())) tree(pile, t, x0, z0, leaf);
        for (Mark m : plan.marks) if (m.x >= x0 - 4 && m.x < x0 + PATCH + 4 && m.z >= z0 - 4 && m.z < z0 + PATCH + 4) mark(pile, m, x0, z0);
        return pile.sorted();
    }

    private boolean soilHolds(Field f, double cx, double cz) {
        if (f.in.steep < 0.13) return true;
        double here = tilled(f, smooth(cx, cz));
        for (int k = 0; k < 4; k++) if (tilled(f, smooth(cx + (k - 1) % 2, cz + (k - 2) % 2)) < here) return false;
        return true;
    }

    /** Low walls that keep a lane from the fields, in the stretches where they still stand. */
    private void verge(Masonry pile, Near lane, int px, int pz) {
        double out = lane.off - lane.piece.half;
        if (lane.piece.bridge || out < 1.7 || out > 2.6 || noise.even(lane.along + 7 * lane.piece.lane, lane.piece.lane * 37 + (((px + pz) & 1) == 0 ? 0 : 0.01), 34, 776) < (lived ? 0.3 : 0.52)) return;
        int foot = dug(px, pz);
        double stands = lived ? 1 + noise.even(px, pz, 6, 777) : 2.3 * noise.even(px, pz, 6, 777);
        if (stands > 0.5) pile.put(px, foot + 1, pz, worn(px, foot, pz));
        if (stands > 1.45) pile.put(px, foot + 2, pz, noise.hash(px, pz, 778) < 0.5 ? slab(px, foot, pz) : worn(px, foot + 1, pz));
    }

    private void boundary(Masonry pile, Field f, int px, int pz, BlockState leaf) {
        // One side of a shared boundary draws it.
        if (f.shared && f.in.salt < f.next.salt) return;
        double kept = noise.even(px, pz, 22, 779), ragged = noise.even(px, pz, 4, 780);
        if (kept < (lived ? 0.1 : 0.3)) return;
        int foot = dug(px, pz);
        if (hedges && (f.in.salt & 3) != 0) {
            int high = 1 + (int) (2.4 * ragged * kept + 0.5);
            for (int k = 1; k <= high; k++) pile.put(px, foot + k, pz, leaf);
        } else {
            pile.put(px, foot + 1, pz, worn(px, foot, pz));
            if (ragged > 0.55) pile.put(px, foot + 2, pz, slab(px, foot, pz));
        }
    }

    /** Haycocks nobody came back for, one in each of some squares of the meadow. */
    private void hay(Masonry pile, Field f, int px, int pz) {
        int a = Math.floorDiv(px, 19), b = Math.floorDiv(pz, 19);
        if (noise.hash(a, b, 781) > 0.3) return;
        double mx = a * 19 + 5 + 9 * noise.hash(a, b, 782), mz = b * 19 + 5 + 9 * noise.hash(a, b, 783), d = Math.hypot(px + 0.5 - mx, pz + 0.5 - mz), high = 3.4 - 1.5 * d + 0.8 * noise.at(px, pz, 2, 784);
        int foot = dug(px, pz);
        for (int k = 1; k <= high; k++) pile.put(px, foot + k, pz, HAY);
    }

    /** A few of the village's animals, one kind to a pasture. */
    private void graze(Masonry pile, Field f, int px, int pz) {
        RandomSource r = RandomSource.create(seed ^ px * 341873128712L ^ pz * 132897987541L);
        for (int n = r.nextInt(3); n > 0; n--) { int bx = px + r.nextInt(5) - 2, bz = pz + r.nextInt(5) - 2; pile.live(bx, dug(bx, bz) + 1, bz, being(f.in.salt % 3 == 0 ? "cow" : "sheep", r)); }
    }

    private void tree(Masonry pile, Tree t, int x0, int z0, BlockState leaf) {
        int foot = dug(t.x, t.z), n = (int) Math.ceil(t.crown);
        BlockState bark = Blocks.OAK_LOG.defaultBlockState();
        for (int i = -n; i <= n; i++) for (int j = -n; j <= n; j++) {
            int px = t.x + i, pz = t.z + j;
            if (px < x0 || pz < z0 || px >= x0 + PATCH || pz >= z0 + PATCH) continue;
            for (int k = i == 0 && j == 0 ? 0 : t.high - 1; k <= t.high + n; k++) {
                boolean trunk = i == 0 && j == 0 && k <= t.high, bough = t.bare && k == t.high - 1 + Math.abs(i) / 2 + Math.abs(j) / 2 && (i == 0 || j == 0) && Math.abs(i) + Math.abs(j) == 1 && noise.hash(px, pz, 785) < 0.6;
                boolean green = !t.bare && Math.hypot(Math.hypot(i, j), 1.25 * (k - t.high - 0.6)) < t.crown + 0.5 * noise.at(px + k, pz, 2, 786);
                if (trunk || bough) pile.put(px, foot + k + 1, pz, bough ? bark.setValue(net.minecraft.world.level.block.RotatedPillarBlock.AXIS, i != 0 ? net.minecraft.core.Direction.Axis.X : net.minecraft.core.Direction.Axis.Z) : bark);
                else if (green && k >= t.high - 1) pile.put(px, foot + k + 1, pz, leaf);
            }
        }
    }

    /** A waystone; or, where lanes part, a small round shrine with a bowl in its niche and gold where the ember was. */
    private void mark(Masonry pile, Mark m, int x0, int z0) {
        int foot = dug(m.x, m.z);
        for (int i = -3; i <= 3; i++) for (int j = -3; j <= 3; j++) {
            int px = m.x + i, pz = m.z + j;
            if (px < x0 || pz < z0 || px >= x0 + PATCH || pz >= z0 + PATCH) continue;
            double d = Math.hypot(i, j), ahead = i * Math.cos(m.toward) + j * Math.sin(m.toward), aside = Math.abs(-i * Math.sin(m.toward) + j * Math.cos(m.toward));
            if (!m.shrine) {
                if (i == 0 && j == 0) { pile.put(px, foot + 1, pz, stone.wall()[0]); pile.put(px, foot + 2, pz, stone.carved()); if (noise.hash(px, pz, 787) < 0.6) pile.put(px, foot + 3, pz, slab(px, foot + 3, pz)); }
                continue;
            }
            for (int k = -2; k <= 7; k++) {
                BlockState state = d < 2.9 - Math.max(0, k - 4) * 0.8 ? k == 1 || k == 5 ? trim(px, foot + k, pz) : wall(px, foot + k, pz, 11) : null;
                if (k > 1 && k < 5 && ahead > -0.6 && aside < 0.9) state = k == 2 && d < 0.8 ? Blocks.CAULDRON.defaultBlockState() : AIR;
                if (k == 1 && d < 0.8) state = EMBER;
                if (state != null && (k <= 4 || noise.even(px, pz, 3, 788) > 0.25)) pile.put(px, foot + k, pz, state);
            }
        }
    }
    private static final BlockState AIR = Masonry.AIR;

    // Laying it out --------------------------------------------------------------------------------------

    /** Draws up the plan, once. */
    private final class Surveyor {
        final RandomSource r = RandomSource.create(seed ^ 0x434F554E545259L);
        final int side = 2 * (wide / STEP) + 1;
        final double[] height = new double[side * side];
        /** Where a lane would go through somebody's walls. */
        final java.util.BitSet built = new java.util.BitSet();
        /** Which lane goes through a cell, from 1. */
        final int[] trodden = new int[side * side];
        final List<Ruin> places = new ArrayList<>();
        private final Set<String> mouths = new HashSet<>();
        /** Gates lanes may start from without a lane having reached them, by cell. */
        final Map<Integer, int[]> gates = new HashMap<>();
        final List<double[][]> ways = new ArrayList<>();
        final List<Piece> pieces = new ArrayList<>();
        final List<Mark> marks = new ArrayList<>();
        final WalledVillage village = (WalledVillage) domain.stream().filter(o -> o instanceof WalledVillage).findFirst().orElse(null);
        double length;

        int cell(double px, double pz) { return ((int) Math.floor((pz - z) / STEP) + side / 2) * side + (int) Math.floor((px - x) / STEP) + side / 2; }
        double cx(int cell) { return x + (cell % side - side / 2 + 0.5) * STEP; }
        double cz(int cell) { return z + (cell / side - side / 2 + 0.5) * STEP; }

        Plan survey() {
            java.util.stream.IntStream.range(0, side * side).parallel().forEach(c -> {
                height[c] = smooth(cx(c), cz(c));
                for (int k = 0; k < 5; k++) if (wet(cx(c) + (k - 1) % 2 * STEP / 3.0, cz(c) + (k - 2) % 2 * STEP / 3.0)) height[c] = WET;
            });
            for (int c = 0; c < side * side; c++) if (taken((int) cx(c), (int) cz(c))) built.set(c);
            // From the castle's gate down to the village, then out to whatever else there is.
            Ruin castle = domain.get(0);
            int[] gate = mouth(castle, castle.approach());
            if (village == castle) {
                way(gate, null, 0);
                way(mouth(village, village.beyond()), null, 0);
            } else if (village != null) {
                int[] near = mouth(village, village.approach()), far = mouth(village, village.beyond());
                way(gate, near, 2.8);
                way(far, null, 0);
            } else way(gate, null, 0);
            for (Ruin o : domain) if (o != castle && o != village) way(mouth(o, o.approach()), gate, 2.2);
            if (village != null) before(village);
            farms();
            // The far gate opens on something, if only a path round to the other.
            if (village != null) { int[] far = mouth(village, village.beyond()); if (trodden[cell(far[0], far[1])] < 0) way(far, null, 1.7); }
            index();
            return new Plan(List.copyOf(places), lanes, furlongs(), trees, List.copyOf(marks), busy, length);
        }

        /** Straight out from a gate to where the ground is nobody's. */
        int[] mouth(Ruin of, int[] gate) {
            double a = Math.atan2(gate[1] - of.z, gate[0] - of.x);
            for (int d = 0; d < 120; d += 2) { int px = (int) (gate[0] + d * Math.cos(a)), pz = (int) (gate[1] + d * Math.sin(a)); if (!taken(px, pz)) { if (d > 0 && mouths.add(gate[0] + " " + gate[1])) stub(gate, new int[]{px, pz}); return new int[]{px, pz}; } }
            return gate;
        }

        /** The last of a lane, over ground that belongs to a gate. */
        void stub(int[] gate, int[] out) {
            pieces.add(new Piece(gate[0] + 0.5, gate[1] + 0.5, standing(gate[0], gate[1]), out[0] + 0.5, out[1] + 0.5, smooth(out[0], out[1]), 2.2, 0, 0, false));
        }

        /** Finds the way of least toil from a place to another, or to the nearest lane there is, and treads it. */
        boolean way(int[] from, int[] to, double half) {
            int start = cell(from[0], from[1]);
            if (half == 0) { if (trodden[start] == 0) { trodden[start] = -1; gates.put(start, from); } return true; }
            // A cart does not like to turn, so where it came from counts: lanes climb in long legs, not in a saw's teeth.
            int turns = STEPS.length, end = -1;
            int[] back = new int[side * side * turns];
            double[] cost = new double[side * side * turns];
            Arrays.fill(cost, 1e18);
            PriorityQueue<double[]> open = new PriorityQueue<>((a, b) -> Double.compare(a[0], b[0]));
            for (int k = 0; k < turns; k++) { cost[start * turns + k] = 0; back[start * turns + k] = -1; }
            open.add(new double[]{0, start * turns, 0});
            int goal = to == null ? -1 : cell(to[0], to[1]);
            while (!open.isEmpty()) {
                double[] first = open.poll();
                int state = (int) first[1], at = state / turns, came = state % turns;
                if (first[2] > cost[state]) continue;
                if (at != start && (at == goal || trodden[at] != 0)) { end = state; break; }
                if (first[2] > 40000) return false;
                for (int k = 0; k < turns; k++) {
                    // Steps of a knight as well, so that lanes are not held to eight directions.
                    int i = at % side + STEPS[k][0], j = at / side + STEPS[k][1];
                    if (i < 1 || j < 1 || i >= side - 1 || j >= side - 1) continue;
                    int next = j * side + i;
                    double far = STEP * Math.hypot(STEPS[k][0], STEPS[k][1]), toll;
                    if (height[next] == WET || height[at] == WET) toll = far * 7;
                    else { double grade = Math.abs(height[next] - height[at]) / far; toll = far * (1 + 34 * grade * grade + (grade > 0.5 ? 30 : 0)); }
                    toll *= 0.8 + 0.5 * noise.even(i, j, 6, 789);
                    double ox = cx(next), oz = cz(next);
                    boolean ends = Math.hypot(ox - from[0], oz - from[1]) < 20 || to != null && Math.hypot(ox - to[0], oz - to[1]) < 20;
                    if (!ends && (built.get(next) || taken(places, (int) ox, (int) oz))) continue;
                    if (at != start) { double turn = Math.abs(Math.atan2(STEPS[k][0] * STEPS[came][1] - STEPS[k][1] * STEPS[came][0], STEPS[k][0] * STEPS[came][0] + STEPS[k][1] * STEPS[came][1])); toll += 26 * turn * turn; }
                    int then = next * turns + k;
                    if (cost[state] + toll < cost[then]) {
                        cost[then] = cost[state] + toll; back[then] = state;
                        open.add(new double[]{cost[then] + (to == null ? 0 : 0.8 * Math.hypot(ox - to[0], oz - to[1])), then, cost[then]});
                    }
                }
            }
            if (end < 0) return false;
            List<Integer> cells = new ArrayList<>();
            for (int c = end; c >= 0; c = back[c]) cells.add(c / turns);
            end = cells.get(0);
            List<double[]> knots = new ArrayList<>();
            int number = ways.size() + 1, wet = 0;
            for (int c : cells) {
                knots.add(new double[]{cx(c), cz(c)});
                wet = height[c] == WET ? wet + 1 : 0;
                // Nobody bridged a lake.
                if (wet > 6) return false;
            }
            boolean joined = end != goal;
            if (joined && trodden[end] > 0) {
                double[] on = nearest(trodden[end] - 1, cx(end), cz(end));
                knots.set(0, on);
                if (knots.size() > 4) marks.add(new Mark((int) on[0], (int) on[1], r.nextDouble() * 6.28, r.nextInt(5) < 2 && !lived));
            } else if (joined) { int[] at = gates.get(end); knots.set(0, new double[]{at[0] + 0.5, at[1] + 0.5}); }
            else if (to != null) knots.set(0, new double[]{to[0] + 0.5, to[1] + 0.5});
            knots.set(knots.size() - 1, new double[]{from[0] + 0.5, from[1] + 0.5});
            for (int c : cells) if (trodden[c] <= 0) trodden[c] = number;
            tread(knots, half);
            return true;
        }

        double[] nearest(int way, double px, double pz) {
            double[] best = null;
            for (double[] p : ways.get(way)) if (best == null || Math.hypot(p[0] - px, p[1] - pz) < Math.hypot(best[0] - px, best[1] - pz)) best = p;
            return new double[]{best[0], best[1]};
        }

        /** Rounds a way's corners, gives it heights no cart would balk at, and puts bridges where the ground is too low or wet. */
        void tread(List<double[]> knots, double half) {
            for (int n = 0; n < 3; n++) {
                List<double[]> cut = new ArrayList<>();
                cut.add(knots.get(0));
                for (int i = 0; i + 1 < knots.size(); i++) {
                    double[] a = knots.get(i), b = knots.get(i + 1);
                    if (i > 0) cut.add(new double[]{0.75 * a[0] + 0.25 * b[0], 0.75 * a[1] + 0.25 * b[1]});
                    if (i + 2 < knots.size()) cut.add(new double[]{0.25 * a[0] + 0.75 * b[0], 0.25 * a[1] + 0.75 * b[1]});
                }
                cut.add(knots.get(knots.size() - 1));
                knots = cut;
            }
            // Even steps along it.
            List<double[]> even = new ArrayList<>();
            double left = 0;
            for (int i = 0; i + 1 < knots.size(); i++) {
                double[] a = knots.get(i), b = knots.get(i + 1);
                double far = Math.hypot(b[0] - a[0], b[1] - a[1]);
                for (; left < far; left += 4) even.add(new double[]{a[0] + (b[0] - a[0]) * left / far, a[1] + (b[1] - a[1]) * left / far, 0});
                left -= far;
            }
            double[] last = knots.get(knots.size() - 1);
            even.add(new double[]{last[0], last[1], 0});
            int n = even.size();
            double[] lie = new double[n];
            boolean[] wet = new boolean[n];
            for (int i = 0; i < n; i++) {
                double[] p = even.get(i);
                lie[i] = standing(p[0], p[1]);
                wet[i] = lie[i] == WET || wet(p[0], p[1]);
            }
            // Over water a lane keeps the height of the higher bank, and a little more.
            for (int i = 0; i < n; i++) if (wet[i]) {
                int a = i, b = i;
                while (a > 0 && wet[a]) a--;
                while (b < n - 1 && wet[b]) b++;
                double at = Math.max(wet[a] ? -1e9 : lie[a], wet[b] ? -1e9 : lie[b]);
                if (at < -1e8) return;
                for (int k = a; k <= b; k++) if (wet[k]) lie[k] = at + 1;
            }
            double[] level = lie.clone();
            for (int pass = 0; pass < 14; pass++) { double[] next = level.clone(); for (int i = 1; i < n - 1; i++) next[i] = (level[i - 1] + 2 * level[i] + level[i + 1]) / 4; level = next; }
            int number = ways.size();
            ways.add(even.stream().map(p -> new double[]{p[0], p[1]}).toArray(double[][]::new));
            double along = 0;
            for (int i = 0; i + 1 < n; ) {
                int j = i;
                boolean bridge = wet[i] || wet[i + 1] || lie[i] < level[i] - 3.5;
                if (bridge) {
                    while (j + 1 < n && (wet[j] || wet[Math.min(n - 1, j + 1)] || lie[j] < level[j] - 3.5)) j++;
                    j = Math.min(n - 1, j + 1);
                    int a = Math.max(0, i - 1);
                    double[] p = even.get(a), q = even.get(j);
                    places.add(new Bridge(p[0], p[1], Math.round(level[a]), q[0], q[1], Math.round(level[j]), seed + 7000 + places.size(), gloom, lived, noise, decay, land).like(domain.get(0)));
                } else j = i + 1;
                for (int k = i; k < j; k++) {
                    double[] p = even.get(k), q = even.get(k + 1);
                    double far = Math.hypot(q[0] - p[0], q[1] - p[1]);
                    // A highway of the old world, or a town, has the ground first.
                    if (free.at((int) p[0], (int) p[1], 6)) pieces.add(new Piece(p[0], p[1], level[k], q[0], q[1], level[k + 1], half, number, along, bridge));
                    along += far;
                }
                i = j;
            }
            for (double at = 90 + 60 * r.nextDouble(); at < along - 60; at += 140 + 120 * r.nextDouble()) {
                int k = Math.min(n - 2, (int) (at / 4));
                double[] p = even.get(k), q = even.get(k + 1);
                double a = Math.atan2(q[1] - p[1], q[0] - p[0]);
                marks.add(new Mark((int) Math.floor(p[0] - (half + 1.4) * Math.sin(a)), (int) Math.floor(p[1] + (half + 1.4) * Math.cos(a)), a - Math.PI / 2, false));
            }
            length += along;
        }

        /** The ground's height where it is natural, or as whoever has built there left it. */
        double standing(double px, double pz) {
            int bx = (int) Math.floor(px), bz = (int) Math.floor(pz);
            for (Ruin o : domain) if (o.claims(bx, bz)) return o.dug(bx, bz);
            for (Ruin o : places) if (o.claims(bx, bz)) return o.dug(bx, bz);
            return smooth(px, pz);
        }

        /** Whether a homestead fits: dry, easy ground that nothing else has. */
        boolean fits(double px, double pz, double uneven) {
            double low = 1e9, high = -1e9;
            for (int k = 0; k < 13; k++) {
                double a = k * Math.PI / 4, d = k == 12 ? 0 : k < 8 ? 26 : 13, qx = px + d * Math.cos(a), qz = pz + d * Math.sin(a), lie = smooth(qx, qz);
                if (lie == WET || wet(qx, qz) || taken((int) qx, (int) qz)) return false;
                low = Math.min(low, lie); high = Math.max(high, lie);
            }
            if (high - low > uneven || Math.hypot(px - x, pz - z) > wide - 60) return false;
            for (Ruin o : places) if (Math.hypot(o.x - px, o.z - pz) < (o instanceof Bridge ? o.wide + 26 : 52)) return false;
            return free.at((int) px, (int) pz, Homestead.WIDE);
        }

        /** Blocks from a place to the nearest lane but the one it stands by. */
        double clear(double px, double pz) {
            double best = 1e9;
            for (double[][] way : ways) for (double[] p : way) best = Math.min(best, Math.hypot(p[0] - px, p[1] - pz));
            return best;
        }

        void settle(double px, double pz, double toward, Trade trade) { places.add(new Homestead((int) px, (int) pz, toward, trade, seed + 9000 + places.size(), gloom, lived, noise, decay, land).like(domain.get(0))); }

        /** The trades that want room stand along the lanes before the gates, closer together the nearer they are. */
        void before(WalledVillage village) {
            List<Trade> trades = new ArrayList<>(List.of(Trade.POTTER, Trade.TANNER, Trade.WOODCUTTER, Trade.SHEPHERD, Trade.BEEKEEPER, Trade.HOME, Trade.HOME, Trade.MASON, Trade.HOME));
            java.util.Collections.shuffle(trades, new java.util.Random(r.nextLong()));
            int most = draw("cottages");
            // A lane out of the far gate, so that there is something to stand along.
            int[] far = mouth(village, village.beyond());
            double away = Math.atan2(far[1] - village.z, far[0] - village.x);
            for (int tries = 0; tries < 12; tries++) {
                double a = away + (r.nextDouble() - 0.5) * 1.6, d = 230 + 120 * r.nextDouble();
                double px = village.x + d * Math.cos(a), pz = village.z + d * Math.sin(a);
                if (!fits(px, pz, 8)) continue;
                int count = places.size();
                settle(px, pz, Math.atan2(village.z - pz, village.x - px), Trade.FARM);
                if (way(places.get(count).approach(), far, 2.2)) break;
                while (places.size() > count) places.remove(places.size() - 1);
            }
            int set = 0;
            for (int tries = 0; tries < 400 && set < most; tries++) {
                double[][] way = ways.get(r.nextInt(ways.size()));
                int k = 1 + r.nextInt(Math.max(1, way.length - 2));
                if (k + 1 >= way.length) continue;
                double along = Math.atan2(way[k + 1][1] - way[k][1], way[k + 1][0] - way[k][0]), side = r.nextBoolean() ? 1 : -1, off = 17 + 5 * r.nextDouble();
                double px = way[k][0] - side * off * Math.sin(along), pz = way[k][1] + side * off * Math.cos(along), d = Math.hypot(px - village.x, pz - village.z);
                if (d > 130 + tries * 0.9 || clear(px, pz) < off - 4 || !fits(px, pz, 8)) continue;
                settle(px, pz, along - side * Math.PI / 2, trades.get(set++ % trades.size()));
            }
        }

        /** Farms out among the fields, each with a lane of its own to the rest, and a mill where the wind is. */
        void farms() {
            Ruin heart = village != null ? village : domain.get(0);
            int most = draw("farms");
            for (int n = 0, set = 0; n < 260 && set < most; n++) {
                double a = r.nextDouble() * 2 * Math.PI, d = 190 + (village != null ? 300 : 260) * Math.sqrt(r.nextDouble()), px = heart.x + d * Math.cos(a), pz = heart.z + d * Math.sin(a);
                boolean mill = set == 0;
                if (mill) {
                    // Uphill, a little way at a time.
                    for (int step = 0; step < 8; step++) for (int k = 0; k < 8; k++) {
                        double qx = px + 16 * Math.cos(k * Math.PI / 4), qz = pz + 16 * Math.sin(k * Math.PI / 4), lie = smooth(qx, qz);
                        if (lie != WET && lie > smooth(px, pz)) { px = qx; pz = qz; }
                    }
                }
                double x0 = px, z0 = pz;
                if (!fits(px, pz, mill ? 9 : 7) || clear(px, pz) < 45 || !mill && places.stream().anyMatch(o -> o instanceof Homestead && Math.hypot(o.x - x0, o.z - z0) < 120)) continue;
                double toward = Math.atan2(heart.z - pz, heart.x - px) + 0.8 * (r.nextDouble() - 0.5);
                int count = places.size();
                settle(px, pz, toward, mill ? Trade.MILLER : r.nextInt(4) == 0 ? Trade.SHEPHERD : Trade.FARM);
                if (way(places.get(count).approach(), null, 1.7)) set++;
                else while (places.size() > count) places.remove(places.size() - 1);
            }
        }

        int draw(String of) { var range = data.getAsJsonArray(of); int low = range.get(0).getAsInt(), high = range.get(1).getAsInt(); return low + r.nextInt(high - low + 1); }

        // Fields ---------------------------------------------------------------------------------------

        final Map<Long, Piece[]> lanes = new HashMap<>();
        final Map<Long, List<Tree>> trees = new HashMap<>();
        final Set<Long> busy = new HashSet<>();

        void index() {
            Map<Long, List<Piece>> cells = new HashMap<>();
            for (Piece p : pieces) {
                for (int i = Math.floorDiv((int) Math.min(p.ax, p.bx) - 15, INDEX); i <= Math.floorDiv((int) Math.max(p.ax, p.bx) + 15, INDEX); i++)
                    for (int j = Math.floorDiv((int) Math.min(p.az, p.bz) - 15, INDEX); j <= Math.floorDiv((int) Math.max(p.az, p.bz) + 15, INDEX); j++) cells.computeIfAbsent((long) i << 32 | j & 0xFFFFFFFFL, k -> new ArrayList<>()).add(p);
                touch(p.ax - 8, p.az - 8, p.ax + 8, p.az + 8);
            }
            cells.forEach((k, v) -> lanes.put(k, v.toArray(Piece[]::new)));
        }

        void touch(double x0, double z0, double x1, double z1) {
            for (int i = Math.floorDiv((int) Math.floor(x0), PATCH); i <= Math.floorDiv((int) Math.floor(x1), PATCH); i++) for (int j = Math.floorDiv((int) Math.floor(z0), PATCH); j <= Math.floorDiv((int) Math.floor(z1), PATCH); j++) busy.add((long) i << 32 | j & 0xFFFFFFFFL);
        }

        Map<Long, Furlong> furlongs() {
            Map<Long, Furlong> made = new HashMap<>();
            int n = wide / FURLONG + 1, ci = Math.floorDiv(x, FURLONG), cj = Math.floorDiv(z, FURLONG);
            List<Ruin> farms = places.stream().filter(o -> o instanceof Homestead h && (h.trade == Trade.FARM || h.trade == Trade.MILLER)).toList();
            for (int i = ci - n; i <= ci + n; i++) for (int j = cj - n; j <= cj + n; j++) {
                double fx = middle(i, j, 0), fz = middle(i, j, 1);
                if (Math.hypot(fx - x, fz - z) > wide - FURLONG) continue;
                double tended = village != null ? 1.25 - Math.hypot(fx - village.x, fz - village.z) / TILLED : 0;
                for (Ruin o : farms) tended = Math.max(tended, 1.2 - Math.hypot(fx - o.x, fz - o.z) / ABOUT);
                if (tended < 0.12 + 0.5 * noise.hash(i, j, 790)) continue;
                double here = smooth(fx, fz), low = here, high = here, ex = 0, ez = 0;
                boolean dry = here != WET;
                for (int k = 0; k < 16 && dry; k++) {
                    double a = k * Math.PI / 4, d = k < 8 ? 24 : 46, lie = smooth(fx + d * Math.cos(a), fz + d * Math.sin(a));
                    dry = lie != WET;
                    if (k < 8) { low = Math.min(low, lie); high = Math.max(high, lie); ex += (lie - here) * Math.cos(a); ez += (lie - here) * Math.sin(a); }
                }
                double steep = (high - low) / 48;
                if (!dry || steep > 0.38 || !free.at((int) fx, (int) fz, FURLONG * 2 / 3)) continue;
                // Ploughed along the slope; on the flat, any way that suited.
                double way = steep > 0.05 ? Math.atan2(ez, ex) + Math.PI / 2 : noise.hash(i, j, 791) * Math.PI, pick = noise.hash(i, j, 792);
                Use use = steep > 0.24 ? pick < 0.4 ? Use.ORCHARD : Use.PASTURE : pick < 0.28 ? lived ? Use.CROP : Use.STRIPS : pick < 0.52 ? Use.CROP : pick < 0.7 ? Use.MEADOW : pick < 0.84 ? Use.ORCHARD : Use.PASTURE;
                Furlong f = new Furlong(fx, fz, way, use, steep, noise.hash(i, j, 793) < 0.25 && !lived ? 0.25 + 0.3 * noise.hash(i, j, 794) : 0.04, (int) (noise.hash(i, j, 795) * 1e6));
                made.put((long) i << 32 | j & 0xFFFFFFFFL, f);
                touch(fx - FURLONG, fz - FURLONG, fx + FURLONG, fz + FURLONG);
            }
            Plan so = new Plan(places, lanes, made, trees, marks, busy, length);
            made.values().stream().filter(f -> f.use == Use.ORCHARD).forEach(f -> orchard(so, f));
            return made;
        }

        /** Rows of fruit trees, with gaps, dead ones, and some that have grown on. */
        void orchard(Plan so, Furlong f) {
            for (int a = -5; a <= 5; a++) for (int b = -5; b <= 5; b++) {
                double u = a * 9 + 1.4 * (r.nextDouble() - 0.5), w = b * 9 + 1.4 * (r.nextDouble() - 0.5);
                int tx = (int) Math.floor(f.x + u * Math.cos(f.way) - w * Math.sin(f.way)), tz = (int) Math.floor(f.z + u * Math.sin(f.way) + w * Math.cos(f.way));
                double fate = r.nextDouble(), crown = 2 + 1.1 * r.nextDouble();
                int high = 2 + r.nextInt(2) + (r.nextInt(6) == 0 ? 2 : 0);
                if (fate < 0.3 + 0.15 * gloom || taken(tx, tz) || taken(places, tx, tz)) continue;
                Field in = field(so, tx + 0.5, tz + 0.5);
                Near lane = lane(so, tx + 0.5, tz + 0.5);
                if (in == null || in.in != f || in.edge < 6 || lane != null && lane.off < lane.piece.half + 6 || smooth(tx, tz) == WET) continue;
                trees.computeIfAbsent(key(tx, tz, PATCH), k -> new ArrayList<>()).add(new Tree(tx, tz, high, crown, !lived && fate < 0.42 + 0.5 * gloom));
            }
        }
    }

    private static final int[][] STEPS = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}, {1, 1}, {1, -1}, {-1, 1}, {-1, -1}, {2, 1}, {2, -1}, {-2, 1}, {-2, -1}, {1, 2}, {1, -2}, {-1, 2}, {-1, -2}};
}
