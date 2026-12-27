package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Pictures of sunken courts without the game, on flat ground, in some seconds:
 *   CourtView OUT.png COLUMNS out up turn pitch seed:lon:lat...
 * out and up are shares of the default camera (1 1 stands on the rim's far side looking down in).
 */
final class CourtView {
    static final int W = Integer.getInteger("w", 640), H = Integer.getInteger("h", W * 3 / 4), REACH = 160, DEEP = 100, TALL = 30;

    public static void main(String[] a) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        int columns = Integer.parseInt(a[1]), count = a.length - 6;
        BufferedImage sheet = new BufferedImage(W * columns, H * ((count + columns - 1) / columns), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        for (int n = 0; n < count; n++) {
            String[] at = a[n + 6].split(":");
            long seed = Long.parseLong(at[0]);
            Decay decay = Decay.at(Double.parseDouble(at[1]), Double.parseDouble(at[2]));
            SunkenCourt court = new SunkenCourt(0, 0, 0, seed * 0x9E3779B97F4A7C15L, new Noise(seed), decay);
            g.drawImage(view(court, decay, Double.parseDouble(a[2]), Double.parseDouble(a[3]), Math.toRadians(Double.parseDouble(a[4])), Math.toRadians(Double.parseDouble(a[5]))), W * (n % columns), H * (n / columns), null);
            g.setColor(Color.BLACK);
            System.out.println(seed + " " + court.focus + " depth " + court.depth + " " + court.plan());
            g.drawString(seed + " " + court.focus + " depth " + court.depth, W * (n % columns) + 6, H * (n / columns) + 14);
        }
        ImageIO.write(sheet, "png", new java.io.File(a[0]));
    }

    static BufferedImage view(SunkenCourt court, Decay decay, double out, double up, double turn, double pitch) {
        int side = 2 * REACH, high = DEEP + TALL;
        int[] cells = new int[side * side * high];
        BlockState land = (decay.dust() > 0.45 ? Blocks.SAND : Blocks.GRASS_BLOCK).defaultBlockState();
        for (int z = -REACH; z < REACH; z++) for (int x = -REACH; x < REACH; x++) {
            int top = (int) Math.round(court.ground(x, z, 0));
            BlockState cover = court.cover(x, z, land);
            for (int y = -DEEP; y <= top; y++) cells[at(x, y, z)] = colour(y == top && cover != null ? cover : y == top ? land : Blocks.STONE.defaultBlockState());
        }
        for (List<GateHall.Block> cube : court.blocks().values()) for (GateHall.Block b : cube) if (inside(b.x(), b.y(), b.z())) cells[at(b.x(), b.y(), b.z())] = b.state().isAir() ? 0 : colour(b.state());
        int far = colour(land);
        double ox = 62 * out * Math.cos(turn), oy = 34 * up, oz = 62 * out * Math.sin(turn), yaw = turn + Math.PI, tan = H > W ? 0.7 * W / H : 0.75;
        double fx = Math.cos(yaw) * Math.cos(pitch), fy = Math.sin(pitch), fz = Math.sin(yaw) * Math.cos(pitch), rx = -Math.sin(yaw), rz = Math.cos(yaw);
        double ux = -Math.cos(yaw) * Math.sin(pitch), uy = Math.cos(pitch), uz = -Math.sin(yaw) * Math.sin(pitch);
        BufferedImage image = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        IntStream.range(0, H).parallel().forEach(py -> {
            for (int px = 0; px < W; px++) {
                double sx = (px + 0.5 - W / 2.0) / (W / 2.0) * tan, sy = (H / 2.0 - py - 0.5) / (W / 2.0) * tan;
                double dx = fx + rx * sx + ux * sy, dy = fy + uy * sy, dz = fz + rz * sx + uz * sy;
                double[] hit = trace(cells, ox, oy, oz, dx, dy, dz);
                int c = 0xBFD0DE;
                if (hit != null) {
                    int face = (int) hit[4];
                    double light = face == 1 ? 1 : face == 0 ? 0.72 : 0.85;
                    if (trace(cells, hit[0], hit[1], hit[2], 0.4, 0.8, 0.3) != null) light *= 0.6;
                    c = shade((int) hit[3], light);
                } else if (dy < 0) c = shade(far, 0.95);
                image.setRGB(px, py, c);
            }
        });
        return image;
    }

    static boolean inside(int x, int y, int z) { return x >= -REACH && x < REACH && z >= -REACH && z < REACH && y >= -DEEP && y < TALL; }
    static int at(int x, int y, int z) { return ((y + DEEP) * 2 * REACH + z + REACH) * 2 * REACH + x + REACH; }
    static int colour(BlockState s) {
        int c = s.getBlock().defaultMapColor().col;
        // Leaves darker than grass, so that trees read.
        if (s.getBlock() instanceof net.minecraft.world.level.block.LeavesBlock || s.is(Blocks.VINE)) c = 0x3F6B22;
        return 0xFF000000 | (c == 0 ? 0x9FB0B8 : c);
    }
    static int shade(int c, double by) { return (int) ((c >> 16 & 255) * by) << 16 | (int) ((c >> 8 & 255) * by) << 8 | (int) ((c & 255) * by); }

    static double[] trace(int[] cells, double ox, double oy, double oz, double dx, double dy, double dz) {
        int x = (int) Math.floor(ox), y = (int) Math.floor(oy), z = (int) Math.floor(oz), sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1, face = 0;
        double ix = Math.abs(1 / dx), iy = Math.abs(1 / dy), iz = Math.abs(1 / dz);
        double tx = (dx > 0 ? x + 1 - ox : ox - x) * ix, ty = (dy > 0 ? y + 1 - oy : oy - y) * iy, tz = (dz > 0 ? z + 1 - oz : oz - z) * iz, t = 0;
        for (int n = 0; n < 1600; n++) {
            if (inside(x, y, z) && cells[at(x, y, z)] != 0) return new double[]{ox + dx * t - 1e-3 * dx, oy + dy * t - 1e-3 * dy, oz + dz * t - 1e-3 * dz, cells[at(x, y, z)], face};
            if (tx < ty && tx < tz) { t = tx; tx += ix; x += sx; face = 0; } else if (ty < tz) { t = ty; ty += iy; y += sy; face = 1; } else { t = tz; tz += iz; z += sz; face = 2; }
        }
        return null;
    }
}
