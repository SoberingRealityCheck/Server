package dev.elysium.teton.fabric.client;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import dev.elysium.teton.fabric.TetonMod;
import io.github.pirut.chunks3.client.ClientCubeWorld;
import io.github.pirut.chunks3.client.FarRenderer;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;

/**
 * Dev only, on with -Dteton.shots=file.json: makes a fresh world, visits each shot as a spectator, waits
 * for cubes and far terrain, saves shot-NN.png and report.json to -Dteton.shotsOut (default
 * run/teton-shots), then quits. The file is a list of {x, y, z, yaw, pitch, name?}.
 */
public final class TetonShots implements ClientModInitializer {
    private enum State { MENU, JOINING, TELEPORT, LOADING, MEASURING, QUITTING }

    /** Ticks the view must stay settled, and ticks without any change after which it is taken as done. */
    private static final int MIN_WAIT = 100, SETTLED_FOR = 60, PLATEAU = 600, MEASURE = 100;
    private static final long TIMEOUT_MS = 1000L * Integer.getInteger("teton.shotTimeout", 600);

    private final JsonArray results = new JsonArray();
    private final long started = System.currentTimeMillis();
    private JsonArray shots;
    private Path out;
    private State state = State.MENU;
    private int index, ticks, settled, fpsSum;
    private long shotStart, settledAt, changedAt;
    private String lastProgress = "", ended;

    @Override
    public void onInitializeClient() {
        String file = System.getProperty("teton.shots");
        if (file == null) return;
        try {
            JsonElement parsed = JsonParser.parseString(Files.readString(Path.of(file)));
            shots = parsed.isJsonArray() ? parsed.getAsJsonArray() : parsed.getAsJsonObject().getAsJsonArray("shots");
            String dir = System.getProperty("teton.shotsOut");
            out = dir != null ? Path.of(dir) : FabricLoader.getInstance().getGameDir().resolve("teton-shots");
            Files.createDirectories(out);
        } catch (IOException failure) {
            throw new IllegalStateException("Cannot read -Dteton.shots=" + file, failure);
        }
        ClientTickEvents.END_CLIENT_TICK.register(mc -> {
            try {
                tick(mc);
            } catch (Exception failure) {
                failure.printStackTrace();
                write("failed: " + failure);
                mc.stop();
                state = State.QUITTING;
            }
        });
    }

    private void tick(Minecraft mc) throws IOException {
        ticks++;
        switch (state) {
            case MENU -> menu(mc);
            case JOINING -> {
                pressProceed(mc);
                var server = mc.getSingleplayerServer();
                if (server == null || mc.player == null || mc.level == null || mc.screen != null) return;
                server.execute(() -> {
                    server.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
                    server.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
                    server.overworld().setDayTime(6000);
                    for (ServerPlayer player : server.getPlayerList().getPlayers()) player.setGameMode(GameType.SPECTATOR);
                });
                mc.options.hideGui = true;
                mc.options.pauseOnLostFocus = false;
                mc.options.enableVsync().set(false);
                mc.options.framerateLimit().set(260);
                mc.options.renderDistance().set(Integer.getInteger("teton.renderDistance", 12));
                next(State.TELEPORT);
            }
            case TELEPORT -> {
                if (index >= shots.size()) {
                    write("done");
                    mc.stop();
                    next(State.QUITTING);
                    return;
                }
                if (ticks < 20) return;
                JsonObject shot = shots.get(index).getAsJsonObject();
                var server = mc.getSingleplayerServer();
                server.execute(() -> {
                    ServerLevel level = server.getLevel(TetonMod.TETON);
                    if (level == null) throw new IllegalStateException("No teton:teton dimension in this world");
                    ServerPlayer player = server.getPlayerList().getPlayers().get(0);
                    player.teleportTo(level, number(shot, "x"), number(shot, "y"), number(shot, "z"),
                            (float) number(shot, "yaw"), (float) number(shot, "pitch"));
                });
                shotStart = System.currentTimeMillis();
                settled = 0;
                changedAt = System.currentTimeMillis();
                settledAt = 0;
                lastProgress = "";
                next(State.LOADING);
            }
            case LOADING -> loading(mc);
            case MEASURING -> {
                fpsSum += mc.getFps();
                if (ticks < MEASURE) return;
                capture(mc);
                index++;
                next(State.TELEPORT);
            }
            case QUITTING -> {}
        }
    }

