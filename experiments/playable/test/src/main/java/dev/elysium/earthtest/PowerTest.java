package dev.elysium.earthtest;

import dev.elysium.earth.gen.EarthCastles;
import dev.elysium.earth.gen.EarthGenerator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.SlabBlock;

/**
 * Wind and solar farms on a server: -Dearthtest.power=x,z,solarX,solarZ names a place in each. Times the arrival at the
 * turbines within 1.5 km against open country, climbs the ladder of one, opens what was left in them, and counts faces.
 */
public final class PowerTest extends DomainTest {
    private static final String PLACE = System.getProperty("earthtest.power");

    @Override boolean wanted() { return PLACE != null; }

    @Override void play() {
        int[] at = java.util.Arrays.stream(PLACE.split(",")).mapToInt(s -> Integer.parseInt(s.trim())).toArray();
        player = join("Tester");
        run("gamemode spectator");
        List<String[]> standing = on(() -> ((EarthGenerator) cubes().generator()).power().turbines(at[0] - 1500, at[1] - 1500, at[0] + 1500, at[1] + 1500)).stream().map(s -> s.split("[ ,]+")).toList();
        section("the turbines are there", () -> {
            check("there are turbines", !standing.isEmpty(), standing.size());
            log("   open country: ms until there, longest tick " + java.util.Arrays.toString(arrive(ground(at[0] + 3000, at[1]))));
            int ladders = 0, climbed = 0;
            for (String[] t : standing) {
                int x = Integer.parseInt(t[0]), y = Integer.parseInt(t[1]), z = Integer.parseInt(t[2]), hub = Integer.parseInt(t[5]);
                var spot = new EarthCastles.Spot(t[3], x, y, z, 24);
                long[] took = arrive(new BlockPos(x, y + 8, z));
                look(spot);
                // Cubes far above or below a player are not loaded, so it goes up in steps.
                int rungs = 0;
                for (int up = 0; up < (t[3].equals("STANDING") ? hub + 8 : 16); up += 16) {
                    int from = up;
                    arrive(new BlockPos(x, y + from + 8, z));
                    look(spot);
                    rungs += on(() -> {
                    int n = 0;
                    for (int dy = from; dy < Math.min(from + 16, hub); dy++) for (BlockPos p : BlockPos.betweenClosed(x - 3, y + dy, z - 3, x + 3, y + dy, z + 3)) if (level().getBlockState(p).getBlock() instanceof LadderBlock) { n++; break; }
                    return n;
                    });
                }
                log("   " + t[3] + " at " + x + " " + y + " " + z + ": " + java.util.Arrays.toString(took) + ", ladder on " + rungs + " of " + hub + " levels");
                if (t[3].equals("STANDING")) { ladders++; if (rungs > hub * 0.8) climbed++; }
            }
            check("standing towers keep most of their ladder", climbed == ladders, climbed + " of " + ladders);
        });
        section("what was left in them", () -> {
            Map<String, int[]> kinds = new TreeMap<>();
            for (BlockPos box : List.copyOf(boxes.keySet())) open(box, kinds);
            log("   " + boxes.size() + " barrels in " + standing.size() + " turbines");
            kinds.forEach((kind, n) -> check(kind, n[1] == 0 && n[2] < n[0], n[0] + " of them: " + n[1] + " did not open, " + n[2] + " empty, " + n[3] + " stacks in the others"));
        });
        section("the solar farm is there", () -> {
            BlockPos field = ground(at[2], at[3]);
            log("   ms until there, longest tick " + java.util.Arrays.toString(arrive(field.above(3))));
            int panels = on(() -> {
                int n = 0;
                for (int x = at[2] - 30; x < at[2] + 30; x++) for (int z = at[3] - 30; z < at[3] + 30; z++) {
                    int g = cubes().generator().surfaceY(x, z);
                    for (int y = g; y < g + 5; y++) if (level().getBlockState(new BlockPos(x, y, z)).getBlock() instanceof SlabBlock) { n++; break; }
                }
                return n;
            });
            check("panels stand in it", panels > 300, panels + " of 3600 columns");
        });
        section("what it costs to draw", () -> {
            log("   open country: " + faces(ground(at[0] + 3000, at[1])) + ", " + faces(ground(at[2] + 3000, at[3])) + " thousand faces");
            String[] t = standing.getFirst();
            log("   " + t[3] + ": " + faces(new BlockPos(Integer.parseInt(t[0]), Integer.parseInt(t[1]), Integer.parseInt(t[2]))) + ", solar " + faces(ground(at[2], at[3])) + " thousand faces");
        });
    }
}
