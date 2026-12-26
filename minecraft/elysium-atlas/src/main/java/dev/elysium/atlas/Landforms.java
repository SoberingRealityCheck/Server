package dev.elysium.atlas;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.Heightmap;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.zip.GZIPInputStream;

/**
 * Player-sized landforms on top of the atlas, made at run time from the world seed. The atlas keeps the big shapes;
 * here the ground is raised, only ever away from water:
 *
 *   H = max(atlas + W(a) * m * taper, atlas + bluff)
 *
 *   a      real relief of the atlas in a 250-block window, so flat country barely changes and mountains little
 *   W(a)   boost * a^2 / (a^2 + aHalf^2) * exp(-a / aFade): the height the middle-sized hills get, in blocks
 *   m      the region's own real height above its nearest stream (an "exemplar"), enlarged four times and shuffled
 *   taper  0 within "floor" blocks of a channel, so rivers keep their beds and baked water levels, 1 30 blocks on
 *   bluff  walls on the outside of river bends, in regions that list a bluff height
 *
 * Nothing is raised near cities, built sites or lake shores, or inside the "keep_clear" discs of the settings.
 * Settings are per ecoregion (elysium_atlas/landforms.json); a region without an entry is untouched.
 */
final class Landforms {
    private record Exemplar(short[] v, int w, int h, double mpp, double mean) {}
    private record Region(Exemplar exemplar, double hills, double floor, double riverWidth, BlockState[] rock, double rockFall, double boost,
                          Wall wall, Beds beds, Form[] forms, Form carve, Blades blades, Incise incise, Tableland.Settings tableland, double[] box, List<Region> overrides) {}
    /** A wall along the water: on outer bends (and some banks), or ("valley") both sides of any run the gate opens. */
    private record Wall(boolean valley, double lo, double hi, double share, double len, double tiersLo, double tiersHi,
                        double ledgeLo, double ledgeHi, double talus, double floor, boolean mesa, double[] relief) {}
    /** Cliffs and benches at fixed altitudes: rock beds of "height", of which "cliffShare" is sheer. */
    private record Beds(double lo, double hi, double shareLo, double shareHi, double dipLo, double dipHi, double wobble, double strength) {}
    /** Standalone rock on a jittered grid: mesas, buttes, domes, knobs. */
    private record Form(double cell, double chance, double radiusLo, double radiusHi, double heightLo, double heightHi,
                        double elongLo, double elongHi, double sidesLo, double sidesHi, int top, boolean sheerSide, double clear, double[] bearing, double below, int salt, double bare) {}
    /**
     * Cliffs and fins along the map's own ridges. "bearing" is the compass direction the ridges run; a column stands
     * proud of the ground "reach" blocks to either side across it by some blocks, and where that passes "wall_at" a
     * sheer wall rises, where it passes "fin_at" a serrated fin stands on the crest.
     */
    private record Blades(double[] bearing, double reach, double wallLo, double wallHi, double wallFrom, double wallTo,
                          double finLo, double finHi, double finFrom, double finTo, double share, double len) {}
    /** Dry branching canyons, cut where the exemplar's real channels run. "width" is in exemplar relief. */
    private record Incise(double depthLo, double depthHi, double width, double share, double len) {}
    /** Distance to water and the outer-bend score on a 4-block lattice over one tile. */
    private record Field(float[] edge, float[] riverEdge, float[] outer, float[] side, float[] creek) {}

    private static final int TILE = 256, STEP = 4, N = TILE / STEP + 1;
    private static final double REACH = 320, BEND_SIGMA = 90, BEND_REACH = 260, BLUFF_MIN_HALF = 4.5;
    /** Fall in blocks over 2 blocks of ground at which a slope shows rock. */
    private static final double STEEP = 3.5;
    /** Real metres per block of the enlarged relief (the atlas itself is 15). */
    private static final double EXEMPLAR_MPB = 3.75, PATCH = 1400;
    private static final double BOOST = 50, A_HALF = 6, A_FADE = 60, RAMP = 30, PEAK = 1.5;
    private static final double SITE_CLEAR = 120, BELOW_FADE = 40;
    /** Around a baked creek: ground stays at atlas height this far past its edge, then the landforms rise over CREEK_RAMP. */
    private static final double CREEK_FLAT = 3, CREEK_RAMP = 32, CREEK_REACH = 192;
    private static final int RELIEF_NODE = 64, RELIEF_STEP = 32, RELIEF_SAMPLES = 8;
    private static final double[] FAR = {REACH, REACH};

    private final Atlas atlas;
    private final Map<Integer, Region> byIndex = new HashMap<>();   // Regions index -> settings
    private final ConcurrentHashMap<Long, Field> fields = new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Long, Float> reliefs = new ConcurrentHashMap<>();
    private final java.util.concurrent.ConcurrentHashMap<Long, Mix> mixes = new java.util.concurrent.ConcurrentHashMap<>();
    private final List<double[]> listed = new ArrayList<>();         // "keep_clear" of the settings: {x, z, zero, full}
    private volatile double[][] discs;                                // those, plus cities and sites

    /** Whole mountains for regions with a "massif" block (Massifs). */
    private final Massifs massifs;
    private final Ranges ranges;

    final Tableland tableland;

