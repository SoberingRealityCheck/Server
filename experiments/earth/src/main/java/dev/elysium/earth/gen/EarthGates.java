package dev.elysium.earth.gen;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.elysium.atlas.gate.Gates;
import dev.elysium.atlas.nether.NetherMap;
import dev.elysium.atlas.site.Sites;
import dev.elysium.earth.town.Decay;
import dev.elysium.earth.town.Towns;
import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.ServerCubeWorld;
import io.github.pirut.chunks3.gen.Built;
import io.github.pirut.chunks3.portal.CubicPortals;
import it.unimi.dsi.fastutil.HashCommon;
import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import java.util.zip.GZIPInputStream;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.Util;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.phys.Vec3;

/**
 * Where the gates to the Nether stand on the 1:1 Earth, and their halls. The old world ran its lines from city to city,
 * so there is one at the edge of every great city and more along the old highways, close together where roads are and far
 * apart where there are none (data/gates.json). One stands a walk from where new players arrive, one
 * some kilometres from each warp station and none closer.
 *
 * <p>Which gates there are, and where their halts lie in the Nether, follows from the seed, the roads and the map of the
 * Nether alone, so the Nether never waits for the Earth's terrain. The hall then takes the best ground within a few
 * hundred blocks, which is about one block in the Nether.
 */
public final class EarthGates implements Built, Gates.World {
    private static final JsonObject DATA = read();
    private static final int APART = DATA.get("apart").getAsInt();
    private static final double LONELY = DATA.get("lonely").getAsDouble(), SURE = DATA.get("highways_for_sure").getAsDouble();
    /** Nearest that two gates may stand. */
    private static final int CLOSE = 12_000;
    /** How far a hall may move from its gate's place to find good ground, and all it can touch from its own middle. */
    private static final int SEEK = 420, REACH = GateHall.DEAD + 10;
    /** Pixels of this tile level tell how the ground lies: coarse, so that a far view needs no fine tiles for it. */
    private static final int COARSE = 2;
    private static final int REGION = 1024;

