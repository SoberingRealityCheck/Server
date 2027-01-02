import dev.elysium.netherlife.*;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.Vec3;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Plays a list of directions (see film.py) on a rough field in a new flat world, and photographs it. */
public class Film implements ClientModInitializer {
    private List<String> lines;
    private int at, frames, every = 1, taken;
    private long until;
    private boolean asked;
    private String reel;
    private Entity watched;
    private Vec3 ride;
    private final Map<String, Mob> cast = new HashMap<>();

    @Override
    public void onInitializeClient() {
        try { lines = Files.readAllLines(Path.of(System.getProperty("film.script"))); } catch (Exception e) { throw new IllegalStateException(e); }
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private static void log(String s) { System.out.println("[film] " + s); }

    private void tick(Minecraft mc) {
        if (!asked && mc.gui.screen() instanceof TitleScreen title) {
            asked = true;
            var settings = new LevelSettings("film", GameType.CREATIVE, new LevelSettings.DifficultySettings(Difficulty.NORMAL, false, false), true, WorldDataConfiguration.DEFAULT);
            mc.createWorldOpenFlows().createFreshLevel("film", settings, new WorldOptions(7, false, false), l -> l.lookupOrThrow(net.minecraft.core.registries.Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), title);
            return;
        }
        IntegratedServer server = mc.getSingleplayerServer();
        if (mc.level == null || mc.player == null || server == null) return;
        if (watched != null) aim(mc);
        long now = mc.level.getGameTime();
        if (frames > 0 && now % every == 0) {
            Screenshot.grab(mc.gameDirectory, String.format("%s_%04d.png", reel, taken++), mc.gameRenderer.mainRenderTarget(), 1, m -> {});
            if (--frames > 0) return;
        }
        if (frames > 0 || now < until) return;
        while (at < lines.size()) {
            String line = lines.get(at++).strip();
            if (line.isEmpty() || line.startsWith("#")) continue;
            String[] w = line.split("\\s+", 2);
            step(mc, server, w[0], w.length > 1 ? w[1] : "", now);
            if (now < until || frames > 0) return;
        }
        log("RESULT PASS");
        mc.stop();
        lines = List.of("wait 100000");
        at = 0;
    }

    private void step(Minecraft mc, IntegratedServer server, String verb, String rest, long now) {
        String[] a = rest.split("\\s+");
        switch (verb) {
            case "wait" -> until = now + Integer.parseInt(rest);
            case "do" -> server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), rest));
            case "put" -> server.execute(() -> put(server.getPlayerList().getPlayers().getFirst().level(), a));                       // put NAME TYPE X Y Z [YAW] [noai|tough|set]
            case "act" -> server.execute(() -> {                                                 // act NAME HEALTH
                cast.get(a[0]).setHealth(Float.parseFloat(a[1]));
            });
            case "walk" -> server.execute(() -> cast.get(a[0]).getNavigation().moveTo(Double.parseDouble(a[1]), Double.parseDouble(a[2]), Double.parseDouble(a[3]), 1));     // walk NAME X Y Z
            case "kill" -> server.execute(() -> cast.get(a[0]).kill(server.overworld()));
            case "watch" -> {                                                                    // watch TYPE DX DY DZ: stand there beside the nearest | watch none
                watched = null;
                double best = 1e9;
                for (Entity e : mc.level.entitiesForRendering())
                    if (BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString().endsWith(a[0]) && e.distanceTo(mc.player) < best) { best = e.distanceTo(mc.player); watched = e; }
                ride = a.length > 3 ? new Vec3(Double.parseDouble(a[1]), Double.parseDouble(a[2]), Double.parseDouble(a[3])) : null;
                if (watched != null) mc.player.getAbilities().flying = true;
                if (watched == null && !a[0].equals("none")) log("NOT THERE " + rest);
            }
            case "cam" -> {                                                                      // cam X Y Z AT_X AT_Y AT_Z
                double[] d = Arrays.stream(a).mapToDouble(Double::parseDouble).toArray();
                watched = null;
                Vec3 to = new Vec3(d[3] - d[0], d[4] - d[1], d[5] - d[2]);
                server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), String.format(Locale.ROOT, "execute as @a at @s run tp @s %.2f %.2f %.2f %.2f %.2f", d[0], d[1] - 1.62, d[2],
                        Math.toDegrees(Math.atan2(to.z, to.x)) - 90, -Math.toDegrees(Math.atan2(to.y, to.horizontalDistance())))));
            }
            case "shot" -> Screenshot.grab(mc.gameDirectory, rest + ".png", mc.gameRenderer.mainRenderTarget(), 1, m -> {});
            case "reel" -> { reel = a[0]; frames = Integer.parseInt(a[1]); every = Integer.parseInt(a[2]); taken = 0; }     // reel NAME COUNT EVERY: one picture each EVERY ticks
            case "fly" -> { mc.player.getAbilities().flying = true; mc.player.onUpdateAbilities(); }
            case "census" -> server.execute(() -> {                                              // census: who is about, and where
                Map<String, List<String>> all = new TreeMap<>();
                for (Entity e : mc.getSingleplayerServer().getPlayerList().getPlayers().getFirst().level().getAllEntities()) {
                    var id = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType());
                    if (id.getNamespace().equals("elysium_netherlife")) all.computeIfAbsent(id.getPath(), k -> new ArrayList<>()).add(e.blockPosition().toShortString().replace(", ", "/"));
                    else if (e instanceof Mob) all.computeIfAbsent("others", k -> new ArrayList<>()).add(id.getPath());
                }
                all.forEach((k, v) -> log("census " + rest + " " + k + " " + v.size() + ": " + String.join(" ", v)));
            });
            case "span" -> server.execute(() -> span(server));                                     // span: picks the root near here with the longest way over lava, and looks along it
            case "pour" -> server.execute(() -> log("POUR " + Reach.drink(ground, root, way, Integer.parseInt(rest), null)));                // pour LENGTH: that root drinks
            case "stamp" -> server.execute(() -> {                                                // stamp [X Y Z]: that root, or the one span picked
                if (a.length == 3) { ground = server.getPlayerList().getPlayers().getFirst().level(); root = new BlockPos(Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2])); }
                Pulse.start(ground, root, Pulse.Kind.STAMP, null);
            });
            case "give" -> server.execute(() -> {                                                 // give NAME ITEM: the player offers it that
                var p = server.getPlayerList().getPlayers().getFirst();
                p.setItemInHand(InteractionHand.MAIN_HAND, new net.minecraft.world.item.ItemStack(BuiltInRegistries.ITEM.getValue(net.minecraft.resources.Identifier.parse(a[1])), 8));
                log("GIVE " + cast.get(a[0]).interact(p, InteractionHand.MAIN_HAND, cast.get(a[0]).position()));
            });
            case "fov" -> mc.options.fov().set(Integer.parseInt(rest));
            case "hud" -> { if (mc.gui.hud.isHidden() != rest.equals("off")) mc.gui.hud.toggle(); }
            case "tell" -> server.execute(() -> cast.forEach((n, m) -> log(n + " at " + m.position() + " health " + m.getHealth() + (m instanceof DropBear b ? " doing " + b.doing() : ""))));
            default -> throw new IllegalArgumentException(verb);
        }
    }

    private static final int[][] WAYS = {{0, 1}, {-1, 1}, {-1, 0}, {-1, -1}, {0, -1}, {1, -1}, {1, 0}, {1, 1}};
    private ServerLevel ground;
    private BlockPos root = BlockPos.ZERO;
    private int way;

    private void span(IntegratedServer server) {
        var p = server.getPlayerList().getPlayers().getFirst();
        ground = p.level();
        int best = 0;
        for (BlockPos b : BlockPos.betweenClosed(p.blockPosition().offset(-40, -12, -40), p.blockPosition().offset(40, 6, 40))) {
            if (!Pulse.carries(ground.getBlockState(b)) || !ground.getBlockState(b.above()).isAir()) continue;
            for (int w = 0; w < 8; w++) {
                int n = 0;
                for (int i = 1; i <= 24; i++) {
                    BlockPos q = b.offset(WAYS[w][0] * i, 0, WAYS[w][1] * i);
                    if (!ground.getBlockState(q).isAir() || !ground.getBlockState(q.above(2)).isAir()) break;
                    boolean lava = false;
                    for (int d = 1; d < 8 && !lava; d++) lava = ground.getFluidState(q.below(d)).is(net.minecraft.tags.FluidTags.LAVA);
                    if (!lava) break;
                    n++;
                }
                if (n > best) { best = n; root = b.immutable(); way = w; }
            }
        }
        double l = Math.hypot(WAYS[way][0], WAYS[way][1]), x = WAYS[way][0] / l, z = WAYS[way][1] / l;
        log("SPAN " + best + " from " + root + " way " + way);
        step(Minecraft.getInstance(), server, "cam", String.format(Locale.ROOT, "%f %f %f %f %f %f", root.getX() + 0.5 - x * 5 - z * 5, root.getY() + 6.5, root.getZ() + 0.5 - z * 5 + x * 5, root.getX() + 0.5 + x * 9, (double) root.getY(), root.getZ() + 0.5 + z * 9), 0);
    }

    private void put(ServerLevel level, String[] a) {
        var type = (EntityType<?>) BuiltInRegistries.ENTITY_TYPE.getValue(net.minecraft.resources.Identifier.parse(a[1]));
        Mob m = (Mob) type.create(level, EntitySpawnReason.COMMAND);
        double x = Double.parseDouble(a[2]), y = Double.parseDouble(a[3]), z = Double.parseDouble(a[4]);
        float yaw = a.length > 5 ? Float.parseFloat(a[5]) : 0;
        m.snapTo(x, y, z, yaw, 0);
        m.setYBodyRot(yaw); m.setYHeadRot(yaw);
        m.setPersistenceRequired();
        for (String w : a) {
            if (w.equals("noai")) m.setNoAi(true);
            if (w.equals("set")) m.finalizeSpawn(level, level.getCurrentDifficultyAt(m.blockPosition()), EntitySpawnReason.COMMAND, null);
            if (w.equals("tough")) { m.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000); m.setHealth(1000); }
        }
        level.addFreshEntity(m);
        cast.put(a[0], m);
    }

    private void aim(Minecraft mc) {
        if (ride != null) mc.player.setPos(watched.position().add(ride));
        Vec3 to = watched.position().add(0, watched.getBbHeight() * 0.55, 0).subtract(mc.player.getEyePosition());
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(to.z, to.x)) - 90);
        mc.player.setXRot((float) -Math.toDegrees(Math.atan2(to.y, to.horizontalDistance())));
    }
}
