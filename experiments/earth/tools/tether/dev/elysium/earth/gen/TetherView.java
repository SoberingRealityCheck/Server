package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.Arrays;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Stretches of the fallen tether without the game, on rolling ground, in some seconds each:
 *   TetherView OUT.png lon:lat seed...
 * For each seed a plan, a view of its highest arch and one of a torn end. Also counts blocks that nothing holds up: those from which
 * no chain of touching faces leads into the ground.
 */
final class TetherView {
    static final int W = 640, H = 360, LONG = 2700, WIDE = 1300, DEEP = 40, TALL = 260;
    static byte[] cells;
    static final int[] COLOURS = new int[256];
    static int used = 1;
    static final java.util.Map<BlockState, Byte> KNOWN = new java.util.HashMap<>();

    public static void main(String[] a) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        String[] at = a[1].split(":");
        Decay decay = Decay.at(Double.parseDouble(at[0]), Double.parseDouble(at[1]));
        System.out.println(decay);
        BufferedImage sheet = new BufferedImage(W * 3, H * (a.length - 2), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        for (int n = 2; n < a.length; n++) {
            long seed = Long.parseLong(a[n]);
            Noise noise = new Noise(seed);
            java.util.function.DoubleBinaryOperator land = (x, z) -> 14 * noise.at(x, z, 420, 1) + 4 * noise.at(x, z, 90, 2);
            double y0 = land.applyAsDouble(0, 0) + 4.5, y1 = land.applyAsDouble(2400, 0) + 4.5;
            long t0 = System.nanoTime();
            Tether t = new Tether(new Tether.End(0, y0, 0, 0.1, false), new Tether.End(2400, y1, 0, -0.06, false), Double.parseDouble(System.getProperty("slack", "0.6")), seed * 0x9E3779B97F4A7C15L, land, decay);
            long t1 = System.nanoTime();
            int[] tops = new int[LONG * WIDE];
            cells = new byte[LONG * WIDE * (DEEP + TALL)];
            byte turf = colour(decay.dust() > 0.45 ? Blocks.SAND.defaultBlockState() : Blocks.GRASS_BLOCK.defaultBlockState()), stone = colour(Blocks.STONE.defaultBlockState());
            IntStream.range(0, WIDE).parallel().forEach(k -> { for (int i = 0; i < LONG; i++) {
                int top = (int) Math.round(t.level(i - 150, k - WIDE / 2, land.applyAsDouble(i - 150, k - WIDE / 2), noise));
                tops[k * LONG + i] = top;
                for (int y = -DEEP; y <= top; y++) cells[at(i, y, k)] = y == top ? turf : stone;
            } });
            long t2 = System.nanoTime();
            java.util.concurrent.atomic.AtomicLong count = new java.util.concurrent.atomic.AtomicLong();
            java.util.concurrent.atomic.AtomicInteger made = new java.util.concurrent.atomic.AtomicInteger();
            // 1 marks the tether's own blocks for the count below.
            java.util.BitSet own = new java.util.BitSet(cells.length);
            IntStream.range(-10, LONG / 16 + 1).parallel().forEach(cx -> { for (int cz = -WIDE / 32 - 1; cz <= WIDE / 32; cz++) for (int cy = -3; cy < TALL / 16; cy++) {
                BlockState[] cube = t.cube(cx, cy, cz);
                if (cube.length == 0) continue;
                made.incrementAndGet();
                for (int i = 0; i < 4096; i++) if (cube[i] != null) {
                    int x = (cx << 4) + (i & 15) + 150, y = (cy << 4) + (i >> 8), z = (cz << 4) + (i >> 4 & 15) + WIDE / 2;
                    if (!inside(x, y, z)) continue;
                    byte c = colour(cube[i]);
                    cells[at(x, y, z)] = c;
                    if (cube[i].canOcclude()) { count.incrementAndGet(); synchronized (own) { own.set(at(x, y, z)); } }
                }
            } });
            long t3 = System.nanoTime();
            System.out.printf("%d: %d long, arches %s, breaks %s; laid in %d ms, ground %d ms, %d cubes in %d ms on all cores, %d blocks, %s%n", seed, t.x.length, t.arches, t.breaks, (t1 - t0) / 1000000, (t2 - t1) / 1000000, made.get(), (t3 - t2) / 1000000, count.get(), loose(t, own, tops));
            g.drawImage(plan(tops), 0, H * (n - 2), null);
            int i = t.arches.isEmpty() ? t.x.length / 2 : t.arches.stream().max(java.util.Comparator.comparingDouble(Tether.Arch::height)).get().at();
            view(g, W, H * (n - 2), t, i, 300, 25, 45);
            Tether.Break b = t.breaks.isEmpty() ? null : t.breaks.getFirst();
            if (b != null) view(g, 2 * W, H * (n - 2), t, (int) (b.at() - b.half()), 75, 14, 8); else view(g, 2 * W, H * (n - 2), t, i, 100, 3, 50);
        }
        ImageIO.write(sheet, "png", new java.io.File(a[0]));
    }

