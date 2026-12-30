package dev.elysium.earth.gen;

import com.google.gson.JsonArray;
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
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * The tether of the second warp station, which snapped and fell: one broken line from the station's stump west of
 * Albuquerque to the Gulf (bake/bake_tether.py). The course is laid beforehand, a place every 2400 blocks; each stretch
 * between two places is a {@link Tether}, made from the world's seed when someone comes near.
 *
 * <p>It is not in the world yet. -Delysium.earth.tether=all lays all of it, =300-303 only these stretches, torn at both ends.
 */
final class EarthTether implements Built {
    /** The tiles its lie is read from: 16 m, so that near and far agree and a far view fetches nothing fine. */
    private static final int TILES = 2;
    /** Last far level it shows at: voxels of 32 blocks, as wide as it is. */
    private static final int FARTHEST = 5;
    /** How far a stretch can stray from the straight line between its places, scar and all. */
    private static final int STRAY = 620;
    private static final int REGION = 512, APART = 2400;

    private final Land land;
    private final Noise noise;
    private final BiFunction<Integer, Integer, Decay> climate;
    private final long seed;
    private final int[][] course = read();
    private final int first, last;
    private final ConcurrentHashMap<Long, Tether> stretches = new ConcurrentHashMap<>();
    private final ThreadLocal<Land.Sample> samples = ThreadLocal.withInitial(Land.Sample::new);
    private record Region(int i, int j, List<Tether> near) {}
    private final ThreadLocal<Region> region = new ThreadLocal<>();

    EarthTether(Land land, Noise noise, BiFunction<Integer, Integer, Decay> climate, long seed) {
        this.land = land; this.noise = noise; this.climate = climate; this.seed = seed;
        String asked = System.getProperty("elysium.earth.tether", "");
        String[] part = asked.split("-");
        first = asked.isBlank() ? 0 : asked.equals("all") ? 0 : Integer.parseInt(part[0]);
        last = asked.isBlank() ? -1 : asked.equals("all") ? course.length - 2 : Math.min(course.length - 2, Integer.parseInt(part[part.length - 1]));
    }

