package dev.elysium.earthtest;

import dev.elysium.earth.gen.EarthGenerator;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;

/**
 * Ruined radio dishes on a server: -Dearthtest.dishes=x,z;x,z;... goes to the dishes within 300 blocks of each place, times the
 * arrival and opens what was left in them. Started again on a world ("reload"), it checks that none stand there: that is for a
 * world whose player had been at those places (-Dearthtest.restart) under a generator that had no dishes yet.
 */
public final class DishTest extends DomainTest {
    private static final String PLACES = System.getProperty("earthtest.dishes");

    @Override boolean wanted() { return PLACES != null; }

    private List<String> about(int x, int z, int reach) {
        // Not on the server's thread, so this waits for the land.
        return ((EarthGenerator) cubes().generator()).dishes().dishes(x - reach, z - reach, x + reach, z + reach);
    }

    @Override void play() {
        player = join("Tester");
        run("gamemode spectator");
        for (String place : PLACES.split(";")) {
            int[] at = java.util.Arrays.stream(place.split(",")).mapToInt(s -> Integer.parseInt(s.trim())).toArray();
            section("dishes near " + place, () -> {
                log("   open country: ms until there, longest tick " + java.util.Arrays.toString(arrive(ground(at[0] + 2500, at[1]))));
                List<String> dishes = about(at[0], at[1], 300);
                check("there are dishes", !dishes.isEmpty(), dishes.size());
                for (String one : dishes) {
                    String[] w = one.split(" ");
                    int x = Integer.parseInt(w[0]), y = Integer.parseInt(w[1]), z = Integer.parseInt(w[2]);
                    long[] took = arrive(new BlockPos(x, y + 30, z));
                    until(200, () -> cubes().readyAround(new BlockPos(x, y + 8, z)));
                    int solid = on(() -> {
                        int n = 0;
                        for (BlockPos p : BlockPos.betweenClosed(x - 15, y + 2, z - 15, x + 15, y + 40, z + 15)) if (!level().getBlockState(p).isAir()) n++;
                        return n;
                    });
                    look(new dev.elysium.earth.gen.EarthCastles.Spot("dish", x, y, z, 60));
                    check("something stands at " + one, solid > 20, solid + " blocks, " + java.util.Arrays.toString(took) + " ms until there and longest tick");
                }
            });
        }
        section("what was left in them", () -> {
            Map<String, int[]> kinds = new TreeMap<>();
            for (BlockPos box : List.copyOf(boxes.keySet())) open(box, kinds);
            kinds.forEach((kind, n) -> check(kind, n[1] == 0 && n[2] < n[0], n[0] + " of them: " + n[1] + " did not open, " + n[2] + " empty, " + n[3] + " stacks in the others"));
        });
    }

    @Override void reload() {
        player = join("Tester");
        for (String place : PLACES.split(";")) {
            int[] at = java.util.Arrays.stream(place.split(",")).mapToInt(s -> Integer.parseInt(s.trim())).toArray();
            List<String> left = about(at[0], at[1], 60), far = about(at[0], at[1], 20000);
            check("no dish came to where a player had been, " + place, left.isEmpty(), left);
            check("others of the place still stand further off", !far.isEmpty(), far.size());
        }
    }
}
