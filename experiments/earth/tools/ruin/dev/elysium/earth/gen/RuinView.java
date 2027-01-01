package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.util.List;
import java.util.function.DoubleBinaryOperator;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Pictures of castles and halls (-Dkind=hall, battle, village, homestead, dig) without the game, on a made-up hill, in some seconds:
 *   RuinView OUT.png COLUMNS VIEWS seed:lon:lat[:gloom]...
 * VIEWS is a list of out,up,turn,pitch[,slice]: blocks from the middle, blocks over the summit, degrees about it and down.
 * With a slice, everything nearer than that many blocks from the middle is cut away, to look inside.
 */
final class RuinView {
    static final int W = Integer.getInteger("w", 640), H = Integer.getInteger("h", W * 3 / 4), REACH = Integer.getInteger("reach", 170), DEEP = 70, TALL = Integer.getInteger("tall", 170);

    public static void main(String[] a) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        int columns = Integer.parseInt(a[1]);
        String[] views = a[2].split(";");
        int count = (a.length - 3) * views.length;
        BufferedImage sheet = new BufferedImage(W * columns, H * ((count + columns - 1) / columns), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        int n = 0;
        for (int i = 3; i < a.length; i++) {
            String[] at = a[i].split(":");
            long seed = Long.parseLong(at[0]);
            Decay decay = Decay.at(Double.parseDouble(at[1]), Double.parseDouble(at[2]));
            Noise noise = new Noise(seed);
            DoubleBinaryOperator land = hill(noise);
            long start = System.nanoTime();
            double gloom = at.length > 3 ? Double.parseDouble(at[3]) : EarthCastles.gloom(seed, Double.parseDouble(System.getProperty("dark", "0")));
            long own = seed * 0x9E3779B97F4A7C15L;
            Ruin castle = made(seed, own, gloom, noise, decay);
            land = castle.land;
            var cubes = castle.blocks().cubes();
            System.out.println(seed + " " + castle.plan() + " blocks " + cubes.values().stream().mapToInt(List::size).sum() + " in " + (System.nanoTime() - start) / 1000000 + " ms");
            int[] cells = fill(castle, cubes.values(), land, decay);
            // -Dat=market: looks at a place one can walk to, by its name.
            int[] at0 = castle.landmarks().get(System.getProperty("at", ""));
            AT = at0 == null ? new double[3] : new double[]{at0[0] - castle.x, at0[1] - castle.base, at0[2] - castle.z};
            for (String view : views) {
                double[] v = java.util.Arrays.stream(view.split(",")).mapToDouble(Double::parseDouble).toArray();
                g.drawImage(view(cells, castle.base, v), W * (n % columns), H * (n / columns), null);
                g.setColor(Color.BLACK);
                g.drawString(seed + "", W * (n % columns) + 6, H * (n / columns) + 14);
                n++;
            }
        }
        ImageIO.write(sheet, "png", new java.io.File(a[0]));
    }

