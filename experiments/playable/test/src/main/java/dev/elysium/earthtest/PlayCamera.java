package dev.elysium.earthtest;

import dev.elysium.earth.EarthSpawn;
import dev.elysium.earth.Land;
import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.client.ClientCubeWorld;
import java.io.File;
import java.util.Arrays;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/**
 * -Dearthtest.new=NAME: makes a new world from the title screen as a player would, says where it starts and how long the land
 * takes, then visits -Dearthtest.places=name,x,z,up,yaw,pitch;... For each it logs the loading time and the frame rate over
 * -Dearthtest.seconds (20) and takes a picture into screenshots/. Ends in RESULT PASS and closes the game; with
 * -Dearthtest.stay=true it leaves the game open. -Dearthtest.end=yaw,pitch;... is for worlds that start in the End: it looks round
 * there instead. -Dearthtest.drift=dx,dy,dz,dyaw moves the camera by that much every frame while it measures, through anything.
 */
public final class PlayCamera implements ClientModInitializer {
    private static final int LONGEST = Integer.getInteger("earthtest.wait", 6000), SECONDS = Integer.getInteger("earthtest.seconds", 20);

    private final String name = System.getProperty("earthtest.new");
    private final String[] places = System.getProperty("earthtest.places", "").isBlank() ? new String[0] : System.getProperty("earthtest.places").split(";");
    private static final String[] LOOKS = System.getProperty("earthtest.end", "").isBlank() ? new String[0] : System.getProperty("earthtest.end").split(";");
    private final long[] frames = new long[SECONDS * 1000];
    private int step = -1, ticks, still, frame;
    private long since, measuring;
    private boolean asked, done;
    private String last = "";
    /** Where the player is on the way to: a place whose map has to be downloaded first takes the teleport a while. */
    private int[] going;

    @Override public void onInitializeClient() {
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        LevelRenderEvents.END_MAIN.register(context -> { if (measuring != 0 && frame < frames.length) { frames[frame++] = System.nanoTime(); drift(); } });
    }

    private static final String DRIFT = System.getProperty("earthtest.drift", "");

    private static void drift() {
        var player = Minecraft.getInstance().player;
        if (DRIFT.isEmpty() || player == null) return;
        String[] by = DRIFT.split(",");
        player.setPos(player.getX() + Double.parseDouble(by[0]), player.getY() + Double.parseDouble(by[1]), player.getZ() + Double.parseDouble(by[2]));
        player.setYRot(player.getYRot() + Float.parseFloat(by[3]));
        player.setOldPosAndRot();
    }

    private void tick(Minecraft game) {
        if (done) return;
        if (!asked && game.gui.screen() instanceof TitleScreen title) {
            asked = true;
            SurvivalTest.log("making world " + name);
            make(game, title, name);
            since = System.nanoTime();
            return;
        }
        IntegratedServer server = game.getSingleplayerServer();
        if (game.level == null || game.player == null || server == null) return;
        if (LOOKS.length > 0 && game.level.dimension() == Level.END) { look(game); return; }
        if (!(CubicLevel.of(game.level) instanceof ClientCubeWorld cubes)) {
            SurvivalTest.log("FAIL the new world is not the Earth: " + game.level.dimensionType());
            end(game, false);
            return;
        }
        if (step == -1) {
            step = 0;
            SurvivalTest.log("in the world after " + millis() + " ms, at " + game.player.blockPosition().toShortString());
            command(server, "gamerule minecraft:advance_time false");
            command(server, "gamerule minecraft:advance_weather false");
            command(server, "time set noon");
            command(server, "weather clear 1000000");
        }
        if (measuring != 0) {
            if (System.nanoTime() - measuring < SECONDS * 1_000_000_000L) return;
            report(game);
            measuring = 0;
            if (step >= places.length) { end(game, true); return; }
            String[] place = places[step++].split(",");
            going = new int[]{Integer.parseInt(place[1]), Integer.parseInt(place[2])};
            server.execute(() -> go(server, place));
            since = System.nanoTime();
            ticks = still = 0;
            return;
        }
        if (going != null) {
            if (Math.abs(game.player.getBlockX() - going[0]) > 32 || Math.abs(game.player.getBlockZ() - going[1]) > 32) return;
            SurvivalTest.log("at " + label() + " after " + millis() + " ms");
            going = null;
        }
        ticks++;
        if (ticks == 40 && step > 0) dig(server, places[step - 1].split(","));
        int waiting = cubes.renderer().pendingCount();
        String far = "far " + cubes.far().drawnCount() + " of " + cubes.far().columnCount(), now = waiting + " cubes to mesh, " + far;
        // A place whose map is still being downloaded stands still for seconds before its far land comes.
        // Running water and growing things keep a few cubes changing for ever.
        still = far.equals(last) && waiting <= 8 && cubes.far().drawnCount() * 2 > cubes.far().columnCount() ? still + 1 : 0;
        last = far;
        if (ticks < 100 || still < 40 && ticks < LONGEST) return;
        SurvivalTest.log((still < 40 ? "NOT DONE " : "loaded ") + label() + " after " + millis() + " ms at " + game.player.blockPosition().toShortString() + ", " + now);
        frame = 0;
        measuring = System.nanoTime();
    }