    Landforms(Atlas atlas, Path dir) {
        this.atlas = atlas;
        tableland = new Tableland(atlas);
        massifs = new Massifs(atlas, (x, z) -> field(x, z)[1], (x, z) -> field(x, z)[0]);
        ranges = new Ranges(atlas, (x, z) -> field(x, z)[1]);
        if (atlas.regions == null || atlas.water == null) return;
        try {
            Path local = dir.resolve("landforms.json");
            JsonObject root;
            try (Reader r = Files.exists(local) ? Files.newBufferedReader(local)
                    : new InputStreamReader(Landforms.class.getResourceAsStream("/elysium_atlas/landforms.json"), StandardCharsets.UTF_8)) {
                JsonObject all = JsonParser.parseReader(r).getAsJsonObject();
                root = all.getAsJsonObject("ecoregions");
                if (all.has("keep_clear")) for (JsonElement e : all.getAsJsonArray("keep_clear")) {
                    JsonObject o = e.getAsJsonObject();
                    listed.add(new double[]{o.get("x").getAsDouble(), o.get("z").getAsDouble(), o.get("zero").getAsDouble(), o.get("full").getAsDouble()});
                }
            }
            Map<String, Exemplar> exemplars = new HashMap<>();
            for (int i = 1; i <= atlas.regions.names.size(); i++) {
                String unit = atlas.regions.name(i);
                if (unit == null || !unit.startsWith("eco:")) continue;
                JsonObject o = root.getAsJsonObject(unit.substring(4).split(":")[0]);
                if (o == null) continue;
                try {   // a mistake in one region's settings leaves only that region on the old ground
                    String name = o.get("exemplar").getAsString();
                    Exemplar ex = exemplars.get(name);
                    if (ex == null) exemplars.put(name, ex = load(name));
                    List<Region> overrides = new ArrayList<>();
                    if (o.has("overrides")) for (JsonElement e : o.getAsJsonArray("overrides")) {
                        JsonObject merged = o.deepCopy();
                        merged.remove("overrides");
                        for (Map.Entry<String, JsonElement> k : e.getAsJsonObject().entrySet()) {
                            if (k.getValue().isJsonNull()) merged.remove(k.getKey());
                            else merged.add(k.getKey(), k.getValue());
                        }
                        overrides.add(region(merged, ex, List.of()));
                    }
                    byIndex.put(i, region(o, ex, overrides));
                    massifs.add(i, o);
                    ranges.add(i, o);
                } catch (Exception e) {
                    Atlas.LOG.error("landforms: bad settings for {}; that region keeps the old ground", unit, e);
                }
            }
        } catch (Exception e) {
            Atlas.LOG.warn("cannot read landforms.json; landforms off", e);
            byIndex.clear();
        }
        if (!ranges.isEmpty() && atlas.creeks != null) atlas.creeks.raised = (x, z) -> ranges.clearsCreeks(x + 0.5, z + 0.5) ? 100 : massifRise(x, z);   // small creeks give way
        if (!byIndex.isEmpty()) Atlas.LOG.info("Landforms on for {} regions", byIndex.size());
    }

    private static Exemplar load(String name) throws IOException {
        try (InputStream in = new GZIPInputStream(Landforms.class.getResourceAsStream("/elysium_atlas/exemplar/" + name + ".bin.gz"))) {
            ByteBuffer b = ByteBuffer.wrap(new DataInputStream(in).readAllBytes()).order(ByteOrder.LITTLE_ENDIAN);
            if (b.getInt() != 0x58454C45 /* "ELEX" */) throw new IOException("bad exemplar " + name);
            int w = b.getShort() & 0xffff, h = b.getShort() & 0xffff;
            double mpp = b.getFloat();
            short[] v = new short[w * h];
            b.asShortBuffer().get(v);
            double mean = 0;
            for (short value : v) mean += value / 1000.0 / v.length;
            return new Exemplar(v, w, h, mpp, mean);
        }
    }

    /** The settings that rule a column: the region's, or the first of its "overrides" whose box holds it. */
    private Region ruling(double x, double z) {
        Region r = region(x, z);
        if (r != null) for (Region o : r.overrides) if (inside(o.box, x, z) > 0.5) return o;
        return r;
    }

    private Region region(double x, double z) {
        int r = atlas.regions.at((int) Math.floor(x), (int) Math.floor(z));
        return byIndex.get(r);
    }

    /** How much wider this region's rivers run than baked. */
    double riverWidth(int x, int z) {
        if (byIndex.isEmpty()) return 1;
        Mix mix = mix(x, z);
        if (mix.count == 0) return 1;
        double widen = 0;
        for (int i = 0; i < mix.count; i++) {
            Region r = mix.regions[i];
            for (Region o : r.overrides) if (inside(o.box, x, z) > 0.5) { r = o; break; }
            widen += (r.riverWidth - 1) * mix.share[i];
        }
        return 1 + widen * clearance(x, z);
    }

    /**
     * 0 where nothing may be raised, 1 in open country: city lenses (their real-scale core), built sites and the
     * listed discs. Built on first use, because the atlas reads its city lenses after making this.
     */
    private double clearance(double x, double z) {
        double[][] all = discs;
        if (all == null) discs = all = discs();
        double open = 1;
        for (double[] c : all) {
            double dx = x - c[0], dz = z - c[1];
            if (Math.abs(dx) >= c[3] || Math.abs(dz) >= c[3]) continue;
            open = Math.min(open, smooth((Math.sqrt(dx * dx + dz * dz) - c[2]) / (c[3] - c[2])));
        }
        return open;
    }

    /** 1 inside the region's lon/lat "box" [lon0, lon1, lat0, lat1], fading to 0 over 200 blocks; 1 without one. */
    private double inside(double[] box, double x, double z) {
        if (box == null) return 1;
        double[] a = atlas.toBlock(box[0], box[2]), b = atlas.toBlock(box[1], box[3]);
        double d = Math.min(Math.min(x - Math.min(a[0], b[0]), Math.max(a[0], b[0]) - x),
                Math.min(z - Math.min(a[1], b[1]), Math.max(a[1], b[1]) - z));
        return smooth(d / 200);
    }

    private double[][] discs() {
        List<double[]> all = new ArrayList<>(listed);
        for (CityPatch p : atlas.cityPatches()) {
            double[] at = atlas.toBlock(p.lon(), p.lat());
            double core = p.inner() / p.innerMpb();
            all.add(new double[]{at[0], at[1], core, core * 1.3});
        }
        // read directly: Sites.of places its sites from terrain columns, which would come back here
        try (Reader r = new InputStreamReader(Landforms.class.getResourceAsStream("/data/elysium_atlas/sites/sites.json"), StandardCharsets.UTF_8)) {
            for (JsonElement e : JsonParser.parseReader(r).getAsJsonObject().getAsJsonArray("sites")) {
                JsonObject o = e.getAsJsonObject();
                double[] at = atlas.toBlock(o.get("lon").getAsDouble(), o.get("lat").getAsDouble());
                all.add(new double[]{at[0], at[1], SITE_CLEAR, SITE_CLEAR + 100});
            }
        } catch (IOException e) {
            Atlas.LOG.warn("cannot read sites.json; sites not kept clear", e);
        }
        return all.toArray(new double[0][]);
    }