    /** The nearest place on the line to a block, for finding out what part of it this is. */
    static String where(Tether t, int c) {
        double x = c % LONG - 149.5, y = c / (LONG * WIDE) - DEEP + 0.5, z = c / LONG % WIDE - WIDE / 2 + 0.5, best = 1e9;
        int at = 0;
        for (int i = 0; i < t.x.length; i++) { double d = Math.sqrt(Math.pow(t.x[i] - x, 2) + Math.pow(t.y[i] - y, 2) + Math.pow(t.z[i] - z, 2)); if (d < best) { best = d; at = i; } }
        return " (" + at + " along, " + Math.round(best * 10) / 10.0 + " out)";
    }

    static String loose(Tether t, java.util.BitSet own, int[] tops) {
        java.util.BitSet held = new java.util.BitSet(cells.length);
        var queue = new it.unimi.dsi.fastutil.ints.IntArrayList();
        int[] steps = {1, -1, LONG, -LONG, LONG * WIDE, -LONG * WIDE};
        for (int c = own.nextSetBit(0); c >= 0; c = own.nextSetBit(c + 1)) {
            int y = c / (LONG * WIDE) - DEEP, x = c % LONG;
            // In the ground, or going on into the next stretch.
            if (y <= tops[c % (LONG * WIDE)] || x < 151 || x > 2549) { held.set(c); queue.add(c); }
        }
        while (!queue.isEmpty()) { int c = queue.popInt(); for (int s : steps) { int d = c + s; if (d >= 0 && own.get(d) && !held.get(d)) { held.set(d); queue.add(d); } } }
        own.andNot(held);
        int first = own.nextSetBit(0);
        return own.cardinality() + " loose" + (first < 0 ? "" : " such as " + (first % LONG - 150) + " " + (first / (LONG * WIDE) - DEEP) + " " + (first / LONG % WIDE - WIDE / 2) + where(t, first));
    }

    static BufferedImage plan(int[] tops) {
        BufferedImage image = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        int[] high = new int[W * H];
        double s = LONG / (double) W;
        for (int pass = 0; pass < 2; pass++) for (int py = 0; py < H; py++) for (int px = 0; px < W; px++) {
            int x = (int) (px * s), z = (int) ((py - H / 2.0) * s) + WIDE / 2, y = TALL - 1;
            if (z < 0 || z >= WIDE) continue;
            while (y > -DEEP && cells[at(x, y, z)] == 0) y--;
            if (pass == 0) { high[py * W + px] = y; continue; }
            int left = high[py * W + Math.max(0, px - 1)];
            image.setRGB(px, py, shade(COLOURS[cells[at(x, y, z)] & 255], Math.clamp(0.85 + 0.03 * (y - left), 0.45, 1.25)));
        }
        return image;
    }