    private static int[][] read() {
        try (var in = new InputStreamReader(EarthTether.class.getResourceAsStream("/elysium_earth/tether/course.json"), StandardCharsets.UTF_8)) {
            JsonArray all = JsonParser.parseReader(in).getAsJsonArray();
            int[][] course = new int[all.size()][];
            for (int i = 0; i < course.length; i++) course[i] = new int[]{all.get(i).getAsJsonArray().get(0).getAsInt(), all.get(i).getAsJsonArray().get(1).getAsInt()};
            return course;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private double height(double x, double z) {
        Land.Sample s = samples.get();
        land.at(TILES, x, z, s);
        return s.ground;
    }

    /** Where two stretches meet; both must find the same. */
    private Tether.End end(int i, boolean torn) {
        int[] a = course[Math.max(0, i - 1)], b = course[Math.min(course.length - 1, i + 1)];
        double heading = Math.atan2(b[1] - a[1], b[0] - a[0]), sum = 0;
        for (int k = -12; k <= 12; k++) sum += height(course[i][0] + k * 10 * Math.cos(heading), course[i][1] + k * 10 * Math.sin(heading));
        return new Tether.End(course[i][0], sum / 25 + 4.5, course[i][1], heading, torn);
    }

    Tether stretch(int i) {
        return Squares.of(stretches, i, k -> {
            // Slack changes over some tens of kilometres.
            double slack = noise.even(i * (double) APART, 0, 30_000, 7302);
            Tether made = new Tether(end(i, i == first), end(i + 1, i == last), slack, HashCommon.mix(seed ^ (i + 1) * 0x9E3779B97F4A7C15L), this::height, climate.apply(course[i][0], course[i][1]));
            System.out.println("[tether] " + i + " slack " + Math.round(100 * slack) + "% from " + course[i][0] + " " + course[i][1] + ", " + made.x.length + " long, arches "
                    + made.arches.stream().map(a -> (int) made.x[a.at()] + " " + (int) made.y[a.at()] + " " + (int) made.z[a.at()] + " high " + (int) a.height()).toList()
                    + ", breaks " + made.breaks.stream().map(b -> { int at = (int) Math.clamp(b.at(), 0, made.x.length - 1); return (int) made.x[at] + " " + (int) made.y[at] + " " + (int) made.z[at]; }).toList());
            return made;
        });
    }

    /** Blocks from a place to the straight line between two places of the course. */
    private double off(int i, double x, double z) {
        double ax = course[i][0], az = course[i][1], dx = course[i + 1][0] - ax, dz = course[i + 1][1] - az, t = Math.clamp(((x - ax) * dx + (z - az) * dz) / (dx * dx + dz * dz), 0, 1);
        return Math.hypot(ax + t * dx - x, az + t * dz - z);
    }

    private List<Tether> near(int x0, int z0, int x1, int z1) {
        List<Tether> found = List.of();
        double mx = (x0 + (double) x1) / 2, mz = (z0 + (double) z1) / 2, reach = STRAY + Math.hypot(x1 - x0, z1 - z0) / 2;
        for (int i = first; i <= last; i++) {
            // The course runs east: most of it is ruled out at a glance.
            if (course[i + 1][0] < x0 - STRAY - APART || course[i][0] > x1 + STRAY + APART || off(i, mx, mz) > reach) continue;
            if (found.isEmpty()) found = new ArrayList<>(2);
            found.add(stretch(i));
        }
        return found;
    }

    private List<Tether> here(int x, int z) {
        int i = Math.floorDiv(x, REGION), j = Math.floorDiv(z, REGION);
        Region known = region.get();
        if (known == null || known.i != i || known.j != j) region.set(known = new Region(i, j, near(i * REGION, j * REGION, (i + 1) * REGION - 1, (j + 1) * REGION - 1)));
        return known.near;
    }

    private List<Tether> over(int x0, int z0, int x1, int z1) {
        return Math.floorDiv(x0, REGION) == Math.floorDiv(x1, REGION) && Math.floorDiv(z0, REGION) == Math.floorDiv(z1, REGION) ? here(x0, z0) : near(x0, z0, x1, z1);
    }

    /** Whether something else built at a place could stand in its way. Asks no map. */
    boolean within(int x, int z, int margin) {
        for (int i = first; i <= last; i++) if (Math.abs(course[i][0] - x) < STRAY + APART + margin && off(i, x, z) < STRAY + margin) return true;
        return false;
    }

    double level(int x, int z, double height) {
        for (Tether t : here(x, z)) height = t.level(x, z, height, noise);
        return height;
    }

    /** None grow through it; in its trench, where water gathers, they stand closer. */
    double trees(int x, int z) {
        double away = 1e9;
        for (Tether t : here(x, z)) away = Math.min(away, t.away(x, z));
        return away < 21 ? 0 : away < 60 ? 1.5 : 1;
    }

    @Override public int skyTop(int x, int z) {
        int best = NOTHING;
        for (Tether t : here(x, z)) {
            int top = t.top(x, z, x, z);
            if (top == Integer.MIN_VALUE || top <= best) continue;
            int bottom = t.bottom(x, z, x, z), at = (z & 15) << 4 | x & 15;
            search: for (int cy = top >> 4; cy >= bottom >> 4; cy--) {
                BlockState[] cube = t.cube(x >> 4, cy, z >> 4);
                if (cube.length > 0) for (int y = 15; y >= 0; y--) {
                    BlockState s = cube[y << 8 | at];
                    if (s != null && s.canOcclude()) { best = Math.max(best, (cy << 4) + y); break search; }
                }
            }
        }
        return best;
    }

    @Override public int top(int x0, int z0, int x1, int z1) {
        int top = NOTHING;
        for (Tether t : over(x0, z0, x1, z1)) top = Math.max(top, t.top(x0, z0, x1, z1));
        return top;
    }

    @Override public boolean covers(int x, int z) {
        for (Tether t : here(x, z)) if (t.away(x, z) < 40) return true;
        return false;
    }

    @Override public void place(LevelChunkSection section, int cx, int cy, int cz, List<CompoundTag> blockEntities, List<CompoundTag> entities) {
        for (Tether t : over(cx << 4, cz << 4, (cx << 4) + 15, (cz << 4) + 15)) {
            BlockState[] cube = t.cube(cx, cy, cz), under = t.cube(cx, cy - 1, cz);
            for (int i = 0; i < 4096; i++) {
                BlockState s = cube.length == 0 ? null : cube[i];
                int x = i & 15, y = i >> 8, z = i >> 4 & 15;
                if (s == null || s.is(net.minecraft.world.level.block.Blocks.VINE)) {
                    if (!section.getBlockState(x, y, z).isAir()) continue;
                    BlockState below = y > 0 ? cube.length == 0 ? null : cube[i - 256] : under.length == 0 ? null : under[i + 15 * 256];
                    BlockState plant = t.over(below, (cx << 4) + x, (cy << 4) + y - 1, (cz << 4) + z);
                    if (plant != null) s = plant;
                }
                if (s != null) section.setBlockState(x, y, z, s, false);
            }
        }
    }

    @Override public int farthest() { return FARTHEST; }

    @Override public void far(int level, int x0, int y0, int z0, int height, Voxels out) {
        int v = 1 << level, wide = 16 * v;
        for (Tether t : over(x0, z0, x0 + wide - 1, z0 + wide - 1)) {
            if (v > 2) { t.far(v, x0, y0, z0, height, out); continue; }
            int top = t.top(x0, z0, x0 + wide - 1, z0 + wide - 1);
            if (top == Integer.MIN_VALUE) continue;
            int bottom = t.bottom(x0, z0, x0 + wide - 1, z0 + wide - 1);
            for (int cx = x0 >> 4; cx <= x0 + wide - 1 >> 4; cx++) for (int cz = z0 >> 4; cz <= z0 + wide - 1 >> 4; cz++)
                for (int cy = Math.max(bottom, y0) >> 4; cy <= Math.min(top, y0 + height * v - 1) >> 4; cy++) {
                    BlockState[] cube = t.cube(cx, cy, cz);
                    if (cube.length > 0) for (int i = 0; i < 4096; i++) {
                        BlockState s = cube[i];
                        if (s == null || !s.canOcclude()) continue;
                        int vx = Math.floorDiv((cx << 4) + (i & 15) - x0, v), vy = Math.floorDiv((cy << 4) + (i >> 8) - y0, v), vz = Math.floorDiv((cz << 4) + (i >> 4 & 15) - z0, v);
                        if (vx >= 0 && vx < 16 && vz >= 0 && vz < 16 && vy >= 0 && vy < height) out.set(vx, vy, vz, s);
                    }
                }
        }
    }
}
