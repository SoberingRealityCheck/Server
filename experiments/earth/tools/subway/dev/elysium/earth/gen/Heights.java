package dev.elysium.earth.gen;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.file.Path;
import java.util.List;

/** Ground (under water, the bed) for bake_subways.py:   Heights CACHE URL < "x z" lines   prints one height a line. */
public final class Heights {
    /** The real ground, tiles kept in a folder. */
    public static Land open(String cache, String url) { return new Land(new HttpTiles(Path.of(cache), url, "any", false), 12, 1, (x, z) -> 0.3); }

    public static void main(String[] a) throws Exception {
        Land land = open(a[0], a[1]);
        List<String> rows = new BufferedReader(new InputStreamReader(System.in)).lines().toList();
        String[] out = new String[rows.size()];
        java.util.stream.IntStream.range(0, out.length).parallel().forEach(n -> {
            String[] p = rows.get(n).split(" ");
            for (int tries = 0; ; tries++) try {
                Land.Sample s = new Land.Sample();
                land.at(1, Double.parseDouble(p[0]), Double.parseDouble(p[1]), s);
                out[n] = String.format(java.util.Locale.ROOT, "%.1f", s.ground);
                return;
            } catch (TileSource.Missing later) {
                if (tries > 200) throw later;
                try { Thread.sleep(1000); } catch (InterruptedException stop) { throw new RuntimeException(stop); }
            }
        });
        System.out.println(String.join("\n", out));
        System.exit(0);
    }
}
