package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * The broken station without the game, on rolling ground: StationView OUT.png lon:lat seed...
 * For each seed a plan, a view from the side and one from among the wreckage. Also counts blocks nothing holds up.
 */
final class StationView {
    public static void main(String[] a) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        String[] at = a[1].split(":");
        Decay decay = Decay.at(Double.parseDouble(at[0]), Double.parseDouble(at[1]));
        EarthSites sites = new EarthSites(null, BuiltInRegistries.BLOCK, 1);
        int[] size = sites.stationSize();
        int w = TetherView.W, h = TetherView.H, ox = TetherView.LONG / 2, oz = TetherView.WIDE / 2;
        BufferedImage sheet = new BufferedImage(w * 3, h * (a.length - 2), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        for (int n = 2; n < a.length; n++) {
            long seed = Long.parseLong(a[n]);
            Noise noise = new Noise(seed);
            java.util.function.DoubleBinaryOperator land = (x, z) -> 14 * noise.at(x, z, 420, 1) + 4 * noise.at(x, z, 90, 2);
            long t0 = System.nanoTime();
            BrokenStation s = new BrokenStation(0, 0, seed * 0x9E3779B97F4A7C15L, sites.station(), size[0], size[1], size[2], 0.1, land, decay);
            long ms = (System.nanoTime() - t0) / 1000000;
            TetherView.cells = new byte[TetherView.LONG * TetherView.WIDE * (TetherView.DEEP + TetherView.TALL)];
            int[] tops = new int[TetherView.LONG * TetherView.WIDE];
            byte turf = TetherView.colour(decay.dust() > 0.45 ? Blocks.SAND.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState()), stone = TetherView.colour(Blocks.STONE.defaultBlockState());
            IntStream.range(0, TetherView.WIDE).parallel().forEach(k -> { for (int i = 0; i < TetherView.LONG; i++) {
                int top = (int) Math.round(s.level(i - ox, k - oz, land.applyAsDouble(i - ox, k - oz)));
                tops[k * TetherView.LONG + i] = top;
                for (int y = -TetherView.DEEP; y <= top; y++) TetherView.cells[TetherView.at(i, y, k)] = y == top ? turf : stone;
            } });
            java.util.BitSet own = new java.util.BitSet(TetherView.cells.length);
            java.util.Map<String, Integer> kinds = new java.util.HashMap<>();
            for (int cx = -40; cx < 40; cx++) for (int cz = -40; cz < 40; cz++) for (int cy = -8; cy < 20; cy++) {
                BlockState[] cube = s.cube(cx, cy, cz);
                if (cube != null) for (int i = 0; i < 4096; i++) if (cube[i] != null) {
                    int x = (cx << 4) + (i & 15) + ox, y = (cy << 4) + (i >> 8), z = (cz << 4) + (i >> 4 & 15) + oz;
                    kinds.merge(cube[i].getBlock().toString(), 1, Integer::sum);
                    if (!TetherView.inside(x, y, z)) continue;
                    TetherView.cells[TetherView.at(x, y, z)] = TetherView.colour(cube[i]);
                    own.set(TetherView.at(x, y, z));
                }
            }
            int all = own.cardinality();
            System.out.printf("%d: made in %d ms, %d blocks, %d..%d x %d..%d, top %d (ground %d), %s%n", seed, ms, all, s.west, s.east, s.north, s.south, s.top(), s.base, loose(own, tops));
            if (n == 2) kinds.entrySet().stream().sorted((p, q) -> q.getValue() - p.getValue()).limit(40).forEach(e -> System.out.print(e.getKey() + " " + e.getValue() + ", "));
            double mx = (s.west + s.east) / 2.0, mz = (s.north + s.south) / 2.0;
            g.drawImage(plan(s, tops), 0, h * (n - 2), null);
            // From the side of the fallen part, and from near its far end back at the shaft.
            double l = Math.hypot(mx, mz), nx = mx / l, nz = mz / l;
            look(g, w, h * (n - 2), mx * 0.8 - nz * 330, mz * 0.8 + nx * 330, 45, mx * 0.8, mz * 0.8, 45);
            look(g, 2 * w, h * (n - 2), nx * 190 + nz * 85, nz * 190 - nx * 85, 4, 0, 0, 40);
        }
        ImageIO.write(sheet, "png", new java.io.File(a[0]));
    }