    static void view(Graphics2D g, int gx, int gy, Tether t, int i, double out, double up, double aim) {
        int j = Math.min(i + 20, t.x.length - 1), k = Math.max(0, i - 20);
        double tx = t.x[j] - t.x[k], tz = t.z[j] - t.z[k], l = Math.hypot(tx, tz);
        double mx = t.x[i] + 150, mz = t.z[i] + WIDE / 2.0, ox = mx - tz / l * out + tx / l * out * 0.45, oz = mz + tx / l * out + tz / l * out * 0.45;
        int cx = (int) Math.clamp(ox, 0, LONG - 1), cz = (int) Math.clamp(oz, 0, WIDE - 1), floor = TALL - 1;
        while (floor > -DEEP && cells[at(cx, floor, cz)] == 0) floor--;
        double oy = floor + up, low = t.y[i] - (t.arches.isEmpty() || out < 90 ? 0 : t.y[i] * 0.0), dx0 = mx - ox, dy0 = Math.min(low, floor + aim) - oy, dz0 = mz - oz, flat = Math.hypot(dx0, dz0);
        double yaw = Math.atan2(dz0, dx0), pitch = Math.atan2(dy0, flat), tan = 0.75;
        double fx = Math.cos(yaw) * Math.cos(pitch), fy = Math.sin(pitch), fz = Math.sin(yaw) * Math.cos(pitch), rx = -Math.sin(yaw), rz = Math.cos(yaw);
        double ux = -Math.cos(yaw) * Math.sin(pitch), uy = Math.cos(pitch), uz = -Math.sin(yaw) * Math.sin(pitch);
        BufferedImage image = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        IntStream.range(0, H).parallel().forEach(py -> { for (int px = 0; px < W; px++) {
            double sx = (px + 0.5 - W / 2.0) / (W / 2.0) * tan, sy = (H / 2.0 - py - 0.5) / (W / 2.0) * tan;
            double[] hit = trace(ox, oy, oz, fx + rx * sx + ux * sy, fy + uy * sy, fz + rz * sx + uz * sy, 1600);
            int c = 0xBFD0DE;
            if (hit != null) {
                double light = hit[4] == 1 ? 1 : hit[4] == 0 ? 0.72 : 0.85;
                if (trace(hit[0], hit[1], hit[2], 0.55, 0.6, 0.35, 500) != null) light *= 0.55;
                c = shade((int) hit[3], light);
            }
            image.setRGB(px, py, c);
        } });
        g.drawImage(image, gx, gy, null);
    }

    static boolean inside(int x, int y, int z) { return x >= 0 && x < LONG && z >= 0 && z < WIDE && y >= -DEEP && y < TALL; }
    static int at(int x, int y, int z) { return ((y + DEEP) * WIDE + z) * LONG + x; }
    static synchronized byte colour(BlockState s) {
        return KNOWN.computeIfAbsent(s, k -> { int c = k.getBlock().defaultMapColor().col; COLOURS[used] = k.is(Blocks.VINE) ? 0x3F6B22 : c; return (byte) used++; });
    }
    static int shade(int c, double by) { return (int) Math.min(255, (c >> 16 & 255) * by) << 16 | (int) Math.min(255, (c >> 8 & 255) * by) << 8 | (int) Math.min(255, (c & 255) * by); }

    static double[] trace(double ox, double oy, double oz, double dx, double dy, double dz, int far) {
        int x = (int) Math.floor(ox), y = (int) Math.floor(oy), z = (int) Math.floor(oz), sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1, face = 0;
        double ix = Math.abs(1 / dx), iy = Math.abs(1 / dy), iz = Math.abs(1 / dz);
        double tx = (dx > 0 ? x + 1 - ox : ox - x) * ix, ty = (dy > 0 ? y + 1 - oy : oy - y) * iy, tz = (dz > 0 ? z + 1 - oz : oz - z) * iz, t = 0;
        for (int n = 0; n < far; n++) {
            if (inside(x, y, z) && cells[at(x, y, z)] != 0) return new double[]{ox + dx * t - 1e-3 * dx, oy + dy * t - 1e-3 * dy, oz + dz * t - 1e-3 * dz, COLOURS[cells[at(x, y, z)] & 255], face};
            if (tx < ty && tx < tz) { t = tx; tx += ix; x += sx; face = 0; } else if (ty < tz) { t = ty; ty += iy; y += sy; face = 1; } else { t = tz; tz += iz; z += sz; face = 2; }
        }
        return null;
    }
}
