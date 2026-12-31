package dev.elysium.earth.gen;

import dev.elysium.earth.WorldFrame;
import dev.elysium.earth.town.Decay;
import java.nio.file.Path;

/**
 * How long the ticking server is held up as someone nears the broken station, a working one and some stretches: TetherWait TILES SEED.
 * Each place is asked about once a tick, without waiting, until it answers.
 */
final class TetherWait {
    public static void main(String[] a) throws Exception {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        long seed = net.minecraft.world.level.levelgen.WorldOptions.parseSeed(a[1]).orElseThrow();
        Land land = new Land(new TileSource.Folder(Path.of(a[0])), 12, seed, (x, z) -> 0.5);
        EarthSites sites = new EarthSites(land, net.minecraft.core.registries.BuiltInRegistries.BLOCK, seed);
        EarthTether tether = new EarthTether(land, new Noise(seed), (x, z) -> { double[] at = WorldFrame.toLonLat(x, z); return Decay.at(at[0], at[1]); }, sites, (x, z, reach) -> false, seed);
        ask("a stretch at Tijeras Canyon", () -> tether.stretch(71));
        ask("a stretch at Dallas", () -> tether.stretch(455));
        for (int n = 0; n < 4; n++) { int x = 296929 + 40 * n; ask("the sky over it at " + x, () -> tether.skyTop(x, 787149)); }
        ask("the broken station", () -> tether.level(-744308, 468557, 0));
        var working = sites.spots().getFirst();
        ask("a working station", () -> sites.skyTop(working.x(), working.z()));
    }

    private static void ask(String what, java.util.function.Supplier<Object> question) throws InterruptedException {
        long start = System.nanoTime(), longest = 0;
        int ticks = 0;
        for (boolean late = true; late; ) {
            long t = System.nanoTime();
            try {
                Patience.during(true, question);
                late = false;
            } catch (TileSource.Missing missing) {
                if (ticks == 0) System.out.println(what + ": " + missing.getMessage());
            }
            longest = Math.max(longest, System.nanoTime() - t);
            ticks++;
            Thread.sleep(late ? 50 : 0);
        }
        System.out.printf("%s: answered after %d ms and %d ticks, longest tick %.1f ms%n", what, (System.nanoTime() - start) / 1_000_000, ticks, longest / 1e6);
    }
}