    private static Region region(JsonObject o, Exemplar ex, List<Region> overrides) {
        return new Region(ex, num(o, "hills", 1), num(o, "floor", 12), num(o, "river_width", 1), rock(o.getAsJsonArray("rock")),
                num(o, "rock_fall", STEEP), num(o, "boost", BOOST), wall(o), beds(object(o, "beds")), forms(o),
                form(object(o, "carve"), 20), blades(object(o, "blades")), incise(object(o, "incise")),
                Tableland.parse(object(o, "tableland")),
                o.has("box") ? numbers(o.getAsJsonArray("box")) : null, overrides);
    }

    /** "form" is one kind of standalone rock, or a list of kinds, each on its own grid. */
    private static Form[] forms(JsonObject region) {
        JsonElement e = region.get("form");
        if (e == null || e.isJsonNull()) return new Form[0];
        if (!e.isJsonArray()) return new Form[]{form(e.getAsJsonObject(), 0)};
        JsonArray list = e.getAsJsonArray();
        Form[] out = new Form[list.size()];
        for (int i = 0; i < out.length; i++) out[i] = form(list.get(i).getAsJsonObject(), 100 * i);   // 20 is "carve"
        return out;
    }

    private static JsonObject object(JsonObject o, String key) {
        return o.has(key) && o.get(key).isJsonObject() ? o.getAsJsonObject(key) : null;
    }

    /** One number, or [lo, hi] from which the world seed draws one. */
    private static double num(JsonObject o, String key, double or) {
        if (!o.has(key)) return or;
        if (!o.get(key).isJsonArray()) return o.get(key).getAsDouble();
        double[] r = numbers(o.getAsJsonArray(key));
        return r.length == 1 ? r[0] : lerp(r[0], r[1], AtlasLevel.noise(key.hashCode() & 0xffff, 0, seed(61)));
    }

    private static double[] numbers(JsonArray a) {
        double[] out = new double[a.size()];
        for (int i = 0; i < out.length; i++) out[i] = a.get(i).getAsDouble();
        return out;
    }

    /** [lo, hi], or one number for both, or the default. */
    private static double[] range(JsonObject o, String key, double lo, double hi) {
        if (!o.has(key)) return new double[]{lo, hi};
        if (o.get(key).isJsonArray()) return numbers(o.getAsJsonArray(key));
        double v = o.get(key).getAsDouble();
        return new double[]{v, v};
    }

    private static Wall wall(JsonObject region) {
        JsonObject o = object(region, "wall");
        if (o == null) return null;
        double[] h = range(o, "height", 30, 44), t = range(o, "tiers", 1, 3), l = range(o, "ledge", 5, 8);
        return new Wall("valley".equals(o.has("on") ? o.get("on").getAsString() : ""), h[0], h[1], num(o, "share", 0.65),
                num(o, "len", 230), t[0], t[1], l[0], l[1], num(o, "talus", 0.16), num(o, "floor", 0),
                o.has("face") && o.get("face").getAsString().equals("tectonic_mesa"),
                o.has("relief") ? range(o, "relief", 14, 21) : null);
    }

    private static Beds beds(JsonObject o) {
        if (o == null) return null;
        double[] h = range(o, "height", 18, 34), c = range(o, "cliff_share", 0.16, 0.26), d = range(o, "dip", 0.002, 0.008);
        return new Beds(h[0], h[1], c[0], c[1], d[0], d[1], num(o, "wobble", 12), num(o, "strength", 1));
    }

    private static Form form(JsonObject o, int salt) {
        if (o == null) return null;
        double[] r = range(o, "radius", 14, 60), h = range(o, o.has("depth") ? "depth" : "height", 16, 48), e = range(o, "elongation", 1, 2.2),
                c = range(o, "sides", 0.4, 0.7);
        String top = o.has("top") ? o.get("top").getAsString() : "flat";
        return new Form(num(o, "cell", 230), num(o, "chance", 0.4), r[0], r[1], h[0], h[1], e[0], e[1], c[0], c[1],
                top.equals("dome") ? 1 : top.equals("point") ? 2 : 0, o.has("sheer_side") && o.get("sheer_side").getAsBoolean(),
                num(o, "clear_of_streams", 20), o.has("bearing") ? range(o, "bearing", 0, 180) : null,
                num(o, "below", 1e9), salt, num(o, "bare", 0));
    }

    private static Blades blades(JsonObject o) {
        if (o == null) return null;
        double[] b = range(o, "bearing", 0, 180), w = range(o, "wall", 18, 32), wa = range(o, "wall_at", 1.5, 3),
                f = range(o, "fin", 16, 36), fa = range(o, "fin_at", 7, 9);
        return new Blades(b, num(o, "reach", 45), w[0], w[1], wa[0], wa[1], f[0], f[1], fa[0], fa[1],
                num(o, "share", 0.75), num(o, "len", 260));
    }

    private static Incise incise(JsonObject o) {
        if (o == null) return null;
        double[] d = range(o, "depth", 18, 40);
        return new Incise(d[0], d[1], num(o, "width", 0.28), num(o, "share", 0.6), num(o, "len", 700));
    }

    private static BlockState[] rock(JsonArray names) {
        if (names == null) return new BlockState[0];
        BlockState[] out = new BlockState[names.size()];
        for (int i = 0; i < out.length; i++)
            out[i] = BuiltInRegistries.BLOCK.getValue(Identifier.parse(names.get(i).getAsString())).defaultBlockState();
        return out;
    }

