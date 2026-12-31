package dev.elysium.earth.gen;

import dev.elysium.earth.WorldFrame;
import dev.elysium.earth.town.Decay;
import java.nio.file.Path;

/**
 * Where the loops, arches and breaks of some stretches are, on the real land: TetherLay TILES SEED FROM TO. SEED is a world's seed as typed.
 * -Dpoints=true lists the line itself too. From 0 it also builds the broken station.
 */
final class TetherLay {
    public static void main(String[] a) {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        System.setProperty("elysium.earth.tether", a[2] + "-" + a[3]);
        long seed = net.minecraft.world.level.levelgen.WorldOptions.parseSeed(a[1]).orElseThrow();
        Land land = new Land(new TileSource.Folder(Path.of(a[0])), 12, seed, (x, z) -> 0.5);
        EarthTether tether = new EarthTether(land, new Noise(seed), (x, z) -> { double[] at = WorldFrame.toLonLat(x, z); return Decay.at(at[0], at[1]); }, new EarthSites(land, net.minecraft.core.registries.BuiltInRegistries.BLOCK, seed), (x, z, reach) -> false, seed);
        if (a[2].equals("0")) tether.skyTop(-744060 - 250, 468586);
        for (int i = Integer.parseInt(a[2]); i <= Integer.parseInt(a[3]); i++) {
            Tether t = tether.stretch(i);
            if (Boolean.getBoolean("points")) for (int k = 0; k < t.x.length; k += 200) System.out.printf("point %d %.0f %.0f %.0f%n", i, t.x[k], t.y[k], t.z[k]);
            for (Tether.Arch arch : t.arches) {
                int k = Math.min(t.x.length - 1, arch.at() + 5);
                System.out.printf("arch %d: at %.0f %.0f %.0f heading %.0f deg%n", i, t.x[arch.at()], t.y[arch.at()], t.z[arch.at()], Math.toDegrees(Math.atan2(t.z[k] - t.z[arch.at()], t.x[k] - t.x[arch.at()])));
            }
        }
    }
}
