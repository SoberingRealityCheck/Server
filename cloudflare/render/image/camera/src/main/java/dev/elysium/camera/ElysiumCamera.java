package dev.elysium.camera;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.world.level.levelgen.Heightmap;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Render-loop camera. Inert unless -Delysium.camera.shots=<shots.json> is set.
 *
 * Flow per shot: teleport the (spectator) player, wait until the chunks around the camera
 * are loaded and every visible section is compiled and the count has stopped changing,
 * then save a screenshot. After the last shot it writes DONE and quits the game.
 *
 * Shot fields: name, x, z, and either y (absolute) or dy (metres above the ground under x,z),
 * then either yaw/pitch or look:[x,y,z] (look y may be given as "dy" via look_dy).
 */
public class ElysiumCamera implements ClientModInitializer {
    enum Phase { WAIT_WORLD, MOVE, PROBE_GROUND, SETTLE, CAPTURE, CAPTURED, DONE }

    public static class Shot {
        String name; double x, z; Double y, dy; Float yaw, pitch; double[] look; Double lookDy; Integer fov;
        /** Search radius for a good viewpoint around x,z; 0 = stand exactly there. high = weight for standing above the surroundings. */
        int pick = 0; double high = 0; String avoid; boolean picked = false, open = false;
        /** Wait here for Distant Horizons to finish. Put it on one shot per region: neighbouring shots share the far terrain. */
        boolean dh = false;
    }

    private final List<Shot> shots = new ArrayList<>();
    private final List<String> setupCommands = new ArrayList<>();
    private File outDir;
    private int loadRadius = 8;
    private int settleTicks = 40, minTicks = 60, timeoutTicks = 20 * 240, defaultFov = 70;
    private long dayTime = 6000;
    private Phase phase = Phase.WAIT_WORLD;
    private int waitTicks = 0;
    /** Frames drawn since the last shot settled. Shaders accumulate over frames (TAA, clouds, GI), so ticks are not enough. */
    private int frames = 0, settleFrames = 0, terrainFrame = -1;
    private volatile boolean waitingForChunks = true;
    private int idleMs = 0;
    /** Two passes: visit every shot with shaders off so terrain (and Distant Horizons) generates cheaply, then switch Iris on once and take the pictures. */
    private boolean twoPass = false, warming = false;
    /** Also save NAME_plain.png in the warm pass: the same view without shaders, for measuring block colours. */
    private boolean plain = false;
    /** Read by the Iris mixins; true until the terrain of the current shot is ready. */
    public static volatile boolean skipFullScreenPasses = false;
    /** How long a warm shot may wait for Distant Horizons to finish its queue. */
    private long dhWaitMs = 0, dhIdleSince = 0;
    private boolean dhBusy = false;
    private long dhLogged = 0;
    /** Extra screenshots after this many settle frames, to see when a shot has converged. */
    private final java.util.Set<Integer> probeFrames = new java.util.HashSet<>();
    private int lastProbe = -1;
    private long passStart = 0;
    private long shotStart = 0, terrainAt = 0;
    private int idx = 0, ticks = 0, stable = 0, lastVisible = -1, worldTicks = 0;
    private double camY;
    private final StringBuilder log = new StringBuilder();

