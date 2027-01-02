package dev.elysium.earthtest;

import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.server.IntegratedServer;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * -Dearthtest.nethercam=name,x,z[,yaw];...: in a world look.py opens, stands in the open near each place in the Nether, turned to
 * the longest view (or the yaw given), and takes a picture into screenshots/. -Dearthtest.nethercam.ticks (200) is how long it
 * waits for each. With -Dearthtest.nethercam.mob=glow_squid it then goes up to the nearest of those and looks down at it.
 */
public final class NetherCamera {
    private static final int WAIT = Integer.getInteger("earthtest.nethercam.ticks", 160), NEAR = 28;
    private final String[] places = System.getProperty("earthtest.nethercam").split(";");
    private int at = -1, ticks;
    private CompletableFuture<double[]> spot;
    private final String mob = System.getProperty("earthtest.nethercam.mob");
    private boolean done, near;

    void start() { ClientTickEvents.END_CLIENT_TICK.register(this::tick); }

    private void tick(Minecraft game) {
        IntegratedServer server = game.getSingleplayerServer();
        if (done || game.level == null || game.player == null || server == null) return;
        if (at < 0) {
            if (++ticks < 40) return;
            command(server, "gamemode spectator @a");
            command(server, "gamerule minecraft:spawn_mobs true");
            next(server);
            return;
        }
        if (!spot.isDone() || game.level.dimension() != Level.NETHER) return;
        ticks++;
        if (near && ticks == WAIT - 12) face(server);
        if (ticks < WAIT) return;
        if (mob != null && !near) { near = true; ticks = 0; approach(server); return; }
        String name = places[at].split(",")[0];
        double[] p = spot.join();
        SurvivalTest.log(String.format("%s from %.0f %.0f %.0f, yaw %.0f, view %.0f blocks", name, p[0], p[1], p[2], p[3], p[4]));
        Screenshot.grab(game.gameDirectory, name + ".png", game.gameRenderer.mainRenderTarget(), 1, saved -> {});
        if (at + 1 < places.length) next(server);
        else { done = true; SurvivalTest.log("RESULT PASS"); game.execute(game::stop); }
    }

    private void next(IntegratedServer server) {
        String[] p = places[++at].split(",");
        ticks = 0;
        near = false;
        spot = server.submit(() -> {
            ServerLevel level = server.getLevel(Level.NETHER);
            // name,x,z,yaw,pitch,y is that very spot; with fewer numbers it looks for a good one nearby
            double[] s = p.length > 5 ? new double[]{Double.parseDouble(p[1]), Double.parseDouble(p[5]), Double.parseDouble(p[2]), Double.parseDouble(p[3]), 0, Double.parseDouble(p[4])}
                    : find(level, Integer.parseInt(p[1]), Integer.parseInt(p[2]), p.length > 3 ? Double.valueOf(p[3]) : null);
            command(server, String.format("execute in minecraft:the_nether run tp @a %.1f %.1f %.1f %.1f %.1f", s[0], s[1], s[2], s[3], s[5]));
            return s;
        });
    }

    /** Four blocks above the creature and five to its south. */
    private void approach(IntegratedServer server) {
        command(server, "execute in minecraft:the_nether positioned as @p as @e[type=" + mob + ",sort=nearest,limit=1] at @s run tp @a ~ ~4 ~5 facing entity @s");
    }

    /** Turns to it again, since it swims. */
    private void face(IntegratedServer server) {
        command(server, "execute as @p at @s run tp @s ~ ~ ~ facing entity @e[type=" + mob + ",sort=nearest,limit=1]");
    }

    /** x, y, z, yaw, mean length of the view, pitch. */
    private static double[] find(ServerLevel level, int x0, int z0, Double facing) {
        double[] best = {x0, 70, z0, 0, -1, 0};
        for (int dz = -NEAR; dz <= NEAR; dz += 7) for (int dx = -NEAR; dx <= NEAR; dx += 7) for (int y = 40; y <= 78; y += 6) {
            int x = x0 + dx, z = z0 + dz;
            if (!clear(level, x, y, z)) continue;
            double[] reach = new double[24];
            for (int k = 0; k < 24; k++) reach[k] = (ray(level, x, y, z, k * 15, 0) + ray(level, x, y, z, k * 15, 12) + ray(level, x, y, z, k * 15, -14)) / 3;
            for (int k = 0; k < 24; k++) {
                if (facing != null && Math.abs(Math.IEEEremainder(k * 15 - facing, 360)) > 8) continue;
                double view = 0;
                for (int o = -2; o <= 2; o++) view += Math.min(110, reach[Math.floorMod(k + o, 24)]) / 5;
                view -= Math.max(0, y - 58) * 0.5;
                if (view > best[4]) best = new double[]{x + 0.5, y, z + 0.5, Math.IEEEremainder(k * 15, 360), view, 2};
            }
        }
        return best;
    }

    private static boolean clear(ServerLevel level, int x, int y, int z) {
        for (BlockPos p : BlockPos.betweenClosed(x - 2, y - 2, z - 2, x + 2, y + 2, z + 2)) if (!level.getBlockState(p).isAir()) return false;
        return true;
    }

    private static double ray(ServerLevel level, double x, double y, double z, double yaw, double pitch) {
        double a = Math.toRadians(yaw), b = Math.toRadians(pitch), vx = -Math.sin(a) * Math.cos(b), vy = -Math.sin(b), vz = Math.cos(a) * Math.cos(b);
        for (int d = 2; d < 110; d += 2)
            if (!level.getBlockState(BlockPos.containing(x + 0.5 + vx * d, y + 0.5 + vy * d, z + 0.5 + vz * d)).isAir()) return d;
        return 110;
    }

    private static void command(IntegratedServer server, String command) {
        server.execute(() -> server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), command));
    }
}