    private static JsonObject read() {
        try (var in = new InputStreamReader(EarthGates.class.getResourceAsStream("/elysium_earth/gates.json"), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(in).getAsJsonObject();
        } catch (IOException broken) {
            throw new UncheckedIOException(broken);
        }
    }

    /** A gate and the hall about it, dug when first asked for. */
    private static final class Placed {
        final Gates.Gate gate;
        final int seek;
        volatile GateHall hall;
        Placed(int x, int z, int seek) {
            gate = new Gates.Gate(Math.floorDiv(x, SCALE), Math.floorDiv(z, SCALE), x, z);
            this.seek = seek;
        }
        boolean near(long x0, long z0, long x1, long z1, int margin) {
            return gate.x() - margin <= x1 && gate.x() + margin >= x0 && gate.z() - margin <= z1 && gate.z() + margin >= z0;
        }
    }
    private static final int SCALE = (int) NetherMap.SCALE;

    private final Land land;
    private final Noise noise;
    private final OldRoads roads;
    private final EarthNether nether;
    private final long seed;
    private final java.util.function.Supplier<Towns> towns;
    private final java.util.function.Supplier<EarthTether> tether;
    private final BiFunction<Integer, Integer, Decay> climate;
    private final List<Placed> fixed = new ArrayList<>(), towards = new ArrayList<>();
    /** Warp stations. No gate stands within {@link #CLEAR} blocks of one; the nearest is a walk of some kilometres away. */
    private final List<Sites.Spot> stations;
    private static final int CLEAR = 5_000;
    private final ConcurrentHashMap<Long, List<Placed>> squares = new ConcurrentHashMap<>();
    private final ThreadLocal<Land.Sample> samples = ThreadLocal.withInitial(Land.Sample::new);
    /** The gates that matter to the last square a thread asked about: terrain asks for neighbouring columns in turn. */
    private record Region(int i, int j, List<Placed> gates) {}
    private final ThreadLocal<Region> last = new ThreadLocal<>();

    EarthGates(Land land, Noise noise, OldRoads roads, EarthNether nether, java.util.function.Supplier<Towns> towns, java.util.function.Supplier<EarthTether> tether, BiFunction<Integer, Integer, Decay> climate, List<Sites.Spot> stations, int[] arrival, long seed) {
        this.land = land; this.noise = noise; this.roads = roads; this.nether = nether; this.towns = towns; this.tether = tether; this.climate = climate; this.seed = seed;
        this.stations = stations;
        RandomSource r = RandomSource.create(seed ^ 0x47415445L);
        for (Sites.Spot s : stations) for (int n = 0; n < 60; n++) {
            double turn = r.nextDouble() * 2 * Math.PI, far = CLEAR + 1000 + r.nextInt(3500);
            int x = s.x() + (int) (far * Math.cos(turn)), z = s.z() + (int) (far * Math.sin(turn));
            // Beside a highway if there is one about.
            int[] by = n < 40 ? byRoad(x - 1500, z - 1500, 3000, r) : null;
            if (n < 40 && by == null) continue;
            if (by != null) { x = by[0]; z = by[1]; }
            if (n < 59 && (!dry(x, z) || !clear(x, z))) continue;
            Placed p = new Placed(x, z, SEEK);
            fixed.add(p); towards.add(p);
            break;
        }
        for (int n = 0; n < 60; n++) {
            double turn = r.nextDouble() * 2 * Math.PI, far = 1500 + r.nextInt(1500);
            int x = arrival[0] + (int) (far * Math.cos(turn)), z = arrival[1] + (int) (far * Math.sin(turn));
            // Beside a highway if there is one about, so that a road leads there.
            double[] on = n < 40 ? roads.nearest(x, z, 1200) : null;
            if (n < 40 && on == null) continue;
            if (on != null) {
                double off = 120 + r.nextInt(130), way = r.nextDouble() * 2 * Math.PI;
                x = (int) (on[0] + off * Math.cos(way)); z = (int) (on[1] + off * Math.sin(way));
                double walk = Math.hypot(x - arrival[0], z - arrival[1]);
                if (walk < 1100 || walk > 3300) continue;
            }
            if (n < 59 && !dry(x, z)) continue;
            addApart(new Placed(x, z, SEEK));
            break;
        }
        for (City c : cities()) atEdge(c, r);
    }

    // Which gates there are ----------------------------------------------------------------------

    private record City(int x, int z, int radius) {}

    private List<City> cities() {
        List<City> found = new ArrayList<>();
        try (var in = new BufferedReader(new InputStreamReader(new GZIPInputStream(nether.cities()), StandardCharsets.UTF_8))) {
            for (String line; (line = in.readLine()) != null; ) {
                String[] part = line.split("\t");
                found.add(new City(Integer.parseInt(part[1]) * SCALE, Integer.parseInt(part[2]) * SCALE, Integer.parseInt(part[3]) * SCALE));
            }
        } catch (IOException broken) {
            throw new UncheckedIOException(broken);
        }
        return found;
    }

    /** One gate where a highway leaves the city, or simply at its edge. */
    private void atEdge(City c, RandomSource r) {
        for (int n = 0; n < 40; n++) {
            double turn = r.nextDouble() * 2 * Math.PI, far = c.radius * (0.55 + 0.35 * r.nextDouble());
            int x = c.x + (int) (far * Math.cos(turn)), z = c.z + (int) (far * Math.sin(turn));
            int[] by = byRoad(x - 2500, z - 2500, 5000, r);
            if (by == null && n < 25) continue;
            if (by != null) { x = by[0]; z = by[1]; }
            if (!dry(x, z)) continue;
            addApart(new Placed(x, z, SEEK));
            return;
        }
    }

    private void addApart(Placed p) {
        if (!clear(p.gate.x(), p.gate.z())) return;
        for (Placed q : fixed) if (Math.hypot(q.gate.x() - p.gate.x(), q.gate.z() - p.gate.z()) < CLOSE) return;
        fixed.add(p);
    }

    /** The gate of a square of the country, if it has one. */
    private List<Placed> square(int i, int j) {
        return Squares.of(squares, (long) i << 32 | j & 0xFFFFFFFFL, key -> {
            RandomSource r = RandomSource.create(seed ^ HashCommon.mix(key * 0x9E3779B97F4A7C15L + 0x47415445L));
            // Keeping off the square's edges keeps neighbours apart.
            int x0 = i * APART + CLOSE / 2, z0 = j * APART + CLOSE / 2, size = APART - CLOSE;
            double roll = r.nextDouble();
            if (roll < roads.pieces(x0 + size / 2, z0 + size / 2) / SURE) for (int n = 0; n < 16; n++) {
                int[] by = byRoad(x0, z0, size, r);
                if (by != null && dry(by[0], by[1])) return alone(by[0], by[1]);
            }
            if (roll < LONELY) for (int n = 0; n < 8; n++) {
                int x = x0 + r.nextInt(size), z = z0 + r.nextInt(size);
                if (dry(x, z)) return alone(x, z);
            }
            return List.of();
        });
    }

    private boolean clear(int x, int z) {
        for (Sites.Spot s : stations) if (Math.hypot(s.x() - x, s.z() - z) < CLEAR + SEEK) return false;
        return true;
    }

    private List<Placed> alone(int x, int z) {
        if (!clear(x, z)) return List.of();
        for (Placed p : fixed) if (Math.hypot(p.gate.x() - x, p.gate.z() - z) < CLOSE) return List.of();
        return List.of(new Placed(x, z, SEEK));
    }

    /** A place a little way off some old highway in a square, or null. */
    private int[] byRoad(int x0, int z0, int size, RandomSource r) {
        int[] on = roads.pick(x0, z0, size, r);
        if (on == null) return null;
        double length = Math.max(1, Math.hypot(on[2], on[3])), off = (r.nextBoolean() ? 1 : -1) * (110 + r.nextInt(160));
        return new int[]{on[0] - (int) (off * on[3] / length), on[1] + (int) (off * on[2] / length)};
    }

    /** Whether the map of the Nether, 200 blocks to a pixel, shows land all round. */
    private boolean dry(int x, int z) {
        int nx = Math.floorDiv(x, SCALE), nz = Math.floorDiv(z, SCALE);
        for (int d = 0; d < 5; d++) {
            double sea = nether.ground(nx + (d == 1 ? 2 : d == 2 ? -2 : 0), nz + (d == 3 ? 2 : d == 4 ? -2 : 0));
            if (sea < 0 || sea > 0.3) return false;
        }
        return true;
    }

    /** How near the nearest gate is: 1 beside it, 0 from {@code reach} blocks away. */
    double nearness(double x, double z, int reach) {
        double near = reach;
        for (Placed p : near((long) x - reach, (long) z - reach, (long) x + reach, (long) z + reach, 0)) near = Math.min(near, Math.hypot(p.gate.x() - x, p.gate.z() - z));
        return 1 - near / reach;
    }

    /** Gates whose place comes within {@code margin} of a box. */
    private List<Placed> near(long x0, long z0, long x1, long z1, int margin) {
        List<Placed> found = null;
        for (Placed p : fixed) if (p.near(x0, z0, x1, z1, margin)) (found == null ? found = new ArrayList<>(2) : found).add(p);
        for (long j = Math.floorDiv(z0 - margin, APART); j <= Math.floorDiv(z1 + margin, APART); j++)
            for (long i = Math.floorDiv(x0 - margin, APART); i <= Math.floorDiv(x1 + margin, APART); i++) {
                for (Placed p : square((int) i, (int) j)) if (p.near(x0, z0, x1, z1, margin)) (found == null ? found = new ArrayList<>(2) : found).add(p);
            }
        return found == null ? List.of() : found;
    }

    private List<Placed> region(int x, int z) {
        int i = Math.floorDiv(x, REGION), j = Math.floorDiv(z, REGION);
        Region known = last.get();
        if (known == null || known.i != i || known.j != j)
            last.set(known = new Region(i, j, near((long) i * REGION, (long) j * REGION, (i + 1L) * REGION - 1, (j + 1L) * REGION - 1, SEEK + REACH)));
        return known.gates;
    }

    @Override public Gates.Gate at(int x, int z) {
        for (Placed p : region(x, z)) if (hall(p).distance(x, z) < GateHall.LAND) return p.gate;
        return null;
    }

    @Override public List<Gates.Gate> halts(int x0, int z0, int x1, int z1) {
        long s = SCALE;
        return near(x0 * s, z0 * s, (x1 + 1) * s - 1, (z1 + 1) * s - 1, 0).stream().map(p -> p.gate).toList();
    }

    /** Roughly, from the coarsest map: it is asked for gates up to 80 km away. */
    @Override public int height(Gates.Gate gate) { return (int) land.surface(4, gate.x(), gate.z()); }

    @Override public BlockPos findTear(Gates.Gate gate) {
        Placed p = placed(gate);
        return p == null ? null : hall(p).tear();
    }

    @Override public List<Gates.Gate> nearStations() { return towards.stream().map(p -> p.gate).toList(); }

    @Override public List<Gates.Gate> about(int x0, int z0, int x1, int z1) { return near(x0, z0, x1, z1, 0).stream().map(p -> p.gate).toList(); }

    // The hall's ground --------------------------------------------------------------------------

    private GateHall hall(Placed p) {
        GateHall known = p.hall;
        if (known != null) return known;
        // The best of some places about: dry, then out of the ruins, then level.
        Land.Sample s = samples.get();
        RandomSource r = RandomSource.create(seed ^ HashCommon.mix(BlockPos.asLong(p.gate.x(), 1, p.gate.z())));
        double least = Double.MAX_VALUE;
        int bx = 0, bz = 0, base = 0;
        for (int n = 0; n < 40; n++) {
            double turn = n * 2.399963, off = p.seek * Math.sqrt(n / 40.0);
            int x = p.gate.x() + (int) (off * Math.cos(turn)), z = p.gate.z() + (int) (off * Math.sin(turn));
            double[] h = new double[49];
            int wet = 0;
            for (int k = 0; k < h.length; k++) {
                land.at(COARSE, x + (k % 7 - 3) * 17, z + (k / 7 - 3) * 17, s);
                if (!Double.isNaN(s.water)) wet++;
                h[k] = Double.isNaN(s.water) ? s.ground : s.water + 2;
            }
            Arrays.sort(h);
            double ruins = 0;
            for (int k = 0; k < 9; k++) ruins += Math.clamp(towns.get().inside(x + (k % 3 - 1) * 60, z + (k / 3 - 1) * 60) - 0.6, 0, 1);
            double score = wet * 60 + ruins * 40 + (tether.get().passes(x, z, GateHall.LAND + 70) ? 5000 : 0) + (h[44] - h[4]) + off / 60;
            if (score < least) { least = score; bx = x; bz = z; base = (int) Math.round(h[24]); }
        }
        return p.hall = new GateHall(bx, bz, base, r.nextLong(), noise, roads.nearest(bx, bz, 700), climate.apply(bx, bz), (x, z) -> land.surface(0, x, z));
    }

    /** The hall whose pit or rim a column lies on: there the land is dry, whatever the map says. */
    boolean dug(int x, int z) {
        for (Placed p : region(x, z)) if (hall(p).distance(x, z) < GateHall.LAND) return true;
        return false;
    }

    /** Ground height at a column once halls are dug. */
    double level(int x, int z, double height) {
        for (Placed p : region(x, z)) height = hall(p).ground(x, z, height);
        return height;
    }

    /** What the ground about a hall is made of, or null where the land has its own. */
    BlockState ground(int x, int z, BlockState natural) {
        for (Placed p : region(x, z)) {
            BlockState state = hall(p).cover(x, z, natural);
            if (state != null) return state;
        }
        return null;
    }

    /** How far along a highway a gate makes itself felt. */
    private static final int LEADS = 2600;
    private final ThreadLocal<Region> leading = new ThreadLocal<>();

    /** How strongly the highways here lead to a gate, from 0 where none is near to 1 beside one. */
    double leads(int x, int z) {
        int i = Math.floorDiv(x, REGION), j = Math.floorDiv(z, REGION);
        Region known = leading.get();
        if (known == null || known.i != i || known.j != j)
            leading.set(known = new Region(i, j, near((long) i * REGION, (long) j * REGION, (i + 1L) * REGION - 1, (j + 1L) * REGION - 1, LEADS)));
        double most = 0;
        for (Placed p : known.gates) most = Math.max(most, 1 - Math.hypot(p.gate.x() - x, p.gate.z() - z) / LEADS);
        return most;
    }

    /** The share of trees that still stand near a hall. */
    double trees(int x, int z) {
        double share = 1;
        for (Placed p : region(x, z)) share = Math.min(share, hall(p).trees(x, z));
        return share;
    }

    // Travel -------------------------------------------------------------------------------------

    private Placed placed(Gates.Gate gate) {
        for (Placed p : near(gate.x(), gate.z(), gate.x(), gate.z(), 0)) if (p.gate.equals(gate)) return p;
        return null;
    }

    @Override public BlockPos tear(Gates.Gate gate) {
        Placed p = placed(gate);
        return p == null || p.hall == null ? null : p.hall.tear();
    }

    /** Where travellers step out, being worked out: it reads maps, which may first have to come over the network. */
    private final ConcurrentHashMap<Gates.Gate, CompletableFuture<GateHall>> ahead = new ConcurrentHashMap<>();

    @Override public Vec3 arrival(ServerLevel level, Gates.Gate gate) {
        if (!(CubicLevel.of(level) instanceof ServerCubeWorld cubes)) return null;
        CompletableFuture<GateHall> asked = ahead.computeIfAbsent(gate, key -> CompletableFuture.supplyAsync(() -> {
            Placed p = placed(gate);
            if (p == null || !CubicPortals.ready(cubes, gate.x(), gate.z())) return null;
            GateHall hall = hall(p);
            return CubicPortals.ready(cubes, hall.exit().getX(), hall.exit().getZ()) ? hall : null;
        }, Util.ioPool()));
        if (!asked.isDone()) return null;
        GateHall hall = asked.isCompletedExceptionally() ? null : asked.join();
        if (hall == null) {
            ahead.remove(gate, asked);
            return null;
        }
        BlockPos feet = hall.exit();
        // Every one of them is asked for before any is waited on.
        if (!(cubes.readyAround(feet) & cubes.readyAround(hall.tear()) & cubes.chunkLoaded(feet.getX(), feet.getZ()))) return null;
        ahead.remove(gate, asked);
        return Vec3.atBottomCenterOf(feet);
    }

    // Blocks -------------------------------------------------------------------------------------

    private List<Placed> halls(int x0, int z0, int x1, int z1) {
        List<Placed> close = x1 - x0 < REGION && Math.floorDiv(x0, REGION) == Math.floorDiv(x1, REGION) && Math.floorDiv(z0, REGION) == Math.floorDiv(z1, REGION)
                ? region(x0, z0) : near(x0, z0, x1, z1, SEEK + REACH);
        if (close.isEmpty()) return close;
        return close.stream().filter(p -> {
            GateHall h = hall(p);
            return h.x - GateHall.WIDE <= x1 && h.x + GateHall.WIDE >= x0 && h.z - GateHall.WIDE <= z1 && h.z + GateHall.WIDE >= z0;
        }).toList();
    }

    @Override public int skyTop(int x, int z) {
        int top = NOTHING;
        for (Placed p : halls(x, z, x, z)) top = Math.max(top, p.hall.roof(x, z));
        return top;
    }

    @Override public int top(int x0, int z0, int x1, int z1) {
        int top = NOTHING;
        for (Placed p : halls(x0, z0, x1, z1)) top = Math.max(top, p.hall.top());
        return top;
    }

    @Override public boolean covers(int x, int z) {
        for (Placed p : region(x, z)) if (hall(p).distance(x, z) < GateHall.LAND + 60) return true;
        return false;
    }

    @Override public void place(LevelChunkSection section, int cx, int cy, int cz, List<CompoundTag> blockEntities, List<CompoundTag> entities) {
        for (Placed p : halls(cx << 4, cz << 4, (cx << 4) + 15, (cz << 4) + 15)) p.hall.place(section, cx, cy, cz, blockEntities, Gates.isAwake(p.gate));
    }

    @Override public void far(int level, int x0, int y0, int z0, int height, Voxels out) {
        int wide = 16 << level;
        for (Placed p : halls(x0, z0, x0 + wide - 1, z0 + wide - 1)) p.hall.far(level, x0, y0, z0, height, out);
    }
}
