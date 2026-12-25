package dev.elysium.atlas;

import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;

import java.io.DataOutputStream;
import java.io.BufferedOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.stream.IntStream;

/** Writes the ground the mod would build (no Tectonic noise, no plants) over a square, for longview.py. */
public final class LongView {
    /** args: atlasDir centreX centreZ halfWidth step seed out */
    public static void main(String[] args) throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        Atlas.worldSeed = Long.parseLong(args[5]);
        Atlas a = Atlas.open(Path.of(args[0]));
        int cx = Integer.parseInt(args[1]), cz = Integer.parseInt(args[2]), r = Integer.parseInt(args[3]), s = Integer.parseInt(args[4]);
        int n = 2 * r / s;
        float[] ground = new float[n * n], water = new float[n * n];
        int[] biome = new int[n * n];
        IntStream.range(0, n).parallel().forEach(j -> {
            for (int i = 0; i < n; i++) {
                int x = cx - r + i * s, z = cz - r + j * s, k = j * n + i;
                Water.Column c = a.column(x, z);
                boolean sea = c.height() < a.seaLevelY;
                int w = c.fluid() != Water.NO_FLUID && c.fluid() > c.height() ? c.fluid() : sea ? a.seaLevelY : Water.NO_FLUID;
                water[k] = w == Water.NO_FLUID ? -1000 : w;
                ground[k] = (float) (c.height() + (w == Water.NO_FLUID ? a.hills(x, z) * Terrain.roughness(a, x, z) : 0));
                biome[k] = a.biome(x, z);
            }
        });
        try (var out = new DataOutputStream(new BufferedOutputStream(Files.newOutputStream(Path.of(args[6]))))) {
            out.writeInt(n);
            for (float v : ground) out.writeFloat(v);
            for (float v : water) out.writeFloat(v);
            for (int b : biome) out.writeShort(b);
            out.writeUTF(String.join("\n", a.palette));
        }
    }
}
