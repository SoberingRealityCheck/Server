package dev.elysium.atlas;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;

import java.io.BufferedOutputStream;
import java.io.DataOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.IntStream;

/**
 * Coarse atlas ground height and ecoregion of a whole atlas: the input of Illuminate's tools/bake_ground.py, which
 * adds how far run-time landforms rise. (Sampling the landforms themselves this sparsely takes hours.)
 */
public final class GroundMap {
    /** args: atlasDir minX minZ maxX maxZ step out. Writes int nx, nz, minX, minZ, step, then per row float height, then short eco. */
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        Atlas a = Atlas.open(Path.of(args[0]));
        int x0 = Integer.parseInt(args[1]), z0 = Integer.parseInt(args[2]), step = Integer.parseInt(args[5]);
        int nx = (Integer.parseInt(args[3]) - x0) / step, nz = (Integer.parseInt(args[4]) - z0) / step;
        float[] h = new float[nx * nz];
        short[] eco = new short[nx * nz];
        // by 8192-block squares, the size of the broad level's tiles: row by row would reload every tile for every row
        int t = Math.max(1, 8192 / step), tx = (nx + t - 1) / t, tz = (nz + t - 1) / t;
        IntStream.range(0, tx * tz).parallel().forEach(k -> {
            for (int j = k / tx * t; j < Math.min(nz, (k / tx + 1) * t); j++)
                for (int i = k % tx * t; i < Math.min(nx, (k % tx + 1) * t); i++) {
                    double x = x0 + (i + 0.5) * step, z = z0 + (j + 0.5) * step;
                    h[j * nx + i] = (float) Math.max(a.seaLevelY, a.heightOrOcean(x, z));
                    String n = a.regions == null ? null : a.regions.name(a.regions.at(x, z));
                    eco[j * nx + i] = n == null ? 0 : Short.parseShort(n.split(":")[1]);
                }
        });
        try (var out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(Path.of(args[6]))))) {
            for (int v : new int[]{nx, nz, x0, z0, step}) out.writeInt(v);
            for (float v : h) out.writeFloat(v);
            for (short v : eco) out.writeShort(v);
        }
    }
}
