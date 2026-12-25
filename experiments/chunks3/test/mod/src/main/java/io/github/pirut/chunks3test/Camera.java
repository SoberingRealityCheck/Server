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

    private void tick(Minecraft mc) {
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
        if (++worldTicks < 40) return;
        String who = mc.player.getGameProfile().name();
        String dimension = TestMod.DIMENSION.identifier().toString();
        if (index == -1) {
            TestMod.auditMixins();
            run(server, "gamemode spectator " + who);
            run(server, "gamerule minecraft:advance_time false");
            run(server, "time set " + Integer.getInteger("chunks3test.time", 6000));
            run(server, "weather clear 100000");
            if (!mc.gui.hud.isHidden()) mc.gui.hud.toggle();
            mc.options.bobView().set(false);
            next(mc, server);
            return;
        }
        ++ticks;
        if (capturing) {
            if (ticks >= 10) next(mc, server);
            return;
        }
        if (!mc.level.dimension().equals(TestMod.DIMENSION)) {
            if (ticks >= timeout) { note("FAIL never arrived in " + dimension); finish(mc); }
            return;
        }
        boolean there = mc.player.position().distanceToSqr(at.getX() + 0.5, at.getY(), at.getZ() + 0.5) < 4;
        boolean ready = there && TestMod.ENGINE.clientHasCube(at) && TestMod.ENGINE.clientPending() == 0
                && mc.levelRenderer.hasRenderedAllSections();
        String progress = TestMod.ENGINE.clientProgress();
        stable = ready && progress.equals(last) ? stable + 1 : 0;
        last = progress;
        if ((ticks >= 100 && stable >= 60) || ticks >= timeout) {
            String name = shots.get(index).get("name").getAsString();
            Screenshot.grab(out, name + ".png", mc.gameRenderer.mainRenderTarget(), 1, c -> {});
            note((ticks >= timeout ? "TIMEOUT " : "shot ") + name + " at " + at.toShortString() + " after " + ticks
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
        if (++index >= shots.size()) { finish(mc); return; }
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
}