    @Override
    public void onInitializeClient() {
        String path = System.getProperty("elysium.camera.shots");
        if (path == null) return;
        net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents.CLIENT_STARTED.register(ElysiumCamera::registerTintsForSodium);
        try {
            JsonObject root = JsonParser.parseString(Files.readString(Path.of(path))).getAsJsonObject();
            outDir = new File(root.get("out").getAsString());
            outDir.mkdirs();
            if (root.has("settle_ticks")) settleTicks = root.get("settle_ticks").getAsInt();
            if (root.has("load_radius_chunks")) loadRadius = root.get("load_radius_chunks").getAsInt();
            if (root.has("min_ticks")) minTicks = root.get("min_ticks").getAsInt();
            if (root.has("timeout_s")) timeoutTicks = root.get("timeout_s").getAsInt() * 20;
            if (root.has("time")) dayTime = root.get("time").getAsLong();
            if (root.has("idle_ms")) idleMs = root.get("idle_ms").getAsInt();
            if (root.has("dh_wait_s")) dhWaitMs = root.get("dh_wait_s").getAsLong() * 1000;
            if (root.has("probe_frames")) for (var f : root.getAsJsonArray("probe_frames")) probeFrames.add(f.getAsInt());
            if (root.has("plain")) plain = root.get("plain").getAsBoolean();
            if (root.has("two_pass")) twoPass = root.get("two_pass").getAsBoolean();
            if (root.has("settle_frames")) settleFrames = root.get("settle_frames").getAsInt();
            if (root.has("fov")) defaultFov = root.get("fov").getAsInt();
            if (root.has("commands")) for (var c : root.getAsJsonArray("commands")) setupCommands.add(c.getAsString());
            for (var e : root.getAsJsonArray("shots")) {
                JsonObject o = e.getAsJsonObject();
                Shot s = new Shot();
                s.name = o.get("name").getAsString();
                s.x = o.get("x").getAsDouble(); s.z = o.get("z").getAsDouble();
                if (o.has("y")) s.y = o.get("y").getAsDouble();
                if (o.has("dy")) s.dy = o.get("dy").getAsDouble();
                if (o.has("yaw")) s.yaw = o.get("yaw").getAsFloat();
                if (o.has("pitch")) s.pitch = o.get("pitch").getAsFloat();
                if (o.has("fov")) s.fov = o.get("fov").getAsInt();
                if (o.has("pick")) s.pick = o.get("pick").getAsInt();
                if (o.has("dh")) s.dh = o.get("dh").getAsBoolean();
                if (o.has("open")) s.open = o.get("open").getAsBoolean();
                if (o.has("high")) s.high = o.get("high").getAsDouble();
                if (o.has("avoid")) s.avoid = o.get("avoid").getAsString();
                if (o.has("look")) {
                    JsonArray a = o.getAsJsonArray("look");
                    s.look = new double[]{a.get(0).getAsDouble(), a.get(1).getAsDouble(), a.get(2).getAsDouble()};
                }
                if (o.has("look_dy")) s.lookDy = o.get("look_dy").getAsDouble();
                shots.add(s);
            }
        } catch (Exception ex) {
            throw new RuntimeException("elysium_camera: cannot read shot list " + path, ex);
        }
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents.END_MAIN.register(c -> {
            frames++;
            // On a software renderer every frame costs the CPU that terrain generation needs, so idle
            // between frames until the chunks around the camera exist.
            if (waitingForChunks || dhWaiting) try { Thread.sleep(idleMs); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        });
    }

    private void cmd(IntegratedServer server, String c) {
        server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), c));
    }

    private void note(String s) {
        System.out.println("[elysium_camera] " + s);
        log.append(s).append('\n');
    }

    private void tick(Minecraft mc) {
        IntegratedServer server = mc.getSingleplayerServer();
        switch (phase) {
            case WAIT_WORLD -> {
                if (mc.level == null || mc.player == null || server == null) {
                    // A world that never opens usually means an error screen (bad mod, disconnect).
                    // Save what is on screen so the cause is visible, then quit.
                    if (++waitTicks == timeoutTicks) {
                        Screenshot.grab(outDir, "ERROR_screen.png", mc.gameRenderer.mainRenderTarget(), 1, c -> {});
                        note("world never opened; see ERROR_screen.png");
                        phase = Phase.DONE;
                    }
                    return;
                }
                if (++worldTicks < 40) return;
                String who = mc.player.getGameProfile().name();
                cmd(server, "gamemode spectator " + who);
                cmd(server, "time set " + dayTime);
                cmd(server, "weather clear 100000");
                for (String c : setupCommands) cmd(server, c);
                if (!mc.gui.hud.isHidden()) mc.gui.hud.toggle();
                mc.options.bobView().set(false);
                warming = twoPass;
                note("world ready, " + shots.size() + " shots" + (warming ? ", warm pass with shaders off" : ""));
                passStart = System.currentTimeMillis();
                phase = Phase.MOVE;
            }
            case MOVE -> {
                if (idx >= shots.size()) {
                    note(String.format("%s pass took %.1f s", warming ? "warm" : "photo", (System.currentTimeMillis() - passStart) / 1000.0));
                    if (!warming) { phase = Phase.DONE; return; }
                    warming = false; idx = 0; passStart = System.currentTimeMillis();
                    setShaders(true);
                    note(String.format("shaders on after %.1f s", (System.currentTimeMillis() - passStart) / 1000.0));
                }
                Shot s = shots.get(idx);
                mc.options.fov().set(s.fov != null ? s.fov : defaultFov);
                cmd(server, "time set " + dayTime);
                // Serene Seasons counts a backwards "time set" as a whole day passing, so a long shot list drifts
                // through the seasons; re-apply any season command after each reset.
                for (String c : setupCommands) if (c.startsWith("season ") || c.startsWith("ecliptic ")) cmd(server, c);
                if (s.y == null) {
                    // Park high above the column, wait for the chunk, then read the ground height.
                    tp(server, mc, s.x, 600, s.z, 0, 90);
                    phase = Phase.PROBE_GROUND;
                } else {
                    camY = s.y;
                    aimAndGo(server, mc, s, 0);
                    phase = Phase.SETTLE;
                }
                ticks = 0; stable = 0; lastVisible = -1; terrainFrame = -1; shotStart = System.currentTimeMillis(); dhIdleSince = 0; dhBusy = false; waitingForChunks = true; skipFullScreenPasses = !warming && settleFrames > 0;
            }
            case PROBE_GROUND -> {
                Shot s = shots.get(idx);
                ticks++;
                int cx = ((int) Math.floor(s.x)) >> 4, cz = ((int) Math.floor(s.z)) >> 4;
                boolean ready = mc.level.hasChunk(cx, cz) && mc.level.getChunk(cx, cz).getHighestSectionPosition() > mc.level.getMinY();
                if (!ready && ticks < timeoutTicks) return;
                if (s.pick > 0 && !s.picked) {
                    // The teleport takes a few ticks; until it lands, chunksLoaded still describes the previous place.
                    boolean there = Math.abs(mc.player.getX() - s.x) < 1.5 && Math.abs(mc.player.getZ() - s.z) < 1.5;
                    if ((!there || !chunksLoaded(mc)) && ticks < timeoutTicks) return;
                    Shot other = null;
                    for (Shot o : shots) if (o.name.equals(s.avoid)) other = o;
                    long t = System.currentTimeMillis();
                    double score = Viewpoint.pick(mc.level, s, other);
                    note(String.format("picked %s: %.1f %.1f yaw %.0f score %.2f in %.1f s", s.name, s.x, s.z, s.yaw, score, (System.currentTimeMillis() - t) / 1000.0));
                }
                int gx = (int) Math.floor(s.x), gz = (int) Math.floor(s.z);
                int ground = mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, gx, gz);
                // MOTION_BLOCKING stops on leaves, which put eye shots on top of the canopy; walk down
                // through leaves, logs and the air between them to the forest floor.
                while (ground > mc.level.getMinY() + 1) {
                    net.minecraft.world.level.block.state.BlockState b = mc.level.getBlockState(new net.minecraft.core.BlockPos(gx, ground - 1, gz));
                    if (b.isAir() || b.is(net.minecraft.tags.BlockTags.LEAVES) || b.is(net.minecraft.tags.BlockTags.LOGS)) ground--; else break;
                }
                camY = ground + s.dy;
                aimAndGo(server, mc, s, ground);
                ticks = 0; stable = 0; lastVisible = -1;
                phase = Phase.SETTLE;
            }
            case SETTLE -> {
                ticks++;
                Shot cur = shots.get(idx);
                boolean arrived = Math.abs(mc.player.getX() - cur.x) < 1.5 && Math.abs(mc.player.getZ() - cur.z) < 1.5
                        && Math.abs(mc.player.getY() - camY) < 1.5;
                if (!arrived) { stable = 0; if (ticks < timeoutTicks) return; }
                int visible = visibleSections(mc);
                // Every chunk within loadRadius of the camera must exist on the client (generated
                // and sent by the integrated server), and every visible section must be compiled.
                waitingForChunks = !arrived || !chunksLoaded(mc);
                boolean done = !waitingForChunks && mc.levelRenderer.hasRenderedAllSections() && sodiumDone();
                if (done && visible == lastVisible && visible > 0) stable++; else stable = 0;
                lastVisible = visible;
                // The warm pass only has to make the terrain exist; meshing is done again for the photo.
                boolean terrain = warming ? !waitingForChunks && ticks >= 10 && (!plain || stable >= settleTicks && ticks >= 80) && dhReady() : ticks >= minTicks && stable >= settleTicks;
                // Once terrain is ready the passes stay on for the rest of the shot, or a flickering visible count would restart them.
                if (terrainFrame < 0 && !terrain) { /* still waiting */ }
                else if (terrainFrame < 0) { skipFullScreenPasses = false; lastProbe = -1; if (!warming && settleFrames > 0) resetShaderHistory(); terrainFrame = frames; terrainAt = System.currentTimeMillis(); }
                int settled = terrainFrame < 0 ? -1 : frames - terrainFrame;
                if (!warming && settled != lastProbe && probeFrames.contains(settled)) {
                    lastProbe = settled;
                    Screenshot.grab(outDir, cur.name + "_f" + settled + ".png", mc.gameRenderer.mainRenderTarget(), 1, c -> {});
                }
                if ((terrainFrame >= 0 && (warming || frames - terrainFrame >= settleFrames)) || ticks >= timeoutTicks) {
                    if (warming) {
                        if (plain) Screenshot.grab(outDir, cur.name + "_plain.png", mc.gameRenderer.mainRenderTarget(), 1, c -> {});
                        note(String.format("warmed %s in %.1f s", cur.name, (System.currentTimeMillis() - shotStart) / 1000.0)); idx++; phase = Phase.MOVE; return; }
                    phase = Phase.CAPTURE;
                    if (ticks >= timeoutTicks) note("timeout on " + shots.get(idx).name + " (visible " + visible + ")");
                }
            }
            case CAPTURE -> {
                Shot s = shots.get(idx);
                Screenshot.grab(outDir, s.name + ".png", mc.gameRenderer.mainRenderTarget(), 1, c -> {});
                long now = System.currentTimeMillis();
                note(String.format("shot %s at %.1f %.1f %.1f: %d sections, %.1f s (terrain %.1f s, %d settle frames %.1f s)",
                        s.name, s.x, camY, s.z, lastVisible, (now - shotStart) / 1000.0,
                        ((terrainFrame < 0 ? now : terrainAt) - shotStart) / 1000.0, terrainFrame < 0 ? 0 : frames - terrainFrame,
                        terrainFrame < 0 ? 0.0 : (now - terrainAt) / 1000.0));
                phase = Phase.CAPTURED; ticks = 0;
            }
            case CAPTURED -> {
                if (++ticks >= 5) { idx++; phase = Phase.MOVE; }
            }
            case DONE -> {
                try { Files.writeString(new File(outDir, "DONE").toPath(), log.toString()); } catch (Exception ignored) {}
                phase = null;
                mc.stop();
            }
            case null -> {}
        }
    }

    /** Distant Horizons' world generation queue, set by a mixin when a level loads; null without DH. */
    public static final java.util.Set<Object> dhQueues = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /**
     * Sodium only sees colours passed to BlockColors.register, but the atlas mod answers through getTintSources, so its
     * regional leaf and grass colours are skipped. Registers them. Harmless once the atlas mod does this itself.
     */
    private static void registerTintsForSodium(Minecraft mc) {
        var colors = mc.getBlockColors();
        for (var block : net.minecraft.core.registries.BuiltInRegistries.BLOCK) {
            var sources = colors.getTintSources(block.defaultBlockState());
            if (!sources.isEmpty() && sources.get(0).getClass().getName().startsWith("dev.elysium.atlas.")) colors.register(sources, block);
        }
    }

    private boolean dhWaiting = false;

    private boolean dhReady() {
        boolean ready = dhCheck();
        dhWaiting = !ready;
        return ready;
    }

    private boolean dhCheck() {
        if (dhWaitMs == 0 || !shots.get(idx).dh) return true;
        long now = System.currentTimeMillis();
        if (now - shotStart > dhWaitMs) { note(String.format("DH wait cap reached, %d tasks left", dhTasks())); return true; }
        int left = dhTasks();
        if (now - dhLogged > 5000) {
            dhLogged = now;
            System.out.println("[elysium_camera] Distant Horizons tasks left: " + left);
        }
        if (left > 0) dhBusy = true;
        if (left != 0) { dhIdleSince = 0; return false; }
        if (dhIdleSince == 0) dhIdleSince = now;
        // Right after a teleport the queue is empty because nothing has been asked for yet; give it time to fill.
        return now - dhIdleSince > (dhBusy ? 4000 : 60000);
    }

    private static int dhTasks() {
        if (dhQueues.isEmpty()) return -1;
        try {
            int n = 0;
            for (Object q : dhQueues) n += (int) q.getClass().getMethod("getWaitingTaskCount").invoke(q) + (int) q.getClass().getMethod("getInProgressTaskCount").invoke(q);
            return n;
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("elysium_camera: Distant Horizons queue API changed", e);
        }
    }

    /** Clears every Iris colour buffer on the next frame, so temporal effects don't carry the previous shot into this one. */
    private static void resetShaderHistory() {
        try {
            Object manager = Class.forName("net.irisshaders.iris.Iris").getMethod("getPipelineManager").invoke(null);
            Object pipeline = manager.getClass().getMethod("getPipelineNullable").invoke(manager);
            if (pipeline == null || !pipeline.getClass().getSimpleName().equals("IrisRenderingPipeline")) return;
            java.lang.reflect.Field f = pipeline.getClass().getDeclaredField("renderTargets");
            f.setAccessible(true);
            Object targets = f.get(pipeline);
            java.lang.reflect.Field c = targets.getClass().getDeclaredField("fullClearRequired");
            c.setAccessible(true);
            c.setBoolean(targets, true);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("elysium_camera: cannot reset Iris buffers", e);
        }
    }

    private static void setShaders(boolean on) {
        if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("iris")) return;
        try {
            Object api = Class.forName("net.irisshaders.iris.api.v0.IrisApi").getMethod("getInstance").invoke(null);
            Object cfg = Class.forName("net.irisshaders.iris.api.v0.IrisApi").getMethod("getConfig").invoke(api);
            Class.forName("net.irisshaders.iris.api.v0.IrisApiConfig").getMethod("setShadersEnabledAndApply", boolean.class).invoke(cfg, on);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("elysium_camera: cannot switch Iris shaders", e);
        }
    }

    private static java.lang.reflect.Method sodiumInstance, sodiumCount;

    /** Sodium replaces the vanilla section list, so ask its renderer when it is installed. */
    private static int visibleSections(Minecraft mc) {
        if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("sodium")) return mc.levelRenderer.visibleSections().size();
        try {
            if (sodiumInstance == null) {
                Class<?> c = Class.forName("net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer");
                sodiumInstance = c.getMethod("instanceNullable");
                sodiumCount = c.getMethod("getVisibleChunkCount");
            }
            Object r = sodiumInstance.invoke(null);
            return r == null ? 0 : (int) sodiumCount.invoke(r);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("elysium_camera: Sodium renderer API changed", e);
        }
    }

    /** Sodium meshes on its own threads; without this a picture can be taken before the terrain is drawn. */
    private static boolean sodiumDone() {
        if (!net.fabricmc.loader.api.FabricLoader.getInstance().isModLoaded("sodium")) return true;
        try {
            Class<?> c = Class.forName("net.caffeinemc.mods.sodium.client.render.SodiumWorldRenderer");
            Object r = c.getMethod("instanceNullable").invoke(null);
            return r != null && (boolean) c.getMethod("isTerrainRenderComplete").invoke(r);
        } catch (ReflectiveOperationException e) {
            throw new RuntimeException("elysium_camera: Sodium renderer API changed", e);
        }
    }

    private boolean chunksLoaded(Minecraft mc) {
        int cx = ((int) Math.floor(mc.player.getX())) >> 4, cz = ((int) Math.floor(mc.player.getZ())) >> 4;
        for (int dx = -loadRadius; dx <= loadRadius; dx++)
            for (int dz = -loadRadius; dz <= loadRadius; dz++)
                if (dx * dx + dz * dz <= loadRadius * loadRadius && mc.level.getChunkSource().getChunk(cx + dx, cz + dz, net.minecraft.world.level.chunk.status.ChunkStatus.FULL, false) == null) return false;
        return true;
    }

    private void aimAndGo(IntegratedServer server, Minecraft mc, Shot s, int ground) {
        float yaw = s.yaw != null ? s.yaw : 0, pitch = s.pitch != null ? s.pitch : 0;
        if (s.look != null) {
            double ly = s.lookDy != null ? ground + s.lookDy : s.look[1];
            double dx = s.look[0] - s.x, dy = ly - (camY + 1.62), dz = s.look[2] - s.z;
            yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
            pitch = (float) -Math.toDegrees(Math.atan2(dy, Math.sqrt(dx * dx + dz * dz)));
        }
        tp(server, mc, s.x, camY, s.z, yaw, pitch);
    }

    private void tp(IntegratedServer server, Minecraft mc, double x, double y, double z, float yaw, float pitch) {
        cmd(server, String.format(java.util.Locale.ROOT, "tp %s %.2f %.2f %.2f %.2f %.2f",
                mc.player.getGameProfile().name(), x, y, z, yaw, pitch));
    }
}
