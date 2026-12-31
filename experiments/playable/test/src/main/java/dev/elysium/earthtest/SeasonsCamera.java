package dev.elysium.earthtest;

import com.teamtea.eclipticseasons.api.constant.solar.SolarTerm;
import com.teamtea.eclipticseasons.common.core.biome.WeatherManager;
import com.teamtea.eclipticseasons.common.core.solar.SolarDataManager;
import dev.elysium.atlas.RegionRain;
import dev.elysium.earth.EarthSpawn;
import dev.elysium.earth.compat.SnowLine;
import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.client.ClientCubeWorld;
import java.io.File;
import java.util.Arrays;
import java.util.Locale;
import java.util.function.Function;
import java.util.function.IntFunction;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.network.protocol.game.ClientboundGameEventPacket;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * -Dearthtest.look=DIR: photographs the same views in each season in one sitting, so a picture also shows that the
 * land changed without being loaded again. {@code look.py} starts the client with it. Other views than around Jenny Lake:
 * -Dearthtest.views=name,x,z,up,yaw,pitch;... and times: -Dearthtest.times=summer,winter of the usual ones, or SOLAR_TERM,snow cover;... With
 * -Dearthtest.make=true it makes its own world first.
 */
public final class SeasonsCamera implements ClientModInitializer {
    private record View(String name, int x, int z, int up, int yaw, int pitch) {}
    private record Time(String name, SolarTerm term, int cover) {}

    private static final View[] VIEWS = given("earthtest.views", View[]::new, v -> new View(v[0], Integer.parseInt(v[1]), Integer.parseInt(v[2]), Integer.parseInt(v[3]), Integer.parseInt(v[4]), Integer.parseInt(v[5])),
            new View("ground", -850990, -460600, 3, 101, -6), new View("trees", -850990, -460600, 60, 101, 2), new View("range", -848000, -460000, 500, 101, 6));
    private static final Time[] USUAL = {new Time("spring", SolarTerm.GRAIN_RAIN, 0), new Time("summer", SolarTerm.GREATER_HEAT, 0),
            new Time("autumn", SolarTerm.COLD_DEW, 0), new Time("first_snow", SolarTerm.LIGHT_SNOW, 40), new Time("winter", SolarTerm.LESSER_COLD, 100), new Time("thaw", SolarTerm.GRAIN_RAIN, 0)};
    private static final Time[] TIMES = times();
    /** {@code -Dearthtest.sky=dust}: weather over the world at a time when it brings the view that; or rain, storm, bad_storm, dry, clear. */
    private static final String SKY = System.getProperty("earthtest.sky", "");
    /** The least ticks a view is given, and the longest wait for it to stop changing. */
    private static final int LEAST = SKY.isEmpty() ? 260 : 600, LONGEST = Integer.getInteger("earthtest.wait", 3600);

    /** {@code -Dearthtest.hours=noon,midnight}: the hour of each of the times, in turn, as {@code /time set} takes it. */
    private static final String[] HOURS = System.getProperty("earthtest.hours", "noon").split(",");

    private final File out = new File(System.getProperty("earthtest.look", "."));
    private int step = -1, ticks, still;
    private boolean done, making = Boolean.getBoolean("earthtest.make");
    private String last = "";
    /** Pictures are written on another thread; the game may only stop when the last one is. */
    private volatile boolean saved = true;

    private static Time[] times() {
        String text = System.getProperty("earthtest.times", "");
        if (!text.equals(text.toLowerCase(Locale.ROOT))) return given("earthtest.times", Time[]::new, t -> new Time(t[0].toLowerCase(Locale.ROOT), SolarTerm.valueOf(t[0]), Integer.parseInt(t[1])));
        return Arrays.stream(USUAL).filter(time -> text.isBlank() || Arrays.asList(text.split(",")).contains(time.name)).toArray(Time[]::new);
    }

    @SafeVarargs private static <T> T[] given(String property, IntFunction<T[]> array, Function<String[], T> read, T... usual) {
        String text = System.getProperty(property, "");
        return text.isBlank() ? usual : Arrays.stream(text.split(";")).map(one -> read.apply(one.split(","))).toArray(array);
    }

