import dev.elysium.earth.gen.Mind;
import java.awt.image.BufferedImage;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Pictures of a buried computer without the game, in a few seconds, lit flat so that its shape shows:
 *   MindView SEED OUT.png x y z yaw pitch [fov]     (x, z from the middle; y above the chamber floor)
 *   MindView check N                                (seeds 1 to N: anything left floating, or out of reach on foot)
 *   MindView SEED floating                          (what the plan leaves hanging on nothing, before it is swept)
 *   MindView SEED - plan Y OUT.png                  (one level seen from above)
 */
public final class MindView {
    static final int W = 960, H = 540;

    static int colour(BlockState s) {
        String n = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath();
        if (s.getLightEmission() > 0 && !n.equals("sculk_catalyst") && !n.equals("sculk_sensor")) return n.contains("oxidized") ? 0x3fd0a8 : n.contains("weathered") ? 0x8fe39a : n.contains("crying") ? 0x8a3cff : n.contains("froglight") ? 0xf4d9ff : 0xffb26b;
        if (s.is(Blocks.WATER)) return 0x1d3f66;
        if (n.startsWith("sculk")) return n.equals("sculk_shrieker") ? 0xb9c7a0 : n.equals("sculk_sensor") ? 0x1f8c96 : 0x0d3a45;
        if (n.contains("oxidized")) return 0x4a8f7a;
        if (n.contains("weathered")) return 0x63876a;
        if (n.contains("blackstone")) return 0x2c2833;
        if (n.contains("tuff")) return 0x6a6f66;
        if (n.contains("basalt")) return 0x46464c;
        if (n.contains("chain") || n.contains("ladder")) return 0x8a8a92;
        if (n.equals("chest") || n.equals("barrel")) return 0xc98f3c;
        if (n.contains("cracked") || n.contains("cobbled")) return 0x55555a;
        if (n.contains("polished")) return 0x5a5a62;
        return 0x42424a;
    }

