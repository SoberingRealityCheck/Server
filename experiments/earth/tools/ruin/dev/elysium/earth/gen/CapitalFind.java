package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import java.nio.file.Path;

/**
 * Where a seed puts a kingdom's capital, from map tiles in a folder (levels 1 to 4), without the game:
 *   CapitalFind TILES LON LAT REACH SEED...
 * Castles are looked at; towns, highways and other builds are not.
 */
final class CapitalFind {
    public static void main(String[] a) {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        double lon = Double.parseDouble(a[1]), lat = Double.parseDouble(a[2]);
        double[] seat = dev.elysium.earth.WorldFrame.toBlock(lon, lat);
        for (int i = 4; i < a.length; i++) {
            long seed = Long.parseLong(a[i]), start = System.nanoTime();
            Decay decay = Decay.at(lon, lat);
            Land land = new Land(new TileSource.Folder(Path.of(a[0])), 12, seed, (px, pz) -> 0.5);
            EarthCastles castles = new EarthCastles(land, new Noise(seed), (px, pz) -> decay, (px, pz, r) -> true, (px, pz, r) -> true, (px, pz) -> 0, (k, px, pz, r) -> false, seed);
            var capitals = new EarthCapitals(land, new Noise(seed), (px, pz) -> decay, castles::strength, (px, pz, r) -> true, (px, pz, r) -> !castles.seated(px, pz, r), (k, px, pz, r) -> false, (px, pz, h) -> null, seed);
            System.out.println("seed " + seed + ": " + capitals.spots((int) seat[0], (int) seat[1], Integer.parseInt(a[3])) + " in " + (System.nanoTime() - start) / 1000000 + " ms");
            var mills = capitals.windmills((int) seat[0] - 99999, (int) seat[1] - 99999, (int) seat[0] + 99999, (int) seat[1] + 99999);
            if (!mills.isEmpty()) System.out.println("windmills " + mills.size() + " " + mills.stream().limit(400).map(m -> m[0] + "," + m[1]).toList());
        }
    }
}
