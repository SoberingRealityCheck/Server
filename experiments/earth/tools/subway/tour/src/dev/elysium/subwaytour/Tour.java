package dev.elysium.subwaytour;

import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.client.ClientCubeWorld;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/**
 * Pictures along a list of places in a new single-player world, and a train driven down a line: -Dsubwaytour=FILE, one a line:
 *   look NAME x y z yaw pitch      a picture, once everything in view is drawn
 *   run COMMAND                    a server command
 *   wait                           with this line the game stays open for lines added to the file later, up to one that says end
 *   train x y z dx dz SECONDS      builds a train on the track block at a place, facing (dx, dz), and drives it (Drive)
 */
public final class Tour implements ClientModInitializer {
    static void log(String s) { System.out.println("[subwaytour] " + s); }

    private final String file = System.getProperty("subwaytour");
    private List<String> plan = List.of();
    private int step = -1, ticks, still, before;
    private boolean asked, done;
    private String[] look;
    private Drive drive;
    private Machines machines;

    @Override public void onInitializeClient() {
        if (file == null) return;
        read();
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void read() {
        try { plan = Files.readAllLines(Path.of(file)).stream().map(String::strip).filter(s -> !s.isEmpty() && !s.startsWith("#")).toList(); } catch (java.io.IOException e) { throw new java.io.UncheckedIOException(e); }
    }

    private void tick(Minecraft game) {
        if (done) return;
        if (!asked && game.gui.screen() instanceof TitleScreen title) {
            asked = true;
            var settings = new LevelSettings("tour", GameType.CREATIVE, new LevelSettings.DifficultySettings(Difficulty.PEACEFUL, false, false), true, WorldDataConfiguration.DEFAULT);
            game.createWorldOpenFlows().createFreshLevel("tour", settings, new WorldOptions(-1644183776L, true, false), WorldPresets::createNormalWorldDimensions, title);
            return;
        }
        IntegratedServer server = game.getSingleplayerServer();
        if (game.level == null || game.player == null || server == null || !(CubicLevel.of(game.level) instanceof ClientCubeWorld cubes)) return;
        if (step == -1) {
            for (String c : new String[]{"gamerule minecraft:advance_time false", "gamerule minecraft:advance_weather false", "time set noon", "weather clear 1000000", "gamemode spectator @a"}) command(server, c);
            if (!game.gui.hud.isHidden()) game.gui.hud.toggle();
            step = 0;
        }
        if (game.gui.screen() != null) game.gui.setScreen(null);
        if (drive != null) {
            if (drive.tick(game, server)) drive = null;
            return;
        }
        if (machines != null) {
            if (machines.tick(game, server)) machines = null;
            return;
        }
        if (look != null) {
            if (ticks % 40 == 0 && Math.abs(game.player.getX() - Double.parseDouble(look[2])) + Math.abs(game.player.getZ() - Double.parseDouble(look[4])) > 3)
                command(server, "tp @a " + look[2] + " " + look[3] + " " + look[4] + " " + look[5] + " " + look[6]);
            ticks++;
            int waiting = cubes.renderer().pendingCount();
            still = (waiting <= 4 || waiting >= before && waiting < 500) && here(cubes, game.player.blockPosition()) && Math.abs(game.player.getX() - Double.parseDouble(look[2])) < 3 ? still + 1 : 0;
            before = waiting;
            if (ticks < 50 || still < (waiting <= 4 ? 25 : 60) && ticks < 900) return;
            log("look " + look[1] + " after " + ticks + " ticks, " + waiting + " waiting");
            Screenshot.grab(game.gameDirectory, look[1] + ".png", game.gameRenderer.mainRenderTarget(), 1, s -> {});
            look = null;
            return;
        }
        if (step >= plan.size() && plan.contains("wait")) { if (++ticks % 40 == 0) read(); return; }
        if (step >= plan.size() || plan.get(step).equals("end")) { done = true; log("DONE"); game.stop(); return; }
        String line = plan.get(step++);
        String[] a = line.split(" +");
        switch (a[0]) {
            case "look" -> { look = a; ticks = still = 0; command(server, "tp @a " + a[2] + " " + a[3] + " " + a[4] + " " + a[5] + " " + a[6]); }
            case "run" -> command(server, line.substring(4));
            case "train" -> drive = new Drive(Integer.parseInt(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3]), Integer.parseInt(a[4]), Integer.parseInt(a[5]), Integer.parseInt(a[6]));
            case "machines" -> machines = new Machines(Integer.parseInt(a[1]), Integer.parseInt(a[2]), Integer.parseInt(a[3]));
            case "wait" -> log("waiting");
            default -> log("what is " + line);
        }
    }

    /** Whether the land two cubes round a place has reached the game: before that nothing waits to be drawn either. */
    static boolean here(ClientCubeWorld cubes, net.minecraft.core.BlockPos at) {
        for (int x = -2; x <= 2; x++) for (int y = -1; y <= 1; y++) for (int z = -2; z <= 2; z++)
            if (cubes.cube(io.github.pirut.chunks3.CubeKey.pack((at.getX() >> 4) + x, (at.getY() >> 4) + y, (at.getZ() >> 4) + z)) == null) return false;
        return true;
    }

    static void command(IntegratedServer server, String command) {
        server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command));
    }
}
