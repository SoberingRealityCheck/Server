package dev.elysium.earth.passage;

import dev.elysium.atlas.travel.Passage;
import dev.elysium.atlas.travel.Passage.Way;
import dev.elysium.earth.gen.Patience;
import io.github.pirut.chunks3.CubeWorld;
import io.github.pirut.chunks3.CubicLevel;
import io.github.pirut.chunks3.ServerCubeWorld;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ServerboundClientCommandPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.PositionMoveRotation;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Keeps players safe on the way to land that isn't made yet. They stay where they left, behind a loading screen: frozen,
 * out of sight, beyond harm and no target for anything. Once the ground at the far side is there they go, and are kept the
 * same way until their own game has drawn it. Staying put is what makes every bad end harmless: whoever leaves, crashes,
 * turns back or finds the way shut is still where they were. Server thread only, except {@link #holds}.
 */
public final class Keeping implements Passage.Keeper {
    private static final Logger LOG = LoggerFactory.getLogger("elysium_earth");
    /** Ticks: the longest anyone waits for the far side, and for their own game once there. */
    private static final int PATIENCE = Integer.getInteger("elysium.passage.patience", 2400), SETTLING = 700;
    /** Ticks before a move within a world puts up the screen: most are over sooner, and would only flash it. */
    private static final int QUIET = 4;
    /** Chunks from the middle of the End that the dragon's fight needs. */
    private static final int ARENA = 8;

    public static final Keeping INSTANCE = new Keeping();

    /** One journey: who and what goes, and by which way. */
    private static final class Trip {
        final Entity traveller;
        final List<ServerPlayer> aboard;
        final ServerLevel from, to;
        final Way way;
        int age;
        boolean shown, back;
        Trip(Entity traveller, List<ServerPlayer> aboard, ServerLevel from, ServerLevel to, Way way) {
            this.traveller = traveller; this.aboard = aboard; this.from = from; this.to = to; this.way = way;
        }
    }

    /** Someone who has arrived and whose game is still loading, and the mount that waits with them. */
    private static final class Arrived {
        final ServerPlayer player;
        final Entity mount;
        int age;
        Arrived(ServerPlayer player, Entity mount) { this.player = player; this.mount = mount; }
    }

    /** Someone dead, and whether they have asked to live again. */
    private static final class Fallen {
        final ServerPlayer player;
        int age;
        boolean asked;
        Fallen(ServerPlayer player) { this.player = player; }
    }

    private final Map<UUID, Fallen> fallen = new HashMap<>();
    private final List<Trip> trips = new ArrayList<>();
    private final Map<UUID, Arrived> arrived = new HashMap<>();
    /** Everyone and everything kept, by entity; read by other threads too. */
    private final Set<UUID> kept = ConcurrentHashMap.newKeySet();
    private final Map<Long, CompletableFuture<Void>> ground = new HashMap<>();
    /** Set while a kept traveller is moved, so that their move isn't caught again. */
    private boolean moving;
    /** Set while someone comes back to life whose land is ready. */
    private boolean reviving;

    private Keeping() {}

    public static void register() {
        Passage.use(INSTANCE);
        ServerTickEvents.END_SERVER_TICK.register(INSTANCE::tick);
        ServerPlayConnectionEvents.DISCONNECT.register((connection, server) -> INSTANCE.left(connection.getPlayer()));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> INSTANCE.clear());
        ServerPlayNetworking.registerGlobalReceiver(PassagePayloads.TurnBack.TYPE, (payload, context) -> {
            Trip trip = INSTANCE.trip(context.player());
            if (trip != null) trip.back = true;
        });
    }

    // Who is kept --------------------------------------------------------------------------------

    @Override public boolean holds(Entity entity) { return !kept.isEmpty() && !entity.level().isClientSide() && kept.contains(entity.getUUID()); }

    private Trip trip(Entity entity) {
        for (Trip trip : trips) if (trip.traveller == entity || trip.aboard.contains(entity)) return trip;
        return null;
    }

    private void keep(Entity entity) { if (kept.add(entity.getUUID())) sight(entity); }

    private void free(Entity entity) { if (kept.remove(entity.getUUID())) sight(entity); }

    /** Has the players around look again whether they see someone. */
    private static void sight(Entity entity) {
        if (entity.isRemoved() || !(entity.level() instanceof ServerLevel level)) return;
        if (((Sight.Map) level.getChunkSource().chunkMap).elysium$tracked().get(entity.getId()) instanceof Sight seen) seen.elysium$look(level.players());
    }

    // Setting out --------------------------------------------------------------------------------

    @Override public boolean hold(Entity traveller, ServerLevel to, Way way) { return hold(traveller, to, way, false); }

    private boolean hold(Entity traveller, ServerLevel to, Way way, boolean shown) {
        if (!(traveller.level() instanceof ServerLevel from)) return false;
        List<ServerPlayer> aboard = new ArrayList<>();
        traveller.getSelfAndPassengers().forEach(e -> { if (e instanceof ServerPlayer p && canKeep(p)) aboard.add(p); });
        if (aboard.isEmpty()) return false;
        for (ServerPlayer player : aboard) {
            Trip other = trip(player);
            if (other != null) {
                shown |= other.shown;
                if (other.traveller == player || other.aboard.size() == 1) forget(other); else other.aboard.remove(player);
            }
            settled(player);
        }
        Trip trip = new Trip(traveller, aboard, from, to, way);
        trip.shown = shown;
        trips.add(trip);
        keep(traveller);
        aboard.forEach(this::keep);
        if (from != to) show(trip);
        return true;
    }

    private static boolean canKeep(ServerPlayer player) {
        return player.connection != null && !player.isRemoved() && player.isAlive() && !player.isSpectator();
    }

    /** A player is about to be moved. True if they are kept until the place is ready instead. */
    public boolean catches(ServerPlayer player, TeleportTransition to) {
        if (moving || to.asPassenger() || !canKeep(player)) return false;
        Vec3 place = PositionMoveRotation.calculateAbsolute(PositionMoveRotation.of(player), PositionMoveRotation.of(to), to.relatives()).position();
        BlockPos pos = BlockPos.containing(place);
        ServerLevel level = to.newLevel();
        // Somebody already on their way changes course with their next look, so that their screen comes down in order.
        boolean ready = ready(level, pos);
        if (ready && trip(player) == null) return false;
        if (player.isPassenger()) player.stopRiding();
        return hold(player, level, () -> ready(level, pos) ? Passage.Look.open(to) : Passage.Look.LATER);
    }

    @Override public boolean ready(ServerLevel level, BlockPos pos) {
        if (CubicLevel.of(level) instanceof ServerCubeWorld cubes) {
            if (!CubeWorld.inRange(pos.getY())) return true;
            long column = ChunkPos.pack(pos.getX() >> 4, pos.getZ() >> 4);
            if (!(cubes.readyAround(pos) & cubes.chunkLoaded(pos.getX(), pos.getZ()))) {
                ground.computeIfAbsent(column, key -> cubes.readyGround(pos.getX(), pos.getZ()));
                return false;
            }
            // Streaming land and spawning animals about an arrival ask for the ground further out.
            CompletableFuture<Void> wide = ground.get(column);
            return wide == null || wide.isDone();
        }
        // The dragon's fight looks at its whole island as soon as anyone is there, and made it while the server waited.
        return chunks(level, ChunkPos.containing(pos), 1) & (level.dimension() != Level.END || chunks(level, ChunkPos.ZERO, ARENA));
    }

    /** Whether the chunks about one are loaded; asks for them if not. */
    private static boolean chunks(ServerLevel level, ChunkPos middle, int reach) {
        boolean ready = true;
        for (int dz = -reach; dz <= reach; dz++) for (int dx = -reach; dx <= reach; dx++)
            ready &= level.getChunkSource().getChunkNow(middle.x() + dx, middle.z() + dz) != null;
        if (!ready) level.getChunkSource().addTicketWithRadius(TicketType.PORTAL, middle, reach + 1);
        return ready;
    }

    // Coming back to life ------------------------------------------------------------------------

    /**
     * A dead player asks to live again. False while the land where they will is being made, which is asked for from the moment
     * they die: they stay on the screen that told them of their death, and are let through by {@link #tick}.
     */
    public boolean mayRespawn(ServerPlayer player) {
        if (reviving || player.isAlive() && !player.wonGame) return true;
        Fallen fallen = this.fallen.computeIfAbsent(player.getUUID(), id -> new Fallen(player));
        if (fallen.age > PATIENCE || homeReady(player)) { this.fallen.remove(player.getUUID()); return true; }
        fallen.asked = true;
        return false;
    }

    private boolean homeReady(ServerPlayer player) {
        MinecraftServer server = player.level().getServer();
        var own = player.getRespawnConfig();
        var home = own == null ? server.getRespawnData() : own.respawnData();
        ServerLevel level = server.getLevel(home.dimension());
        return level == null || ready(level, home.pos());
    }

    private void revive(MinecraftServer server) {
        for (ServerPlayer player : List.copyOf(server.getPlayerList().getPlayers()))
            if (!player.isAlive()) fallen.computeIfAbsent(player.getUUID(), id -> new Fallen(player));
        for (var it = List.copyOf(fallen.entrySet()).iterator(); it.hasNext(); ) {
            var entry = it.next();
            Fallen f = entry.getValue();
            if (f.player.connection == null || f.player.connection.player != f.player || f.player.hasDisconnected()) { fallen.remove(entry.getKey()); continue; }
            f.age++;
            if (!(homeReady(f.player) || f.age > PATIENCE) || !f.asked) continue;
            fallen.remove(entry.getKey());
            reviving = true;
            try {
                Patience.during(false, () -> {
                    f.player.connection.handleClientCommand(new ServerboundClientCommandPacket(ServerboundClientCommandPacket.Action.PERFORM_RESPAWN));
                    return null;
                });
            } finally {
                reviving = false;
            }
        }
    }

    // On the way ---------------------------------------------------------------------------------

    private void tick(MinecraftServer server) {
        revive(server);
        for (Trip trip : List.copyOf(trips)) if (trips.contains(trip)) step(trip);
        for (Arrived a : List.copyOf(arrived.values())) if (++a.age > SETTLING || !canKeep(a.player)) {
            if (a.age > SETTLING) LOG.warn("{} arrived at {} but their game never said it was ready", a.player.getPlainTextName(), a.player.blockPosition().toShortString());
            settled(a.player);
        }
        if (trips.isEmpty() && fallen.isEmpty()) ground.clear();
    }

    private void step(Trip trip) {
        if (trip.traveller.isRemoved() || trip.aboard.stream().noneMatch(Keeping::canKeep)) { shut(trip, null); return; }
        if (trip.back) { shut(trip, null); return; }
        Passage.Look look;
        try {
            look = trip.way.look();
        } catch (RuntimeException failure) {
            if (CubicLevel.of(trip.to) instanceof ServerCubeWorld cubes && cubes.generator().missingData(failure)) look = Passage.Look.LATER;
            else {
                LOG.error("The way to {} is broken", trip.to.dimension().identifier(), failure);
                look = Passage.Look.shut(Component.translatable("travel.elysium_atlas.unreachable"));
            }
        }
        if (look.open() != null) { arrive(trip, look.open()); return; }
        if (look.shut()) { shut(trip, look.why()); return; }
        if (++trip.age > PATIENCE) {
            LOG.warn("{} could not get to {}: the land there never came", trip.aboard.getFirst().getPlainTextName(), trip.to.dimension().identifier());
            shut(trip, Component.translatable("travel.elysium_atlas.unreachable"));
        } else if (trip.age > QUIET && !trip.shown) show(trip);
    }

    private void show(Trip trip) {
        trip.shown = true;
        for (ServerPlayer player : trip.aboard) send(player, new PassagePayloads.Held(scene(trip)));
    }

    private static PassagePayloads.Scene scene(Trip trip) {
        if (trip.from == trip.to) return PassagePayloads.Scene.OTHER;
        if (trip.from.dimension() == Level.NETHER || trip.to.dimension() == Level.NETHER) return PassagePayloads.Scene.NETHER;
        return trip.from.dimension() == Level.END || trip.to.dimension() == Level.END ? PassagePayloads.Scene.END : PassagePayloads.Scene.OTHER;
    }

    private static boolean send(ServerPlayer player, net.minecraft.network.protocol.common.custom.CustomPacketPayload payload) {
        if (player.connection == null || !ServerPlayNetworking.canSend(player, payload.type())) return false;
        ServerPlayNetworking.send(player, payload);
        return true;
    }

    private void forget(Trip trip) {
        trips.remove(trip);
        free(trip.traveller);
        trip.aboard.forEach(this::free);
    }

    private void arrive(Trip trip, TeleportTransition to) {
        boolean far = trip.traveller.level() != to.newLevel();
        trips.remove(trip);
        // Not in sight of anyone at the far side either until they can see it themselves.
        moving = true;
        Entity there;
        try {
            // A tick never waits for map tiles and is left where it is instead; nobody may be left halfway.
            there = Patience.during(false, () -> trip.traveller.teleport(to));
        } finally {
            moving = false;
        }
        if (there == null) { trips.add(trip); shut(trip, Component.translatable("travel.elysium_atlas.unreachable")); return; }
        if (there != trip.traveller) kept.remove(trip.traveller.getUUID());
        List<ServerPlayer> loading = new ArrayList<>();
        for (ServerPlayer player : trip.aboard) {
            if (far ? canKeep(player) : trip.shown && send(player, PassagePayloads.Freed.THERE)) loading.add(player);
            else free(player);
        }
        Entity mount = there instanceof ServerPlayer ? null : there;
        if (mount != null) { if (loading.isEmpty()) free(mount); else keep(mount); }
        for (ServerPlayer player : loading) { arrived.put(player.getUUID(), new Arrived(player, mount)); keep(player); sight(player); }
    }

    /** Lets everyone go where they are. */
    private void shut(Trip trip, Component why) {
        forget(trip);
        for (ServerPlayer player : trip.aboard) {
            if (trip.shown) send(player, PassagePayloads.Freed.BACK);
            if (why != null && player.connection != null) player.sendOverlayMessage(why);
        }
    }

    /** A player's game has the land about them, or has had long enough. */
    public void settled(ServerPlayer player) {
        Arrived a = arrived.remove(player.getUUID());
        if (a == null) return;
        free(player);
        if (a.mount != null && arrived.values().stream().noneMatch(other -> other.mount == a.mount)) free(a.mount);
    }

    private void left(ServerPlayer player) {
        settled(player);
        Trip trip = trip(player);
        if (trip == null) return;
        // Others aboard go on; a journey is over when its last player leaves or its traveller does.
        if (trip.traveller == player || trip.aboard.size() == 1) { shut(trip, null); return; }
        trip.aboard.remove(player);
        free(player);
    }

    private void clear() { trips.clear(); fallen.clear(); arrived.clear(); kept.clear(); ground.clear(); }
}