    @Override public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void tick(Minecraft game) {
        if (step >= VIEWS.length * TIMES.length) {
            if (saved && !done) { done = true; SurvivalTest.log("RESULT PASS"); game.stop(); }
            return;
        }
        if (making && game.gui.screen() instanceof TitleScreen title) {
            making = false;
            PlayCamera.make(game, title, "earth");
            return;
        }
        IntegratedServer server = game.getSingleplayerServer();
        if (game.level == null || game.player == null || server == null || !(CubicLevel.of(game.level) instanceof ClientCubeWorld cubes)) return;
        ticks++;
        if (step < 0) {
            if (ticks < 60) return;
            if (!game.gui.hud.isHidden()) game.gui.hud.toggle();
            command(server, "gamemode spectator @a");
            command(server, "gamerule minecraft:advance_time false");
            command(server, "gamerule minecraft:advance_weather false");
            command(server, "time set noon");
            command(server, "weather clear 1000000");
            next(game, server);
            return;
        }
        // {@code earthtest.do}: commands run once at each view when its land has come, such as placing a tree to look at, with + for spaces
        if (ticks == 200 && step % TIMES.length == 0) for (String one : System.getProperty("earthtest.do", "").split(";")) {
            if (!one.isBlank()) command(server, "execute as @p at @s run " + one.replace('+', ' ').strip());
        }
        if (ticks == 100 && !SKY.isEmpty()) server.execute(() -> storm(server.overworld(), server.overworld().players().getFirst().blockPosition()));
        String now = cubes.renderer().pendingCount() + " cubes to mesh, far " + cubes.far().drawnCount() + " of " + cubes.far().columnCount();
        still = now.equals(last) && now.startsWith("0 ") ? still + 1 : 0;
        last = now;
        if (ticks < LEAST || still < 40 && ticks < LONGEST) return;
        String name = VIEWS[step / TIMES.length].name + "_" + step % TIMES.length + "_" + TIMES[step % TIMES.length].name;
        saved = false;
        Screenshot.grab(out, name + ".png", game.gameRenderer.mainRenderTarget(), 1, said -> saved = true);
        SurvivalTest.log("shot " + name + " after " + ticks + " ticks, " + now + ", snow line " + SnowLine.get(false, game.player.getBlockX(), game.player.getBlockZ())
                + ", " + game.level.getBiome(game.player.blockPosition()).unwrapKey().map(k -> k.identifier().toString()).orElse("?") + " at " + game.player.blockPosition().toShortString());
        next(game, server);
    }

    private void next(Minecraft game, IntegratedServer server) {
        ticks = still = 0;
        if (++step >= VIEWS.length * TIMES.length) return;
        View view = VIEWS[step / TIMES.length];
        Time time = TIMES[step % TIMES.length];
        command(server, "time set " + HOURS[step % TIMES.length % HOURS.length]);
        server.execute(() -> {
            ServerLevel level = server.overworld();
            SolarDataManager year = SolarDataManager.get(level);
            year.setSolarTermsDay(time.term.ordinal() * year.getSolarTermLastingDays() + 3);
            year.sendAndUpdate(level);
            for (var weather : WeatherManager.getBiomeList(level)) weather.setSnowDepth(time.cover);
            WeatherManager.sendBiomePacket(level, WeatherManager.getBiomeList(level), level.players());
            if (step % TIMES.length == 0) {
                int y = EarthSpawn.cubes(level).generator().surfaceY(view.x, view.z) + view.up;
                command(server, "tp @a " + view.x + " " + y + " " + view.z + " " + view.yaw + " " + view.pitch);
            }
        });
    }

    private static String sky(ServerLevel level, BlockPos at) {
        return switch (RegionRain.at(level, at)) { case RAIN -> "rain"; case THUNDER -> RegionRain.severeAt(level, at) ? "bad_storm" : "storm"; case DUST -> "dust"; case DRY_THUNDER -> "dry"; case CLEAR -> "clear"; };
    }

    private static void storm(ServerLevel level, BlockPos at) {
        command((IntegratedServer) level.getServer(), "weather rain 1000000");
        level.setRainLevel(1);
        // The game tells players only about changes made by its own tick.
        var players = level.getServer().getPlayerList();
        players.broadcastAll(new ClientboundGameEventPacket(ClientboundGameEventPacket.START_RAINING, 0));
        players.broadcastAll(new ClientboundGameEventPacket(ClientboundGameEventPacket.RAIN_LEVEL_CHANGE, 1));
        // Weather that also lasts: drawing the picture can take ten minutes of game time.
        var clock = level.getServer().getWorldData().overworldData();
        for (int i = 0; i < 4000; i++) {
            long now = level.getGameTime();
            boolean found = sky(level, at).equals(SKY);
            clock.setGameTime(now + 14000);
            found &= sky(level, at).equals(SKY);
            clock.setGameTime(found ? now : now + 25000);
            if (found) break;
        }
        SurvivalTest.log("sky wanted " + SKY + ": region " + RegionRain.regionAt(level, at) + ", rain " + RegionRain.reaches(level, at) + ", dust " + RegionRain.dust(level, at) + ", got " + sky(level, at));
    }

    private static void command(IntegratedServer server, String command) {
        server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command));
    }
}
