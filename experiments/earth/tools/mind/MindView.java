import dev.elysium.earth.gen.Mind;
import java.awt.image.BufferedImage;
import java.util.stream.IntStream;
import javax.imageio.ImageIO;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Pictures of a buried computer without the game, in a few seconds, lit flat so that its shape shows:
 *   MindView SEED OUT.png x y z yaw pitch [fov]     (x, z from the middle; y above the chamber floor)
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

    public static void main(String[] a) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        long seed = Long.parseLong(a[0]);
        Mind mind = new Mind(seed, 120);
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