    static String loose(java.util.BitSet own, int[] tops) {
        java.util.BitSet held = new java.util.BitSet();
        var queue = new it.unimi.dsi.fastutil.ints.IntArrayList();
        int L = TetherView.LONG, A = L * TetherView.WIDE;
        for (int c = own.nextSetBit(0); c >= 0; c = own.nextSetBit(c + 1)) if (c / A - TetherView.DEEP <= tops[c % A]) { held.set(c); queue.add(c); }
        while (!queue.isEmpty()) { int c = queue.popInt(); for (int s : new int[]{1, -1, L, -L, A, -A}) { int d = c + s; if (d >= 0 && own.get(d) && !held.get(d)) { held.set(d); queue.add(d); } } }
        java.util.BitSet left = (java.util.BitSet) own.clone();
        left.andNot(held);
        return left.cardinality() + " loose";
    }

    static BufferedImage plan(BrokenStation s, int[] tops) {
        int w = TetherView.W, h = TetherView.H, x0 = (s.west + s.east) / 2 - w / 2, z0 = (s.north + s.south) / 2 - h / 2;
        BufferedImage image = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        for (int py = 0; py < h; py++) { int before = 0; for (int px = 0; px < w; px++) {
            int x = x0 + px + TetherView.LONG / 2, z = z0 + py + TetherView.WIDE / 2, y = TetherView.TALL - 1;
            while (y > -TetherView.DEEP && TetherView.cells[TetherView.at(x, y, z)] == 0) y--;
            image.setRGB(px, py, TetherView.shade(TetherView.COLOURS[TetherView.cells[TetherView.at(x, y, z)] & 255], Math.clamp(0.85 + 0.05 * (y - before), 0.45, 1.25)));
            before = y;
        } }
        return image;
    }

    static void look(Graphics2D g, int gx, int gy, double x, double z, double up, double ax, double az, double aim) {
        int ox = TetherView.LONG / 2, oz = TetherView.WIDE / 2, floor = TetherView.TALL - 1;
        while (floor > -TetherView.DEEP && TetherView.cells[TetherView.at((int) x + ox, floor, (int) z + oz)] == 0) floor--;
        double y = floor + up, yaw = Math.atan2(az - z, ax - x), pitch = Math.atan2(aim - y, Math.hypot(ax - x, az - z)), tan = 0.8;
        double fx = Math.cos(yaw) * Math.cos(pitch), fy = Math.sin(pitch), fz = Math.sin(yaw) * Math.cos(pitch), rx = -Math.sin(yaw), rz = Math.cos(yaw), ux = -Math.cos(yaw) * Math.sin(pitch), uy = Math.cos(pitch), uz = -Math.sin(yaw) * Math.sin(pitch);
        BufferedImage image = new BufferedImage(TetherView.W, TetherView.H, BufferedImage.TYPE_INT_RGB);
        IntStream.range(0, TetherView.H).parallel().forEach(py -> { for (int px = 0; px < TetherView.W; px++) {
            double sx = (px + 0.5 - TetherView.W / 2.0) / (TetherView.W / 2.0) * tan, sy = (TetherView.H / 2.0 - py - 0.5) / (TetherView.W / 2.0) * tan;
            double[] hit = TetherView.trace(x + ox, y, z + oz, fx + rx * sx + ux * sy, fy + uy * sy, fz + rz * sx + uz * sy, 1600);
            int c = 0xBFD0DE;
            if (hit != null) {
                double light = hit[4] == 1 ? 1 : hit[4] == 0 ? 0.72 : 0.85;
                if (TetherView.trace(hit[0], hit[1], hit[2], 0.55, 0.6, 0.35, 500) != null) light *= 0.55;
                c = TetherView.shade((int) hit[3], light);
            }
            image.setRGB(px, py, c);
        } });
        g.drawImage(image, gx, gy, null);
    }
}
