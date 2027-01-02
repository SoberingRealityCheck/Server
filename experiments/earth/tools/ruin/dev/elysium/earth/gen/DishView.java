package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.function.DoubleBinaryOperator;
import javax.imageio.ImageIO;
import net.minecraft.world.level.block.Blocks;

/**
 * Pictures of ruined dishes without the game, on rolling ground (-Dhollow=true: in a round hollow, for Arecibo):
 *   DishView OUT.png COLUMNS "distance,height,turn,pitch;..." LON LAT kind,size,x,z[,worn] ...
 * -Dreach=N -Dtall=N give the size of the scene. Prints what each has met, and stops at one that reaches past the room it asked for.
 */
final class DishView {
    public static void main(String[] a) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        int columns = Integer.parseInt(a[1]), n = 0, reach = RuinView.REACH;
        String[] views = a[2].split(";");
        Noise noise = new Noise(Long.getLong("seed", 1));
        Decay decay = Decay.at(Double.parseDouble(a[3]), Double.parseDouble(a[4]));
        int count = (a.length - 5) * views.length;
        BufferedImage sheet = new BufferedImage(RuinView.W * columns, RuinView.H * ((count + columns - 1) / columns), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        for (int i = 5; i < a.length; i++) {
            String[] at = a[i].split(",");
            int ox = Integer.parseInt(at[2]), oz = Integer.parseInt(at[3]);
            double size = Double.parseDouble(at[1]), worn = at.length > 4 ? Double.parseDouble(at[4]) : 0.5;
            boolean hollow = Boolean.getBoolean("hollow");
            DoubleBinaryOperator land = (x, z) -> 100 + 2.5 * noise.at(x, z, 110, 5) + 1 * noise.at(x, z, 26, 6) + (hollow ? 62 * Math.min(1, Math.pow(Math.hypot(x - ox, z - oz) / 175, 2)) + 8 * noise.at(x, z, 60, 7) : 0);
            Dish dish = new Dish(ox, oz, Dish.Kind.valueOf(at[0]), size, Double.parseDouble(a[4]), ox / 500, worn, noise, decay);
            long start = System.nanoTime();
            Masonry made = dish.build(land::applyAsDouble, true);
            int base = (int) Math.round(land.applyAsDouble(ox, oz)), far = 0, high = 0;
            for (var cube : made.cubes().values()) for (var b : cube) if (!b.state().isAir()) { far = Math.max(far, Math.max(Math.abs(b.x() - ox), Math.abs(b.z() - oz))); high = Math.max(high, b.y() - base); }
            System.out.println(at[2] + "," + at[3] + " " + dish.plan() + ", " + made.cubes().values().stream().mapToInt(List::size).sum() + " blocks in " + (System.nanoTime() - start) / 1_000_000 + " ms, reaches " + far + " of " + dish.wide() + ", " + high + " of " + dish.high());
            if (far > dish.wide() || high > dish.high() + 16) throw new IllegalStateException("reaches too far");
            int[] cells = new int[4 * reach * reach * (RuinView.DEEP + RuinView.TALL)];
            for (int z = -reach; z < reach; z++) for (int x = -reach; x < reach; x++) for (int y = -RuinView.DEEP, h = (int) Math.round(land.applyAsDouble(ox + x, oz + z)) - base; y <= h && y < RuinView.TALL; y++)
                cells[RuinView.at(x, y, z)] = RuinView.colour((decay.dust() > 0.45 ? Blocks.SAND : Blocks.GRASS_BLOCK).defaultBlockState());
            for (var cube : made.cubes().values()) for (var b : cube) if (RuinView.inside(b.x() - ox, b.y() - base, b.z() - oz)) cells[RuinView.at(b.x() - ox, b.y() - base, b.z() - oz)] = b.state().isAir() ? 0 : RuinView.colour(b.state());
            for (String view : views) {
                g.drawImage(RuinView.view(cells, 0, java.util.Arrays.stream(view.split(",")).mapToDouble(Double::parseDouble).toArray()), RuinView.W * (n % columns), RuinView.H * (n / columns), null);
                g.setColor(Color.BLACK);
                g.drawString(dish.plan(), RuinView.W * (n % columns) + 6, RuinView.H * (n / columns) + 14);
                n++;
            }
        }
        ImageIO.write(sheet, "png", new java.io.File(a[0]));
        System.exit(0);
    }
}
