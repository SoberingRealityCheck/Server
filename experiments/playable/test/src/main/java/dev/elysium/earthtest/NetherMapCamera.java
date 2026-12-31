package dev.elysium.earthtest;

import com.google.gson.JsonArray;
import com.google.gson.JsonParser;
import folk.sisby.antique_atlas.AntiqueAtlas;
import folk.sisby.antique_atlas.gui.AtlasScreen;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.Locale;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.server.IntegratedServer;

/**
 * -Dearthtest.netherMap=STEPS.json: travels and photographs the atlas and the land beside it, in a world of its own (look.py new
 * with -Dearthtest.views=map in EARTH_JVM) or, as an operator, on a server (look.py --join). Steps, done in turn:
 * ["go", dimension, x, y, z, ticks to stay], ["trail", dimension, y, ticks at each stop, blocks between stops, x, z, x, z, ...],
 * ["map", picture, x, z, chunks a tile, pixels a tile], ["land", picture, yaw, pitch], ["do", command].
 */
public final class NetherMapCamera {
    private final ArrayDeque<JsonArray> steps = new ArrayDeque<>();
    private boolean made, done;
    private int wait = 100;
    private Runnable then;

    void start() {
        try {
            for (var step : JsonParser.parseString(Files.readString(Path.of(System.getProperty("earthtest.netherMap")))).getAsJsonArray()) steps.add(step.getAsJsonArray());
        } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void tick(Minecraft game) {
        if (done) return;
        if (!made && System.getProperty("earthtest.guest") == null && game.gui.screen() instanceof TitleScreen title) { made = true; PlayCamera.make(game, title, "earth"); return; }
        IntegratedServer server = game.getSingleplayerServer(); // null on a dedicated server, where the player has to be an operator
        if (game.level == null || game.player == null || wait-- > 0) return;
        if (then != null) { Runnable next = then; then = null; next.run(); return; }
        if (steps.isEmpty()) { done = true; SurvivalTest.log("RESULT PASS"); game.execute(game::stop); return; }
        JsonArray s = steps.poll();
        switch (s.get(0).getAsString()) {
            case "do" -> { command(game, server, s.get(1).getAsString()); wait = 5; }
            case "go" -> go(game, server, s.get(1).getAsString(), s.get(2).getAsDouble(), s.get(3).getAsDouble(), s.get(4).getAsDouble(), s.get(5).getAsInt());
            case "trail" -> {
                double gap = s.get(4).getAsDouble();
                ArrayDeque<JsonArray> stops = new ArrayDeque<>();
                for (int i = 5; i + 3 < s.size(); i += 2) {
                    double x = s.get(i).getAsDouble(), z = s.get(i + 1).getAsDouble(), dx = s.get(i + 2).getAsDouble() - x, dz = s.get(i + 3).getAsDouble() - z;
                    int parts = (int) Math.ceil(Math.hypot(dx, dz) / gap);
                    for (int k = 0; k < parts; k++) {
                        JsonArray stop = new JsonArray();
                        stop.add("go"); stop.add(s.get(1)); stop.add(x + dx * k / parts); stop.add(s.get(2)); stop.add(z + dz * k / parts); stop.add(s.get(3));
                        stops.add(stop);
                    }
                }
                while (!stops.isEmpty()) steps.addFirst(stops.pollLast());
            }
            case "map" -> {
                AtlasScreen screen = game.gui.screen() instanceof AtlasScreen open ? open : AntiqueAtlas.openAtlasScreen();
                AtlasScreen.tileChunks = s.get(4).getAsInt();
                AtlasScreen.tilePixels = s.get(5).getAsInt();
                screen.clearTargetBookmarks(null);
                screen.setMapPosition(s.get(2).getAsInt(), s.get(3).getAsInt());
                screen.updateScaleBookmark();
                shoot(game, s.get(1).getAsString(), 60);
            }
            case "land" -> {
                game.gui.setScreen(null);
                game.player.setYRot(s.get(2).getAsFloat());
                game.player.setXRot(s.get(3).getAsFloat());
                shoot(game, s.get(1).getAsString(), 100);
            }
            default -> throw new IllegalArgumentException(s.toString());
        }
    }

    private void go(Minecraft game, IntegratedServer server, String dimension, double x, double y, double z, int ticks) {
        game.gui.setScreen(null); // the atlas pauses the game
        command(game, server, "gamemode spectator @a");
        command(game, server, String.format(Locale.ROOT, "execute in minecraft:%s run tp @a %.1f %.1f %.1f", dimension, x, y, z));
        wait = ticks;
    }

    private void shoot(Minecraft game, String name, int ticks) {
        wait = ticks;
        then = () -> {
            Screenshot.grab(game.gameDirectory, name + ".png", game.gameRenderer.mainRenderTarget(), 1, saved -> SurvivalTest.log("picture " + name));
            wait = 10;
        };
    }

    private static void command(Minecraft game, IntegratedServer server, String command) {
        if (server == null) { game.player.connection.sendCommand(command); return; }
        server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command));
    }
}
