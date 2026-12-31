package dev.elysium.earthtest;

import com.teamtea.eclipticseasons.common.core.biome.WeatherManager;
import dev.elysium.atlas.RegionRain;
import dev.elysium.atlas.RegionRain.Kind;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * -Dearthtest.weather=true: counts what a simulated year brings to a few regions, then looks at lightning, snow cover and
 * the season's kind of precipitation where the world starts, in New Mexico.
 */
public final class WeatherTest extends SurvivalTest {
    @Override boolean wanted() { return Boolean.getBoolean("earthtest.weather"); }

    static final String[] TERMS = {"winter_solstice", "spring_equinox", "summer_solstice", "greater_heat", "autumnal_equinox"};
    /** Ticks the world's clock runs for each season: about 14 of our days. */
    static final int SPAN = 1_000_000, DRAWS = 40_000;
    static final Map<String, Integer> REGIONS = new java.util.LinkedHashMap<>(Map.of("New Mexico mountains", 346));
    static {
        REGIONS.put("Colorado Plateau", 429);
        REGIONS.put("Chihuahuan Desert", 428);
        REGIONS.put("Puget lowland forests", 364);
        REGIONS.put("Mississippi lowlands", 399);
    }

    private final Map<String, Map<Kind, Double>> seen = new java.util.HashMap<>();

    @Override void play() {
        section("spawn", () -> { player = join("Tester"); run("gamemode creative"); run("difficulty normal"); ticks(200); });
        for (String term : TERMS) section(term, () -> {
            run("ecliptic solar setTerm " + term);
            ticks(5);
            double wet = on(this::clock);
            on(() -> { for (var region : REGIONS.entrySet()) count(term, region.getKey(), region.getValue(), wet); return null; });
            falls(term);
        });
        section("bad storms", () -> on(() -> {
            long start = level().getGameTime();
            int bad = 0;
            for (int i = 0; i < DRAWS; i++) { time(start + i * 18000L); if (RegionRain.severe(level(), 346)) bad++; }
            time(start);
            check("one storm in four is a bad one", Math.abs(bad / (double) DRAWS - 0.25) < 0.02, bad / (double) DRAWS);
            return null;
        }));
        section("the odds", () -> {
            double august = share("greater_heat", 346, Kind.RAIN, Kind.THUNDER), spring = share("spring_equinox", 346, Kind.RAIN, Kind.THUNDER);
            check("New Mexico's monsoon is far wetter than its spring", august > 2 * spring, august + " against " + spring);
            check("its spring has more dust than the monsoon", share("spring_equinox", 346, Kind.DUST) > 2 * share("greater_heat", 346, Kind.DUST), "");
            check("and rain all the same", spring > 0.05, spring);
            check("thunder in the snow is rare, not unknown", share("winter_solstice", 346, Kind.THUNDER) > 0 && share("winter_solstice", 346, Kind.THUNDER) < 0.03, share("winter_solstice", 346, Kind.THUNDER));
            check("Puget's winter is wetter than its summer", share("winter_solstice", 364, Kind.RAIN) > 2 * share("greater_heat", 364, Kind.RAIN), "");
        });
        section("snow cover", this::snow);
        section("lightning", () -> {
            run("ecliptic solar setTerm summer_solstice");
            run("gamerule spawn_mobs false");
            bolts(Kind.THUNDER, true);
            bolts(Kind.DRY_THUNDER, true);
            bolts(Kind.DUST, false);
            bolts(Kind.RAIN, false);
        });
        section("a real storm", () -> {
            find(Kind.THUNDER);
            List<LightningBolt> met = new java.util.concurrent.CopyOnWriteArrayList<>();
            net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents.ENTITY_LOAD.register((e, l) -> { if (e instanceof LightningBolt b) met.add(b); });
            check("lightning strikes by itself", until(3600, () -> !met.isEmpty()), met.size());
        });
    }

    /** The world's clock; returns the share of time that is wet. */
    private double clock() throws Exception {
        Method step = ServerLevel.class.getDeclaredMethod("advanceWeatherCycle");
        step.setAccessible(true);
        long start = level().getGameTime();
        int wet = 0, spells = 0;
        boolean before = level().isRaining();
        for (int i = 0; i < SPAN; i++) {
            time(start + i);
            step.invoke(level());
            boolean now = level().isRaining();
            if (now) wet++;
            if (now && !before) spells++;
            before = now;
        }
        log(String.format(Locale.ROOT, "   world: wet %.0f%% of the time, %d spells of %.1f minutes with %.1f minutes between",
                100.0 * wet / SPAN, spells, wet / 1200.0 / Math.max(1, spells), (SPAN - wet) / 1200.0 / Math.max(1, spells)));
        check("wet spells last", wet / Math.max(1, spells) > 10000, wet / Math.max(1, spells));
        return (double) wet / SPAN;
    }