    /** A ruin of the kind asked for, on ground such as it would pick. */
    static Ruin made(long seed, long own, double gloom, Noise noise, Decay decay) {
        // -Dkingdom=almenar: built, flagged and guarded by one.
        return plain(seed, own, gloom, noise, decay).of(Kingdom.named(System.getProperty("kingdom", "")), Kingdom.named("umrith"));
    }
    private static Ruin plain(long seed, long own, double gloom, Noise noise, Decay decay) {
        return switch (System.getProperty("kind", "castle")) {
            case "hall" -> new GrandHall(0, 0, own, gloom, noise, decay, swells(noise));
            case "battle" -> new Battlefield(0, 0, seed, own, gloom, noise, decay, swells(noise));
            case "village" -> new WalledVillage(0, 0, seed, own, gloom, Boolean.getBoolean("lived"), noise, decay, swells(noise));
            case "homestead" -> new Homestead(0, 0, seed, List.of(Trade.FARM, Trade.MILLER, Trade.SHEPHERD, Trade.POTTER, Trade.TANNER, Trade.WOODCUTTER, Trade.BEEKEEPER, Trade.HOME).get((int) seed % 8), own, gloom, Boolean.getBoolean("lived"), noise, decay, swells(noise));
            case "almenar" -> new Almenar(0, 0, own, gloom, noise, decay, hill(noise), java.util.Map.of("minecraft:horse", 1));
            case "tinahar" -> new Tinahar(0, 0, own, gloom, noise, decay, foot(noise), java.util.Map.of("minecraft:donkey", 1));
            case "jarcity" -> new JarCity(0, 0, own, gloom, noise, decay, foot(noise), java.util.Map.of("minecraft:donkey", 1));
            case "mananthal" -> new Mananthal(0, 0, own, gloom, noise, decay, foot(noise));
            case "flowercity" -> new FlowerCity(0, 0, own, gloom, noise, decay, rise(noise));
            case "kigume" -> new Kigume(0, 0, own, gloom, noise, decay, rise(noise), java.util.Map.of("elysium_mounts:elk", 1));
            case "twincity" -> new TwinCity(0, 0, own, gloom, noise, decay, rise(noise), java.util.Map.of("elysium_mounts:elk", 1));
            case "gatsaga" -> new Gatsaga(0, 0, own, gloom, noise, decay, rise(noise), 0.6 * seed, java.util.Map.of("minecraft:horse", 1));
            case "pleyamar" -> new Pleyamar(0, 0, own, gloom, noise, decay, coast(noise), wet(noise), coastWay(noise), 0);
            case "fancity" -> new FanCity(0, 0, own, gloom, noise, decay, coast(noise), wet(noise));
            case "tealloch" -> new Tealloch(0, 0, own, gloom, noise, decay, swells(noise), 1.1 * seed);
            case "hearthcity" -> new HearthCity(0, 0, own, gloom, noise, decay, swells(noise));
            case "umrith" -> new Umrith(0, 0, own, gloom, noise, decay, swells(noise), 1.1 * seed, java.util.Map.of("minecraft:horse", 5));
            case "wagoncity" -> new WagonCity(0, 0, own, gloom, noise, decay, swells(noise), java.util.Map.of("minecraft:horse", 5));
            case "battour" -> new Battour(0, 0, own, gloom, noise, decay, bank(noise), wetBank(noise), coastWay(noise));
            case "leveecity" -> new LeveeCity(0, 0, own, gloom, noise, decay, bank(noise), wetBank(noise));
            case "kuparsaar" -> new Kuparsaar(0, 0, own, gloom, noise, decay, bank(noise), wetBank(noise), coastWay(noise));
            case "starcity" -> new StarCity(0, 0, own, gloom, noise, decay, bank(noise), wetBank(noise));
            case "bielden" -> new Bielden(0, 0, own, gloom, noise, decay, swells(noise), 1.1 * seed);
            case "vigilcity" -> new VigilCity(0, 0, own, gloom, noise, decay, swells(noise));
            case "boukane" -> new Boukane(0, 0, own, gloom, noise, decay, bank(noise), wetBank(noise), coastWay(noise));
            case "havencity" -> new HavenCity(0, 0, own, gloom, noise, decay, bank(noise), wetBank(noise));
            case "azogar" -> new Azogar(0, 0, own, gloom, noise, decay, swells(noise), 1.1 * seed);
            case "mirrorcity" -> new MirrorCity(0, 0, own, gloom, noise, decay, swells(noise));
            case "hollowcity" -> new HollowCity(0, 0, own, gloom, noise, decay, swells(noise));
            case "veillaye" -> new Veillaye(0, 0, own, gloom, noise, decay, swells(noise), 1.1 * seed);
            case "saltcity" -> new SaltCity(0, 0, own, gloom, noise, decay, rise(noise), java.util.Map.of("minecraft:horse", 1));
            case "dig" -> new Dig(0, 0, own, Boolean.getBoolean("open"), noise, decay, (x, z) -> 0.35 * swells(noise).applyAsDouble(x, z));
            default -> new Castle(0, 0, own, gloom, noise, decay, hill(noise));
        };
    }

    /** Easy ground. -Dlift=2200 raises it, for inland kinds: a plan that only holds near the height of the sea shows at once. */
    static final int LIFT = Integer.getInteger("lift", 0);
    static DoubleBinaryOperator swells(Noise noise) { return (x, z) -> LIFT + 5 * noise.at(x, z, 90, 5) + 1.5 * noise.at(x, z, 26, 6); }

    /** Easy ground at the foot of a mesa, which rises on one side. */
    static DoubleBinaryOperator foot(Noise noise) {
        double way = 2 * Math.PI * noise.hash(1, 0, 7), off = 48 + 30 * noise.hash(2, 0, 7), high = 30 + 45 * noise.hash(3, 0, 7), steep = 8 + 9 * noise.hash(4, 0, 7);
        return (x, z) -> 0.3 * LIFT + 0.7 * swells(noise).applyAsDouble(x, z) + high / (1 + Math.exp((off - x * Math.cos(way) - z * Math.sin(way) + 24 * noise.at(x, z, 60, 8)) / steep));
    }

