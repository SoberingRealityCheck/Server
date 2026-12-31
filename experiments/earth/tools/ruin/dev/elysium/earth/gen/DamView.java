package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The old dams of a stretch of real land and the keeps on them, from map tiles in a folder, without the game:
 *   DamView TILES LON:LAT X,Z OUT.png COLUMNS SEED[;SEED]... [dist,height,turn,pitch]...
 * says what stands within 600 blocks of X,Z, walks the keep from the end of its street and counts what hangs on nothing,
 * and pictures it as {@link RuinView} does, with turn 0 looking at the drop. -Dreach and -Dtall as there.
 * -Dsurvey=FILE instead tries every x,z in a file, one to a line, dams and crossings alike.
 * -Dcrossing=true does the same for the old highway crossing within 100 blocks, with turn 0 looking along the lower road.
 */
final class DamView {
    public static void main(String[] a) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        String[] ll = a[1].split(":"), at = a[2].split(","), seeds = a[5].split(";");
        Decay decay = Decay.at(Double.parseDouble(ll[0]), Double.parseDouble(ll[1]));
        int mx = Integer.parseInt(at[0]), mz = Integer.parseInt(at[1]), columns = Integer.parseInt(a[4]), n = 0;
        Land land = new Land(new TileSource.Folder(Path.of(a[0])), 0, 1, (px, pz) -> 0.5);
        var samples = ThreadLocal.withInitial(Land.Sample::new);
        String[] views = java.util.Arrays.copyOfRange(a, 6, a.length);
        int count = seeds.length * views.length;
        BufferedImage sheet = new BufferedImage(RuinView.W * columns, RuinView.H * Math.max(1, (count + columns - 1) / columns), BufferedImage.TYPE_INT_RGB);
        for (String seed : seeds) {
            long own = Long.parseLong(seed);
            Noise noise = new Noise(own);
            EarthPower.World world = new EarthPower.World() {
                @Override public int surface(int x, int z) { Land.Sample s = samples.get(); land.at(0, x + 0.5, z + 0.5, s); return (int) Math.round(s.ground); }
                @Override public double land(int level, double x, double z) { Land.Sample s = samples.get(); land.at(level, x, z, s); return s.ground; }
                @Override public double water(int level, double x, double z) { Land.Sample s = samples.get(); land.at(level, x, z, s); return s.water; }
                @Override public Decay decay(int x, int z) { return decay; }
                @Override public boolean free(int x, int z) { return true; }
                @Override public boolean clear(int x, int z) { return true; }
                @Override public boolean older(int x, int z, int reach) { return false; }
                @Override public double dark(int x, int z) { return Double.parseDouble(System.getProperty("dark", "0")); }
                @Override public boolean unbuilt(int x, int z) { return true; }
            };
            if (System.getProperty("survey") != null) { survey(world, noise, own); continue; }
            Ruin keep;
            double[] mid, out;
            java.util.function.BiFunction<Integer, Integer, BlockState> face = (x, z) -> null;
            if (Boolean.getBoolean("crossing")) {
                var found = new EarthCrossings(world, noise, (px, pz, r) -> false, own).crossings(mx - 100, mz - 100, mx + 100, mz + 100);
                if (found.isEmpty()) { System.out.println("no crossing here"); continue; }
                Overpass o = found.stream().min(java.util.Comparator.comparingDouble(c -> Math.hypot(c.x - mx, c.z - mz))).get();
                keep = o;
                double[] a0 = o.point(0, 0), a1 = o.point(0, 10);
                mid = new double[]{a0[0], a0[1], o.base + 5}; out = a1;
            } else {
                EarthDams dams = new EarthDams(world, noise, own);
            List<EarthDams.Dam> found = dams.dams(mx - 600, mz - 600, mx + 600, mz + 600);
            if (found.isEmpty()) System.out.println("no concrete dam here");
            for (var d : found) System.out.println("dam " + d.id() + " high " + d.high() + " crest " + (int) d.crest().length() + " by " + d.crest().half() * 2 + (d.keep() == null ? ", not held" : ""));
            var held = found.stream().filter(d -> d.keep() != null).findFirst();
            if (held.isEmpty()) continue;
            DamKeep k = held.get().keep();
            keep = k; face = dams::cover;
            mid = k.view(k.towerAt(), 0); out = k.view(k.towerAt(), 10);
            }
            long start = System.nanoTime();
            Masonry made = keep.blocks();
            System.out.println(made.cubes().values().stream().mapToInt(List::size).sum() + " blocks in " + (System.nanoTime() - start) / 1000000 + " ms");
            walk(keep, made);
            var cover0 = face;
            int ox = (int) mid[0], oz = (int) mid[1], base = (int) mid[2], r = RuinView.REACH;
            int[] cells = new int[4 * r * r * (RuinView.DEEP + RuinView.TALL)];
            BlockState soil = (decay.dust() > 0.45 ? Blocks.SAND : Blocks.GRASS_BLOCK).defaultBlockState();
            IntStream.range(-r, r).parallel().forEach(z -> { for (int x = -r; x < r; x++) {
                Land.Sample s = samples.get();
                land.at(0, ox + x + 0.5, oz + z + 0.5, s);
                int g = (int) Math.round(s.ground), w = Double.isNaN(s.water) ? -9999 : (int) Math.round(s.water);
                BlockState cover = cover0.apply(ox + x, oz + z);
                for (int y = -RuinView.DEEP; y < RuinView.TALL && y + base <= Math.max(g, w); y++)
                    cells[RuinView.at(x, y, z)] = RuinView.colour(y + base > g ? Blocks.WATER.defaultBlockState() : cover != null ? cover : y + base == g ? soil : Blocks.STONE.defaultBlockState());
            } });
            for (var cube : made.cubes().values()) for (var b : cube) if (RuinView.inside(b.x() - ox, b.y() - base, b.z() - oz)) cells[RuinView.at(b.x() - ox, b.y() - base, b.z() - oz)] = b.state().isAir() ? 0 : RuinView.colour(b.state());
            double facing = Math.toDegrees(Math.atan2(out[1] - mid[1], out[0] - mid[0]));
            for (String view : views) {
                double[] v = java.util.Arrays.stream(view.split(",")).mapToDouble(Double::parseDouble).toArray();
                v[2] += facing;
                sheet.createGraphics().drawImage(RuinView.view(cells, 0, v), RuinView.W * (n % columns), RuinView.H * (n / columns), null);
                n++;
            }
        }
        if (count > 0) ImageIO.write(sheet, "png", new java.io.File(a[3]));
        System.exit(0);
    }

    /** Measures what stands at every x,z in the file -Dsurvey names, builds each keep and says which failed. */
    private static void survey(EarthPower.World world, Noise noise, long seed) throws java.io.IOException {
        var dams = new EarthDams(world, noise, seed);
        var crossings = new EarthCrossings(world, noise, (px, pz, r) -> false, seed);
        int places = 0, faced = 0, failed = 0;
        for (String line : java.nio.file.Files.readAllLines(Path.of(System.getProperty("survey")))) {
            String[] p = line.split(",");
            int x = Integer.parseInt(p[0]), z = Integer.parseInt(p[1]);
            places++;
            try {
                for (var d : dams.dams(x - 5, z - 5, x + 5, z + 5)) { faced++; if (d.keep() != null) walk(d.keep(), d.keep().blocks()); }
                for (Overpass o : crossings.crossings(x - 5, z - 5, x + 5, z + 5)) walk(o, o.blocks());
            } catch (RuntimeException broken) { failed++; System.out.println("FAILED at " + line + " " + broken + " " + broken.getStackTrace()[0]); }
        }
        System.out.println(places + " places, " + faced + " concrete dams, " + failed + " failed");
    }

    private static void walk(Ruin k, Masonry made) {
        var solid = new HashSet<BlockPos>();
        var half = new HashSet<BlockPos>();
        int loose = 0, all = 0;
        var left = new it.unimi.dsi.fastutil.longs.LongOpenHashSet();
        var queue = new it.unimi.dsi.fastutil.longs.LongArrayFIFOQueue();
        var air = new HashSet<BlockPos>();
        for (var cube : made.cubes().values()) for (var b : cube) {
            BlockPos p = new BlockPos(b.x(), b.y(), b.z());
            if (b.state().isAir()) { air.add(p); continue; }
            all++;
            double high = b.state().getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).max(net.minecraft.core.Direction.Axis.Y);
            if (high > 0.6) solid.add(p); else if (b.state().getBlock() instanceof SlabBlock) half.add(p);
            if (b.y() <= k.dug(b.x(), b.z()) + 1) queue.enqueue(BlockPos.asLong(b.x(), b.y() - k.base, b.z())); else left.add(BlockPos.asLong(b.x(), b.y() - k.base, b.z()));
        }
        while (!queue.isEmpty()) { long q = queue.dequeueLong(); for (var d : net.minecraft.core.Direction.values()) { long next = BlockPos.offset(q, d); if (left.remove(next)) queue.enqueue(next); } }
        loose = left.size();
        java.util.function.Predicate<BlockPos> full = p -> solid.contains(p) || !air.contains(p) && p.getY() <= k.dug(p.getX(), p.getZ()), stands = p -> full.test(p.below()) || half.contains(p.below());
        // A half step is stood on from the block over it as well as in it.
        int[] s = k.approach();
        BlockPos at = new BlockPos(k.x + s[0], k.dug(k.x + s[0], k.z + s[1]) + 5, k.z + s[1]);
        while (!stands.test(at)) at = at.below();
        var seen = new HashSet<BlockPos>(); var todo = new ArrayDeque<BlockPos>();
        seen.add(at); todo.add(at);
        while (!todo.isEmpty()) {
            BlockPos p = todo.poll();
            for (var d : net.minecraft.core.Direction.Plane.HORIZONTAL) for (int up = 1; up >= -3; up--) {
                BlockPos q = p.relative(d).above(up);
                if (!stands.test(q) || full.test(q) || full.test(q.above()) || up > 0 && full.test(p.above(2)) || up < 0 && full.test(p.relative(d).above()) || Math.hypot(q.getX() - k.x, q.getZ() - k.z) > k.wide + 5 || !seen.add(q)) continue;
                todo.add(q);
            }
        }
        if (Boolean.getBoolean("plan") && k.landmarks().containsKey("ground hall")) {
            // The way about the ground hall, floor by floor: # stands in the way, o can be reached, . is empty but cannot.
            int[] m = k.landmarks().get("ground hall");
            for (int y = m[1]; y < m[1] + Integer.getInteger("up", 4); y++) { System.out.println("y " + y); for (int z = -16; z <= 16; z++) { StringBuilder row = new StringBuilder(); for (int x = -16; x <= 16; x++) { BlockPos q = new BlockPos(k.x + m[0] + x, y, k.z + m[2] + z); row.append(full.test(q) ? '#' : seen.contains(q) ? 'o' : half.contains(q) ? '-' : stands.test(q) ? ',' : '.'); } System.out.println(row); } }
        }
        StringBuilder lost = new StringBuilder();
        k.landmarks().forEach((name, m) -> {
            boolean got = false;
            for (int i = 0; i < 245 && !got; i++) got = seen.contains(new BlockPos(k.x + m[0] + i % 7 - 3, m[1] + i / 49 - 2, k.z + m[2] + i / 7 % 7 - 3));
            lost.append(got ? "" : " " + name);
        });
        System.out.println(loose + " of " + all + " hang on nothing" + (lost.isEmpty() ? ", all reached" : ", cannot reach:" + lost));
    }
}
