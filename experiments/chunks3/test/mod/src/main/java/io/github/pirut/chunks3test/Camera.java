package io.github.pirut.chunks3test;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.events.ContainerEventHandler;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

/**
 * Inert unless -Dchunks3test.shots=shots.json. Enters the test dimension as a spectator, takes each
 * shot once the cubes and meshes stop changing, writes DONE and quits. Adapted from the render
 * loop's elysium_camera, whose waits are on vanilla chunks and do not see cubes.
 */
public final class Camera implements ClientModInitializer {
    private final List<JsonObject> shots = new ArrayList<>();
    private final StringBuilder log = new StringBuilder();
    private File out;
    private int timeout = 20 * 300, ticks, stable, index = -1, waited, worldTicks;
    private String last = "";
    private BlockPos at;
    private boolean capturing, done;
    /** Frames drawn since a view finished loading; -1 while it loads. */
    private int settled = -1;
    /** Frames to draw before a picture: more with a shader, whose light and haze build up over several. */
    private static final int SETTLE = Integer.getInteger("chunks3test.settle",
            net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("iris") ? 50 : 4);
    private boolean late;
    private int loaded;
    private final Undrawn undrawn = new Undrawn();
    /** -Dchunks3test.watch=FILE keeps the game open after the shots; see {@link #watch}. */
    private final String watchFile = System.getProperty("chunks3test.watch");
    private JsonObject job;
    private int frames;
    private long frameStart;
    private Flight flight;

