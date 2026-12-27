import dev.elysium.atlas.orbit.StationGen;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Check and draw the End station without the game.
 *
 *   java StationDump.java check 60          walk-check seeds 0..59
 *   java StationDump.java dump 3 out.raw    one seed's grid, [x][y][z] bytes, for render.py
 */
public class StationDump {
    public static void main(String[] args) throws Exception {
        if (args[0].equals("check")) {
            int bad = 0;
            for (long seed = 0; seed < Long.parseLong(args[1]); seed++) {
                StationGen s = StationGen.build(seed);
                if (s.swept > 2000 || seed < 8) System.out.println("seed " + seed + " swept " + s.swept + " unsupported blocks");
                if (!s.walkable()) {
                    bad++;
                    System.out.println("seed " + seed + " is not walkable " + s.halls.size() + " halls");
                }
            }
            System.out.println(bad + " of " + args[1] + " seeds fail");
        } else {
            long t = System.currentTimeMillis();
            StationGen s = StationGen.build(Long.parseLong(args[1]));
            System.out.println("built in " + (System.currentTimeMillis() - t) + " ms, walkable " + s.walkable());
            for (var h : s.halls) System.out.println("hall " + h.y() + " " + h.height() + " " + h.kind()
                    + " " + h.landing()[0] + " " + h.landing()[1] + " " + h.entry()[0] + " " + h.entry()[1]);
            Files.write(Path.of(args[2]), s.grid);
        }
    }
}
