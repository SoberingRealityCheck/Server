package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleBinaryOperator;
import javax.imageio.ImageIO;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Pictures of wrecked turbines or a stretch of solar farm, without the game, on rolling ground:
 *   PowerView OUT.png COLUMNS "distance,height,turn,pitch;..." LON LAT x,z,hub,rotor,worn ...
 *   PowerView OUT.png COLUMNS VIEWS LON LAT solar x z         a real farm's rows about a place of the world
 *   PowerView - 1 - LON LAT list X0 Z0 X1 Z1                  what became of the turbines in a box of the world
 * -Dreach=N -Dtall=N give the size of the scene. Counts what hangs on nothing.
 */
final class PowerView {
    public static void main(String[] a) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        int columns = Integer.parseInt(a[1]), n = 0, reach = RuinView.REACH;
        String[] views = a[2].split(";");
        Noise noise = new Noise(Long.getLong("seed", 1));
        Decay decay = Decay.at(Double.parseDouble(a[3]), Double.parseDouble(a[4]));
        if (a[5].equals("list")) {
            power(noise, decay, (x, z) -> 100).turbines(Integer.parseInt(a[6]), Integer.parseInt(a[7]), Integer.parseInt(a[8]), Integer.parseInt(a[9])).forEach(System.out::println);
            System.exit(0);
        }
        // -Dwater=N stands them in water, N blocks over the middle of the ground.
        double sea = Integer.getInteger("water") == null ? Double.NaN : 100 + Integer.getInteger("water");
        boolean solar = a[5].equals("solar");
        int count = (solar ? 1 : a.length - 5) * views.length;
        BufferedImage sheet = new BufferedImage(RuinView.W * columns, RuinView.H * ((count + columns - 1) / columns), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        for (int i = 5; i < (solar ? 6 : a.length); i++) {
            String[] at = a[i].split(",");
            int ox = Integer.parseInt(solar ? a[6] : at[0]), oz = Integer.parseInt(solar ? a[7] : at[1]);
            DoubleBinaryOperator land = (x, z) -> 100 + 6 * noise.at(x, z, 110, 5) + 1.5 * noise.at(x, z, 26, 6);
            Masonry made;
            if (solar) made = field(noise, decay, land, ox, oz);
            else {
                Turbine t = new Turbine(ox, oz, Integer.parseInt(at[2]), Integer.parseInt(at[3]), Double.parseDouble(at[4]), Math.PI, noise, decay, sea, true);
                long start = System.nanoTime();
                made = t.build(land::applyAsDouble, true);
                System.out.println(t.plan() + ", " + made.cubes().values().stream().mapToInt(List::size).sum() + " blocks in " + (System.nanoTime() - start) / 1_000_000 + " ms");
            }
            int base = (int) Math.round(land.applyAsDouble(ox, oz));
            int[] cells = new int[4 * reach * reach * (RuinView.DEEP + RuinView.TALL)];
            for (int z = -reach; z < reach; z++) for (int x = -reach; x < reach; x++) for (int y = -RuinView.DEEP, h = (int) Math.round(land.applyAsDouble(ox + x, oz + z)) - base; y <= h && y < RuinView.TALL; y++)
                cells[RuinView.at(x, y, z)] = RuinView.colour((decay.dust() > 0.45 ? Blocks.SAND : Blocks.GRASS_BLOCK).defaultBlockState());
            if (!Double.isNaN(sea)) for (int z = -reach; z < reach; z++) for (int x = -reach; x < reach; x++) for (int y = (int) Math.round(land.applyAsDouble(ox + x, oz + z)) - base + 1; y <= (int) sea - base; y++)
                cells[RuinView.at(x, y, z)] = RuinView.colour(Blocks.WATER.defaultBlockState());
            for (var cube : made.cubes().values()) for (var b : cube) if (RuinView.inside(b.x() - ox, b.y() - base, b.z() - oz)) cells[RuinView.at(b.x() - ox, b.y() - base, b.z() - oz)] = b.state().isAir() ? 0 : RuinView.colour(b.state());
            for (String view : views) {
                g.drawImage(RuinView.view(cells, 0, java.util.Arrays.stream(view.split(",")).mapToDouble(Double::parseDouble).toArray()), RuinView.W * (n % columns), RuinView.H * (n / columns), null);
                n++;
            }
        }
        ImageIO.write(sheet, "png", new java.io.File(a[0]));
        System.exit(0);
    }

    static Masonry field(Noise noise, Decay decay, DoubleBinaryOperator land, int ox, int oz) {
        EarthPower power = power(noise, decay, land);

        Masonry made = new Masonry(100), held = new Masonry(100);
        List<int[]> all = new ArrayList<>();
        for (int z = oz - RuinView.REACH; z < oz + RuinView.REACH; z++) for (int x = ox - RuinView.REACH; x < ox + RuinView.REACH; x++) {
            BlockState[] c = power.column(x, z);
            for (int y = 0; c != null && y < c.length; y++) if (c[y] != null) {
                int at = (int) Math.round(land.applyAsDouble(x, z)) + 1 + y;
                made.put(x, at, z, c[y]); held.put(x, at, z, c[y]); all.add(new int[]{x, at, z});
            }
        }
        held.sweep((x, z) -> (int) Math.round(land.applyAsDouble(x, z)));
        long loose = all.stream().filter(p -> Math.max(Math.abs(p[0] - ox), Math.abs(p[2] - oz)) < RuinView.REACH - 8 && held.get(p[0], p[1], p[2]).isAir()).count();
        System.out.println(all.size() + " blocks of panels, " + loose + " hang on nothing");
        all.stream().filter(p -> Math.max(Math.abs(p[0] - ox), Math.abs(p[2] - oz)) < RuinView.REACH - 8 && held.get(p[0], p[1], p[2]).isAir()).limit(6).forEach(p -> System.out.println("  " + p[0] + " " + p[1] + " " + p[2] + ", ground " + (int) Math.round(land.applyAsDouble(p[0], p[2])) + " " + made.get(p[0], p[1], p[2])));
        return made.sorted();
    }

    static EarthPower power(Noise noise, Decay decay, DoubleBinaryOperator land) {
        return new EarthPower(new EarthPower.World() {
            @Override public int surface(int x, int z) { return (int) Math.round(land.applyAsDouble(x, z)); }
            @Override public double land(int level, double x, double z) { return land.applyAsDouble(x, z); }
            @Override public double water(int level, double x, double z) { return Double.NaN; }
            @Override public Decay decay(int x, int z) { return decay; }
            @Override public boolean free(int x, int z) { return true; }
            @Override public boolean clear(int x, int z) { return true; }
            @Override public boolean older(int x, int z, int reach) { return false; }
            @Override public boolean bare(int x, int z, int reach) { return Boolean.getBoolean("bare"); }
                @Override public double dark(int x, int z) { return Double.parseDouble(System.getProperty("dark", "0")); }
            @Override public boolean unbuilt(int x, int z) { return true; }
        }, noise);
    }
}