    /**
     * Bare rock in wavy horizontal beds wherever the ground falls steeply, in regions that list their rock.
     * Runs after the surface rules, so it replaces whatever soil they put on the face.
     */
    void paint(ChunkAccess chunk) {
        if (byIndex.isEmpty()) return;
        massifs.paint(chunk);
        ranges.paint(chunk);
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        int x0 = chunk.getPos().getMinBlockX(), z0 = chunk.getPos().getMinBlockZ();
        for (int x = x0; x < x0 + 16; x++)
            for (int z = z0; z < z0 + 16; z++) {
                Region r = ruling(x, z);
                if (r == null || r.rock.length == 0 && r.tableland == null || clearance(x, z) < 0.5 || ranges.paints(x, z)) continue;   // a range keeps its own rock and scrub
                int top = chunk.getHeight(Heightmap.Types.WORLD_SURFACE_WG, x & 15, z & 15);
                double h = atlas.column(x, z).height(), low = h;
                low = Math.min(low, Math.min(atlas.column(x - 2, z).height(), atlas.column(x + 2, z).height()));
                low = Math.min(low, Math.min(atlas.column(x, z - 2).height(), atlas.column(x, z + 2).height()));
                boolean bare = bare(r, x, z, h);
                if (r.tableland != null) {   // beds by altitude; the gorge rims are bare pale rock even where level
                    double above = h - tableland.bench(r.tableland, x, z);
                    boolean rim = above < 1.5 && above > -3 && h - low > 0.6;
                    if (!bare && !rim && h - low < 1.2) {
                        // the bench itself, away from water, is red earth; the riverside stays green
                        if (Math.abs(above) < Math.max(110, tableland.top(r.tableland) + 20) && field(x, z)[0] > 30) {
                            BlockState old = chunk.getBlockState(p.set(x, top, z)), earth = tableland.earth(x, z);
                            if (earth != null && (old.is(Blocks.GRASS_BLOCK) || old.is(Blocks.DIRT) || old.is(Blocks.PODZOL) || old.is(Blocks.COARSE_DIRT)))
                                chunk.setBlockState(p, earth, 0);
                        }
                        continue;
                    }
                    for (int y = top; y >= (int) Math.min(low - 1, top - 1); y--) {
                        BlockState old = chunk.getBlockState(p.set(x, y, z));
                        if (old.isAir() || !old.getFluidState().isEmpty()) continue;
                        chunk.setBlockState(p, tableland.rock(r.tableland, x, z, y), 0);
                    }
                    continue;
                }
                if (!bare && h - low < r.rockFall) continue;
                double warp = 2.5 * noise(x, z, 45, 16) + noise(x, z, 11, 17);
                for (int y = top; y >= (h - low < r.rockFall ? top - 1 : (int) low - 1); y--) {
                    BlockState old = chunk.getBlockState(p.set(x, y, z));
                    if (old.isAir() || !old.getFluidState().isEmpty()) continue;
                    int bed = (int) Math.floor((y + warp) / 3.0);
                    int pick = (int) Math.floorMod(Atlas.worldSeed ^ (bed * 0x9E3779B97F4A7C15L) >>> 17, (long) r.rock.length);
                    chunk.setBlockState(p, r.rock[pick], 0);
                }
            }
    }

    /** Whether a column is bare rock even where it is level: crests of fins, and forms that say "bare". */
    private boolean bare(Region r, double x, double z, double h) {
        if (r.blades == null && r.carve == null && r.forms.length == 0) return false;
        double patch = unit(x, z, 14, 70);
        if (r.blades != null && patch < 0.8 && fin(r.blades, x, z) > 0.35) return true;
        for (Form f : r.forms)
            if (f.bare > 0 && patch < f.bare && h < f.below && form(f, x, z) > 3) return true;
        return r.carve != null && r.carve.bare > 0 && patch < r.carve.bare && h < r.carve.below && form(r.carve, x, z) > 2;
    }

    /** How far the map stands above its own ground to both sides, across the ridges, in blocks. */
    private double proud(Blades b, double x, double z) {
        double run = Math.toRadians(lerp(b.bearing[0], b.bearing[b.bearing.length - 1], hash(2, 0, 71)));
        double ax = Math.cos(run) * b.reach, az = Math.sin(run) * b.reach;   // across a ridge that runs (sin, -cos)
        x += 5 * noise(x, z, 37, 72);                                          // ragged in plan, not ruled
        z += 5 * noise(x, z, 37, 73);
        return atlas.heightOrOcean(x, z) - (atlas.heightOrOcean(x + ax, z + az) + atlas.heightOrOcean(x - ax, z - az)) / 2;
    }

    /** 0..1: how much of a fin stands here. */
    private double fin(Blades b, double x, double z) {
        double gate = smooth((b.share - unit(x, z, b.len, 74)) / 0.1 + 0.5);
        return gate <= 0 ? 0 : smooth((proud(b, x, z) - b.finFrom) / Math.max(0.1, b.finTo - b.finFrom)) * gate;
    }

    private double blades(Blades b, double x, double z) {
        double gate = smooth((b.share - unit(x, z, b.len, 74)) / 0.1 + 0.5);
        if (gate <= 0) return 0;
        double t = proud(b, x, z);
        double wall = lerp(b.wallLo, b.wallHi, unit(x, z, 190, 75)) * smooth((t - b.wallFrom) / Math.max(0.1, b.wallTo - b.wallFrom));
        double fin = smooth((t - b.finFrom) / Math.max(0.1, b.finTo - b.finFrom));
        // teeth: two sizes of notch along the crest
        double teeth = clamp(0.75 + 0.3 * noise(x, z, 34, 76) + 0.2 * noise(x, z, 11, 77));
        return (wall + fin * teeth * lerp(b.finLo, b.finHi, unit(x, z, 140, 78))) * gate;
    }

    /**
     * The two-tier mesa profile of Tectonic's region/spade spline (temperature 4 branch), scaled to 0..1.
     * c is the spline's own coordinate (there, folded ridge noise); lo and hi are its two tier noises.
     */
    private static double mesa(double c, double lo, double hi) {
        double[] at = {0.03, 0.1, 0.3, 0.4, 0.55, 0.6, 0.64};
        double[] v = {-0.06, 0.01, 0.05, 0.1 + 0.8 * lo, 0.25, 0.25 + 0.2 / 0.15 * hi, 0.5};
        double[] d = {0.5, 0, 0.8, 0, 1, 0, 0};
        int i = 0;
        while (i < at.length - 2 && c > at[i + 1]) i++;
        double w = at[i + 1] - at[i], t = clamp((c - at[i]) / w), dy = v[i + 1] - v[i];
        double y = lerp(v[i], v[i + 1], t) + t * (1 - t) * lerp(d[i] * w - dy, -d[i + 1] * w + dy, t);
        return clamp((y + 0.06) / 0.56);
    }

