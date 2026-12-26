package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import io.github.pirut.chunks3.gen.Built;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.function.BiFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * The {@link SunkenCourt}s of a world. For now only where they are asked for, to be looked at before they are spread over
 * the country: -Delysium.earth.courts=x,z,seed;x,z,seed
 */
final class EarthCourts implements Built {
    private record Asked(int x, int z, long seed) {}

    private final List<Asked> asked = new ArrayList<>();
    private final Land land;
    private final Noise noise;
    private final BiFunction<Integer, Integer, Decay> climate;
    private volatile List<SunkenCourt> courts;

    EarthCourts(Land land, Noise noise, BiFunction<Integer, Integer, Decay> climate) {
        this.land = land; this.noise = noise; this.climate = climate;
        for (String one : System.getProperty("elysium.earth.courts", "").split(";")) {
            if (one.isBlank()) continue;
            String[] p = one.trim().split(",");
            asked.add(new Asked(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Long.parseLong(p[2])));
        }
    }

    /** Dug at the middle height of the ground about, when first asked for. */
    private List<SunkenCourt> courts() {
        List<SunkenCourt> known = courts;
        if (known != null) return known;
        synchronized (this) {
            if (courts != null) return courts;
            List<SunkenCourt> made = new ArrayList<>();
            for (Asked a : asked) {
                double[] h = new double[81];
                for (int k = 0; k < h.length; k++) h[k] = land.surface(0, a.x + (k % 9 - 4) * 16, a.z + (k / 9 - 4) * 16);
                Arrays.sort(h);
                SunkenCourt court = new SunkenCourt(a.x, a.z, (int) Math.round(h[36]), a.seed * 0x9E3779B97F4A7C15L, noise, climate.apply(a.x, a.z));
                System.out.println("[courts] " + a.x + " " + a.z + " rim " + court.base + " depth " + court.depth + " " + court.focus + " " + court.plan());
                made.add(court);
            }
            return courts = made;
        }
    }

    private List<SunkenCourt> over(int x0, int z0, int x1, int z1) {
        if (asked.isEmpty()) return List.of();
        int w = SunkenCourt.WIDE + 40;
        return courts().stream().filter(c -> c.x - w <= x1 && c.x + w >= x0 && c.z - w <= z1 && c.z + w >= z0).toList();
    }

    double level(int x, int z, double height) {
        for (SunkenCourt c : over(x, z, x, z)) height = c.ground(x, z, height);
        return height;
    }

    /** Whether the land here is the court's own, and dry whatever the map says. */
    boolean dug(int x, int z) {
        for (SunkenCourt c : over(x, z, x, z)) if (c.covers(x, z)) return true;
        return false;
    }

    BlockState ground(int x, int z, BlockState natural) {
        for (SunkenCourt c : over(x, z, x, z)) {
            BlockState state = c.cover(x, z, natural);
            if (state != null) return state;
        }
        return null;
    }

    double trees(int x, int z) {
        double share = 1;
        for (SunkenCourt c : over(x, z, x, z)) share = Math.min(share, c.trees(x, z));
        return share;
    }

    @Override public int skyTop(int x, int z) {
        int top = NOTHING;
        for (SunkenCourt c : over(x, z, x, z)) top = Math.max(top, c.roof(x, z));
        return top;
    }

    @Override public int top(int x0, int z0, int x1, int z1) {
        int top = NOTHING;
        for (SunkenCourt c : over(x0, z0, x1, z1)) top = Math.max(top, c.top());
        return top;
    }

    @Override public boolean covers(int x, int z) { return dug(x, z); }

    @Override public void place(LevelChunkSection section, int cx, int cy, int cz, List<CompoundTag> blockEntities, List<CompoundTag> entities) {
        for (SunkenCourt c : over(cx << 4, cz << 4, (cx << 4) + 15, (cz << 4) + 15)) c.place(section, cx, cy, cz);
    }

    @Override public void far(int level, int x0, int y0, int z0, int height, Voxels out) {
        int wide = 16 << level;
        for (SunkenCourt c : over(x0, z0, x0 + wide - 1, z0 + wide - 1)) c.far(level, x0, y0, z0, height, out);
    }
}