    private void menu(Minecraft mc) {
        if (mc.getOverlay() != null) return;
        if (mc.screen instanceof AccessibilityOnboardingScreen) mc.setScreen(new TitleScreen());
        if (!(mc.screen instanceof TitleScreen)) return;
        String name = "teton-shots-" + System.currentTimeMillis();
        var settings = new LevelSettings(name, GameType.CREATIVE, false, Difficulty.PEACEFUL, true,
                new GameRules(), WorldDataConfiguration.DEFAULT);
        next(State.JOINING);
        mc.createWorldOpenFlows().createFreshLevel(name, settings,
                new WorldOptions(Long.getLong("teton.seed", 1L), false, false),
                registries -> registries.registryOrThrow(Registries.WORLD_PRESET)
                        .getOrThrow(WorldPresets.NORMAL).createWorldDimensions(),
                mc.screen);
    }

    /** Answers an "experimental world" question, should one come up. */
    private static void pressProceed(Minecraft mc) {
        if (!(mc.screen instanceof ConfirmScreen)) return;
        for (var child : mc.screen.children()) {
            if (child instanceof Button button && button.getMessage().getContents() instanceof TranslatableContents label
                    && Set.of("gui.proceed", "gui.yes").contains(label.getKey())) {
                button.onPress();
                return;
            }
        }
    }

    private void loading(Minecraft mc) {
        ClientCubeWorld world = ClientCubeWorld.current();
        JsonObject shot = shots.get(index).getAsJsonObject();
        boolean there = world != null && mc.level.dimension() == TetonMod.TETON && mc.screen == null
                && mc.player.distanceToSqr(number(shot, "x"), number(shot, "y"), number(shot, "z")) < 64 * 64;
        boolean timedOut = System.currentTimeMillis() - shotStart > TIMEOUT_MS;
        if (there) {
            FarRenderer far = world.far();
            int pending = world.renderer().pendingCount(), percent = far.settledPercent(), count = far.columnCount();
            String progress = pending + "/" + percent + "/" + count;
            if (!progress.equals(lastProgress)) changedAt = System.currentTimeMillis();
            lastProgress = progress;
            if (pending == 0 && count > 0 && percent >= 100) {
                if (settled++ == 0) settledAt = System.currentTimeMillis();
            } else {
                settled = 0;
            }
        }
        if (ticks >= MIN_WAIT && settled >= SETTLED_FOR) ended = "settled";
        else if (ticks >= PLATEAU && System.currentTimeMillis() - changedAt > 60_000) ended = "plateau";
        else if (timedOut) ended = "timeout";
        else return;
        if (!ended.equals("settled")) settledAt = System.currentTimeMillis();
        fpsSum = 0;
        next(State.MEASURING);
    }

    private void capture(Minecraft mc) throws IOException {
        JsonObject shot = shots.get(index).getAsJsonObject();
        String name = shot.has("name") ? shot.get("name").getAsString() : String.format("shot-%02d", index);
        try (NativeImage image = Screenshot.takeScreenshot(mc.getMainRenderTarget())) {
            image.writeToFile(out.resolve(name + ".png"));
        }
        JsonObject result = shot.deepCopy();
        result.addProperty("file", name + ".png");
        result.addProperty("ended", ended);
        result.addProperty("loadMs", settledAt - shotStart);
        result.addProperty("avgFps", fpsSum / (double) MEASURE);
        Runtime runtime = Runtime.getRuntime();
        result.addProperty("heapUsedMb", (runtime.totalMemory() - runtime.freeMemory()) >> 20);
        result.addProperty("heapMaxMb", runtime.maxMemory() >> 20);
        ClientCubeWorld world = ClientCubeWorld.current();
        if (world != null) {
            result.addProperty("cubeMeshes", world.renderer().meshCount());
            result.addProperty("pendingCubes", world.renderer().pendingCount());
            result.addProperty("farColumns", world.far().columnCount());
            result.addProperty("farSettledPercent", world.far().settledPercent());
            result.addProperty("farGpuMb", world.far().vertexBytes() >> 20);
        }
        results.add(result);
        write("running");
    }

    private void write(String status) {
        JsonObject report = new JsonObject();
        report.addProperty("status", status);
        report.addProperty("elapsedMs", System.currentTimeMillis() - started);
        report.add("shots", results);
        try {
            Files.writeString(out.resolve("report.json"), new GsonBuilder().setPrettyPrinting().create().toJson(report));
        } catch (IOException failure) {
            failure.printStackTrace();
        }
    }

    private void next(State to) {
        state = to;
        ticks = 0;
    }

    private static double number(JsonObject shot, String field) { return shot.get(field).getAsDouble(); }
}