    /** A new creative world of the default kind, as the title screen makes one. */
    static void make(Minecraft game, TitleScreen title, String name) {
        var settings = new LevelSettings(name, GameType.CREATIVE, new LevelSettings.DifficultySettings(Difficulty.NORMAL, false, false), true, WorldDataConfiguration.DEFAULT);
        game.createWorldOpenFlows().createFreshLevel(name, settings, new WorldOptions(Long.getLong("earthtest.seed", 20261226L), true, false), WorldPresets::createNormalWorldDimensions, title);
    }

    private String label() { return step == 0 ? "start" : places[step - 1].split(",")[0]; }
    private long millis() { return (System.nanoTime() - since) / 1_000_000; }

    /** Where a mod that starts players in the End has put them: a picture in each direction asked for, as they stand. */
    private void look(Minecraft game) {
        int at = ++ticks - 400;
        if (at < 0 || at % 100 != 0 && at % 100 != 60) return;
        String[] way = LOOKS[Math.min(at / 100, LOOKS.length - 1)].split(",");
        if (at / 100 >= LOOKS.length) { end(game, true); return; }
        if (at % 100 == 0) { game.player.setYRot(Float.parseFloat(way[0])); game.player.setXRot(Float.parseFloat(way[1])); return; }
        SurvivalTest.log("in the End at " + game.player.blockPosition().toShortString() + " on " + game.level.getBlockState(game.player.blockPosition().below()) + ", "
                + game.level.getMaxY() + " high, holding " + game.player.getMainHandItem() + ", health " + game.player.getHealth() + ", seeing " + game.level.getChunkSource().getLoadedChunksCount() + " chunks");
        Screenshot.grab(game.gameDirectory, "end_" + at / 100 + ".png", game.gameRenderer.mainRenderTarget(), 1, saved -> {});
    }

    private void report(Minecraft game) {
        if (frame > 2) {
            long[] times = new long[frame - 1];
            for (int i = 0; i < times.length; i++) times[i] = frames[i + 1] - frames[i];
            Arrays.sort(times);
            SurvivalTest.log(String.format("%s: %.1f fps, slowest 1%% %.1f ms, worst %.1f ms", label(), times.length * 1e9 / (frames[frame - 1] - frames[0]),
                    times[(int) (times.length * 0.99)] / 1e6, times[times.length - 1] / 1e6));
        }
        Screenshot.grab(game.gameDirectory, "earth_" + label() + ".png", game.gameRenderer.mainRenderTarget(), 1, saved -> {});
    }

    private static void go(IntegratedServer server, String[] place) {
        ServerLevel level = server.overworld();
        int x = Integer.parseInt(place[1]), z = Integer.parseInt(place[2]);
        int y = Land.await(EarthSpawn.cubes(level).generator(), () -> EarthSpawn.cubes(level).generator().surfaceY(x, z)) + Integer.parseInt(place[3]);
        command(server, "gamemode spectator @a");
        command(server, "tp @a " + x + " " + y + " " + z + " " + place[4] + " " + place[5]);
    }

    /** A seventh word in a place digs a lit room around the camera: "room" a closed one, "pit" with a shaft up to the sky ahead. */
    private static void dig(IntegratedServer server, String[] place) {
        if (place.length < 7) return;
        if (place[6].equals("rails")) { // curves of Create's track, before the camera
            int from = Integer.getInteger("earthtest.rails", 0);
            if (from > 0) command(server, "execute positioned as @p at @p run fill ~-20 ~-5 ~4 ~20 ~-5 ~30 stone");
            if (from > 0) command(server, "execute positioned as @p at @p run fill ~-10 ~-4 ~" + (5 + from) + " ~10 ~-4 ~" + (5 + from) + " create:track[shape=xo]");
            for (int k = from; k < (from > 0 ? from + 1 : 4); k++) {
                int y = (k - from) * 2 - 4;
                command(server, curve("~-10 ~" + y + " ~" + (6 + k), true, 20, 6, 1));
                command(server, curve("~10 ~" + y + " ~" + (12 + k), false, -20, -6, 0));
            }
            return;
        }
        String at = "execute positioned as @p at @p run fill ";
        command(server, at + "~-9 ~-3 ~-9 ~9 ~4 ~9 minecraft:air");
        if (place[6].equals("pit")) command(server, at + "~-2 ~4 ~5 ~2 ~" + (4 - Integer.parseInt(place[3])) + " ~9 minecraft:air");
        command(server, at + "~-9 ~-4 ~-9 ~9 ~-4 ~9 minecraft:sea_lantern");
    }

    private static String curve(String at, boolean first, int dx, int dz, int edge) {
        int way = first ? 1 : -1;
        return "execute positioned as @p at @p run setblock " + at + " create:track[shape=xo,turn=true]{Connections:[{Girder:0b,Primary:" + (first ? 1 : 0) + "b,Positions:[[I;0,0,0],[I;" + dx + ",0," + dz
                + "]],Starts:[[" + edge + ".0d,0.0d,0.5d],[" + (dx + 1 - edge) + ".0d,0.0d," + (dz + 0.5) + "d]],Axes:[[" + way + ".0d,0.0d,0.0d],[" + -way + ".0d,0.0d,0.0d]],Normals:[[0.0d,1.0d,0.0d],[0.0d,1.0d,0.0d]],Material:\"create:andesite\"}]}";
    }

    private void end(Minecraft game, boolean passed) {
        done = true;
        SurvivalTest.log("RESULT " + (passed ? "PASS" : "FAIL"));
        if (!Boolean.getBoolean("earthtest.stay")) game.stop();
    }

    private static void command(IntegratedServer server, String command) {
        server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command));
    }
}
