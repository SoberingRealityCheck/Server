package dev.elysium.atlas.gate;

import com.mojang.serialization.Codec;
import dev.elysium.atlas.nether.Station;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.LongStream;
import dev.elysium.atlas.bonfire.Bonfire;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.util.Util;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.phys.Vec3;

/**
 * The gates between a true-scale overworld and its Nether: tears that stand at fixed places, asleep until somebody wakes
 * one with an offering of Estus, and open for everyone from then on. Each has its own halt in the Nether, so where a
 * gate leads never depends on what stands nearby. In a world with gates obsidian frames do not light, and there are no
 * ruined portals.
 */
public final class Gates {
    /** A gate: its halt's column in the Nether, which also names it, and about where it stands in the overworld. */
    public record Gate(int haltX, int haltZ, int x, int z) {
        long key() { return (long) haltX << 32 | haltZ & 0xFFFFFFFFL; }
    }

    /** A world with gates. Nothing here waits for terrain, except {@link #tear} and {@link #arrival}. */
    public interface World {
        /** The gate whose hall holds this overworld column, or null. */
        Gate at(int x, int z);
        /** The gates with halts in a box of Nether columns, bounds included. */
        List<Gate> halts(int x0, int z0, int x1, int z1);
        /** The gates in a box of the overworld. */
        List<Gate> about(int x0, int z0, int x1, int z1);
        /** About how high the ground at a gate is. May read maps: not for the server thread. */
        int height(Gate gate);
        /** The lowest block of a gate's tear, worked out if need be. May read finer maps: not for the server thread. */
        BlockPos findTear(Gate gate);
        /** For each warp station the gate nearest to it, some kilometres off. */
        List<Gate> nearStations();
        /** The lowest block of a gate's tear, or null while its land is not known. */
        BlockPos tear(Gate gate);
        /**
         * Where a traveller steps out beside the tear, once the land there is loaded. Until then null, and the land is got
         * ready in the background: ask again. Never waits, as the server thread asks.
         */
        Vec3 arrival(ServerLevel level, Gate gate);
    }

    /** Estus dust in grains large enough to be seen from outside a gate. */
    public static final SimpleParticleType SPARK = new SimpleParticleType(true) {};

    /** How far from a halt's column its tear reaches, and a little more. */
    private static final int HALT = 8;
    private static volatile World world;
    /** Awake gates, for the threads that generate land; null until this server's record is read. */
    private static volatile Set<Long> awake;

    private Gates() {}

    /** Before levels load: the world that places the gates, or null for one without. */
    public static void use(World places) { world = places; awake = null; }
    public static boolean active() { return world != null; }
    public static World world() { return world; }

    /** The gate a tear belongs to. */
    public static Gate of(Level level, BlockPos tear) {
        World w = world;
        if (w == null) return null;
        if (level.dimension() != Level.NETHER) return w.at(tear.getX(), tear.getZ());
        Gate best = null;
        double least = Double.MAX_VALUE;
        for (Gate g : w.halts(tear.getX() - HALT, tear.getZ() - HALT, tear.getX() + HALT, tear.getZ() + HALT)) {
            double d = Math.hypot(g.haltX - tear.getX(), g.haltZ - tear.getZ());
            if (d < least) { least = d; best = g; }
        }
        return best;
    }

    /** Whether a gate is known to be awake. Safe on any thread; land made before the record is read is opened by {@link #tick}. */
    public static boolean isAwake(Gate gate) {
        Set<Long> known = awake;
        return known != null && known.contains(gate.key());
    }

    /** How far {@link #nearestAsleep} looks. */
    private static final int FAR = 1_000_000;

    /**
     * The nearest gate nobody has woken yet, or null in a world without gates or where none is within 1,000 km. Call it on
     * the server thread; the search runs on another, as it may read maps never opened before. The answer names the gate's
     * place to within some 200 blocks; {@link World#tear} knows the exact one once somebody has come near.
     */
    public static CompletableFuture<Gate> nearestAsleep(MinecraftServer server, int x, int z) {
        World w = world;
        if (w == null) return CompletableFuture.completedFuture(null);
        Set<Long> known = Record.of(server).awake;
        return CompletableFuture.supplyAsync(() -> {
            for (long reach = 30_000; ; reach = Math.min(FAR, reach * 2)) {
                Gate best = null;
                double least = reach;
                for (Gate g : w.about((int) Math.max(Integer.MIN_VALUE, x - reach), (int) Math.max(Integer.MIN_VALUE, z - reach), (int) Math.min(Integer.MAX_VALUE, x + reach), (int) Math.min(Integer.MAX_VALUE, z + reach))) {
                    double d = Math.hypot((double) g.x - x, (double) g.z - z);
                    if (d <= least && !known.contains(g.key())) { least = d; best = g; }
                }
                if (best != null || reach == FAR) return best;
            }
        }, Util.backgroundExecutor());
    }

