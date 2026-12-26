package dev.elysium.earthtest;

import com.teamtea.eclipticseasons.api.constant.solar.SolarTerm;
import com.teamtea.eclipticseasons.common.core.biome.WeatherManager;
import com.teamtea.eclipticseasons.common.core.solar.SolarDataManager;
import dev.elysium.earth.EarthSpawn;
import dev.elysium.earth.compat.SnowLine;
import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.client.ClientCubeWorld;
import java.io.File;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.level.ServerLevel;

/**
 * -Dearthtest.look=DIR: photographs the same views in each season in one sitting, so a picture also shows that the
 * land changed without being loaded again. {@code look.py} starts the client with it.
 */
public final class SeasonsCamera implements ClientModInitializer {
    private record View(String name, int x, int z, int up, int yaw, int pitch) {}
    private record Time(String name, SolarTerm term, int cover) {}

    private static final View[] VIEWS = {new View("ground", -850990, -460600, 3, 101, -6), new View("trees", -850990, -460600, 60, 101, 2), new View("range", -848000, -460000, 500, 101, 6)};
    /** All, or those named in -Dearthtest.times=summer,winter. */
    private static final Time[] TIMES = java.util.stream.Stream.of(new Time("spring", SolarTerm.GRAIN_RAIN, 0), new Time("summer", SolarTerm.GREATER_HEAT, 0),
            new Time("autumn", SolarTerm.COLD_DEW, 0), new Time("first_snow", SolarTerm.LIGHT_SNOW, 40), new Time("winter", SolarTerm.LESSER_COLD, 100), new Time("thaw", SolarTerm.GRAIN_RAIN, 0))
            .filter(time -> (","  + System.getProperty("earthtest.times", time.name) + ",").contains("," + time.name + ",")).toArray(Time[]::new);
    /** The least ticks a view is given, and the longest wait for it to stop changing. */
    private static final int LEAST = 260, LONGEST = Integer.getInteger("earthtest.wait", 3600);

    private final File out = new File(System.getProperty("earthtest.look", "."));
    private int step = -1, ticks, still;
    private String last = "";

    @Override public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void tick(Minecraft game) {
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
        String now = cubes.renderer().pendingCount() + " cubes to mesh, far " + cubes.far().drawnCount() + " of " + cubes.far().columnCount();
        still = now.equals(last) && now.startsWith("0 ") ? still + 1 : 0;
        last = now;
        if (ticks < LEAST || still < 40 && ticks < LONGEST) return;
        String name = VIEWS[step / TIMES.length].name + "_" + step % TIMES.length + "_" + TIMES[step % TIMES.length].name;
        Screenshot.grab(out, name + ".png", game.gameRenderer.mainRenderTarget(), 1, saved -> {});
        SurvivalTest.log("shot " + name + " after " + ticks + " ticks, " + now + ", snow line " + SnowLine.get(false));
        next(game, server);
    }

    private void next(Minecraft game, IntegratedServer server) {
        ticks = still = 0;
        if (++step >= VIEWS.length * TIMES.length) { SurvivalTest.log("RESULT PASS"); game.stop(); return; }
        View view = VIEWS[step / TIMES.length];
        Time time = TIMES[step % TIMES.length];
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

    private static void command(IntegratedServer server, String command) {
        server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command));
    }
}
