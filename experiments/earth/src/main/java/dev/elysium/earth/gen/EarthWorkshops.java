package dev.elysium.earth.gen;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.elysium.earth.town.Decay;
import io.github.pirut.chunks3.gen.Built;
import it.unimi.dsi.fastutil.HashCommon;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiFunction;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Where the {@link Workshop}s of a world are: alone in the country, most of them a little way off an old highway, whose
 * line the kingdoms after the old world still travelled (data/workshops.json). Neighbouring squares never show the same
 * machine, so whoever follows a road finds a new one each time. Without Create there are none.
 *
 * <p>One can also be asked for, to be looked at: -Delysium.earth.workshops=x,z,seed;x,z,seed,machine
 */
public final class EarthWorkshops implements Built {
    private static final JsonObject DATA = read();
    private static final int APART = DATA.get("apart").getAsInt();
    private static final double SHARE = DATA.get("share").getAsDouble(), LONELY = DATA.get("lonely").getAsDouble(), FLAT = DATA.get("flat").getAsDouble();
    /** Half the width of the ground looked at, and the tile levels to judge it by. */
    static final int COARSE = 1;
    private static final int GROUND = 21, ROUGH = 3, TRIES = 20, REGION = 512, FARTHEST = 3;

    private static JsonObject read() {
        try (var in = new InputStreamReader(EarthWorkshops.class.getResourceAsStream("/elysium_earth/workshops.json"), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(in).getAsJsonObject();
        } catch (IOException broken) {
            throw new UncheckedIOException(broken);
        }
    }

    private final Land land;
    private final Noise noise;
    private final OldRoads roads;
    private final BiFunction<Integer, Integer, Decay> climate;
    private final EarthCourts.Free free;
    private final long seed;
    private final List<String[]> wanted = new ArrayList<>();
    private volatile List<Workshop> asked;
    private final ConcurrentHashMap<Long, List<Workshop>> squares = new ConcurrentHashMap<>();
    private final ThreadLocal<Land.Sample> samples = ThreadLocal.withInitial(Land.Sample::new);
    private record Region(int i, int j, List<Workshop> shops) {}
    private final ThreadLocal<Region> last = new ThreadLocal<>();
    private final boolean create = Workshop.known("create:mechanical_press");

    EarthWorkshops(Land land, Noise noise, OldRoads roads, BiFunction<Integer, Integer, Decay> climate, EarthCourts.Free free, long seed) {
        this.land = land; this.noise = noise; this.roads = roads; this.climate = climate; this.free = free; this.seed = seed;
        for (String one : System.getProperty("elysium.earth.workshops", "").split(";")) if (!one.isBlank()) wanted.add(one.trim().split(","));
    }

    private static List<String> strings(JsonArray of) { List<String> all = new ArrayList<>(); for (JsonElement e : of) all.add(e.getAsString()); return List.copyOf(all); }

    /** What a machine was making, by weight and climate. */
    static Workshop.Trade trade(Workshop.Machine machine, Decay decay, RandomSource r) {
        JsonArray all = DATA.getAsJsonObject("trades").getAsJsonArray(machine.id());
        double[] weight = new double[all.size()];
        double sum = 0;
        for (int n = 0; n < weight.length; n++) {
            JsonObject t = all.get(n).getAsJsonObject();
            double dry = t.has("dry") ? t.get("dry").getAsDouble() : 1, wet = t.has("wet") ? t.get("wet").getAsDouble() : 1, dust = Math.clamp(decay.dust() * 1.6 - 0.2, 0, 1);
            sum += weight[n] = t.get("weight").getAsDouble() * (dry * dust + wet * (1 - dust));
        }
        double roll = r.nextDouble() * sum;
        int pick = 0;
        while (pick < weight.length - 1 && (roll -= weight[pick]) >= 0) pick++;
        JsonObject t = all.get(pick).getAsJsonObject();
        return new Workshop.Trade(strings(t.getAsJsonArray("in")), strings(t.getAsJsonArray("out")), t.has("held") ? t.get("held").getAsString() : null, t.has("heated"));
    }

    /** Steps of 1 and 3 through the machines: all eight squares about one hold others than its own. */
    private Workshop.Machine machine(int i, int j) {
        Workshop.Machine[] all = Workshop.Machine.values();
        return all[Math.floorMod(i + 3 * j + (int) (seed ^ seed >>> 32), all.length)];
    }

    /** The middle height of the ground a hall would stand on, or null where it is too steep or wet. */
    private Integer lie(int level, int x, int z, double most) {
        Land.Sample s = samples.get();
        double[] h = new double[25];
        for (int k = 0; k < h.length; k++) {
            land.at(level, x + (k % 5 - 2) * GROUND / 2, z + (k / 5 - 2) * GROUND / 2, s);
            // A creek could run between two samples: none may come within a sample's step.
            if (!Double.isNaN(s.water) || s.bank < GROUND / 2 + 2) return null;
            h[k] = s.ground;
        }
        java.util.Arrays.sort(h);
        return Math.max(h[23] - h[12], h[12] - h[1]) > most || h[0] < land.sea + 4 ? null : (int) Math.round(h[12]);
    }

    private List<Workshop> square(int i, int j) {
        return Squares.of(squares, (long) i << 32 | j & 0xFFFFFFFFL, key -> {
            RandomSource r = RandomSource.create(seed ^ HashCommon.mix(key * 0x9E3779B97F4A7C15L + 0x574F524BL));
            if (r.nextDouble() >= SHARE) return List.of();
            boolean lonely = r.nextDouble() < LONELY;
            int margin = APART / 8, x0 = i * APART + margin, z0 = j * APART + margin, size = APART - 2 * margin;
            for (int n = 0; n < TRIES; n++) {
                int[] on = roads.pick(x0, z0, size, r);
                int x, z, facing;
                if (on != null) {
                    double len = Math.max(1, Math.hypot(on[2], on[3])), off = (r.nextBoolean() ? 1 : -1) * (48 + r.nextInt(90)), nx = -on[3] / len * off, nz = on[2] / len * off;
                    x = on[0] + (int) nx; z = on[1] + (int) nz;
                    // The door looks to the road.
                    facing = Math.abs(nx) > Math.abs(nz) ? (nx < 0 ? 0 : 2) : (nz < 0 ? 1 : 3);
                } else {
                    if (!lonely) return List.of();
                    x = x0 + r.nextInt(size); z = z0 + r.nextInt(size); facing = r.nextInt(4);
                }
                if (lie(ROUGH, x, z, 3 * FLAT) == null) continue;
                Integer base = lie(COARSE, x, z, FLAT);
                if (base == null || !free.at(x, z, 32)) continue;
                return List.of(raise(x, z, base, facing, machine(i, j), r.nextLong()));
            }
            return List.of();
        });
    }

    private Workshop raise(int x, int z, int base, int facing, Workshop.Machine machine, long seed) {
        Decay decay = climate.apply(x, z);
        Workshop shop = new Workshop(x, z, base, facing, machine, trade(machine, decay, RandomSource.create(seed ^ 0x5452414445L)), seed, noise, decay);
        if (!wanted.isEmpty()) System.out.println("[workshops] " + x + " " + z + " floor " + base + " " + shop.plan() + ", seen from " + shop.views());
        return shop;
    }

    private List<Workshop> asked() {
        List<Workshop> known = asked;
        if (known != null) return known;
        synchronized (this) {
            if (asked != null) return asked;
            List<Workshop> made = new ArrayList<>();
            for (String[] w : wanted) {
                int x = Integer.parseInt(w[0]), z = Integer.parseInt(w[1]);
                long s = Long.parseLong(w[2]) * 0x9E3779B97F4A7C15L;
                Land.Sample at = samples.get();
                land.at(COARSE, x, z, at);
                Workshop.Machine machine = w.length > 3 ? Workshop.Machine.valueOf(w[3].toUpperCase(java.util.Locale.ROOT)) : Workshop.Machine.values()[(int) Math.floorMod(Long.parseLong(w[2]), 8L)];
                made.add(raise(x, z, (int) Math.round(at.ground), (int) (s >>> 40) & 3, machine, s));
            }
            return asked = List.copyOf(made);
        }
    }

    private List<Workshop> near(long x0, long z0, long x1, long z1, int margin) {
        if (!create) return List.of();
        List<Workshop> found = null;
        for (Workshop c : asked()) if (c.x - margin <= x1 && c.x + margin >= x0 && c.z - margin <= z1 && c.z + margin >= z0) (found == null ? found = new ArrayList<>(1) : found).add(c);
        for (long j = Math.floorDiv(z0 - margin, APART); j <= Math.floorDiv(z1 + margin, APART); j++)
            for (long i = Math.floorDiv(x0 - margin, APART); i <= Math.floorDiv(x1 + margin, APART); i++)
                for (Workshop c : square((int) i, (int) j)) if (c.x - margin <= x1 && c.x + margin >= x0 && c.z - margin <= z1 && c.z + margin >= z0) (found == null ? found = new ArrayList<>(1) : found).add(c);
        return found == null ? List.of() : found;
    }

    /** Those whose place is within a box, as where they stand and what they hold: for tests and maps. */
    public List<BlockPos> about(int x0, int z0, int x1, int z1) { return near(x0, z0, x1, z1, 0).stream().map(Workshop::works).toList(); }
    /** What stands at a place that {@link #about} gave. */
    public String what(BlockPos works) { return near(works.getX(), works.getZ(), works.getX(), works.getZ(), Workshop.WIDE).stream().map(w -> w.machine.id() + ";" + w.trade.in() + ";" + w.trade.out() + ";" + w.trade.held() + ";" + w.trade.heated()).findFirst().orElse(""); }

    /** Workshops that may reach a column: terrain asks for neighbouring columns in turn. */
    private List<Workshop> here(int x, int z) {
        int i = Math.floorDiv(x, REGION), j = Math.floorDiv(z, REGION);
        Region known = last.get();
        if (known == null || known.i != i || known.j != j)
            last.set(known = new Region(i, j, near((long) i * REGION, (long) j * REGION, (i + 1L) * REGION - 1, (j + 1L) * REGION - 1, Workshop.WIDE + 4)));
        return known.shops;
    }

    private List<Workshop> over(int x0, int z0, int x1, int z1) {
        List<Workshop> close = x1 - x0 < REGION && Math.floorDiv(x0, REGION) == Math.floorDiv(x1, REGION) && Math.floorDiv(z0, REGION) == Math.floorDiv(z1, REGION)
                ? here(x0, z0) : near(x0, z0, x1, z1, Workshop.WIDE);
        if (close.isEmpty()) return close;
        int w = Workshop.WIDE;
        return close.stream().filter(c -> c.x - w <= x1 && c.x + w >= x0 && c.z - w <= z1 && c.z + w >= z0).toList();
    }

    double level(int x, int z, double height) {
        for (Workshop c : over(x, z, x, z)) height = c.ground(x, z, height);
        return height;
    }

    boolean within(int x, int z, int margin) { return !near(x, z, x, z, margin).isEmpty(); }

    BlockState ground(int x, int z) {
        for (Workshop c : over(x, z, x, z)) {
            BlockState state = c.cover(x, z);
            if (state != null) return state;
        }
        return null;
    }

    double trees(int x, int z) {
        double share = 1;
        for (Workshop c : over(x, z, x, z)) share = Math.min(share, c.trees(x, z));
        return share;
    }

    @Override public int skyTop(int x, int z) {
        int top = NOTHING;
        for (Workshop c : over(x, z, x, z)) top = Math.max(top, c.roof(x, z));
        return top;
    }

    /** Known without building one: no gable or sail stands higher. */
    @Override public int top(int x0, int z0, int x1, int z1) {
        int top = NOTHING;
        for (Workshop c : over(x0, z0, x1, z1)) top = Math.max(top, c.base + 26);
        return top;
    }

    @Override public boolean covers(int x, int z) {
        for (Workshop c : over(x, z, x, z)) if (c.covers(x, z)) return true;
        return false;
    }

    @Override public void place(LevelChunkSection section, int cx, int cy, int cz, List<CompoundTag> blockEntities, List<CompoundTag> entities) {
        for (Workshop c : over(cx << 4, cz << 4, (cx << 4) + 15, (cz << 4) + 15)) c.place(section, cx, cy, cz, blockEntities);
    }

    @Override public int farthest() { return FARTHEST; }

    @Override public void far(int level, int x0, int y0, int z0, int height, Voxels out) {
        int wide = 16 << level;
        for (Workshop c : over(x0, z0, x0 + wide - 1, z0 + wide - 1)) c.far(level, x0, y0, z0, height, out);
    }
}