    /** Easy ground that climbs a little to one side, as below a spring. */
    static DoubleBinaryOperator rise(Noise noise) {
        double way = 2 * Math.PI * noise.hash(1, 0, 7), high = 12 + 22 * noise.hash(3, 0, 7);
        return (x, z) -> swells(noise).applyAsDouble(x, z) + high / (1 + Math.exp((90 - x * Math.cos(way) - z * Math.sin(way) + 40 * noise.at(x, z, 90, 8)) / 45));
    }

    /** A slope to the sea, which stands at 0. */
    static double coastWay(Noise noise) { return 2 * Math.PI * noise.hash(5, 0, 7); }
    static DoubleBinaryOperator coast(Noise noise) {
        double way = coastWay(noise), steep = 0.26 + 0.2 * noise.hash(6, 0, 7);
        return (x, z) -> { double u = x * Math.cos(way) + z * Math.sin(way) + 90 + 26 * noise.at(x, z, 130, 8); return swells(noise).applyAsDouble(x, z) * Math.clamp(u / 60, 0, 1) + (u < 0 ? Math.max(-26, 0.16 * u - 2) : 1.5 + steep * u * (1 - 0.0011 * Math.min(400, u))); };
    }
    /** Flat land by a river, which stands at 0. */
    static DoubleBinaryOperator bank(Noise noise) {
        double way = coastWay(noise);
        return (x, z) -> { double u = x * Math.cos(way) + z * Math.sin(way) + 100 + 16 * noise.at(x, z, 130, 8); return u < 0 ? Math.max(-9, 0.3 * u - 1) : 2 + Math.min(4, 0.1 * u) + 0.25 * swells(noise).applyAsDouble(x, z) * Math.clamp(u / 60, 0, 1); };
    }
    static DoubleBinaryOperator wetBank(Noise noise) { var land = bank(noise); return (x, z) -> land.applyAsDouble(x, z) < 0 ? 0 : -1e9; }
    static DoubleBinaryOperator wet(Noise noise) { var land = coast(noise); return (x, z) -> land.applyAsDouble(x, z) < 0 ? 0 : -1e9; }

    /** A hill with a flat top, broader one way than the other, falling faster on some sides. */
    static DoubleBinaryOperator hill(Noise noise) {
        double wide = 58 + 26 * noise.hash(1, 0, 1), steep = 16 + 26 * noise.hash(2, 0, 1), way = Math.PI * noise.hash(3, 0, 1), high = 28 + 24 * noise.hash(4, 0, 1);
        return (x, z) -> {
            double u = x * Math.cos(way) + z * Math.sin(way), w = -x * Math.sin(way) + z * Math.cos(way), d = Math.hypot(u, w * 1.25) + 9 * noise.at(x, z, 34, 2);
            double t = 1 / (1 + Math.exp((d - wide) / steep * 4));
            return high * (t - 1 / (1 + Math.exp(-wide / steep * 4))) + 2.5 * noise.at(x, z, 26, 3);
        };
    }

    static int[] fill(Ruin castle, java.util.Collection<List<GateHall.Block>> cubes, DoubleBinaryOperator land, Decay decay) {
        int side = 2 * REACH, b = castle.base;
        int[] cells = new int[side * side * (DEEP + TALL)];
        BlockState top = (decay.dust() > 0.45 ? Blocks.SAND : Blocks.GRASS_BLOCK).defaultBlockState();
        IntStream.range(-REACH, REACH).parallel().forEach(z -> { for (int x = -REACH; x < REACH; x++) {
            int h = (int) castle.ground(x, z, land.applyAsDouble(x + 0.5, z + 0.5)) - b;
            BlockState cover = castle.cover(x, z);
            for (int y = -DEEP; y <= h && y < TALL; y++) cells[at(x, y, z)] = colour(y < h - 2 ? Blocks.STONE.defaultBlockState() : y < h ? Blocks.DIRT.defaultBlockState() : cover != null ? cover : top);
        } });
        for (var cube : cubes) for (GateHall.Block k : cube) if (inside(k.x(), k.y() - b, k.z())) cells[at(k.x(), k.y() - b, k.z())] = k.state().isAir() ? 0 : colour(k.state());
        EarthCastles.Free never = (x, z, r) -> false;
        if (castle.filled(never) != null) for (var cube : castle.filled(never).cubes().values()) for (GateHall.Block k : cube) if (inside(k.x(), k.y() - b, k.z())) cells[at(k.x(), k.y() - b, k.z())] = colour(k.state());
        // Finds in bright red.
        for (Buried f : castle.uncovered(never)) { if (Boolean.getBoolean("finds")) System.out.println("  " + f); if (inside(f.x(), f.y() - b, f.z())) cells[at(f.x(), f.y() - b, f.z())] = 0xFFFF2020; }
        return cells;
    }