    /** The ground h at a column with this region's landforms on it. */
    double raise(double x, double z, double h) {
        if (byIndex.isEmpty() || h <= atlas.seaLevelY + 1) return h;
        double weight = clearance(x, z);
        if (weight <= 0) return h;
        Mix mix = mix(x, z);
        double out = h;
        for (int i = 0; i < mix.count; i++) out += (under(mix.regions[i], x, z, h, weight) - h) * mix.share[i];
        return ranges.raise(x, z, h, massifs.raise(x, z, h, out, weight), weight);
    }

    /** One region's ground at a column, with its boxes. */
    private double under(Region r, double x, double z, double h, double weight) {
        for (Region o : r.overrides) {
            double t = inside(o.box, x, z);
            if (t >= 1) return shaped(o, x, z, h, weight);
            if (t > 0) return lerp(shaped(r, x, z, h, weight * inside(r.box, x, z)), shaped(o, x, z, h, weight), t);
        }
        weight *= inside(r.box, x, z);
        return weight <= 0 ? h : shaped(r, x, z, h, weight);
    }

    /** The regions with settings that have a say at a column, and how much each (the rest is untouched ground). */
    private static final class Mix {
        final Region[] regions = new Region[4];
        final double[] share = new double[4];
        int count;

        void add(Region r, double s) {
            if (s <= 0) return;
            for (int i = 0; i < count; i++)
                if (regions[i] == r) { share[i] += s; return; }
            if (count < regions.length) { regions[count] = r; share[count++] = s; }
        }
    }

    /**
     * Shares of the regions around each node of a lattice, interpolated, so that nothing steps where one region's
     * settings give way to another's or to none: the change takes about three nodes.
     */
    private Mix mix(double x, double z) {
        double u = x / RELIEF_NODE, v = z / RELIEF_NODE;
        int i = (int) Math.floor(u), j = (int) Math.floor(v);
        double fu = u - i, fv = v - j;
        Mix out = new Mix();
        for (int a = 0; a < 2; a++)
            for (int b = 0; b < 2; b++) {
                double corner = (a == 0 ? 1 - fu : fu) * (b == 0 ? 1 - fv : fv);
                Mix node = node(i + a, j + b);
                for (int k = 0; k < node.count; k++) out.add(node.regions[k], node.share[k] * corner);
            }
        return out;
    }

    private Mix node(int i, int j) {
        long key = (long) i << 32 ^ (j & 0xffffffffL);
        Mix m = mixes.get(key);
        if (m != null) return m;
        m = new Mix();
        for (int dx = -1; dx <= 1; dx++)
            for (int dz = -1; dz <= 1; dz++) {
                Region r = region((i + dx) * (double) RELIEF_NODE, (j + dz) * (double) RELIEF_NODE);
                if (r != null) m.add(r, 1.0 / 9);
            }
        if (mixes.size() > 100_000) mixes.clear();
        mixes.put(key, m);
        return m;
    }

    private double shaped(Region r, double x, double z, double h, double weight) {
        double[] f = field(x, z);
        double floor = r.floor * (1 + 0.3 * noise(x, z, 90, 1));
        double d = f[0] - floor, dr = f[1] - floor;
        if (d <= 0) return h;
        // creek lines and their baked levels are fixed, so the new ground bends around them
        double wet = smooth((f[4] - CREEK_FLAT) / CREEK_RAMP);
        if (wet <= 0) return h;
        weight *= wet;

        if (r.tableland != null) {
            // gives way to real valleys and mountains: only ground near the bench level is redrawn
            double t = tableland.height(r.tableland, x, z, Math.min(d, f[4]), (u, v) -> exemplar(r.exemplar, u, v));
            double near = smooth((110 - Math.abs(h - tableland.bench(r.tableland, x, z))) / 50);
            h = lerp(h, t, smooth(d / 70) * near * weight);
        }

        double a = relief(x, z);
        double height = r.boost * a * a / (a * a + A_HALF * A_HALF) * Math.exp(-a / A_FADE) * (1 + 0.2 * noise(x, z, 300, 6));
        double hills = height * r.hills * Math.min(PEAK, exemplar(r.exemplar, x, z)) * smooth(d / RAMP);

        double wall = 0;
        Wall w = r.wall;
        double s = 0;
        if (w != null) {
            dr -= w.floor;
            double gate = smooth((w.share - unit(x, z, w.len, 8)) / 0.12 + 0.5);
            // "bends": outer bends, and one bank or the other for a few hundred blocks, so straight reaches get walls too
            double bank = smooth((f[3] * noise(x, z, 320, 13) - 0.5) / 0.5);
            double at = w.valley ? gate : Math.max(f[2], bank) * gate;
            s = dr > -12 ? smooth((at - 0.3) / 0.3) * (1 - smooth((dr - 30) / 90)) : 0;
            // "relief": only where the map itself already drops this much within 250 blocks
            if (w.relief != null) s *= smooth((a - w.relief[0]) / Math.max(1, w.relief[1] - w.relief[0]));
        }
        if (s > 0) {
            double ch = lerp(w.lo, w.hi, unit(x, z, 180, 9));
            double tn = noise(x, z, 170, 10), t2 = noise(x, z, 140, 11);
            double share = clamp(0.5 + 0.3 * tn + (t2 > 0.8 ? 0.3 : 0));
            int tiers = (int) Math.round(lerp(w.tiersLo, w.tiersHi, share));
            tiers = Math.max(1, tiers);
            dr += 3.5 * noise(x, z, 40, 14) + 1.5 * noise(x, z, 13, 15);   // a ragged wall, not a kerb
            double ledge = lerp(w.ledgeLo, w.ledgeHi, unit(x, z, 60, 12));
            double face = w.talus * clamp(dr / 7);                           // wooded foot
            for (int k = 0; k < tiers; k++) face += (1 - w.talus) / tiers * clamp((dr - 7 - k * (ledge + 3)) / 3);
            // "face": "tectonic_mesa" swaps our tiers for Tectonic's mesa cross-section, run across the bank
            if (w.mesa) face = mesa(0.03 + 0.61 * clamp(dr / 30), 0.15 * Math.abs(noise(x, z, 90, 18)), 0.15 * Math.abs(noise(x, z, 90, 19)));
            wall = ch * face * s;
        }
        double rise = Math.max(hills, wall);
        for (Form f2 : r.forms)
            if (h < f2.below)
                // "below" fades out: a hard limit would slice a cone into a cliff where the ground crosses it
                rise = Math.max(rise, hills * 0.3 + form(f2, x, z) * smooth(d / Math.max(1, f2.clear))
                        * smooth((f2.below - h) / BELOW_FADE));
        if (r.blades != null) rise = Math.max(rise, blades(r.blades, x, z) * smooth(d / 8));
        double out = h + rise * weight;
        // "carve": closed hollows, dry; the same shapes as "form", taken out of the ground
        if (r.carve != null && h < r.carve.below) out -= form(r.carve, x, z) * smooth(d / Math.max(1, r.carve.clear)) * weight
                * smooth((r.carve.below - h) / BELOW_FADE);
        if (r.incise != null) out -= incise(r, x, z) * smooth(d / 40) * weight;
        if (r.beds != null) out += (bedded(r.beds, x, z, out) - out) * smooth(d / RAMP) * weight * r.beds.strength;
        return Math.min(Math.max(out, atlas.seaLevelY + 1), atlas.topY());
    }

