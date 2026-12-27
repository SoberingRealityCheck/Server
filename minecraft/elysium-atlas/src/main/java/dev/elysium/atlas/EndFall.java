package dev.elysium.atlas;

import dev.elysium.atlas.travel.Passage;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;

/**
 * Falling out of the End drops you on the Earth below instead of killing you. The End is in orbit, so where
 * you land depends on the time: the point directly underneath, read from the End's own clock.
 *
 * The orbit numbers must match Illuminate's end_earth.glsl, which draws the same point straight down.
 */
public final class EndFall implements ModInitializer {
    /** Ticks per orbit: 25 minutes. */
    static final long ORBIT = 30_000;
    /** The track slides one full turn west in this many ticks (13 orbits), so it covers every longitude. */
    static final long DRIFT = 13 * ORBIT;
    /** Orbit tilt: the drop point swings between 50 degrees north and south. */
    static final double TILT = Math.toRadians(50);
    /** Longitude under the End at clock time 0. */
    static final double LON0 = -80;

    private static final double CATCH_Y = -32;
    private static final int DROP_HEIGHT = 200;

    /** {longitude, latitude} in degrees of the point under the End at this time. */
    static double[] below(long clock) {
        double u = 2 * Math.PI * Math.floorMod(clock, ORBIT) / ORBIT;
        double lat = Math.toDegrees(Math.asin(Math.sin(TILT) * Math.sin(u)));
        double lon = LON0 + Math.toDegrees(Math.atan2(Math.cos(TILT) * Math.sin(u), Math.cos(u)))
                - 360.0 * Math.floorMod(clock, DRIFT) / DRIFT;
        return new double[]{((lon + 180) % 360 + 360) % 360 - 180, lat};
    }

    /** Its own entrypoint in fabric.mod.json, so it can also be packed as a tiny add-on jar for testing. */
    @Override
    public void onInitialize() {
        ServerTickEvents.END_SERVER_TICK.register(EndFall::tick);
    }

    /** An overworld other than the atlas. */
    public interface Earth {
        /** Not known yet: ask again next tick. */
        int[] LATER = {};
        /** {x, y, z} of the ground or water at a longitude and latitude, null where nothing is mapped, or {@link #LATER}. */
        int[] ground(double lon, double lat);
        /** The same at a block column. */
        int[] ground(int x, int z);
    }
    private static volatile Earth earth;
    public static void use(Earth world) { earth = world; }

    private static void tick(MinecraftServer server) {
        if (!Atlas.active() && earth == null) return;   // no atlas world: leave the void as it is
        ServerLevel end = server.getLevel(Level.END);
        if (end == null) return;
        // copy: teleporting changes the level's player list
        for (ServerPlayer player : java.util.List.copyOf(end.players())) {
            if (player.getY() < CATCH_Y && !player.isSpectator() && player.isAlive()) drop(server, end, player);
        }
    }

    private static void drop(MinecraftServer server, ServerLevel end, ServerPlayer player) {
        if (Passage.holds(player)) return;
        double[] point = below(end.getDefaultClockTime());
        ServerLevel overworld = server.overworld();
        player.stopRiding();
        if (Passage.go(player, overworld, () -> look(overworld, player, point)) || Passage.holds(player)) return;
        // The land below is still loading: hang in the void until it is there.
        player.setDeltaMovement(Vec3.ZERO);
        player.teleportTo(player.getX(), CATCH_Y - 1, player.getZ());
        player.resetFallDistance();
    }

    private static Passage.Look look(ServerLevel overworld, ServerPlayer player, double[] point) {
        String where = String.format("%.1f°%s %.1f°%s", Math.abs(point[1]), point[1] < 0 ? "S" : "N",
                Math.abs(point[0]), point[0] < 0 ? "W" : "E");
        Earth world = earth;
        boolean mapped;
        int x, z, ground;
        if (world != null) {
            int[] at = world.ground(point[0], point[1]);
            mapped = at != null;
            if (!mapped) {
                var home = overworld.getRespawnData().pos();
                at = world.ground(home.getX(), home.getZ());
            }
            if (at == null || at.length == 0) return Passage.Look.LATER;
            x = at[0]; ground = at[1] + 1; z = at[2];
        } else {
            Atlas atlas = Atlas.get();
            double[] block = atlas.toBlock(point[0], point[1]);
            // A partial atlas (a test window) does not cover the whole globe: land at spawn instead.
            mapped = !Double.isNaN(atlas.height(block[0], block[1]));
            x = mapped ? (int) Math.floor(block[0]) : atlas.spawnX;
            z = mapped ? (int) Math.floor(block[1]) : atlas.spawnZ;
            ground = overworld.getChunk(x >> 4, z >> 4).getHeight(Heightmap.Types.MOTION_BLOCKING, x & 15, z & 15) + 1;
        }
        // Both the air they appear in and the ground they come down on.
        if (!(Passage.ready(overworld, new BlockPos(x, ground + DROP_HEIGHT, z)) & Passage.ready(overworld, new BlockPos(x, ground, z)))) return Passage.Look.LATER;
        return Passage.Look.open(new TeleportTransition(overworld, new Vec3(x + 0.5, ground + DROP_HEIGHT, z + 0.5), Vec3.ZERO,
                player.getYRot(), player.getXRot(), arrived -> {
            player.setCamera(player);
            player.setDeltaMovement(Vec3.ZERO);
            player.hurtMarked = true;
            player.resetFallDistance();
            // Slow falling drops about 10 blocks a second; 45 seconds covers the whole way down with room to spare.
            player.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 45 * 20, 0, false, false, true));
            player.sendSystemMessage(Component.literal(mapped ? "You fell to " + where
                    : "Nothing is mapped under " + where + " yet. You drift back to spawn."));
            Atlas.LOG.info("End fall: {} over {} -> {} {} {}{}", player.getName().getString(), where, x,
                    ground + DROP_HEIGHT, z, mapped ? "" : " (unmapped, spawn)");
        }));
    }
}
