package dev.elysium.earth.gen;

import dev.elysium.earth.town.Decay;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** What lies buried in castles and roofless halls over many seeds, without the game: CastleFinds SEEDS. Counts those that can't be got at. */
final class CastleFinds {
    public static void main(String[] a) {
        net.minecraft.SharedConstants.tryDetectVersion();
        net.minecraft.server.Bootstrap.bootStrap();
        for (String kind : List.of("castle", "hall")) {
            System.setProperty("kind", kind);
            Map<String, Integer> all = new TreeMap<>(), hidden = new TreeMap<>();
            int seeds = Integer.parseInt(a[0]), wells = 0, high = 0, least = 99, most = 0;
            for (long s = 1; s <= seeds; s++) {
                long own = s * 0x9E3779B97F4A7C15L;
                Ruin r = RuinView.made(s, own, EarthCastles.gloom(own, 0), new Noise(s), Decay.at(-106 + s % 30, 35 + s % 12));
                EarthCastles.Free never = (x, z, reach) -> false;
                List<Buried> finds = r.finds(never), open = r.uncovered(never);
                for (Buried b : finds) { all.merge(b.table(), 1, Integer::sum); if (!open.contains(b)) hidden.merge(b.table() + " under " + r.blocks().get(b.x(), b.y() + 1, b.z()) + " in " + r.blocks().get(b.x(), b.y(), b.z()), 1, Integer::sum); }
                least = Math.min(least, open.size()); most = Math.max(most, open.size());
                Masonry pit = r.filled(never);
                if (pit != null) { wells++; for (var cube : pit.cubes().values()) for (GateHall.Block k : cube) if (k.y() > r.dug(k.x(), k.z())) high++; }
            }
            System.out.println("[check] " + kind + ": " + least + " to " + most + " finds; wells " + wells + "/" + seeds + ", blocks over the ground " + high + "; " + all + "; out of reach " + hidden);
        }
    }
}