    /** How far about a tear its hearths stand, and how far below and above its lowest block. */
    private static final int HEARTHS = 12, BELOW = 3, ABOVE = 5;

    /** The sleeping tear, lowest block, whose hearths these are, or null. */
    private static BlockPos sleeper(ServerLevel level, BlockPos near) {
        Gate gate = of(level, near);
        BlockPos tear = gate == null ? null : level.dimension() == Level.NETHER ? haltTear(gate) : world.tear(gate);
        if (tear == null || Math.abs(tear.getX() - near.getX()) > HEARTHS || Math.abs(tear.getZ() - near.getZ()) > HEARTHS || near.getY() < tear.getY() - BELOW || near.getY() > tear.getY() + 16) return null;
        BlockState state = level.getBlockState(tear);
        return state.is(TearBlock.TEAR) && !state.getValue(TearBlock.OPEN) ? tear : null;
    }

    /** The campfires about a tear that are not kindled yet, whoever set them there. */
    private static List<BlockPos> cold(ServerLevel level, BlockPos tear) {
        List<BlockPos> found = new java.util.ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(tear.offset(-HEARTHS, -BELOW, -HEARTHS), tear.offset(HEARTHS, ABOVE, HEARTHS)))
            if (level.getBlockState(p).is(Blocks.CAMPFIRE)) found.add(p.immutable());
        return found;
    }

    /**
     * Takes one measure of Estus held out to a sleeping tear or to a hearth of its: the nearest cold hearth burns, and with
     * the last of them the gate wakes. With no hearth left standing the tear takes it itself, so a gate can always be woken.
     *
     * @return whether anything here takes an offering
     */
    public static boolean offer(ServerLevel level, BlockPos at) {
        BlockPos tear = sleeper(level, at);
        if (tear == null) return false;
        BlockPos hearth = cold(level, tear).stream().min(java.util.Comparator.comparingDouble(p -> p.distSqr(at))).orElse(null);
        if (hearth == null) wake(level, tear, of(level, tear));
        else Bonfire.kindle(level, hearth, level.getBlockState(hearth));
        return true;
    }

    /** A sleeping tear was touched: it stirs, and each hearth still cold smokes and hisses, which shows what it waits for. */
    static void stir(ServerLevel level, BlockPos at) {
        level.playSound(null, at, SoundEvents.RESPAWN_ANCHOR_AMBIENT, SoundSource.BLOCKS, 0.8f, 0.6f);
        level.sendParticles(net.minecraft.core.particles.ParticleTypes.REVERSE_PORTAL, at.getX() + 0.5, at.getY() + 0.5, at.getZ() + 0.5, 30, 0.5, 0.5, 0.5, 0.05);
        BlockPos tear = world == null ? null : sleeper(level, at);
        if (tear == null) return;
        for (BlockPos hearth : cold(level, tear)) {
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.LARGE_SMOKE, hearth.getX() + 0.5, hearth.getY() + 0.6, hearth.getZ() + 0.5, 14, 0.15, 0.3, 0.15, 0.02);
            level.playSound(null, hearth, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.4f, 0.6f);
        }
    }

    /** A campfire was kindled: if it was a sleeping gate's last cold hearth, the gate wakes. */
    public static void kindled(ServerLevel level, BlockPos fire) {
        BlockPos tear = world == null ? null : sleeper(level, fire);
        if (tear != null && cold(level, tear).isEmpty()) wake(level, tear, of(level, tear));
    }

    /** The fire of a whole gate: a burst about the tear, and sparks far up between the ribs, seen from outside. */
    private static void flare(ServerLevel level, BlockPos tear) {
        Bonfire.flare(level, Vec3.atCenterOf(tear), 3);
        double x = tear.getX() + 0.5, y = tear.getY(), z = tear.getZ() + 0.5;
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(x, y, z) > 160 * 160) continue;
            level.sendParticles(player, SPARK, true, true, x, y + 34, z, 1000, 5, 15, 5, 0);
        }
        level.playSound(null, tear, SoundEvents.END_PORTAL_SPAWN, SoundSource.BLOCKS, 1.0f, 0.7f);
    }

    /** Opens the gate for good, beginning with the tear at hand. */
    static void wake(ServerLevel level, BlockPos tear, Gate gate) {
        Record record = Record.of(level.getServer());
        if (record.awake.add(gate.key())) record.setDirty();
        awake = record.awake;
        open(level, tear);
        flare(level, tear);
        // Whoever looked for the gate has found it: the sky over it clears, and the map has it. The other end is marked
        // once somebody comes there.
        GateSky.refresh();
        MapMarks.gate(level, gate, tear);
    }

    /** Opens a tear block and all that hang together with it, and sets its hearths burning. */
    static void open(ServerLevel level, BlockPos from) {
        ArrayDeque<BlockPos> next = new ArrayDeque<>(List.of(from));
        Set<BlockPos> seen = new HashSet<>(next);
        while (!next.isEmpty() && seen.size() < 4000) {
            BlockPos at = next.poll();
            BlockState state = level.getBlockState(at);
            if (!state.is(TearBlock.TEAR)) continue;
            if (!state.getValue(TearBlock.OPEN)) level.setBlock(at, state.setValue(TearBlock.OPEN, true), 2);
            for (BlockPos p : BlockPos.betweenClosed(at.offset(-1, -1, -1), at.offset(1, 1, 1))) {
                BlockPos beside = p.immutable();
                if (seen.add(beside)) next.add(beside);
            }
        }
        for (BlockPos hearth : cold(level, from)) level.setBlock(hearth, Bonfire.burning(level.getBlockState(hearth)), 2);
    }

    /** Opens tears that were written asleep though their gate was woken from the other side, and marks them on the map. */
    public static void tick(MinecraftServer server) {
        World w = world;
        if (w == null || server.getTickCount() % 20 != 0) return;
        if (awake == null) awake = Record.of(server).awake;
        GateSky.tick(server, w);
        if (awake.isEmpty()) return;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            ServerLevel level = player.level();
            BlockPos at = player.blockPosition();
            if (level.dimension() == Level.NETHER) {
                for (Gate g : w.halts(at.getX() - 48, at.getZ() - 48, at.getX() + 48, at.getZ() + 48)) if (isAwake(g)) {
                    openAt(level, haltTear(g));
                    MapMarks.gate(level, g, haltTear(g));
                }
            } else if (level.dimension() == Level.OVERWORLD) {
                Gate g = w.at(at.getX(), at.getZ());
                BlockPos tear = g == null || !isAwake(g) ? null : w.tear(g);
                if (tear != null) {
                    openAt(level, tear);
                    MapMarks.gate(level, g, tear);
                }
            }
        }
    }

    private static void openAt(ServerLevel level, BlockPos tear) {
        if (!level.isLoaded(tear)) return;
        BlockState state = level.getBlockState(tear);
        if (state.is(TearBlock.TEAR) && !state.getValue(TearBlock.OPEN)) open(level, tear);
    }

    private static BlockPos haltTear(Gate g) { return new BlockPos(g.haltX, Station.deck(g.haltX, g.haltZ) + 1, g.haltZ); }

    /** Where a traveller comes out in the Nether, or null while the land there is being made. The halt is built if that was made without it. */
    static Vec3 haltArrival(ServerLevel nether, Gate g) {
        BlockPos tear = haltTear(g);
        // The halt reaches into the chunks about it. Made here, they held the whole server up for seconds.
        ChunkPos middle = ChunkPos.containing(tear);
        boolean ready = true;
        for (int dz = -1; dz <= 1; dz++) for (int dx = -1; dx <= 1; dx++)
            ready &= nether.getChunkSource().getChunkNow(middle.x() + dx, middle.z() + dz) != null;
        if (!ready) {
            nether.getChunkSource().addTicketWithRadius(TicketType.PORTAL, middle, 2);
            return null;
        }
        if (!nether.getBlockState(tear).is(TearBlock.TEAR)) Station.buildHalt(nether, new BlockPos(g.haltX, 0, g.haltZ), true);
        else openAt(nether, tear);
        return new Vec3(g.haltX + 0.5, tear.getY(), g.haltZ + 3.5);
    }

    /** The awake gates, kept with the overworld. */
    private static final class Record extends SavedData {
        private static final Codec<Record> CODEC = Codec.LONG_STREAM.fieldOf("awake").codec()
                .xmap(Record::new, r -> r.awake.stream().mapToLong(Long::longValue));
        // Saved data must name a data fixer; the command storage's fixes touch nothing in this file.
        private static final SavedDataType<Record> TYPE = new SavedDataType<>(Identifier.fromNamespaceAndPath("elysium_atlas", "gates"),
                Record::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

        final Set<Long> awake = ConcurrentHashMap.newKeySet();
        Record() {}
        Record(LongStream keys) { keys.forEach(awake::add); }

        static Record of(MinecraftServer server) { return server.overworld().getDataStorage().computeIfAbsent(TYPE); }
    }
}
