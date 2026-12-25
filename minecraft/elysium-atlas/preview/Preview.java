package dev.elysium.atlas;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.stream.IntStream;

/**
 * Draws an area of an atlas as the mod samples it, without the game. Run through preview.sh.
 *
 * Shown: atlas height, sea level and height tuning, rivers, streams, lakes, buttes, per-biome local hills and, with
 * --world, the join to that world's explored land. Not shown: Tectonic's own noise (peaks and roughness), caves,
 * plants, cities and structures. So coastlines and valleys are where the game puts them, but the ground is smoother.
 */
public final class Preview {
    public static void main(String[] args) throws Exception {
        Map<String, String> o = new HashMap<>();
        for (int i = 0; i < args.length; i++) {
            if (!args[i].startsWith("--")) usage("unexpected " + args[i]);
            if (args[i].equals("--biomes")) { o.put("biomes", ""); continue; }
            if (i + 1 >= args.length) usage(args[i] + " needs a value");
            o.put(args[i].substring(2), args[++i]);
        }
        for (String k : o.keySet())
            if (!java.util.Set.of("atlas", "at", "block", "width", "px", "out", "biomes", "world").contains(k)) usage("unknown --" + k);
        if (!o.containsKey("atlas")) usage("--atlas is required");
        Atlas a = Atlas.open(Path.of(o.get("atlas")));
        if (o.containsKey("world")) a.attach(Path.of(o.get("world"), "elysium_atlas"), false);
        double cx = a.spawnX, cz = a.spawnZ;
        if (o.containsKey("at")) {
            String[] p = o.get("at").split(",");
            double[] b = a.toBlock(Double.parseDouble(p[1]), Double.parseDouble(p[0]));
            cx = b[0]; cz = b[1];
        }
        if (o.containsKey("block")) {
            String[] p = o.get("block").split(",");
            cx = Double.parseDouble(p[0]); cz = Double.parseDouble(p[1]);
        }
        int px = Integer.parseInt(o.getOrDefault("px", "768"));
        double width = Double.parseDouble(o.getOrDefault("width", "2048")), step = width / px;
        double x0 = cx - width / 2, z0 = cz - width / 2;
        long start = System.nanoTime();
        double[][] h = new double[px + 1][px + 1];
        int[][] water = new int[px + 1][px + 1];
        IntStream.range(0, px + 1).parallel().forEach(j -> {
            for (int i = 0; i <= px; i++) {
                int x = (int) Math.floor(x0 + i * step), z = (int) Math.floor(z0 + j * step);
                Water.Column c = a.column(x, z);
                boolean sea = c.height() < a.seaLevelY;
                water[j][i] = c.fluid() != Water.NO_FLUID && c.fluid() > c.height() ? c.fluid() : sea ? a.seaLevelY : Water.NO_FLUID;
                h[j][i] = c.height() + (water[j][i] == Water.NO_FLUID ? a.hills(x, z) * Terrain.roughness(a, x, z) : 0);
            }
        });
        double lo = Double.MAX_VALUE, hi = -Double.MAX_VALUE;
        int wet = 0;
        for (int j = 0; j < px; j++)
            for (int i = 0; i < px; i++) {
                lo = Math.min(lo, h[j][i]); hi = Math.max(hi, h[j][i]);
                if (water[j][i] != Water.NO_FLUID) wet++;
            }
        BufferedImage img = new BufferedImage(px, px, BufferedImage.TYPE_INT_RGB);
        for (int j = 0; j < px; j++)
            for (int i = 0; i < px; i++) {
                int rgb;
                if (water[j][i] != Water.NO_FLUID) rgb = mix(0x6fa8c8, 0x1f3f66, Math.min(1, (water[j][i] - h[j][i]) / 24));
                else {
                    int base = o.containsKey("biomes") ? biomeColour(a, x0 + i * step, z0 + j * step) : tint(h[j][i], a.seaLevelY, Math.max(hi, a.seaLevelY + 64));
                    // light from the north-west; slopes are in blocks per block, so the shading does not depend on zoom
                    double dx = (h[j][i + 1] - h[j][i]) / step, dz = (h[j + 1][i] - h[j][i]) / step;
                    double light = Math.clamp((dx + dz + 1.6) / (Math.sqrt(1 + dx * dx + dz * dz) * 1.87), 0.25, 1.15);
                    rgb = shade(base, light);
                }
                img.setRGB(i, j, rgb);
            }
        File out = new File(o.getOrDefault("out", "preview.png"));
        ImageIO.write(img, "png", out);
        System.out.printf("%s: %.0f blocks across (%.1f per pixel), centre %.0f %.0f, Y %.0f..%.0f, %.0f%% water, %.1f s%n",
                out, width, step, cx, cz, lo, hi, 100.0 * wet / (px * px), (System.nanoTime() - start) / 1e9);
        int[] n = a.exploredChanges();
        if (n != null) System.out.println(n[0] + " explored chunks on record, " + n[1] + " differ from this atlas");
    }

    private static void usage(String why) {
        System.err.println(why + "\nusage: preview.sh --atlas DIR [--at LAT,LON | --block X,Z] [--width BLOCKS] [--px N] [--out FILE.png] [--biomes] [--world WORLD_DIR]");
        System.exit(2);
    }

    private static int tint(double y, int sea, double top) {
        double t = Math.clamp((y - sea) / (top - sea), 0, 1);
        return t < 0.35 ? mix(0x7d9c5c, 0xb3a46e, t / 0.35) : t < 0.75 ? mix(0xb3a46e, 0x8a7560, (t - 0.35) / 0.4) : mix(0x8a7560, 0xf2f2f2, (t - 0.75) / 0.25);
    }

    /** A steady colour per biome name, so two previews of one atlas can be compared. */
    private static int biomeColour(Atlas a, double x, double z) {
        int b = a.biome(x, z);
        if (b < 0) return 0x808080;
        int h = a.palette.get(b).hashCode() * 0x9E3779B1;
        return mix((h >>> 8) & 0xffffff, 0xa0a890, 0.4);
    }

    private static int mix(int from, int to, double t) {
        int r = 0;
        for (int s = 0; s <= 16; s += 8) r |= (int) Math.round(((from >> s) & 0xff) * (1 - t) + ((to >> s) & 0xff) * t) << s;
        return r;
    }

    private static int shade(int c, double f) {
        int r = 0;
        for (int s = 0; s <= 16; s += 8) r |= (int) Math.min(255, ((c >> s) & 0xff) * f) << s;
        return r;
    }
}