    private static double[] AT = new double[3];
    static BufferedImage view(int[] cells, int base, double[] v) {
        double turn = Math.toRadians(v[2]), pitch = -Math.toRadians(v[3]), yaw = turn + Math.PI, tan = 0.75;
        double ox = AT[0] + v[0] * Math.cos(turn), oy = AT[1] + v[1], oz = AT[2] + v[0] * Math.sin(turn), slice = v.length > 4 ? v[4] : 1e9;
        double fx = Math.cos(yaw) * Math.cos(pitch), fy = Math.sin(pitch), fz = Math.sin(yaw) * Math.cos(pitch), rx = -Math.sin(yaw), rz = Math.cos(yaw);
        double ux = -Math.cos(yaw) * Math.sin(pitch), uy = Math.cos(pitch), uz = -Math.sin(yaw) * Math.sin(pitch);
        BufferedImage image = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        IntStream.range(0, H).parallel().forEach(py -> {
            for (int px = 0; px < W; px++) {
                double sx = (px + 0.5 - W / 2.0) / (W / 2.0) * tan, sy = (H / 2.0 - py - 0.5) / (W / 2.0) * tan;
                double dx = fx + rx * sx + ux * sy, dy = fy + uy * sy, dz = fz + rz * sx + uz * sy, sox = ox, soy = oy, soz = oz;
                if (slice < 1e8) {
                    // Start on the cutting plane.
                    double t = (v[0] - slice) / -(dx * Math.cos(turn) + dz * Math.sin(turn));
                    sox += dx * t; soy += dy * t; soz += dz * t;
                }
                double[] hit = trace(cells, sox, soy, soz, dx, dy, dz);
                int c = 0xBFD0DE;
                if (hit != null) {
                    int face = (int) hit[4];
                    double light = face == 1 ? 1 : face == 0 ? 0.72 : 0.85;
                    if (slice > 1e8 && trace(cells, hit[0], hit[1], hit[2], 0.5, 0.7, 0.35) != null) light *= 0.6;
                    c = shade((int) hit[3], light);
                }
                image.setRGB(px, py, c);
            }
        });
        return image;
    }

    static boolean inside(int x, int y, int z) { return x >= -REACH && x < REACH && z >= -REACH && z < REACH && y >= -DEEP && y < TALL; }
    static int at(int x, int y, int z) { return ((y + DEEP) * 2 * REACH + z + REACH) * 2 * REACH + x + REACH; }
    static int colour(BlockState s) {
        int c = s.getBlock().defaultMapColor().col;
        // Deepslate's own colour on a map is all one grey.
        if (s.is(Blocks.POLISHED_DEEPSLATE)) c = 0x5C5C62;
        if (s.is(Blocks.DEEPSLATE_BRICKS)) c = 0x47474A;
        if (s.is(Blocks.POLISHED_BLACKSTONE_BRICKS)) c = 0x302B33;
        if (s.is(Blocks.DEEPSLATE_TILES) || s.is(Blocks.CRACKED_DEEPSLATE_TILES)) c = 0x36363A;
        if (s.is(Blocks.TINTED_GLASS)) c = 0x1C1720;
        return 0xFF000000 | (c == 0 ? 0x9FB0B8 : c);
    }
    static int shade(int c, double by) { return (int) ((c >> 16 & 255) * by) << 16 | (int) ((c >> 8 & 255) * by) << 8 | (int) ((c & 255) * by); }

    static double[] trace(int[] cells, double ox, double oy, double oz, double dx, double dy, double dz) {
        int x = (int) Math.floor(ox), y = (int) Math.floor(oy), z = (int) Math.floor(oz), sx = dx > 0 ? 1 : -1, sy = dy > 0 ? 1 : -1, sz = dz > 0 ? 1 : -1, face = 0;
        double ix = Math.abs(1 / dx), iy = Math.abs(1 / dy), iz = Math.abs(1 / dz);
        double tx = (dx > 0 ? x + 1 - ox : ox - x) * ix, ty = (dy > 0 ? y + 1 - oy : oy - y) * iy, tz = (dz > 0 ? z + 1 - oz : oz - z) * iz, t = 0;
        for (int n = 0; n < 1400; n++) {
            if (inside(x, y, z) && cells[at(x, y, z)] != 0) return new double[]{ox + dx * t - 1e-3 * dx, oy + dy * t - 1e-3 * dy, oz + dz * t - 1e-3 * dz, cells[at(x, y, z)], face};
            if (tx < ty && tx < tz) { t = tx; tx += ix; x += sx; face = 0; } else if (ty < tz) { t = ty; ty += iy; y += sy; face = 1; } else { t = tz; tz += iz; z += sz; face = 2; }
        }
        return null;
    }
}
