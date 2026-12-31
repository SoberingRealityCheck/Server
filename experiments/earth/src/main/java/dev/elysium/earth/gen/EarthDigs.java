package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import io.github.pirut.chunks3.gen.Built;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BiFunction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunkSection;

/**
 * Buried houses ({@link Dig}). A sample to be looked at: they stand only where they are asked for, and a world made
 * without asking has none.
 *
 * <p>-Delysium.earth.digs=x,z,seed;x,z,seed,open     "open" draws one as if dug out to its floor
 */
public final class EarthDigs implements Built {
    private static final int FARTHEST = 1;
    private final Land land;
    private final Noise noise;
    private final BiFunction<Integer, Integer, Decay> climate;
    private final List<int[]> places = new ArrayList<>();
    private final List<Long> seeds = new ArrayList<>();
    private final List<Boolean> open = new ArrayList<>();
    private final ThreadLocal<Land.Sample> samples = ThreadLocal.withInitial(Land.Sample::new);
    private volatile List<Dig> made;

    EarthDigs(Land land, Noise noise, BiFunction<Integer, Integer, Decay> climate) {
        this.land = land; this.noise = noise; this.climate = climate;
        for (String one : System.getProperty("elysium.earth.digs", "").split(";")) {
            if (one.isBlank()) continue;
            String[] w = one.trim().split(",");
            places.add(new int[]{Integer.parseInt(w[0]), Integer.parseInt(w[1])});
            seeds.add(Long.parseLong(w[2]));
            open.add(w.length > 3 && w[3].equals("open"));
        }
    }

    private List<Dig> all() {
        List<Dig> known = made;
        if (known != null) return known;
        synchronized (this) {
            if (made != null) return made;
            List<Dig> digs = new ArrayList<>();
            for (int i = 0; i < places.size(); i++) {
                int[] p = places.get(i);
                Dig dig = new Dig(p[0], p[1], seeds.get(i) * 0x9E3779B97F4A7C15L, open.get(i), noise, climate.apply(p[0], p[1]), this::height);
                System.out.println("[digs] " + p[0] + " " + p[1] + " ground " + dig.base + " " + dig.plan());
                digs.add(dig);
            }
            return made = List.copyOf(digs);
        }
    }

    private double height(double px, double pz) { Land.Sample s = samples.get(); land.at(0, px, pz, s); return s.ground; }

    private List<Dig> near(int x0, int z0, int x1, int z1, int margin) {
        if (places.isEmpty()) return List.of();
        boolean any = false;
        int w = Dig.WIDE + margin;
        for (int[] p : places) any |= p[0] - w <= x1 && p[0] + w >= x0 && p[1] - w <= z1 && p[1] + w >= z0;
        return any ? all().stream().filter(d -> d.x - w <= x1 && d.x + w >= x0 && d.z - w <= z1 && d.z + w >= z0).toList() : List.of();
    }

    /** Everything to be brushed out at the houses about a place, as "x y z table": for tests. */
    public List<String> finds(int x, int z, int reach) { return near(x, z, x, z, reach).stream().flatMap(d -> d.finds().stream()).map(f -> f.x() + " " + f.y() + " " + f.z() + " " + f.table()).toList(); }

    double level(int x, int z, double height) { for (Dig d : near(x, z, x, z, 0)) height = d.ground(x, z, height); return height; }
    boolean within(int x, int z, int margin) { return !near(x, z, x, z, margin).isEmpty(); }
    double trees(int x, int z) { double share = 1; for (Dig d : near(x, z, x, z, 0)) share = Math.min(share, d.trees(x, z)); return share; }
    BlockState ground(int x, int z) {
        for (Dig d : near(x, z, x, z, 0)) { BlockState state = d.cover(x, z); if (state != null) return state; }
        return null;
    }

    @Override public int skyTop(int x, int z) { int top = NOTHING; for (Dig d : near(x, z, x, z, 0)) top = Math.max(top, d.roof(x, z)); return top; }
    @Override public int top(int x0, int z0, int x1, int z1) { int top = NOTHING; for (Dig d : near(x0, z0, x1, z1, 0)) top = Math.max(top, d.summit()); return top; }
    @Override public boolean covers(int x, int z) { for (Dig d : near(x, z, x, z, 0)) if (d.covers(x, z)) return true; return false; }
    @Override public void place(LevelChunkSection section, int cx, int cy, int cz, List<CompoundTag> blockEntities, List<CompoundTag> entities) {
        for (Dig d : near(cx << 4, cz << 4, (cx << 4) + 15, (cz << 4) + 15, 0)) d.place(section, cx, cy, cz, blockEntities);
    }
    @Override public int farthest() { return FARTHEST; }
    /** Nothing of it stands high enough to be seen far off; the pale lines come with the ground. */
    @Override public void far(int level, int x0, int y0, int z0, int height, Voxels out) {}
}