    @Override
    public void onInitializeClient() {
        String path = System.getProperty("chunks3test.shots");
        if (path == null) return;
        try {
            JsonObject root = JsonParser.parseString(Files.readString(Path.of(path))).getAsJsonObject();
            out = new File(root.get("out").getAsString());
            if (root.has("timeout_s")) timeout = root.get("timeout_s").getAsInt() * 20;
            for (JsonElement shot : root.getAsJsonArray("shots")) shots.add(shot.getAsJsonObject());
        } catch (Exception failure) {
            throw new RuntimeException("cannot read shot list " + path, failure);
        }
        LevelRenderEvents.END_MAIN.register(context -> {
            frames++;
            if (settled >= 0) settled++;
            if (flight != null) flight.frame();
        });
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            try {
                tick(client);
            } catch (Throwable failure) {
                note("FAIL " + failure);
                failure.printStackTrace();
                finish(client);
            }
        });
    }

    private void note(String line) {
        TestMod.log(line);
        log.append(line).append('\n');
    }

    /** Ticks after a teleport to another dimension until its lack counts as stuck. */
    private static final int STUCK = 1200;

    /** Logs what every thread is doing. */
    private static void stacks() {
        for (var held : java.lang.management.ManagementFactory.getThreadMXBean().dumpAllThreads(true, true, 60)) {
            StringBuilder line = new StringBuilder("STACK " + held.getThreadName() + " " + held.getThreadState() + (held.getLockName() == null ? "" : " on " + held.getLockName() + " held by " + held.getLockOwnerName()));
            for (StackTraceElement at : held.getStackTrace()) line.append("\n    ").append(at);
            TestMod.log(line.toString());
        }
    }

    private void finish(Minecraft mc) {
        if (done) return;
        done = true;
        try { Files.writeString(new File(out, "DONE").toPath(), log.toString()); } catch (Exception ignored) {}
        mc.stop();
    }

    private void run(IntegratedServer server, String command) {
        server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command));
    }

    /** Opening a world with a datapack dimension asks "experimental settings, proceed?"; answer it. */
    private static boolean proceed(GuiEventListener widget) {
        if (widget instanceof Button button) {
            String text = button.getMessage().getString().toLowerCase(Locale.ROOT);
            if (text.equals("yes") || text.equals("proceed") || text.contains("i know what i")) {
                button.onPress(null);
                return true;
            }
        }
        if (widget instanceof ContainerEventHandler parent)
            for (GuiEventListener child : parent.children()) if (proceed(child)) return true;
        return false;
    }

    private void tick(Minecraft mc) throws Exception {
        if (done) return;
        IntegratedServer server = mc.getSingleplayerServer();
        if (mc.level == null || mc.player == null || server == null) {
            Screen screen = mc.gui.screen();
            ++waited;
            if (screen != null && waited % 40 == 0 && proceed(screen)) note("confirmed screen: " + screen.getTitle().getString());
            if (waited >= timeout) {
                Screenshot.grab(out, "ERROR_screen.png", mc.gameRenderer.mainRenderTarget(), 1, c -> {});
                note("FAIL world never opened; see screenshots/ERROR_screen.png");
                finish(mc);
            }
            return;
        }
        String who = mc.player.getGameProfile().name();
        // Nothing may hurt the camera while the game warms up: the dead can't be teleported to another dimension, and a slime
        // of the flat start world killed it about once in fifty starts.
        if (worldTicks == 0) run(server, "gamemode spectator " + who);
        if (mc.player.isDeadOrDying()) { if (worldTicks++ % 20 == 0) { note("the camera died, respawning"); mc.player.respawn(); } return; }
        if (++worldTicks < 40) return;
        String dimension = TestMod.DIMENSION.identifier().toString();
        if (index == -1) {
            if (watchFile == null) TestMod.auditMixins();
            run(server, "gamemode spectator " + who);
            run(server, "gamerule minecraft:advance_time false");
            run(server, "time set " + Integer.getInteger("chunks3test.time", 6000));
            run(server, "weather clear 100000");
            // Vines growing in caves below would keep cubes changing, so no view would ever count as finished.
            run(server, "gamerule minecraft:random_tick_speed 0");
            if (!mc.gui.hud.isHidden()) mc.gui.hud.toggle();
            mc.options.bobView().set(false);
            next(mc, server);
            return;
        }
        ++ticks;
        if (index >= shots.size()) { watch(mc, server); return; }
        if (capturing) {
            if (ticks >= 10) next(mc, server);
            return;
        }
        if (!mc.level.dimension().equals(TestMod.DIMENSION)) {
            // Arriving takes some seconds. When it takes this long the server is waiting for something: say for what.
            if (ticks == STUCK || ticks == STUCK * 3 / 2) stacks();
            if (ticks >= Math.min(timeout, STUCK * 2)) { note("FAIL never arrived in " + dimension); finish(mc); }
            return;
        }
        // A shot named arrive... is no picture: it asks only whether the place can be reached.
        if (shots.get(index).get("name").getAsString().startsWith("arrive")) { note("arrived at " + shots.get(index).get("name").getAsString() + " after " + ticks + " ticks"); next(mc, server); return; }
        if (settled < 0) undrawn.begin();
        boolean there = mc.player.position().distanceToSqr(at.getX() + 0.5, at.getY(), at.getZ() + 0.5) < 4;
        boolean ready = there && TestMod.ENGINE.clientHasCube(at) && TestMod.ENGINE.clientPending() == 0
                && mc.levelRenderer.hasRenderedAllSections();
        String progress = TestMod.ENGINE.clientProgress();
        stable = ready && progress.equals(last) ? stable + 1 : 0;
        last = progress;
        if (settled < 0 && ((ticks >= 100 && stable >= 60) || ticks >= timeout)) {
            undrawn.end();
            settled = 0;
            late = ticks >= timeout;
            loaded = ticks;
        }
        if (settled >= SETTLE) {
            String name = shots.get(index).get("name").getAsString();
            Screenshot.grab(out, name + ".png", mc.gameRenderer.mainRenderTarget(), 1, c -> {});
            note((late ? "TIMEOUT " : "shot ") + name + " at " + at.toShortString() + " after " + loaded
                    + " ticks, cube here: " + TestMod.ENGINE.clientHasCube(at) + ", " + progress);
            capturing = true;
            ticks = 0;
        }
    }

    private void next(Minecraft mc, IntegratedServer server) {
        ticks = 0;
        stable = 0;
        last = "";
        capturing = false;
        settled = -1;
        if (++index >= shots.size()) {
            if (watchFile == null) finish(mc);
            else note("watching " + watchFile);
            return;
        }
        JsonObject shot = shots.get(index);
        ServerLevel level = server.getLevel(TestMod.DIMENSION);
        if (level == null) throw new IllegalStateException("no level " + TestMod.DIMENSION.identifier());
        int x = shot.get("x").getAsInt(), z = shot.get("z").getAsInt();
        int y = shot.has("y") ? shot.get("y").getAsInt()
                : TestMod.ENGINE.surfaceY(level, x, z) + shot.get("dy").getAsInt();
        at = new BlockPos(x, y, z);
        run(server, String.format(Locale.ROOT, "execute in %s run tp %s %.1f %d %.1f %d %d", TestMod.DIMENSION.identifier(),
                mc.player.getGameProfile().name(), x + 0.5, y, z + 0.5, shot.get("yaw").getAsInt(), shot.get("pitch").getAsInt()));
    }

    /**
     * Runs jobs from the watch file until one says quit, so a shader change needs no restart. A job is
     * {"name": "a", "fly": {"dx": 1, "dz": 0, "speed": 60, "legs": 2, "leg_s": 60, "above": 150}, ...} flies out and back
     * instead, see {@link Flight}; or {"name": "a", "reload": true, "commands": ["tp ..."], "props": {"key": "value"}, "wait": 40}: each part is optional except
     * the name. It writes screenshots/NAME.png, then NAME.done with the frame rate it saw. The file is
     * deleted when read; write it elsewhere and move it into place.
     */
    private void watch(Minecraft mc, IntegratedServer server) throws Exception {
        if (job == null) {
            Path file = Path.of(watchFile);
            if (ticks % 5 != 0 || !Files.exists(file)) return;
            job = JsonParser.parseString(Files.readString(file)).getAsJsonObject();
            Files.delete(file);
            if (job.has("quit")) { finish(mc); return; }
            long start = System.nanoTime();
            if (job.has("props")) for (var prop : job.getAsJsonObject("props").entrySet()) System.setProperty(prop.getKey(), prop.getValue().getAsString());
            if (job.has("reload")) Class.forName("net.irisshaders.iris.Iris").getMethod("reload").invoke(null);
            if (job.has("commands")) for (JsonElement command : job.getAsJsonArray("commands")) run(server, command.getAsString());
            note("job " + job.get("name").getAsString() + " started, reload " + (System.nanoTime() - start) / 1_000_000 + " ms");
            ticks = 0;
            frames = 0;
            frameStart = System.nanoTime();
            if (job.has("fly")) flight = new Flight(job.getAsJsonObject("fly"), mc, this::note);
            return;
        }
        if (flight != null) {
            if (!flight.tick(mc, server)) return;
            note(flight.summary());
            flight = null;
            frames = 0;
            frameStart = System.nanoTime();
        }
        // Counted in frames, not ticks: a slow software frame can span many ticks.
        if (frames < (job.has("wait") ? job.get("wait").getAsInt() : 40)) return;
        String name = job.get("name").getAsString();
        double fps = frames * 1e9 / (System.nanoTime() - frameStart);
        job = null;
        Screenshot.grab(out, name + ".png", mc.gameRenderer.mainRenderTarget(), 1, c -> {
            try { Files.writeString(out.toPath().resolve(name + ".done"), String.format(Locale.ROOT, "%.2f fps%n", fps)); }
            catch (Exception failure) { failure.printStackTrace(); }
        });
        note(String.format(Locale.ROOT, "job %s done, %.2f fps, %s", name, fps, TestMod.ENGINE.clientProgress()));
    }
}
