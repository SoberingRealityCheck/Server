package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import java.awt.image.BufferedImage;
import java.nio.file.Path;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * A fallen domain with its lanes and fields on real land, from map tiles in a folder, without the game:
 *   CountryView TILES lon:lat OUT REACH [x,z,out,up,turn,pitch]...   with -Delysium.earth.castles=x,z,seed
 * writes OUT-map.png, seen from above and lit from the north-west, and OUT-1.png and so on for the views, each of the land
 * within 170 blocks of x,z as {@link RuinView} shows it. Highways and towns are not looked at.
 */
final class CountryView {
    public static void main(String[] a) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        String[] at = a[1].split(":");
        Decay decay = Decay.at(Double.parseDouble(at[0]), Double.parseDouble(at[1]));
        Land land = new Land(new TileSource.Folder(Path.of(a[0])), 0, 1, (px, pz) -> 0.5);
        var castles = new EarthCastles(land, new Noise(1), (px, pz) -> decay, (px, pz, r) -> true, (px, pz, r) -> true, (px, pz) -> Double.parseDouble(System.getProperty("dark", "0")), (kind, px, pz, r) -> false, 1);
        int[] mid = java.util.Arrays.stream(System.getProperty("elysium.earth.castles").split(",")).mapToInt(Integer::parseInt).toArray();
        int reach = Integer.parseInt(a[3]), side = 2 * reach;
        long start = System.nanoTime();
        Country country = (Country) castles.domain(mid[0], mid[1]).stream().filter(o -> o instanceof Country).findFirst().orElseThrow();
        for (Ruin o : castles.domain(mid[0], mid[1])) System.out.println(o.plan());
        System.out.println("laid out in " + (System.nanoTime() - start) / 1000000 + " ms");
        start = System.nanoTime();
        var samples = ThreadLocal.withInitial(Land.Sample::new);
        int[] high = new int[side * side], colours = new int[side * side];
        BlockState top = (decay.dust() > 0.45 ? Blocks.SAND : Blocks.GRASS_BLOCK).defaultBlockState();
        IntStream.range(0, side).parallel().forEach(j -> { for (int i = 0; i < side; i++) {
            int x = mid[0] - reach + i, z = mid[1] - reach + j;
            Land.Sample s = samples.get();
            land.at(0, x + 0.5, z + 0.5, s);
            boolean wet = !Double.isNaN(s.water);
            int h = (int) Math.round(wet ? s.water : castles.level(true, x, z, s.ground));
            BlockState cover = wet ? Blocks.WATER.defaultBlockState() : castles.ground(true, x, z);
            int c = RuinView.colour(cover != null ? cover : top);
            if (!wet && castles.trees(true, x, z) > 0.2 && (x * 31 + z * 17 & 7) == 0) c = 0x2F5A1E;
            high[j * side + i] = h; colours[j * side + i] = c;
        } });
        System.out.println("ground in " + (System.nanoTime() - start) / 1000000 + " ms for " + side * side);
        start = System.nanoTime();
        int blocks = 0;
        java.util.List<Masonry> all = new java.util.ArrayList<>(country.masonry(mid[0] - reach, mid[1] - reach, mid[0] + reach, mid[1] + reach));
        System.out.println(all.size() + " pieces drawn in " + (System.nanoTime() - start) / 1000000 + " ms");
        for (Ruin o : castles.domain(mid[0], mid[1])) if (o != country) all.add(o.blocks());
        for (Masonry m : all) for (var cube : m.cubes().values()) for (var b : cube) {
            blocks++;
            int i = b.x() - mid[0] + reach, j = b.z() - mid[1] + reach;
            if (i < 0 || j < 0 || i >= side || j >= side || b.state().isAir() || b.y() < high[j * side + i]) continue;
            high[j * side + i] = b.y(); colours[j * side + i] = RuinView.colour(b.state());
        }
        System.out.println(blocks + " blocks");
        BufferedImage map = new BufferedImage(side, side, BufferedImage.TYPE_INT_RGB);
        for (int j = 1; j < side; j++) for (int i = 1; i < side; i++) {
            double fall = Math.clamp((high[j * side + i] - high[(j - 1) * side + i - 1]) * 0.14, -0.4, 0.3);
            map.setRGB(i, j, RuinView.shade(colours[j * side + i], 0.72 + fall * 0.9));
        }
        ImageIO.write(map, "png", new java.io.File(a[2] + "-map.png"));
        for (int n = 4; n < a.length; n++) {
            double[] v = java.util.Arrays.stream(a[n].split(",")).mapToDouble(Double::parseDouble).toArray();
            int mx = (int) v[0], mz = (int) v[1], r = RuinView.REACH;
            Land.Sample m = new Land.Sample();
            land.at(1, mx, mz, m);
            int base = (int) castles.level(true, mx, mz, m.ground);
            int[] cells = new int[4 * r * r * (RuinView.DEEP + RuinView.TALL)];
            IntStream.range(-r, r).parallel().forEach(z -> { for (int x = -r; x < r; x++) {
                Land.Sample s = samples.get();
                land.at(0, mx + x + 0.5, mz + z + 0.5, s);
                boolean wet = !Double.isNaN(s.water);
                int h = (int) Math.round(wet ? s.water : castles.level(true, mx + x, mz + z, s.ground)) - base;
                BlockState cover = wet ? Blocks.WATER.defaultBlockState() : castles.ground(true, mx + x, mz + z);
                for (int y = -RuinView.DEEP; y <= h && y < RuinView.TALL; y++) cells[RuinView.at(x, y, z)] = RuinView.colour(y < h - 2 ? Blocks.STONE.defaultBlockState() : y < h ? Blocks.DIRT.defaultBlockState() : cover != null ? cover : top);
            } });
            for (Masonry one : all) for (var cube : one.cubes().values()) for (var b : cube)
                if (RuinView.inside(b.x() - mx, b.y() - base, b.z() - mz)) cells[RuinView.at(b.x() - mx, b.y() - base, b.z() - mz)] = b.state().isAir() ? 0 : RuinView.colour(b.state());
            ImageIO.write(RuinView.view(cells, base, java.util.Arrays.copyOfRange(v, 2, v.length)), "png", new java.io.File(a[2] + "-" + (n - 3) + ".png"));
        }
    }
}