    /**
     * How deep the dry canyons cut here. The network is the exemplar's own drainage (low height above channel), so it
     * branches as real canyons do; the walls step down in three benches.
     */
    private double incise(Region r, double x, double z) {
        Incise c = r.incise;
        double gate = smooth((c.share - unit(x, z, c.len, 90)) / 0.1 + 0.5);
        if (gate <= 0) return 0;
        double t = smooth((c.width - exemplar(r.exemplar, x, z)) / (0.7 * c.width));
        if (t <= 0) return 0;
        double step = t * 3, k = Math.floor(step);
        double benched = (k + smooth((step - k - 0.55) / 0.35)) / 3;
        return lerp(c.depthLo, c.depthHi, unit(x, z, 420, 91)) * benched * gate;
    }

    /** The altitude y redrawn as benches and cliffs: monotonic, so drainage keeps its direction. */
    private double bedded(Beds b, double x, double z, double y) {
        double bed = lerp(b.lo, b.hi, hash(0, 0, 30)), cliff = lerp(b.shareLo, b.shareHi, unit(x, z, 500, 31));
        double turn = hash(1, 0, 32) * 2 * Math.PI, dip = lerp(b.dipLo, b.dipHi, hash(0, 1, 33));
        double shift = dip * (x * Math.cos(turn) + z * Math.sin(turn))
                + b.wobble * (noise(x, z, 220, 34) * 0.7 + noise(x, z, 47, 35) * 0.3);
        double t = (y + shift) / bed, k = Math.floor(t), f = t - k;
        double g = f < 1 - cliff ? 0.3 * f / (1 - cliff) : 0.3 + 0.7 * (f - (1 - cliff)) / cliff;
        return (k + g) * bed - shift;
    }

    /** Height of the tallest standalone form here, above the ground it stands on. */
    private double form(Form f, double x, double z) {
        int cx = (int) Math.floor(x / f.cell), cz = (int) Math.floor(z / f.cell);
        double best = 0, ragged = 0.12 * noise(x, z, 23, 40 + f.salt) + 0.06 * noise(x, z, 9, 41 + f.salt);
        for (int i = cx - 1; i <= cx + 1; i++)
            for (int j = cz - 1; j <= cz + 1; j++) {
                if (hash(i, j, 42 + f.salt) >= f.chance) continue;
                double dx = x - (i + 0.2 + 0.6 * hash(i, j, 43 + f.salt)) * f.cell, dz = z - (j + 0.2 + 0.6 * hash(i, j, 44 + f.salt)) * f.cell;
                double turn = f.bearing == null ? hash(i, j, 45 + f.salt) * 2 * Math.PI
                        : Math.toRadians(lerp(f.bearing[0], f.bearing[1], hash(i, j, 45 + f.salt)) - 90), c = Math.cos(turn), sn = Math.sin(turn);
                double long_ = lerp(f.elongLo, f.elongHi, hash(i, j, 46 + f.salt)), radius = lerp(f.radiusLo, f.radiusHi, hash(i, j, 47 + f.salt));
                double u = (dx * c + dz * sn) / (radius * Math.sqrt(long_)), v = (dz * c - dx * sn) / (radius / Math.sqrt(long_));
                if (f.sheerSide && v > 0) v /= 2.4;                      // one face sheer, the other a ramp
                double q = Math.hypot(u, v) + (f.top == 2 ? ragged * Math.min(1, 25 / radius) : ragged);
                if (q >= 1.8) continue;
                double top = lerp(f.heightLo, f.heightHi, hash(i, j, 48 + f.salt)), sheer = lerp(f.sidesLo, f.sidesHi, hash(i, j, 49 + f.salt));
                // a talus apron outside the edge, then the sheer part, then the chosen top
                double apron = (1 - sheer) * clamp((1.8 - q) / 0.8);
                double step = sheer * clamp((1.02 - q) * radius / 3);
                double cap = f.top == 1 ? Math.sqrt(Math.max(0, 1 - q * q)) : f.top == 2 ? clamp(1 - q) : 0;
                double body = f.top == 0 ? apron + step : (1 - sheer) * clamp((1.8 - q) / 0.8) * 0.5 + step * 0.5 + cap * (sheer + (1 - sheer) * 0.5);
                best = Math.max(best, top * Math.min(1, body));
            }
        return best;
    }

    /**
     * The atlas's own relief in blocks within about 250 blocks, on a 64-block lattice, interpolated.
     */
    private double relief(double x, double z) {
        double u = x / RELIEF_NODE, v = z / RELIEF_NODE;
        int i = (int) Math.floor(u), j = (int) Math.floor(v);
        double fu = u - i, fv = v - j;
        return lerp(lerp(reliefAt(i, j), reliefAt(i + 1, j), fu), lerp(reliefAt(i, j + 1), reliefAt(i + 1, j + 1), fu), fv);
    }

