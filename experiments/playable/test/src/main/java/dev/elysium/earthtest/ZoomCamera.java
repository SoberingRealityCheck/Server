package dev.elysium.earthtest;

import dev.elysium.earth.EarthSpawn;
import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.client.ClientCubeWorld;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.server.IntegratedServer;

/**
 * -Dearthtest.zoom=x,z,up,yaw,pitch: looks through a spyglass from there and photographs how the distant land sharpens,
 * then how it looks after. Start with {@code look.py new}; -Dearthtest.after=ticks,... sets when it photographs.
 */
final class ZoomCamera {
    private static final int LONGEST = Integer.getInteger("earthtest.wait", 2400);
    private final int[] view = numbers("earthtest.zoom", ""), after = numbers("earthtest.after", "4,40,100,200,400,800");
    private int stage, ticks, still, shot;
    private String last = "";

    private static int[] numbers(String property, String usual) {
        return java.util.Arrays.stream(System.getProperty(property, usual).split(",")).mapToInt(Integer::parseInt).toArray();
    }

    void start() { ClientTickEvents.END_CLIENT_TICK.register(this::tick); }

    private void next() { stage++; ticks = 0; }

    private void tick(Minecraft game) {
        if (stage == 0) {
            if (game.gui.screen() instanceof TitleScreen title && game.gui.overlay() == null) { next(); PlayCamera.make(game, title, "earth"); }
            return;
        }
        IntegratedServer server = game.getSingleplayerServer();
        if (game.level == null || game.player == null || server == null || !(CubicLevel.of(game.level) instanceof ClientCubeWorld cubes)) return;
        ticks++;
        switch (stage) {
            case 1 -> {
                if (ticks < 60) return;
                if (!game.gui.hud.isHidden()) game.gui.hud.toggle();
                for (String one : new String[] {"gamemode creative @a", "gamerule minecraft:advance_time false", "gamerule minecraft:advance_weather false", "time set noon",
                        "weather clear 1000000", "item replace entity @a weapon.mainhand with minecraft:spyglass"}) command(server, one);
                server.execute(() -> {
                    int y = EarthSpawn.cubes(server.overworld()).generator().surfaceY(view[0], view[1]) + view[2];
                    command(server, "tp @a " + view[0] + ".5 " + y + " " + view[1] + ".5 " + view[3] + " " + view[4]);
                });
                next();
            }
            case 2 -> {
                // Stands on glass once the land has come.
                if (ticks % 20 == 0) command(server, "execute as @a at @s run setblock ~ ~-1 ~ minecraft:glass");
                String now = cubes.renderer().pendingCount() + " cubes to mesh, far " + cubes.far().drawnCount() + " of " + cubes.far().columnCount();
                still = now.equals(last) && now.startsWith("0 ") ? still + 1 : 0;
                last = now;
                if (ticks < 260 || still < 40 && ticks < LONGEST) return;
                shoot(game, cubes, "before");
                Thread.ofPlatform().daemon().start(() -> count(server));
                game.options.keyUse.setDown(true);
                next();
            }
            case 3 -> {
                game.options.keyUse.setDown(true);
                if (ticks < after[shot]) return;
                shoot(game, cubes, "zoomed_" + after[shot]);
                if (!game.player.isScoping()) SurvivalTest.log("FAIL not looking through the spyglass");
                if (++shot < after.length) return;
                game.options.keyUse.setDown(false);
                next();
            }
            default -> {
                if (ticks < 40) return;
                if (ticks == 40) {
                    shoot(game, cubes, "after");
                    if (game.gui.hud.isHidden()) game.gui.hud.toggle();
                    game.gui.setScreen(page());
                }
                if (ticks < 80) return;
                shoot(game, cubes, "settings");
                SurvivalTest.log("RESULT PASS");
                game.stop();
            }
        }
    }

    /** The distant land's page in Sodium's settings, through reflection as the test isn't compiled against Sodium. */
    private static net.minecraft.client.gui.screens.Screen page() {
        String sodium = "net.caffeinemc.mods.sodium.client.";
        try {
            Class<?> screen = Class.forName(sodium + "gui.VideoSettingsScreen"), page = Class.forName(sodium + "config.structure.OptionPage");
            Object config = Class.forName(sodium + "config.ConfigManager").getField("CONFIG").get(null);
            for (Object mod : (Iterable<?>) config.getClass().getMethod("getModOptions").invoke(config)) {
                if (!mod.getClass().getMethod("configId").invoke(mod).equals("chunks3")) continue;
                Object first = ((java.util.List<?>) mod.getClass().getMethod("pages").invoke(mod)).getFirst();
                return (net.minecraft.client.gui.screens.Screen) screen.getMethod("createScreen", net.minecraft.client.gui.screens.Screen.class, page).invoke(null, null, first);
            }
        } catch (ReflectiveOperationException failure) { SurvivalTest.log("FAIL no settings page: " + failure); }
        SurvivalTest.log("FAIL no page for distant land");
        return null;
    }

    /** -Dearthtest.blocks=x,z,blocks: counts what single-block distant land is made of over a square there. */
    private static void count(IntegratedServer server) {
        int[] at = numbers("earthtest.blocks", "0,0,0");
        if (at[2] == 0) return;
        var far = EarthSpawn.cubes(server.overworld()).far();
        var seen = new java.util.TreeMap<String, Integer>();
        for (int z = 0; z < at[2] >> 4; z++) for (int x = 0; x < at[2] >> 4; x++) for (var section : far.peek(0, (at[0] >> 4) + x, (at[1] >> 4) + z).sections) {
            if (section != null) section.getStates().count((state, n) -> { if (!state.isAir()) seen.merge(net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString(), n, Integer::sum); });
        }
        SurvivalTest.log("blocks " + seen);
    }

    private static void shoot(Minecraft game, ClientCubeWorld cubes, String name) {
        Screenshot.grab(game.gameDirectory, name + ".png", game.gameRenderer.mainRenderTarget(), 1, saved -> {});
        SurvivalTest.log("shot " + name + ": " + game.getFps() + " fps, far " + cubes.far().drawnCount() + " of " + cubes.far().columnCount() + " columns. " + cubes.far().zoomInfo());
    }

    private static void command(IntegratedServer server, String command) {
        server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command));
    }
}
