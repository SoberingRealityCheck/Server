package dev.elysium.earthtest;

import com.teamtea.eclipticseasons.api.constant.solar.SolarTerm;
import com.teamtea.eclipticseasons.common.core.solar.SolarDataManager;
import dev.elysium.atlas.flora.Ground;
import dev.elysium.earth.Land;
import dev.elysium.fauna.ElysiumFauna;
import elysium.seasonalspawns.SeasonalSpawns;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.Level;

/**
 * -Dearthtest.wild.year="NAME,x,z;...": animals through the year. At each place, in water, beside it and away from it, asks the
 * game for thousands of animals in the middle of each season. One that the season's rules shut out must never come, and one they
 * let in must. Prints who comes when.
 */
public final class WildTest extends SurvivalTest {
    private static final String PLACES = System.getProperty("earthtest.wild.year", "");
    private static final int PICKS = 3000;
    private static final Map<String, SolarTerm> YEAR = new LinkedHashMap<>();
    static {
        YEAR.put("spring", SolarTerm.GRAIN_RAIN);
        YEAR.put("summer", SolarTerm.GREATER_HEAT);
        YEAR.put("autumn", SolarTerm.COLD_DEW);
        YEAR.put("winter", SolarTerm.LESSER_COLD);
    }

    @Override public void onInitialize() { if (System.getProperty("earthtest") != null && !PLACES.isEmpty()) start(this::year); }
    @Override boolean wanted() { return false; }

    private void year() {
        player = join("Tester");
        run("gamemode creative");
        run("gamerule advance_time false");
        for (String place : PLACES.split(";")) {
            String[] p = place.split(",");
            section(p[0], () -> place(p[0], Integer.parseInt(p[1]), Integer.parseInt(p[2])));
        }
    }

    /** The nearest places in water, 15 blocks from it and well away. */
    private List<BlockPos> spots(int x, int z) {
        Ground ground = Ground.of((Level) level());
        int[][] want = {{0, 0}, {30, 70}, {100, 100}};
        BlockPos[] found = new BlockPos[3];
        for (int far = 0; far < 4000; far += 16) for (double turn = 0; turn < 2 * Math.PI; turn += 16.0 / (far + 16)) {
            int ax = x + (int) (Math.cos(turn) * far), az = z + (int) (Math.sin(turn) * far);
            int calm = Land.await(cubes().generator(), () -> (int) (100 * ground.calm(ax, az)));
            for (int i = 0; i < 3; i++) if (found[i] == null && calm >= want[i][0] && calm <= want[i][1])
                found[i] = new BlockPos(ax, Land.await(cubes().generator(), () -> cubes().generator().surfaceY(ax, az)) + 1, az);
            if (found[0] != null && found[1] != null && found[2] != null) return List.of(found);
        }
        return java.util.Arrays.stream(found).filter(java.util.Objects::nonNull).toList();
    }

    private void place(String name, int x, int z) {
        List<BlockPos> spots = new ArrayList<>(spots(x, z));
        check(name + ": water, its bank and dry land", spots.size() == 3, spots);
        Map<String, Map<String, String>> who = new TreeMap<>();
        List<String> wrong = new ArrayList<>();
        int[] asked = new int[3];
        for (BlockPos spot : spots) {
            goTo(spot);
            for (var season : YEAR.entrySet()) {
                on(() -> { SolarDataManager year = SolarDataManager.get(level()); year.setSolarTermsDay(season.getValue().ordinal() * year.getSolarTermLastingDays() + 1); return null; });
                ticks(5);
                for (MobCategory category : MobCategory.values()) {
                    if (category == MobCategory.MONSTER || category == MobCategory.MISC) continue;
                    on(() -> {
                        var biome = level().getBiome(spot);
                        var listed = ElysiumFauna.here(level(), category, spot, biome, biome.value().getMobSettings().getMobs(category)).unwrap();
                        if (listed.isEmpty()) return null;
                        Map<String, Integer> came = SeasonalSpawns.tally(level(), spot, category, PICKS);
                        double all = listed.stream().mapToInt(w -> w.weight()).sum();
                        for (var w : listed) {
                            String id = BuiltInRegistries.ENTITY_TYPE.getKey(w.value().type()).toString();
                            double chance = SeasonalSpawns.chanceAt(level(), biome, w.value().type());
                            int n = came.getOrDefault(id, 0);
                            asked[0]++;
                            if (chance == 0) asked[1]++;
                            if (chance == 0 && n > 0) wrong.add(id + " came " + n + " times in " + season.getKey());
                            // a weight cap may take three quarters off; then a dozen are still expected
                            if (PICKS * w.weight() / all * chance > 50 && n == 0) wrong.add(id + " stayed away in " + season.getKey());
                            who.computeIfAbsent(id, i -> new LinkedHashMap<>()).merge(season.getKey(), String.valueOf(n), (a, b) -> String.valueOf(Math.max(Integer.parseInt(a), Integer.parseInt(b))));
                        }
                        return null;
                    });
                }
            }
        }
        check(name + ": animals keep to their seasons", wrong.isEmpty(), asked[0] + " looks, " + asked[1] + " at animals out of season; wrong " + wrong);
        check(name + ": some are gone for a season", asked[1] > 0, asked[1]);
        for (var w : who.entrySet()) log("   year " + name + " " + w.getKey() + " " + w.getValue());
        log("   " + who.size() + " kinds: " + new TreeSet<>(who.keySet()));
    }
}