    private double reliefAt(int i, int j) {
        long key = (long) i << 32 ^ (j & 0xffffffffL);
        Float known = reliefs.get(key);
        if (known != null) return known;
        double lo = Double.POSITIVE_INFINITY, hi = Double.NEGATIVE_INFINITY;
        for (int a = 0; a <= RELIEF_SAMPLES; a++)
            for (int b = 0; b <= RELIEF_SAMPLES; b++) {
                double h = atlas.heightOrOcean(i * RELIEF_NODE + (a - RELIEF_SAMPLES / 2) * RELIEF_STEP,
                        j * RELIEF_NODE + (b - RELIEF_SAMPLES / 2) * RELIEF_STEP);
                lo = Math.min(lo, h);
                hi = Math.max(hi, h);
            }
        if (reliefs.size() > 100_000) reliefs.clear();
        reliefs.put(key, (float) (hi - lo));
        return hi - lo;
    }

    // ---- the enlarged, shuffled real relief (1 = the relief within 250 blocks)

    /**
     * The exemplar over an endless world: overlapping patches on a jittered grid, each with its own offset, turn and
     * mirror, blended so the strength of the relief does not sag where patches overlap.
     */
    private double exemplar(Exemplar e, double x, double z) {
        int cx = (int) Math.floor(x / PATCH), cz = (int) Math.floor(z / PATCH);
        double sum = 0, weights = 0, squares = 0;
        for (int i = cx - 1; i <= cx + 1; i++)
            for (int j = cz - 1; j <= cz + 1; j++) {
                double px = (i + 0.2 + 0.6 * hash(i, j, 20)) * PATCH, pz = (j + 0.2 + 0.6 * hash(i, j, 21)) * PATCH;
                double dx = x - px, dz = z - pz, q = 1 - Math.hypot(dx, dz) / (1.15 * PATCH);
                if (q <= 0) continue;
                double w = q * q * q * q * q * q;                 // steep, so one patch mostly rules
                double a = hash(i, j, 22) * 2 * Math.PI, c = Math.cos(a), s = Math.sin(a);
                double mx = hash(i, j, 23) < 0.5 ? -dx : dx;
                double k = EXEMPLAR_MPB / e.mpp;                        // exemplar pixels per block
                double r = 1.15 * PATCH * k + 2;                         // offsets keep the whole patch inside the exemplar
                double u = (mx * c - dz * s) * k + lerp(r, e.w - r, hash(i, j, 24)), v = (mx * s + dz * c) * k + lerp(r, e.h - r, hash(i, j, 25));
                sum += w * (sample(e, u, v) - e.mean);
                weights += w;
                squares += w * w;
            }
        // keeps the spread of the relief where patches overlap, instead of averaging it flat
        return squares > 0 ? Math.max(0, e.mean + sum / Math.sqrt(squares)) : 0;
    }

    private static int mirror(int i, int n) {
        int p = Math.floorMod(i, 2 * n - 2);
        return p < n ? p : 2 * n - 2 - p;
    }

    private static double sample(Exemplar e, double u, double v) {
        int i = (int) Math.floor(u), j = (int) Math.floor(v);
        double fu = u - i, fv = v - j;
        int i0 = mirror(i, e.w), i1 = mirror(i + 1, e.w), j0 = mirror(j, e.h) * e.w, j1 = mirror(j + 1, e.h) * e.w;
        return ((e.v[j0 + i0] * (1 - fu) + e.v[j0 + i1] * fu) * (1 - fv) + (e.v[j1 + i0] * (1 - fu) + e.v[j1 + i1] * fu) * fv) / 1000.0;
    }

    // ---- distance to water

    /** {blocks to the nearest channel edge, to the nearest river channel edge, outer-bend score 0..1, river bank -1..1,
     *  blocks to the nearest creek edge} */
    private double[] field(double x, double z) {
        int tx = (int) Math.floor(x / TILE), tz = (int) Math.floor(z / TILE);
        long key = (long) tx << 32 ^ (tz & 0xffffffffL);
        Field f = fields.get(key);
        if (f == null) {
            if (fields.size() > 4096) fields.clear();
            fields.put(key, f = build(tx, tz));
        }
        double u = (x - tx * (double) TILE) / STEP, v = (z - tz * (double) TILE) / STEP;
        int i = Math.min(N - 2, (int) u), j = Math.min(N - 2, (int) v);
        double fu = u - i, fv = v - j;
        return new double[]{bilinear(f.edge, i, j, fu, fv), bilinear(f.riverEdge, i, j, fu, fv), bilinear(f.outer, i, j, fu, fv), bilinear(f.side, i, j, fu, fv), bilinear(f.creek, i, j, fu, fv)};
    }

    private static double bilinear(float[] a, int i, int j, double fu, double fv) {
        int k = j * N + i;
        return (a[k] * (1 - fu) + a[k + 1] * fu) * (1 - fv) + (a[k + N] * (1 - fu) + a[k + N + 1] * fu) * fv;
    }

