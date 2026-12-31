import dev.elysium.robots.*;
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
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;
import net.minecraft.util.RandomSource;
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
            if (Boolean.getBoolean("arena.new")) return;       // the practice ground makes its own world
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
            case "hills" -> server.execute(() -> hills(server.overworld(), Integer.parseInt(a[0]), Double.parseDouble(a[1])));     // hills SEED HEIGHT
            case "put" -> server.execute(() -> put(server.overworld(), a));                       // put NAME TYPE X Z [YAW] [noai|tough]
            case "act" -> server.execute(() -> {                                                 // act NAME HEALTH
                cast.get(a[0]).setHealth(Float.parseFloat(a[1]));
            });
            case "missile" -> server.execute(() -> {                                             // missile SENTINEL PREY: sends one
                Missile m = new Missile(ElysiumRobots.MISSILE, server.overworld());
                m.setOwner(cast.get(a[0]));
                try {
                    var send = Missile.class.getDeclaredMethod("send", Vec3.class, Vec3.class, net.minecraft.world.entity.LivingEntity.class);
                    send.setAccessible(true);
                    send.invoke(m, cast.get(a[0]).position().add(0, 3.5, 0), new Vec3(0.2, 0.75, 0.2), cast.get(a[1]));
                } catch (ReflectiveOperationException e) { throw new RuntimeException(e); }
                server.overworld().addFreshEntity(m);
            });
            case "kill" -> server.execute(() -> cast.get(a[0]).kill(server.overworld()));
            case "watch" -> {                                                                    // watch TYPE DX DY DZ: stand there beside the nearest | watch none
                watched = null;
                double best = 1e9;
                for (Entity e : mc.level.entitiesForRendering())
                    if (BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString().endsWith(a[0]) && e.distanceTo(mc.player) < best) { best = e.distanceTo(mc.player); watched = e; }
                ride = a.length > 3 ? new Vec3(Double.parseDouble(a[1]), Double.parseDouble(a[2]), Double.parseDouble(a[3])) : null;
                if (watched == null && !a[0].equals("none")) log("NOT THERE " + rest);
            }
            case "cam" -> {                                                                      // cam X Y Z AT_X AT_Y AT_Z
                double[] d = Arrays.stream(a).mapToDouble(Double::parseDouble).toArray();
                watched = null;
                Vec3 to = new Vec3(d[3] - d[0], d[4] - d[1], d[5] - d[2]);
                server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), String.format(Locale.ROOT, "tp @a %.2f %.2f %.2f %.2f %.2f", d[0], d[1] - 1.62, d[2],
                        Math.toDegrees(Math.atan2(to.z, to.x)) - 90, -Math.toDegrees(Math.atan2(to.y, to.horizontalDistance())))));
            }
            case "shot" -> Screenshot.grab(mc.gameDirectory, rest + ".png", mc.gameRenderer.mainRenderTarget(), 1, m -> {});
            case "reel" -> { reel = a[0]; frames = Integer.parseInt(a[1]); every = Integer.parseInt(a[2]); taken = 0; }     // reel NAME COUNT EVERY: one picture each EVERY ticks
            case "press" -> {                                                                    // press X Y Z: the button there, as a player would
                BlockPos b = new BlockPos(Integer.parseInt(a[0]), Integer.parseInt(a[1]), Integer.parseInt(a[2]));
                mc.gameMode.useItemOn(mc.player, net.minecraft.world.InteractionHand.MAIN_HAND, new net.minecraft.world.phys.BlockHitResult(Vec3.atCenterOf(b), net.minecraft.core.Direction.UP, b, false));
            }
            case "where" -> log("at " + mc.player.position() + " health " + mc.player.getHealth() + " " + mc.gameMode.getPlayerMode() + ", carrying " + mc.player.getInventory().getNonEquipmentItems().stream().filter(i -> !i.isEmpty()).count());
            case "machines" -> server.execute(() -> { for (Entity e : server.overworld().getAllEntities()) if (e instanceof Machine k) log(rest + ": " + k.getType().toShortString() + " at " + k.position() + " health " + k.getHealth() + " act " + k.act()); });
            case "fov" -> mc.options.fov().set(Integer.parseInt(rest));
            case "hud" -> { if (mc.gui.hud.isHidden() != rest.equals("off")) mc.gui.hud.toggle(); }
            case "tell" -> server.execute(() -> cast.forEach((n, m) -> log(n + " at " + m.position() + " health " + m.getHealth() + (m instanceof Machine k ? " act " + k.act() : ""))));
            default -> throw new IllegalArgumentException(verb);
        }
    }

    private static void hills(ServerLevel level, int seed, double tall) {
        SimplexNoise n = new SimplexNoise(RandomSource.create(seed));
        for (int x = -56; x <= 56; x++) for (int z = -56; z <= 56; z++) {
            double edge = Math.min(1, (56 - Math.max(Math.abs(x), Math.abs(z))) / 12.0);
            double h = (n.getValue(x / 38.0, z / 38.0) + 0.45 * n.getValue(x / 13.0, z / 13.0) + 0.2 * n.getValue(x / 5.0, z / 5.0)) * tall;
            int top = -60 + (int) Math.round(Math.max(0, (h + tall * 0.8) * edge));
            boolean steep = Math.abs(n.getValue((x + 1) / 13.0, z / 13.0) - n.getValue(x / 13.0, z / 13.0)) > 0.09;
            for (int y = -60; y <= top; y++) level.setBlock(new BlockPos(x, y, z), (y < top - 2 || steep ? Blocks.STONE : y == top ? Blocks.GRASS_BLOCK : Blocks.DIRT).defaultBlockState(), Block.UPDATE_CLIENTS);
        }
    }

    private void put(ServerLevel level, String[] a) {
        var type = (EntityType<?>) BuiltInRegistries.ENTITY_TYPE.getValue(net.minecraft.resources.Identifier.parse(a[1]));
        Mob m = (Mob) type.create(level, EntitySpawnReason.COMMAND);
        double x = Double.parseDouble(a[2]), z = Double.parseDouble(a[3]);
        int y = level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(x), (int) Math.floor(z));
        float yaw = a.length > 4 ? Float.parseFloat(a[4]) : 0;
        m.snapTo(x, y, z, yaw, 0);
        m.setYBodyRot(yaw); m.setYHeadRot(yaw);
        m.setPersistenceRequired();
        for (String w : a) {
            if (w.equals("noai")) m.setNoAi(true);
            if (w.equals("tough")) { m.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1000); m.setHealth(1000); }
        }
        while (!level.noCollision(m)) m.snapTo(x, m.getY() + 1, z, yaw, 0);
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
