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
import java.util.Set;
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
    private static final int HERDS = Integer.getInteger("earthtest.wild.herds", 0);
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
        List<String> undrawn = dev.elysium.fauna.Forms.undrawn(600);
        check("every species of every region is drawn", undrawn.isEmpty(), undrawn.size() + " " + undrawn.stream().limit(20).toList());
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

    private static final String[] GROUND = {"wood", "grass", "scrub", "rock", "marsh", "stream", "deep"};

    /** Which ground there is around nine places 900 blocks apart, and who lives on each kind of it. */
    private void grounds(String name, BlockPos from) {
        Map<Integer, Integer> seen = new TreeMap<>();
        Map<Integer, Map<String, Double>> who = new TreeMap<>();
        var random = new java.util.Random(3);
        for (int stop = 0; stop < 9; stop++) {
            int ax = from.getX() + (stop % 3 - 1) * 900, az = from.getZ() + (stop / 3 - 1) * 900;
            goTo(new BlockPos(ax, Land.await(cubes().generator(), () -> cubes().generator().surfaceY(ax, az)) + 1, az));
            for (int i = 0; i < 300; i++) {
                int x = ax + random.nextInt(129) - 64, z = az + random.nextInt(129) - 64;
                on(() -> {
                    BlockPos pos = new BlockPos(x, level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
                    for (MobCategory category : List.of(MobCategory.CREATURE, MobCategory.AMBIENT, MobCategory.WATER_AMBIENT)) {
                        Map<String, Double> odds = ElysiumFauna.odds(level(), category, pos);
                        int place = odds.remove("").intValue();
                        if (category == MobCategory.CREATURE) seen.merge(place, 1, Integer::sum);
                        if (category == MobCategory.WATER_AMBIENT && place < 32) continue;
                        odds.forEach((form, share) -> who.computeIfAbsent(place, k -> new TreeMap<>()).merge((form.startsWith("herd ") ? "herd " : category == MobCategory.CREATURE ? "bird " : "") + form.split("/")[1], share, Double::sum));
                    }
                    return null;
                });
            }
        }
        Set<String> all = new java.util.HashSet<>();
        who.forEach((place, odds) -> {
            StringBuilder kind = new StringBuilder();
            for (int b = 0; b < GROUND.length; b++) if ((place >> b & 1) != 0) kind.append(GROUND[b]).append(' ');
            int n = seen.getOrDefault(place, 1);
            all.addAll(odds.keySet());
            log("   ground " + name + " " + kind + n + ": " + odds.entrySet().stream().sorted((a, b) -> Double.compare(b.getValue(), a.getValue()))
                    .map(e -> String.format("%s %.0f", e.getKey(), 100 * e.getValue() / n)).toList());
        });
        check(name + ": several kinds of ground, each with animals", who.size() > 2 && who.values().stream().noneMatch(Map::isEmpty), who.size() + " kinds, " + all.size() + " species");
    }

    /** Goes past the herds due around a place, and says what stands at each. */
    private void herds(String name, BlockPos from) {
        List<BlockPos> due = on(() -> elysium.seasonalspawns.HerdSpawns.due(level(), from, 2000));
        int met = 0, n = Math.min(HERDS, due.size());
        List<String> seen = new ArrayList<>();
        for (BlockPos herd : due.subList(0, n)) {
            int ax = herd.getX() + 40, az = herd.getZ();
            goTo(new BlockPos(ax, Land.await(cubes().generator(), () -> cubes().generator().surfaceY(ax, az)) + 1, az));
            noon();
            ticks(240);
            Map<String, Integer> there = new TreeMap<>();
            on(() -> {
                for (var e : level().getEntities((net.minecraft.world.entity.Entity) null, new net.minecraft.world.phys.AABB(herd).inflate(56, 400, 56), e -> e.getType().getCategory() == MobCategory.CREATURE))
                    there.merge(BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString(), 1, Integer::sum);
                return null;
            });
            seen.add(there.toString());
            log("   herd " + name + " " + herd.getX() + "," + herd.getZ() + " " + there);
            if (there.entrySet().stream().anyMatch(e -> !e.getKey().startsWith("birdsandflocks"))) met++;
        }
        log("   herds " + name + " " + met + " of " + n + " spots, " + due.size() + " due within 2000: " + seen);
        check(name + ": herds stand where they are due", met * 2 >= n, seen);
    }

    /** Goes down the nearest cave and waits for bats. */
    private void cave(String name, BlockPos from) {
        BlockPos cave = null;
        for (int far = 0; far <= 480 && cave == null; far += 60) for (int turn = 0; turn < (far == 0 ? 1 : 4) && cave == null; turn++) {
            int ax = from.getX() + (turn == 0 ? far : turn == 1 ? -far : 0), az = from.getZ() + (turn == 2 ? far : turn == 3 ? -far : 0);
            for (int deep = 30; deep <= 90 && cave == null; deep += 60) {
                int y = Land.await(cubes().generator(), () -> cubes().generator().surfaceY(ax, az)) - deep;
                goTo(new BlockPos(ax, y, az));
                cave = on(() -> {
                    for (BlockPos p : BlockPos.betweenClosed(ax - 32, y - 28, az - 32, ax + 32, y + 20, az + 32))
                        if (level().getBlockState(p).isAir() && level().getBlockState(p.above()).isAir() && !level().getBlockState(p.below()).isAir()
                                && level().getMaxLocalRawBrightness(p) == 0 && air(p) > 120) return p.immutable();
                    return null;
                });
            }
        }
        if (cave == null) { check(name + ": a cave within 500 blocks", false, from); return; }
        goTo(cave);
        int most = 0;
        for (int i = 0; i < 8; i++) { ticks(100); most = Math.max(most, about(net.minecraft.world.entity.ambient.Bat.class, 100, b -> true).size()); }
        check(name + ": bats in a cave", most > 0, cave + " " + most);
    }

    private int air(BlockPos at) {
        int n = 0;
        for (BlockPos p : BlockPos.betweenClosed(at.offset(-5, 0, -5), at.offset(5, 3, 5))) if (level().getBlockState(p).isAir()) n++;
        return n;
    }

    /** Every animal of any chapter, as if it lived here: who finds no footing at all has rules of its own to look into. */
    private void strangers(String name, List<BlockPos> spots) {
        Map<String, Integer> fits = new TreeMap<>();
        var types = BuiltInRegistries.ENTITY_TYPE.stream().filter(t -> ElysiumFauna.regional(t) && t.getCategory() != MobCategory.MISC).toList();
        for (BlockPos spot : spots) for (int night = 0; night < 2; night++) {
            goTo(spot);
            if (night == 0) noon(); else midnight();
            ticks(10);
            on(() -> {
                var random = net.minecraft.util.RandomSource.create(7);
                for (int i = 0; i < 1000; i++) {
                    int x = spot.getX() + random.nextInt(97) - 48, z = spot.getZ() + random.nextInt(97) - 48;
                    BlockPos top = new BlockPos(x, level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
                    BlockPos pos = level().getFluidState(top.below()).isEmpty() || random.nextBoolean() ? top : top.below(1 + random.nextInt(4));
                    for (var type : types) fits.merge(BuiltInRegistries.ENTITY_TYPE.getKey(type).toString(), net.minecraft.world.entity.SpawnPlacements.isSpawnPositionOk(type, level(), pos)
                            && net.minecraft.world.entity.SpawnPlacements.checkSpawnRules(type, level(), net.minecraft.world.entity.EntitySpawnReason.NATURAL, pos, random) ? 1 : 0, Integer::sum);
                }
                return null;
            });
        }
        log("   strangers " + name + " of " + spots.size() * 2000 + " " + fits);
    }

    /** Whether the ground has room for each animal of the lists: its own rules about light, ground and water, by day and by night. */
    private void room(String name, List<BlockPos> spots) {
        Map<String, int[]> fits = new TreeMap<>();
        on(() -> { SolarDataManager year = SolarDataManager.get(level()); year.setSolarTermsDay(SolarTerm.GREATER_HEAT.ordinal() * year.getSolarTermLastingDays() + 1); return null; });
        for (BlockPos spot : spots) {
            goTo(spot);
            for (int night = 0; night < 2; night++) {
                if (night == 0) noon(); else midnight();
                ticks(10);
                int at = night;
                on(() -> {
                    var random = net.minecraft.util.RandomSource.create(7);
                    for (int i = 0; i < 1500; i++) {
                        int x = spot.getX() + random.nextInt(97) - 48, z = spot.getZ() + random.nextInt(97) - 48;
                        BlockPos top = new BlockPos(x, level().getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z), z);
                        BlockPos pos = level().getFluidState(top.below()).isEmpty() || random.nextBoolean() ? top : top.below(1 + random.nextInt(4));
                        var biome = level().getBiome(pos);
                        for (MobCategory category : MobCategory.values()) {
                            if (category == MobCategory.MONSTER || category == MobCategory.MISC) continue;
                            for (var w : ElysiumFauna.here(level(), category, pos, biome, biome.value().getMobSettings().getMobs(category)).unwrap()) {
                                var type = w.value().type();
                                int[] n = fits.computeIfAbsent(BuiltInRegistries.ENTITY_TYPE.getKey(type).toString(), k -> new int[4]);
                                n[at * 2]++;
                                if (net.minecraft.world.entity.SpawnPlacements.isSpawnPositionOk(type, level(), pos)
                                        && net.minecraft.world.entity.SpawnPlacements.checkSpawnRules(type, level(), net.minecraft.world.entity.EntitySpawnReason.NATURAL, pos, random)
                                        && !level().getBlockState(pos).isSuffocating(level(), pos) && level().noCollision(type.getSpawnAABB(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5))) n[at * 2 + 1]++;
                            }
                        }
                    }
                    return null;
                });
            }
        }
        List<String> none = fits.entrySet().stream().filter(e -> e.getValue()[1] + e.getValue()[3] == 0 && !e.getKey().equals("minecraft:bat") && e.getValue()[0] > 0 && !e.getKey().startsWith("friendsandfoes:") && !e.getKey().contains("glow_squid")).map(Map.Entry::getKey).toList();
        for (var e : fits.entrySet()) log(String.format("   room %s %s day %.1f%% night %.1f%% of %d", name, e.getKey(), 100.0 * e.getValue()[1] / Math.max(1, e.getValue()[0]), 100.0 * e.getValue()[3] / Math.max(1, e.getValue()[2]), e.getValue()[0]));
        check(name + ": the land has room for each", none.isEmpty(), none);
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
                            double chance = SeasonalSpawns.chanceAt(level(), spot, w.value().type());
                            int n = came.getOrDefault(id, 0);
                            asked[0]++;
                            if (chance == 0) asked[1]++;
                            if (chance == 0 && n > 0) wrong.add(id + " came " + n + " times in " + season.getKey());
                            // a weight cap may take three quarters off; then a dozen are still expected
                            if (PICKS * w.weight() / all * chance * (category == MobCategory.WATER_AMBIENT && biome.is(net.minecraft.tags.BiomeTags.REDUCED_WATER_AMBIENT_SPAWNS) ? 0.02 : 1) > 50 && n == 0) wrong.add(id + " stayed away in " + season.getKey());
                            who.computeIfAbsent(id, i -> new LinkedHashMap<>()).merge(season.getKey(), String.valueOf(n), (a, b) -> String.valueOf(Math.max(Integer.parseInt(a), Integer.parseInt(b))));
                        }
                        return null;
                    });
                }
            }
        }
        if (Boolean.getBoolean("earthtest.wild.cave")) { cave(name, spots.getLast()); return; }
        if (Boolean.getBoolean("earthtest.wild.ground")) { grounds(name, spots.getLast()); return; }
        if (HERDS > 0) { herds(name, spots.getLast()); return; }
        room(name, spots);
        if (Boolean.getBoolean("earthtest.wild.strangers")) strangers(name, spots);
        check(name + ": animals keep to their seasons", wrong.isEmpty(), asked[0] + " looks, " + asked[1] + " at animals out of season; wrong " + wrong);
        long thin = who.values().stream().filter(y -> y.containsKey("winter") && y.containsKey("summer") && Integer.parseInt(y.get("winter")) < 0.4 * Integer.parseInt(y.get("summer"))).count();
        check(name + ": some are scarce in winter", thin > 0, thin + " kinds");
        for (var w : who.entrySet()) log("   year " + name + " " + w.getKey() + " " + w.getValue());
        log("   " + who.size() + " kinds: " + new TreeSet<>(who.keySet()));
    }
}
