package dev.elysium.atlas.gate;

import dev.elysium.atlas.ElysiumAtlas;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Util;
import net.minecraft.world.level.Level;

/** Tells each player's game which gates nobody has woken yet lie about them, so that the sky over them can be stained from far away. */
public final class GateSky {
    /** Blocks from which the stain can be seen, and how far a player moves before they are told afresh. */
    public static final int SEEN = 80_000;
    private static final int AFRESH = 2_000, MOST = 8;
    /** Within this the stain rises from the tear itself. A hall can stand some 400 blocks from its gate's place, which shows only from close by. */
    private static final int EXACT = 12_000;

    /** @param look a number of the gate's own from 0 to 1, so that no two stains are alike */
    public record Stain(int x, int y, int z, float look) {}

    public record Payload(List<Stain> stains) implements CustomPacketPayload {
        public static final Type<Payload> TYPE = new Type<>(Identifier.fromNamespaceAndPath(ElysiumAtlas.MOD_ID, "gate_sky"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Payload> CODEC = StreamCodec.of((buf, p) -> {
            buf.writeVarInt(p.stains.size());
            for (Stain s : p.stains) { buf.writeInt(s.x); buf.writeInt(s.y); buf.writeInt(s.z); buf.writeFloat(s.look); }
        }, buf -> {
            int n = Math.min(MOST, buf.readVarInt());
            List<Stain> stains = new ArrayList<>(n);
            for (int i = 0; i < n; i++) stains.add(new Stain(buf.readInt(), buf.readInt(), buf.readInt(), buf.readFloat()));
            return new Payload(stains);
        });
        @Override public Type<Payload> type() { return TYPE; }
    }

    /** Where each player last was told. Server thread only. */
    private static final Map<ServerPlayer, int[]> told = new WeakHashMap<>();

    private static boolean failed;

    private GateSky() {}

    /** Whether gates stain the sky of a world: any but the Nether and the End. */
    public static boolean has(Level level) { return level.dimension() != Level.NETHER && level.dimension() != Level.END; }

    /** Tells everyone afresh on the next round. */
    static void refresh() { told.clear(); }

    static void tick(MinecraftServer server, Gates.World world) {
        if (server.getTickCount() % 40 != 0) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            if (!has(player.level()) || !ServerPlayNetworking.canSend(player, Payload.TYPE)) continue;
            int x = player.getBlockX(), z = player.getBlockZ();
            int[] last = told.get(player);
            if (last != null && Math.hypot((double) last[0] - x, (double) last[1] - z) < AFRESH) continue;
            told.put(player, new int[]{x, z});
            CompletableFuture.supplyAsync(() -> about(world, x, z), Util.ioPool()).whenCompleteAsync((p, failure) -> {
                if (failure != null) {
                    // The map of the land there could not be had. Ask again on the next round.
                    told.remove(player);
                    if (!failed) org.slf4j.LoggerFactory.getLogger("elysium_atlas").warn("No gates for the sky yet", failure);
                    failed = true;
                } else if (!player.hasDisconnected()) ServerPlayNetworking.send(player, p);
            }, server);
        }
    }

    /** What a player there is told. May read maps: not for the server thread. */
    public static Payload about(Gates.World world, int x, int z) {
        int reach = SEEN + AFRESH;
        return new Payload(world.about(x - reach, z - reach, x + reach, z + reach).stream().filter(g -> !Gates.isAwake(g))
                .sorted(Comparator.comparingDouble(g -> Math.hypot((double) g.x() - x, (double) g.z() - z))).limit(MOST)
                .map(g -> stain(world, g, Math.hypot((double) g.x() - x, (double) g.z() - z) < EXACT)).toList());
    }

    private static Stain stain(Gates.World world, Gates.Gate g, boolean exact) {
        float look = (Long.hashCode(g.key() * 0x9E3779B97F4A7C15L) & 0xFFFF) / 65535F;
        BlockPos tear = exact ? world.findTear(g) : null;
        return tear == null ? new Stain(g.x(), world.height(g), g.z(), look) : new Stain(tear.getX(), tear.getY(), tear.getZ(), look);
    }
}
