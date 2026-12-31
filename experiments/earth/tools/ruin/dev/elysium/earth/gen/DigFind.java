package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Which buried houses a seed puts about a place, and what lies buried in the castles' villages and battlefields there, from
 * map tiles in a folder (levels 0 to 4), without the game:
 *   DigFind TILES SEED REACH x:z:lon:lat...
 * Towns, highways and other builds are not looked at.
 */
final class DigFind {
    public static void main(String[] a) {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        long seed = Long.parseLong(a[1]);
        int reach = Integer.parseInt(a[2]);
        for (int i = 3; i < a.length; i++) {
            String[] p = a[i].split(":");
            int x = Integer.parseInt(p[0]), z = Integer.parseInt(p[1]);
            Decay decay = Decay.at(Double.parseDouble(p[2]), Double.parseDouble(p[3]));
            Land land = new Land(new TileSource.Folder(Path.of(a[0])), 0, seed, (px, pz) -> 0.5);
            Noise noise = new Noise(seed);
            var castles = new EarthCastles(land, noise, (px, pz) -> decay, (px, pz, r) -> true, (px, pz, r) -> true, (px, pz) -> 0, (kind, px, pz, r) -> false, seed);
            var digs = new EarthDigs(land, noise, (px, pz) -> decay, (px, pz, r) -> !castles.within(px, pz, r), castles::seated, (px, pz, r) -> false, seed);
            long start = System.nanoTime();
            var found = digs.about(x, z, reach);
            long took = (System.nanoTime() - start) / 1000000;
            Land.Sample s = new Land.Sample();
            for (var d : found) {
                double low = 1e9, high = -1e9;
                for (int k = 0; k < 49; k++) { land.at(1, d.x() + (k % 7 - 3) * 5, d.z() + (k / 7 - 3) * 5, s); low = Math.min(low, s.ground); high = Math.max(high, s.ground); }
                System.out.printf("[find] house %d %d %d %s relief %.1f near a castle %s%n", d.x(), d.y(), d.z(), d.plan().substring(13, 19), high - low, castles.seated(d.x(), d.z(), 1600));
            }
            List<Buried> spots = castles.finds(x, z, reach);
            Map<String, Integer> kinds = new TreeMap<>();
            for (Buried b : spots) kinds.merge(b.table(), 1, Integer::sum);
            System.out.println("[find] about " + a[i] + ": " + found.size() + " houses in " + took + " ms; buried in ruins " + kinds);
        }
    }
}
