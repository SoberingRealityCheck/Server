package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Collectors;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Looks at many buried houses without the game: DigCheck COUNT. Each must hold the four sherds of its own pot, and every
 * find must lie under the soil, on something solid, since loose gravel falls and a find that falls is lost.
 */
final class DigCheck {
    public static void main(String[] a) {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        double[][] places = {{-105, 36}, {-74, 41}, {-90, 38}, {-110, 32}, {-122, 47}};
        Map<String, Integer> ends = new TreeMap<>(), counts = new TreeMap<>();
        int bad = 0, count = Integer.parseInt(a[0]);
        for (int seed = 1; seed <= count; seed++) {
            Noise noise = new Noise(seed);
            double[] at = places[seed % places.length];
            Dig dig = new Dig(0, 0, seed * 0x9E3779B97F4A7C15L, false, noise, Decay.at(at[0], at[1]), (x, z) -> 0.35 * RuinView.swells(noise).applyAsDouble(x, z));
            var finds = dig.finds();
            ends.merge(dig.end.id(), 1, Integer::sum);
            counts.merge(String.format("%02d", finds.size()), 1, Integer::sum);
            var sherds = finds.stream().map(Dig.Find::table).filter(t -> t.startsWith("sherd/")).map(t -> t.substring(6)).collect(Collectors.toCollection(java.util.TreeSet::new));
            String wrong = sherds.equals(new java.util.TreeSet<>(java.util.List.of(dig.end.pot))) ? "" : " sherds " + sherds;
            for (Dig.Find f : finds) {
                BlockState below = dig.blocks().get(f.x(), f.y() - 1, f.z());
                if (f.y() >= dig.dug(f.x(), f.z())) wrong += " bare " + f;
                // Under the old floor there is rock.
                if (f.y() - 1 > dig.old && (below == null || !below.isSolidRender())) wrong += " hangs " + f;
            }
            if (!wrong.isEmpty()) { bad++; System.out.println("[check] seed " + seed + wrong); }
        }
        System.out.println("[check] " + count + " houses, " + bad + " wrong; ends " + ends + "; finds " + counts);
    }
}
