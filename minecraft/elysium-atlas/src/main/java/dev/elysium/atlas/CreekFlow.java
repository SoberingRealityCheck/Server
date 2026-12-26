package dev.elysium.atlas;

import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.concurrent.ConcurrentHashMap;

/** Which way creek water runs, column by column, for {@code CreekFlowMixin} and {@code CreekBoatMixin}. */
public final class CreekFlow {
    private static final byte[] DRY = new byte[0];
    private static final Vec3[] HEADING = new Vec3[65];     // [0] stays null: a dry column in a creek chunk
    static {
        for (int i = 1; i <= 64; i++) HEADING[i] = new Vec3(Math.cos((i - 1) * Math.PI / 32), 0, Math.sin((i - 1) * Math.PI / 32));
    }
    private final ConcurrentHashMap<Long, byte[]> headings = new ConcurrentHashMap<>();
    private final Creeks creeks;

    CreekFlow(Creeks creeks) { this.creeks = creeks; }

    /** On a client of a remote server, which has no bake: headings by chunk, as the server sent them. */
    private static final ConcurrentHashMap<Long, byte[]> SENT = new ConcurrentHashMap<>();

    /** The downstream unit vector at a column, or null where water stands still or there is none. Called from many threads. */
    public interface Source { Vec3 flow(int x, int z); }

    private record Earth(ResourceKey<Level> dimension, Source source) {}
    private static volatile Earth earth;

    /** The 1:1 world's generator works its current out itself (experiments/earth). Holds until the server stops. */
    public static void earth(ResourceKey<Level> dimension, Source source) { earth = new Earth(dimension, source); }
    static void forgetEarth() { earth = null; }

    /** Sends one chunk column's current to a player on another computer, ahead of its blocks. Nothing where all is still. */
    public static void send(ServerPlayer player, int chunkX, int chunkZ, Source source) {
        if (player.level().getServer().isSingleplayerOwner(player.nameAndId())) return;
        if (!ServerPlayNetworking.canSend(player, CreekFlowPayload.TYPE)) return;
        byte[] headings = null;
        for (int i = 0; i < 256; i++) {
            Vec3 flow = source.flow((chunkX << 4) + (i & 15), (chunkZ << 4) + (i >> 4));
            if (flow == null) continue;
            if (headings == null) headings = new byte[256];
            headings[i] = heading(flow.x, flow.z);
        }
        if (headings != null) ServerPlayNetworking.send(player, new CreekFlowPayload(chunkX, chunkZ, headings));
    }

    private static byte heading(double dx, double dz) {
        return (byte) (1 + Math.floorMod(Math.round(Math.atan2(dz, dx) * 32 / Math.PI), 64L));
    }

    /** The current at a column as whoever is asking knows it (server bake, or what the server sent), else null. */
    public static Vec3 at(BlockGetter level, int x, int z) {
        Earth here = earth;
        if (here != null) return level instanceof Level l && l.dimension() != here.dimension ? null : here.source.flow(x, z);
        if (level instanceof Level l && l.dimension() != Level.OVERWORLD) return null;
        if (Atlas.active()) {
            CreekFlow bake = Atlas.get().creekFlow;
            return bake == null ? null : bake.flow(x, z);
        }
        if (SENT.isEmpty()) return null;
        byte[] c = SENT.get(ChunkPos.pack(x >> 4, z >> 4));
        return c == null ? null : HEADING[c[(z & 15) << 4 | (x & 15)]];
    }

    public static void receive(int chunkX, int chunkZ, byte[] headings) {
        if (headings.length == 256) SENT.put(ChunkPos.pack(chunkX, chunkZ), headings);
    }

    public static void forgetReceived() { SENT.clear(); }

    /**
     * Downstream unit vector at a column a creek covers, else null. Segments run upstream to downstream, so the
     * direction is simply end minus start. Worked out once per chunk: this is asked for every water surface meshed
     * and every entity in water.
     */
    public Vec3 flow(int x, int z) {
        byte[] c = chunk(x >> 4, z >> 4);
        return c.length == 0 ? null : HEADING[c[(z & 15) << 4 | (x & 15)]];
    }

    /** One byte per column (0 dry, else a heading), or an empty array for a chunk without creeks. */
    public byte[] chunk(int chunkX, int chunkZ) {
        long k = ChunkPos.pack(chunkX, chunkZ);
        byte[] c = headings.get(k);
        if (c == null) {
            if (headings.size() > 8192) headings.clear();
            headings.put(k, c = chunkHeadings(chunkX << 4, chunkZ << 4));
        }
        return c;
    }

    private byte[] chunkHeadings(int x0, int z0) {
        float[] seg = creeks.tile(Math.floorDiv(x0, Creeks.TILE), Math.floorDiv(z0, Creeks.TILE));
        byte[] out = null;
        double[] best = null;
        for (int o = 0; o < seg.length; o += Creeks.SEG) {
            float ax = seg[o], az = seg[o + 1], bx = seg[o + 2], bz = seg[o + 3];
            float reach = Math.max(seg[o + 4], seg[o + 5]);
            if (Math.max(ax, bx) + reach < x0 || Math.min(ax, bx) - reach > x0 + 16
                    || Math.max(az, bz) + reach < z0 || Math.min(az, bz) - reach > z0 + 16) continue;
            double dx = bx - ax, dz = bz - az, len2 = dx * dx + dz * dz;
            if (len2 == 0) continue;
            byte heading = heading(dx, dz);
            for (int i = 0; i < 256; i++) {
                double x = x0 + (i & 15) + 0.5, z = z0 + (i >> 4) + 0.5;
                double t = Math.max(0, Math.min(1, ((x - ax) * dx + (z - az) * dz) / len2));
                double d = Math.hypot(x - ax - t * dx, z - az - t * dz);
                if (d > seg[o + 4] + t * (seg[o + 5] - seg[o + 4])) continue;
                if (out == null) {
                    out = new byte[256];
                    best = new double[256];
                    java.util.Arrays.fill(best, Double.MAX_VALUE);
                }
                if (d < best[i]) { best[i] = d; out[i] = heading; }
            }
        }
        return out == null ? DRY : out;
    }
}
