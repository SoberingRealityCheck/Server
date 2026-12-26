package dev.elysium.teton.tools;

import dev.elysium.teton.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Path;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;

/**
 * Preview [outDir [tileDir viewX viewZ summitX summitZ]] writes top.png (hillshade, north up) and
 * view.png (from the viewpoint toward the summit), with Detail = zero.
 */
public final class Preview {
    public static void main(String[] args) throws Exception {
        File out = new File(args.length > 0 ? args[0] : ".");
        out.mkdirs();
        boolean tiles = args.length >= 6;
        Elevation elevation = tiles ? new TileElevation(Path.of(args[1])) : new PlaceholderElevation();
        int vx = tiles ? Integer.parseInt(args[2]) : PlaceholderElevation.VIEW_X;
        int vz = tiles ? Integer.parseInt(args[3]) : PlaceholderElevation.VIEW_Z;
        int sx = tiles ? Integer.parseInt(args[4]) : PlaceholderElevation.SUMMIT_X;
        int sz = tiles ? Integer.parseInt(args[5]) : PlaceholderElevation.SUMMIT_Z;
        TetonTerrain t = new TetonTerrain(elevation, (x, z, slope, altitude, footprint) -> 0);
        ImageIO.write(top(t, elevation, (vx + sx) / 2, (vz + sz) / 2, vx, vz, sx, sz), "png", new File(out, "top.png"));
        ImageIO.write(view(t, elevation, vx, vz, sx, sz), "png", new File(out, "view.png"));
        System.out.println("viewpoint " + vx + "," + (t.surfaceY(vx, vz) + 1) + "," + vz
                + "  summit " + sx + "," + t.surfaceY(sx, sz) + "," + sz);
    }

    private static int colour(double y, double slope, boolean water, double light) {
        double r, g, b;
        if (water) { r = 50; g = 95; b = 150; light = 1; }
        else if (y > 3200 && slope < 1.2) { r = 240; g = 244; b = 250; }
        else if (y < 3000 && slope < 0.8) { r = 110; g = 140; b = 75; }
        else { r = 130; g = 122; b = 115; }
        double k = 0.3 + 0.8 * light;
        return (int) Math.min(255, r * k) << 16 | (int) Math.min(255, g * k) << 8 | (int) Math.min(255, b * k);
    }

    /** Colour at a point, lit from the south-east (morning sun on the east face). */
    private static int shade(TetonTerrain t, Elevation e, int x, int z, int step, double[] haze) {
        int h = t.surfaceY(x, z, step);
        int d = Math.max(2, step);
        double dx = (t.surfaceY(x + d, z, step) - t.surfaceY(x - d, z, step)) / (2.0 * d);
        double dz = (t.surfaceY(x, z + d, step) - t.surfaceY(x, z - d, step)) / (2.0 * d);
        double len = Math.sqrt(dx * dx + dz * dz + 1);
        double light = Math.max(0, (-dx * 0.62 + -dz * 0.45 + 0.64) / len);
        int c = colour(h, Math.sqrt(dx * dx + dz * dz), e.water(x + step * 0.5, z + step * 0.5), light);
        if (haze == null) return c;
        double f = haze[0];
        int r = (int) ((c >> 16 & 255) * (1 - f) + 170 * f), g = (int) ((c >> 8 & 255) * (1 - f) + 195 * f);
        int b = (int) ((c & 255) * (1 - f) + 225 * f);
        return r << 16 | g << 8 | b;
    }

    private static BufferedImage top(TetonTerrain t, Elevation e, int cx, int cz, int vx, int vz, int sx, int sz) {
        int size = 1000, step = 16;
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_RGB);
        IntStream.range(0, size).parallel().forEach(j -> {
            for (int i = 0; i < size; i++) {
                img.setRGB(i, j, shade(t, e, cx + (i - size / 2) * step, cz + (j - size / 2) * step, step, null));
            }
        });
        var g = img.createGraphics();
        g.setColor(java.awt.Color.RED);
        g.fillOval(size / 2 + (vx - cx) / step - 5, size / 2 + (vz - cz) / step - 5, 10, 10);
        g.drawOval(size / 2 + (sx - cx) / step - 7, size / 2 + (sz - cz) / step - 7, 14, 14);
        g.dispose();
        return img;
    }

    private static BufferedImage view(TetonTerrain t, Elevation e, int vx, int vz, int sx, int sz) {
        int w = 1600, h = 800, horizon = 620;
        double eye = t.surfaceY(vx, vz) + 12;
        double heading = Math.atan2(sz - vz, sx - vx);
        double focal = w / 2.0 / Math.tan(Math.toRadians(70) / 2);
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        IntStream.range(0, w).parallel().forEach(i -> {
            for (int j = 0; j < h; j++) img.setRGB(i, j, 0xaac3e1);
            double offset = Math.atan((i - w / 2.0) / focal);
            double a = heading + offset, cos = Math.cos(a), sin = Math.sin(a);
            int lowest = h;
            for (double d = 3; d < 20000 && lowest > 0; d += Math.max(1, d / 500)) {
                int x = (int) Math.floor(vx + cos * d), z = (int) Math.floor(vz + sin * d);
                int step = Math.max(1, (int) (d / 700));
                double top = Math.max(t.surfaceY(x, z, step) + 1, e.water(x, z) ? Math.floor(e.height(x, z)) + 1 : -1e9);
                int row = (int) Math.max(0, horizon - (top - eye) / (d * Math.cos(offset)) * focal);
                if (row < lowest) {
                    int c = shade(t, e, x, z, step, new double[] {Math.min(0.6, d / 30000)});
                    for (int j = row; j < lowest; j++) img.setRGB(i, j, c);
                    lowest = row;
                }
            }
        });
        return img;
    }
}