    private void count(String term, String name, int region, double wet) {
        Map<Kind, Double> of = new EnumMap<>(Kind.class);
        long start = level().getGameTime();
        for (int i = 0; i < DRAWS; i++) {
            time(start + i * 18000L);
            of.merge(RegionRain.draw(level(), region), 1.0 / DRAWS, Double::sum);
        }
        time(start);
        seen.put(term + region, of);
        StringBuilder line = new StringBuilder(String.format("   %-22s", name));
        for (Kind kind : Kind.values()) if (kind != Kind.CLEAR) line.append(String.format(Locale.ROOT, " %s %.1f%%", kind.name().toLowerCase(Locale.ROOT), 100 * wet * of.getOrDefault(kind, 0.0)));
        log(line + " of all time");
    }

    private double share(String term, int region, Kind... kinds) { return Arrays.stream(kinds).mapToDouble(k -> seen.get(term + region).getOrDefault(k, 0.0)).sum(); }

    private void falls(String term) {
        run("weather rain 1d");
        until(200, () -> level().isRaining());
        Map<Biome.Precipitation, Integer> kinds = on(() -> {
            Map<Biome.Precipitation, Integer> of = new EnumMap<>(Biome.Precipitation.class);
            for (int dx = -96; dx <= 96; dx += 16) for (int dz = -96; dz <= 96; dz += 16) {
                BlockPos at = top(player.blockPosition().offset(dx, 0, dz));
                of.merge(WeatherManager.getRainOrSnow(level(), level().getBiome(at).value(), at), 1, Integer::sum);
            }
            return of;
        });
        log("   what would fall about the start: " + kinds);
        if (term.equals("summer_solstice") || term.equals("greater_heat")) check("no snow in New Mexico's summer", !kinds.containsKey(Biome.Precipitation.SNOW), kinds);
        if (term.equals("winter_solstice")) check("snow in its winter", kinds.containsKey(Biome.Precipitation.SNOW), kinds);
        run("weather clear 1d");
    }

    private void snow() {
        run("ecliptic solar setTerm winter_solstice");
        run("gamerule advance_weather true");
        int region = on(() -> RegionRain.regionAt(level(), player.blockPosition()));
        for (boolean here : new boolean[] {false, true}) {
            run("weather rain 1d");
            until(200, () -> level().isRaining());
            on(() -> {
                Method step = WeatherManager.class.getMethod("agentAdvanceWeatherCycle", ServerLevel.class, net.minecraft.util.RandomSource.class);
                WeatherManager.getBiomeList(level()).forEach(w -> w.setSnowDepth(0));
                int round = WeatherManager.getBiomeList(level()).size();
                time(level().getGameTime() - level().getGameTime() % 18000);
                for (int i = 0; i < 4000 && RegionRain.takesPart(level(), region) != here; i++) time(level().getGameTime() + 18000);
                for (int i = 0; i < round; i++) step.invoke(null, level(), level().getRandom());
                int depth = WeatherManager.getSnowDepthAtBiome(level(), level().getBiome(top(player.blockPosition())).value());
                check(here ? "a snowfall here covers the ground" : "snow elsewhere leaves this region bare", here == depth > 0, depth + " in region " + region);
                return null;
            });
        }
        run("weather clear 1d");
    }

    /** Moves the time on until the player's place gets the weather wanted. */
    private void find(Kind wanted) {
        run("weather rain 1d");
        until(200, () -> level().isRaining());
        check("weather of kind " + wanted, on(() -> {
            for (int i = 0; i < 5000; i++) {
                if (RegionRain.at(level(), player.blockPosition()) == wanted) return true;
                time(level().getGameTime() + 18000);
            }
            return false;
        }), on(() -> RegionRain.at(level(), player.blockPosition())));
    }

    /** Asks the player's chunk for lightning three million times. */
    private void bolts(Kind kind, boolean some) {
        find(kind);
        int[] got = on(() -> {
            var chunk = level().getChunkAt(player.blockPosition());
            for (int i = 0; i < 3_000_000; i++) level().tickThunder(chunk);
            var field = LightningBolt.class.getDeclaredField("visualOnly");
            field.setAccessible(true);
            int all = 0, harmless = 0;
            for (var e : level().getAllEntities()) if (e instanceof LightningBolt b) {
                if (all < 2) log("   at " + b.blockPosition().toShortString() + " " + RegionRain.at(level(), b.blockPosition()) + " region " + RegionRain.regionAt(level(), b.blockPosition()) + ", player " + player.blockPosition().toShortString() + " " + RegionRain.at(level(), player.blockPosition()) + " region " + RegionRain.regionAt(level(), player.blockPosition()) + ", age " + b.tickCount);
                all++; if (field.getBoolean(b)) harmless++; }
            return new int[] {all, harmless};
        });
        check("lightning in " + kind + (some ? "" : ": none"), some == got[0] > 0, got[0] + " bolts, " + got[1] + " harmless");
        if (kind == Kind.DRY_THUNDER) check("dry lightning sets nothing alight", got[0] == got[1], got[1]);
        ticks(60);
    }

    private BlockPos top(BlockPos at) { return at.atY(level().getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ())); }

    private void time(long at) { server.getWorldData().overworldData().setGameTime(at); }
}