    private Field build(int tx, int tz) {
        double x0 = tx * (double) TILE, z0 = tz * (double) TILE;
        float[] edge = new float[N * N], river = new float[N * N], outer = new float[N * N], side = new float[N * N];
        java.util.Arrays.fill(edge, (float) FAR[0]);
        java.util.Arrays.fill(river, (float) FAR[1]);
        List<float[]> segs = atlas.water.segments(x0 - REACH, z0 - REACH, x0 + TILE + REACH, z0 + TILE + REACH);
        List<double[]> bendPoints = new ArrayList<>();   // points every 4 blocks along the rivers near the tile
        for (float[] s : segs) {
            double ax = s[0], az = s[1], dx = s[2] - ax, dz = s[3] - az, len2 = dx * dx + dz * dz;
            Region at = region(ax, az);                            // not clearance: bends must not move with it
            double widen = at == null ? 1 : at.riverWidth, half = Math.max(s[4], s[5]) * widen;
            boolean main = half >= BLUFF_MIN_HALF;
            int i0 = Math.max(0, (int) Math.floor((Math.min(ax, ax + dx) - REACH - x0) / STEP));
            int i1 = Math.min(N - 1, (int) Math.ceil((Math.max(ax, ax + dx) + REACH - x0) / STEP));
            int j0 = Math.max(0, (int) Math.floor((Math.min(az, az + dz) - REACH - z0) / STEP));
            int j1 = Math.min(N - 1, (int) Math.ceil((Math.max(az, az + dz) + REACH - z0) / STEP));
            for (int j = j0; j <= j1; j++)
                for (int i = i0; i <= i1; i++) {
                    double px = x0 + i * STEP, pz = z0 + j * STEP;
                    double t = len2 > 0 ? clamp(((px - ax) * dx + (pz - az) * dz) / len2) : 0;
                    double ex = px - ax - t * dx, ez = pz - az - t * dz;
                    float d = (float) (Math.sqrt(ex * ex + ez * ez) - half);
                    int k = j * N + i;
                    if (d < edge[k]) edge[k] = d;
                    if (main && d < river[k]) river[k] = d;
                }
            if (main) {
                double len = Math.sqrt(len2);
                int steps = Math.max(1, (int) Math.round(len / 4));
                for (int q = 0; q < steps; q++) {
                    double t = (q + 0.5) / steps, px = ax + t * dx, pz = az + t * dz;
                    if (px > x0 - BEND_REACH && px < x0 + TILE + BEND_REACH && pz > z0 - BEND_REACH && pz < z0 + TILE + BEND_REACH)
                        bendPoints.add(new double[]{px, pz, len / steps, dx / len, dz / len});
                }
            }
        }
        // Outer bends: compare the river length seen from a point with what a straight river at that distance would show.
        // Less than straight means the river curves away: the outside of the bend.
        double norm = Math.sqrt(2 * Math.PI) * BEND_SIGMA, two = 2 * BEND_SIGMA * BEND_SIGMA;
        for (int j = 0; j < N; j++)
            for (int i = 0; i < N; i++) {
                int k = j * N + i;
                if (river[k] > 130) continue;
                double px = x0 + i * STEP, pz = z0 + j * STEP, seen = 0, near = Double.POSITIVE_INFINITY, across = 0, weights = 0;
                for (double[] p : bendPoints) {
                    double ex = px - p[0], ez = pz - p[1], d2 = ex * ex + ez * ez;
                    if (d2 > BEND_REACH * BEND_REACH) continue;
                    double g = p[2] * Math.exp(-d2 / two);
                    seen += g;
                    // which bank: the side of the river's run here, averaged so meanders and vertices never flip it
                    across += g * (p[3] * ez - p[4] * ex);
                    weights += g;
                    near = Math.min(near, d2);
                }
                if (near == Double.POSITIVE_INFINITY) continue;
                double ratio = seen / (norm * Math.exp(-near / two));
                outer[k] = (float) clamp((0.97 - ratio) / 0.18);
                side[k] = (float) Math.tanh(across / weights / 8);
            }
        return new Field(edge, river, outer, side, creeks(x0, z0));
    }

    private float[] creeks(double x0, double z0) {
        float[] creek = new float[N * N];
        java.util.Arrays.fill(creek, (float) CREEK_REACH);
        if (atlas.creeks == null) return creek;
        for (int tx = (int) Math.floor((x0 - CREEK_REACH) / Creeks.TILE); tx * (double) Creeks.TILE <= x0 + TILE + CREEK_REACH; tx++)
            for (int tz = (int) Math.floor((z0 - CREEK_REACH) / Creeks.TILE); tz * (double) Creeks.TILE <= z0 + TILE + CREEK_REACH; tz++) {
                float[] seg = atlas.creeks.tile(tx, tz);
                for (int o = 0; o < seg.length; o += Creeks.SEG) {
                    double ax = seg[o], az = seg[o + 1], dx = seg[o + 2] - ax, dz = seg[o + 3] - az, len2 = dx * dx + dz * dz;
                    double half = Math.max(seg[o + 4], seg[o + 5]);
                    int i0 = Math.max(0, (int) Math.floor((Math.min(ax, ax + dx) - CREEK_REACH - x0) / STEP));
                    int i1 = Math.min(N - 1, (int) Math.ceil((Math.max(ax, ax + dx) + CREEK_REACH - x0) / STEP));
                    int j0 = Math.max(0, (int) Math.floor((Math.min(az, az + dz) - CREEK_REACH - z0) / STEP));
                    int j1 = Math.min(N - 1, (int) Math.ceil((Math.max(az, az + dz) + CREEK_REACH - z0) / STEP));
                    for (int j = j0; j <= j1; j++)
                        for (int i = i0; i <= i1; i++) {
                            double px = x0 + i * STEP, pz = z0 + j * STEP;
                            double t = len2 > 0 ? clamp(((px - ax) * dx + (pz - az) * dz) / len2) : 0;
                            float d = (float) (Math.hypot(px - ax - t * dx, pz - az - t * dz) - half);
                            int k = j * N + i;
                            if (d < creek[k]) creek[k] = d;
                        }
                }
            }
        return creek;
    }

    /** Basin floors and mountain tops that stay bare of trees (Massifs). */
    double massifRise(int x, int z) { return massifs.rise(x + 0.5, z + 0.5) + ranges.rise(x + 0.5, z + 0.5); }

    boolean noTree(int x, int z) { return massifs.noTree(x, z); }

    /** Whether the ground at a column may have been reshaped here, so a lava spring would pour down an open face. */
    boolean shapes(double x, double z) {
        return !byIndex.isEmpty() && ruling(x, z) != null && clearance(x, z) > 0;
    }

    // ---- seeded noise

    /** About zero mean, unit spread. */
    private double noise(double x, double z, double wavelength, int salt) {
        return (AtlasLevel.noise(x / wavelength, z / wavelength, seed(salt)) - 0.5) * 4.2;
    }

    /** 0..1, roughly uniform. */
    private double unit(double x, double z, double wavelength, int salt) {
        return clamp(0.5 + 0.3 * noise(x, z, wavelength, salt));
    }

    private double hash(int i, int j, int salt) {
        return AtlasLevel.noise(i, j, seed(salt));
    }

    private static int seed(int salt) {
        long s = (Atlas.worldSeed + salt) * 0x9E3779B97F4A7C15L;
        return (int) (s >>> 32);
    }

    private static double clamp(double t) { return t < 0 ? 0 : t > 1 ? 1 : t; }
    private static double smooth(double t) { t = clamp(t); return t * t * (3 - 2 * t); }
    private static double lerp(double a, double b, double t) { return a + (b - a) * t; }
}
