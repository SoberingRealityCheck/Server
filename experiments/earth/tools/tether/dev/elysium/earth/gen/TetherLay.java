package dev.elysium.earth.gen;

import dev.elysium.earth.WorldFrame;
import dev.elysium.earth.town.Decay;
import java.nio.file.Path;

/** Where the loops, arches and breaks of some stretches are, on the real land: TetherLay TILES SEED FROM TO. SEED is a world's seed as typed. */
final class TetherLay {
    public static void main(String[] a) {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        System.setProperty("elysium.earth.tether", a[2] + "-" + a[3]);
        long seed = net.minecraft.world.level.levelgen.WorldOptions.parseSeed(a[1]).orElseThrow();
        EarthTether tether = new EarthTether(new Land(new TileSource.Folder(Path.of(a[0])), 12, seed, (x, z) -> 0.5), new Noise(seed), (x, z) -> { double[] at = WorldFrame.toLonLat(x, z); return Decay.at(at[0], at[1]); }, seed);
        for (int i = Integer.parseInt(a[2]); i <= Integer.parseInt(a[3]); i++) {
            Tether t = tether.stretch(i);
            for (Tether.Arch arch : t.arches) {
                int k = Math.min(t.x.length - 1, arch.at() + 5);
                System.out.printf("arch %d: at %.0f %.0f %.0f heading %.0f deg%n", i, t.x[arch.at()], t.y[arch.at()], t.z[arch.at()], Math.toDegrees(Math.atan2(t.z[k] - t.z[arch.at()], t.x[k] - t.x[arch.at()])));
            }
        }
    }
}
