package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import java.nio.file.Path;

/**
 * Which castles a seed puts about a place, from map tiles in a folder (levels 1 to 4), without the game:
 *   CastleFind TILES SEED REACH x:z:lon:lat...
 * Towns, highways and other builds are not looked at.
 */
final class CastleFind {
    public static void main(String[] a) {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        long seed = Long.parseLong(a[1]);
        int reach = Integer.parseInt(a[2]);
        for (int i = 3; i < a.length; i++) {
            String[] p = a[i].split(":");
            int x = Integer.parseInt(p[0]), z = Integer.parseInt(p[1]);
            Decay decay = Decay.at(Double.parseDouble(p[2]), Double.parseDouble(p[3]));
            var castles = new EarthCastles(new Land(new TileSource.Folder(Path.of(a[0])), 0, seed, (px, pz) -> 0.5), new Noise(seed), (px, pz) -> decay, (px, pz, r) -> true, (px, pz, r) -> true, (px, pz) -> Double.parseDouble(System.getProperty("dark", "0")), (kind, px, pz, r) -> false, seed);
            long start = System.nanoTime();
            int found = castles.about(x, z, reach).size();
            System.out.println("about " + a[i] + ": " + found + " in " + (System.nanoTime() - start) / 1000000 + " ms");
        }
    }
}