    /** Walks everywhere one can on foot from the chamber's floor, and says which rooms and caches were never reached. */
    private static void walk(Mind mind, String name) {
        java.util.ArrayDeque<int[]> open = new java.util.ArrayDeque<>();
        java.util.Set<Long> seen = new java.util.HashSet<>();
        int r = mind.reach();
        for (int x = -40; x <= 40; x++) if (stands(mind, x, 1, 0) && open.isEmpty()) open.add(new int[] {x, 1, 0});
        while (!open.isEmpty()) {
            int[] p = open.poll();
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) for (int dy = 1; dy >= -3; dy--) {
                int x = p[0] + d[0], y = p[1] + dy, z = p[2] + d[1];
                if (Math.abs(x) > r || Math.abs(z) > r || !stands(mind, x, y, z)) continue;
                if (dy == 1 && !passes(mind, p[0], p[1] + 2, p[2])) continue;
                if (dy < 0 && !passes(mind, x, p[1] + 1, z)) continue;
                if (seen.add(key(x, y, z))) open.add(new int[] {x, y, z});
                break;
            }
            // A running jump clears a hole two blocks wide.
            for (int[] d : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) for (int far = 2; far <= 3; far++) {
                int x = p[0] + d[0] * far, z = p[2] + d[1] * far;
                boolean clear = stands(mind, x, p[1], z) && passes(mind, p[0], p[1] + 2, p[2]);
                for (int k = 1; k < far; k++) clear &= passes(mind, p[0] + d[0] * k, p[1] + 1, p[2] + d[1] * k) && passes(mind, p[0] + d[0] * k, p[1] + 2, p[2] + d[1] * k) && passes(mind, p[0] + d[0] * k, p[1], p[2] + d[1] * k);
                if (clear && seen.add(key(x, p[1], z))) open.add(new int[] {x, p[1], z});
            }
        }
        System.out.println(name + "places one can stand: " + seen.size() + ", highest " + seen.stream().mapToLong(k -> (k >> 40) - 100).max().orElse(0));
        for (String room : mind.rooms()) {
            String[] s = room.split(" ");
            int x = Integer.parseInt(s[1]), z = Integer.parseInt(s[2]), n = 0;
            for (int dx = -10; dx <= 10; dx++) for (int dz = -10; dz <= 10; dz++) if (seen.contains(key(x + dx, 1, z + dz))) n++;
            if (n < 40) System.out.println(name + "NOT REACHED " + room + " " + n);
        }
        for (Mind.Cache c : mind.caches()) {
            boolean got = false;
            for (int dx = -3; dx <= 3; dx++) for (int dz = -3; dz <= 3; dz++) for (int dy = -2; dy <= 2; dy++) got |= seen.contains(key(c.x() + dx, c.y() + dy, c.z() + dz));
            if (!got) {
                System.out.println(name + "CACHE NOT REACHED " + c);
                for (int z = c.z() - 9; z <= c.z() + 9; z++) {
                    StringBuilder row = new StringBuilder("  z " + z + " ");
                    for (int x = c.x() - 14; x <= c.x() + 14; x++) row.append(seen.contains(key(x, c.y(), z)) ? 'o' : passes(mind, x, c.y(), z) ? '.' : '#');
                    System.out.println(row);
                }
            }
        }
    }

    private static long key(int x, int y, int z) { return (long) (y + 100) << 40 | (long) (x + 500000) << 20 | (z + 500000); }

    private static boolean passes(Mind mind, int x, int y, int z) {
        net.minecraft.world.level.block.state.BlockState s = mind.at(x, y, z);
        return s != null && s.getFluidState().isEmpty() && s.getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, net.minecraft.core.BlockPos.ZERO).isEmpty();
    }

    private static boolean stands(Mind mind, int x, int y, int z) {
        if (!passes(mind, x, y, z) || !passes(mind, x, y + 1, z)) return false;
        net.minecraft.world.level.block.state.BlockState under = mind.at(x, y - 1, z);
        return under == null || !under.getCollisionShape(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, net.minecraft.core.BlockPos.ZERO).isEmpty();
    }

    public static void main(String[] a) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        if (a[0].equals("check")) {
            // Every seed named (or 1 to N): what still floats once swept, and what cannot be walked to.
            long[] seeds = a.length == 2 ? java.util.stream.LongStream.rangeClosed(1, Long.parseLong(a[1])).toArray() : java.util.Arrays.stream(a).skip(1).mapToLong(Long::parseLong).toArray();
            java.util.Arrays.stream(seeds).parallel().forEach(s -> {
                Mind m = new Mind(s, 120);
                for (var g : m.left()) System.out.println(s + " FLOATS " + g.size() + " " + m.at(g.getFirst()[0], g.getFirst()[1], g.getFirst()[2]) + " " + java.util.Arrays.toString(g.getFirst()));
                walk(m, s + " ");
            });
            return;
        }
        long seed = Long.parseLong(a[0]);
        Mind mind = new Mind(seed, 120);
        if (a[1].equals("rooms")) { mind.rooms().forEach(System.out::println); return; }
        if (a[1].equals("walk")) { walk(mind, ""); return; }
        if (a[1].equals("floating")) {
            long t = System.nanoTime();
            var groups = mind.floating();
            java.util.Map<String, int[]> kinds = new java.util.TreeMap<>();
            for (var g : groups) {
                java.util.Set<String> names = new java.util.TreeSet<>();
                for (int[] p : g) names.add(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(mind.planned(p[0], p[1], p[2]).getBlock()).getPath());
                int[] p = g.getFirst();
                String room = "chamber";
                for (String r : mind.rooms()) { String[] f = r.split(" "); if (Math.abs(p[0] - Integer.parseInt(f[1])) <= 12 && Math.abs(p[2] - Integer.parseInt(f[2])) <= 12) room = f[0]; }
                int[] n = kinds.computeIfAbsent(room + " " + names, k -> new int[] {0, 0, p[0], p[1], p[2]});
                n[0]++; n[1] += g.size();
            }
            kinds.forEach((k, n) -> System.out.println("FLOAT " + k + " | groups " + n[0] + " blocks " + n[1] + " at " + n[2] + " " + n[3] + " " + n[4]));
            for (var g : mind.left()) { int[] p = g.getFirst(); System.out.println("LEFT " + g.size() + " " + mind.at(p[0], p[1], p[2]) + " at " + p[0] + " " + p[1] + " " + p[2]); }
            System.out.println("TOOK " + (System.nanoTime() - t) / 1000000 + " ms");
            return;
        }
        if (a[1].equals("slice")) {
            for (int x = Integer.parseInt(a[2]); x <= Integer.parseInt(a[3]); x++) {
                StringBuilder col = new StringBuilder(x + ":");
                for (int y = Integer.parseInt(a[5]); y <= Integer.parseInt(a[5]) + 6; y++) { var b = mind.at(Integer.parseInt(a[4]) == 0 ? x : 0, y, Integer.parseInt(a[4]) == 0 ? 0 : x); col.append(' ').append(b == null ? "ROCK" : b.getBlock().getDescriptionId().replace("block.minecraft.", "")); }
                System.out.println(col);
            }
            return;
        }
        if (a[1].equals("-")) {
            int y = Integer.parseInt(a[3]), n = 2 * mind.reach() + 8;
            BufferedImage plan = new BufferedImage(n, n, BufferedImage.TYPE_INT_RGB);
            IntStream.range(0, n).parallel().forEach(j -> {
                for (int i = 0; i < n; i++) for (int d = 0; d < 40; d++) {
                    BlockState s = mind.at(i - n / 2, y - d, j - n / 2);
                    if (s == null) break;
                    if (!s.isAir()) { plan.setRGB(i, j, shade(colour(s), 1 - d / 55.0)); break; }
                }
            });
            ImageIO.write(plan, "png", new java.io.File(a[4]));
            return;
        }
        double x0 = Double.parseDouble(a[2]), y0 = Double.parseDouble(a[3]), z0 = Double.parseDouble(a[4]), yaw = Math.toRadians(Double.parseDouble(a[5])), pitch = Math.toRadians(Double.parseDouble(a[6]));
        double tan = Math.tan(Math.toRadians(a.length > 7 ? Double.parseDouble(a[7]) : 80) / 2);
        double fx = -Math.sin(yaw) * Math.cos(pitch), fy = -Math.sin(pitch), fz = Math.cos(yaw) * Math.cos(pitch), rx = -Math.cos(yaw), rz = -Math.sin(yaw);
        double ux = rz * fy, uy = rx * fz - rz * fx, uz = -rx * fy;
        if (uy < 0) { ux = -ux; uy = -uy; uz = -uz; }
        double upX = ux, upY = uy, upZ = uz;
        BufferedImage image = new BufferedImage(W, H, BufferedImage.TYPE_INT_RGB);
        IntStream.range(0, H).parallel().forEach(py -> {
            for (int px = 0; px < W; px++) {
                double sx = (px + 0.5 - W / 2.0) / (W / 2.0) * tan, sy = (H / 2.0 - py - 0.5) / (W / 2.0) * tan;
                double dx = fx + rx * sx + upX * sy, dy = fy + upY * sy, dz = fz + rz * sx + upZ * sy, l = Math.sqrt(dx * dx + dy * dy + dz * dz);
                image.setRGB(px, py, trace(mind, x0 + 0.5, y0 + 0.5, z0 + 0.5, dx / l, dy / l, dz / l));
            }
        });
        ImageIO.write(image, "png", new java.io.File(a[1]));
    }

    static int shade(int c, double f) {
        f = Math.max(0, f);
        return (int) Math.min(255, (c >> 16 & 255) * f) << 16 | (int) Math.min(255, (c >> 8 & 255) * f) << 8 | (int) Math.min(255, (c & 255) * f);
    }

    static int trace(Mind mind, double x, double y, double z, double dx, double dy, double dz) {
        int i = (int) Math.floor(x), j = (int) Math.floor(y), k = (int) Math.floor(z), side = 0;
        int si = dx > 0 ? 1 : -1, sj = dy > 0 ? 1 : -1, sk = dz > 0 ? 1 : -1;
        double tx = dx == 0 ? 1e30 : (dx > 0 ? i + 1 - x : x - i) / Math.abs(dx), ty = dy == 0 ? 1e30 : (dy > 0 ? j + 1 - y : y - j) / Math.abs(dy), tz = dz == 0 ? 1e30 : (dz > 0 ? k + 1 - z : z - k) / Math.abs(dz);
        double t = 0;
        while (t < 220) {
            if (tx < ty && tx < tz) { t = tx; tx += 1 / Math.abs(dx); i += si; side = 0; }
            else if (ty < tz) { t = ty; ty += 1 / Math.abs(dy); j += sj; side = 1; }
            else { t = tz; tz += 1 / Math.abs(dz); k += sk; side = 2; }
            BlockState s = mind.at(i, j, k);
            if (s == null) return 0;
            if (s.isAir()) continue;
            double face = side == 0 ? 0.82 : side == 1 ? (sj < 0 ? 1.05 : 0.6) : 0.95;
            if (s.getLightEmission() > 0 && !s.is(Blocks.SCULK_CATALYST) && !s.is(Blocks.SCULK_SENSOR)) face = 1;
            return shade(colour(s), face * (0.35 + 0.95 * Math.exp(-t / 90)) * 1.15);
        }
        return 0;
    }
}
