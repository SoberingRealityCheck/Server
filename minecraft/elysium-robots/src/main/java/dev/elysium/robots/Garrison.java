package dev.elysium.robots;

import com.mojang.serialization.Codec;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Where the ground machines stand: round the same buildings the gun drones fly round, and nowhere else. The atlas's
 * warp stations and the tall ruins of the 1:1 world's towns say where those are. What a building has, and where, comes
 * from the world seed and its position: some have nothing, some a sentinel, a few a walker on its rounds, and mites
 * keep to the machines they mend.
 */
final class Garrison {
    record Post(BlockPos foot, int radius, int height) {}

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(ElysiumRobots.ID);
    /** A cleared place stays cleared for this long. */
    private static final long REPLACE = 20 * 60 * 30;
    private static net.minecraft.server.MinecraftServer server;
    private static List<Post> stations;
    private static boolean towns;

    static void tick(ServerLevel level) {
        if (level.dimension() != Level.OVERWORLD || level.getGameTime() % 40 != 7) return;
        if (server != level.getServer()) {
            server = level.getServer();
            stations = stations();
            towns = true;
            KNOWN.clear();
        }
        if (level.getDifficulty() == Difficulty.PEACEFUL || level.players().isEmpty()) return;
        for (List<Post> list : List.of(stations, towers(level))) for (Post p : list) {
            for (ServerPlayer who : level.players()) {
                if (Math.hypot(who.getX() - p.foot.getX(), who.getZ() - p.foot.getZ()) < p.radius + 112) {
                    fill(level, p);
                    break;
                }
            }
        }
    }

    /** How many of each a building has: sentinels, walkers, mites. */
    static int[] roll(long seed, Post p) {
        Random r = new Random(seed ^ p.foot.asLong() * 0x9E3779B97F4A7C15L);
        double tall = Math.min(1, p.height / 120.0);
        int sentinels = r.nextDouble() < 0.3 + 0.5 * tall ? 1 : 0, walkers = r.nextDouble() < 0.12 + 0.4 * tall ? 1 : 0;
        if (sentinels > 0 && tall > 0.8 && r.nextInt(3) == 0) sentinels++;
        int mites = sentinels + walkers == 0 ? 0 : r.nextInt(3) == 0 ? 0 : 2 + r.nextInt(4) + walkers;
        return new int[] {sentinels, walkers, mites};
    }

    /**
     * What stands where, kept with the world: for each post and each machine it has, 0 for one still to be placed, ALIVE,
     * or the time from which a new one may stand in for one that is gone. So each is placed once, however little of the
     * building is loaded, and as far off as the game moves things.
     */
    private static final class Roster extends SavedData {
        static final long ALIVE = Long.MAX_VALUE;
        private static final Codec<Roster> CODEC = Codec.unboundedMap(Codec.STRING, Codec.LONG.listOf()).xmap(Roster::new, r -> {
            Map<String, List<Long>> out = new HashMap<>();
            r.slots.forEach((k, v) -> out.put(k.toString(), java.util.Arrays.stream(v).boxed().toList()));
            return out;
        });
        static final SavedDataType<Roster> TYPE = new SavedDataType<>(ElysiumRobots.id("roster"), Roster::new, CODEC, DataFixTypes.LEVEL);
        final Map<Long, long[]> slots = new HashMap<>();

        Roster() {}

        private Roster(Map<String, List<Long>> kept) {
            kept.forEach((k, v) -> slots.put(Long.valueOf(k), v.stream().mapToLong(Long::longValue).toArray()));
        }
    }

    private static Roster roster(ServerLevel level) { return level.getDataStorage().computeIfAbsent(Roster.TYPE); }

    /** A machine of a post was destroyed or left it: another comes after a while. */
    static void gone(Level level, BlockPos post, int slot) {
        if (!(level instanceof ServerLevel here) || post == null) return;
        Roster kept = roster(here);
        long[] slots = kept.slots.get(post.asLong());
        if (slots == null || slot < 0 || slot >= slots.length) return;
        slots[slot] = level.getGameTime() + REPLACE;
        kept.setDirty();
    }

    private static final Map<Long, Boolean> KNOWN = new HashMap<>();

    /**
     * Whether people had been to a building before these machines came into the world: then it stays as they know it. The
     * 1:1 world's generator keeps note of that (its older(kind, x, z, reach)); worlds without such notes have none.
     */
    private static boolean known(ServerLevel level, Post p) {
        return KNOWN.computeIfAbsent(p.foot.asLong(), k -> {
            try {
                Object ground = ((Map<?, ?>) Class.forName("dev.elysium.atlas.flora.Ground").getField("LEVELS").get(null)).get(level);
                for (Class<?> c = ground == null ? null : ground.getClass(); c != null; c = c.getSuperclass()) {
                    java.lang.reflect.Method older;
                    try { older = c.getDeclaredMethod("older", String.class, int.class, int.class, int.class); }
                    catch (NoSuchMethodException higher) { continue; }
                    older.setAccessible(true);
                    boolean was = (boolean) older.invoke(ground, "robots", p.foot.getX(), p.foot.getZ(), p.radius + 48);
                    if (was) LOG.info("no ground machines at {}: explored before they came", p.foot.toShortString());
                    return was;
                }
                return false;
            } catch (ClassNotFoundException absent) {
                return false;
            } catch (ReflectiveOperationException | RuntimeException failure) {
                LOG.error("can't tell whether {} was explored before; leaving it alone", p.foot.toShortString(), failure);
                return true;
            }
        });
    }

    /** Places what is missing and whose ground is there by now. */
    private static void fill(ServerLevel level, Post p) {
        int[] want = roll(level.getSeed(), p);
        if (want[0] + want[1] == 0 || known(level, p)) return;
        Roster kept = roster(level);
        long[] slots = kept.slots.computeIfAbsent(p.foot.asLong(), k -> new long[want[0] + want[1] + want[2]]);
        BlockPos near = null;
        int made = 0;
        for (int i = 0; i < slots.length; i++) {
            if (slots[i] > level.getGameTime()) continue;
            int kind = i < want[0] ? 0 : i < want[0] + want[1] ? 1 : 2;
            Random r = new Random(level.getSeed() ^ p.foot.asLong() * 31 + i + slots[i]);
            BlockPos at;
            if (kind == 2 && near != null) at = floor(level, near.offset(r.nextInt(9) - 4, 0, r.nextInt(9) - 4), 4);
            else {
                Site found = site(level, p, r, kind == 0 ? ElysiumRobots.SENTINEL : kind == 1 ? ElysiumRobots.WALKER : ElysiumRobots.MITE, kind);
                if (found == WAIT) continue;
                at = found.at;
            }
            Mob m = at == null ? null : (kind == 0 ? ElysiumRobots.SENTINEL : kind == 1 ? ElysiumRobots.WALKER : ElysiumRobots.MITE).create(level, EntitySpawnReason.STRUCTURE);
            kept.setDirty();
            if (m == null) {                                        // no room here: look again much later
                LOG.info("no room for machine {} of {} at {}", i + 1, slots.length, p.foot.toShortString());
                slots[i] = level.getGameTime() + REPLACE;
                continue;
            }
            if (m instanceof Machine k) k.guard(p.foot, i, r.nextInt());
            else ((Mite) m).guard(p.foot, i);
            m.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, r.nextFloat() * 360, 0);
            level.addFreshEntity(m);
            slots[i] = Roster.ALIVE;
            if (near == null) near = at;
            made++;
        }
        if (made > 0) LOG.info("{} ground machines at {}", made, p.foot.toShortString());
    }

    private record Site(BlockPos at) {}
    private static final Site WAIT = new Site(null);

    /**
     * Somewhere just outside the building that the machine fits on, under the open sky. A sentinel takes the highest
     * thing standing there, a roof or a broken wall, so that it sees far and stands clear of drowned streets; the
     * others keep to the street. WAIT if the ground isn't there yet.
     */
    private static Site site(ServerLevel level, Post p, Random r, EntityType<?> type, int kind) {
        for (int tries = 0; tries < 24; tries++) {
            double a = r.nextDouble() * Math.PI * 2, out = p.radius + 3 + r.nextDouble() * (kind == 1 ? 24 : 14);
            BlockPos from = p.foot.offset((int) (Math.cos(a) * out), 0, (int) (Math.sin(a) * out));
            if (!ready(level, from) || !ready(level, from.below(16)) || kind == 0 && !(ready(level, from.above(ROOFS)) && ready(level, from.above(ROOFS / 2)))) return WAIT;
            BlockPos at = kind == 0 ? top(level, from) : floor(level, from, 24);
            if (at == null || !level.canSeeSky(at) || !level.getFluidState(at).isEmpty() || !level.getFluidState(at.below()).isEmpty()) continue;
            if (level.noCollision(type.getSpawnAABB(at.getX() + 0.5, at.getY() + 0.1, at.getZ() + 0.5))) return new Site(at);
        }
        return new Site(null);
    }

    /**
     * Whether the blocks here are really there. In the 1:1 world the first of these only speaks for the whole column, so that a
     * place would be searched while it is still void, found to have no room, and left empty for half an hour.
     */
    static boolean ready(ServerLevel level, BlockPos at) { return level.isPositionEntityTicking(at) && level.isLoaded(at); }

    /** How far over the foot of a building a sentinel may stand. */
    private static final int ROOFS = 36;

    /** The highest thing to stand on in a column, unless that is water, leaves or something taller than ROOFS. */
    private static BlockPos top(ServerLevel level, BlockPos from) {
        BlockPos.MutableBlockPos at = from.above(ROOFS).mutable();
        for (int i = 0; i < ROOFS + 24; i++, at.move(0, -1, 0)) {
            BlockState s = level.getBlockState(at);
            if (!s.getFluidState().isEmpty() || s.is(BlockTags.LEAVES)) return null;
            if (!s.getCollisionShape(level, at).isEmpty()) return s.isFaceSturdy(level, at, Direction.UP) ? at.above().immutable() : null;
        }
        return null;
    }

    /** The first floor with air over it, up or down from a spot; null if there is none that near. */
    static BlockPos floor(Level level, BlockPos from, int reach) {
        if (!level.isLoaded(from)) return null;
        for (int d = 0; d <= reach; d++) for (int s = -1; s <= 1; s += 2) {
            BlockPos at = from.above(d * s);
            if (level.getBlockState(at).getCollisionShape(level, at).isEmpty() && !level.getBlockState(at.below()).getCollisionShape(level, at.below()).isEmpty()) return at;
        }
        return null;
    }

    /** elysium_atlas Sites.stations(), by reflection so that this mod runs without it. */
    private static List<Post> stations() {
        List<Post> out = new ArrayList<>();
        try {
            for (Object s : (List<?>) Class.forName("dev.elysium.atlas.site.Sites").getMethod("stations").invoke(null)) {
                out.add(new Post(new BlockPos(get(s, "centreX"), get(s, "baseY"), get(s, "centreZ")), 44, 190));
            }
        } catch (ReflectiveOperationException absent) {
            LOG.info("no warp stations to guard here");
        }
        return out;
    }

    private static int get(Object record, String name) throws ReflectiveOperationException { return (int) record.getClass().getMethod(name).invoke(record); }

    /** Guarded ruins near the players of a 1:1 world, the drones' own list: towns().guarded(x, z), one int[]{x, y, z, radius, height} each. */
    private static List<Post> towers(ServerLevel level) {
        List<Post> out = new ArrayList<>();
        if (!towns) return out;
        try {
            Object ground = ((Map<?, ?>) Class.forName("dev.elysium.atlas.flora.Ground").getField("LEVELS").get(null)).get(level);
            if (ground == null) return out;
            Object made = ground.getClass().getMethod("towns").invoke(ground);
            var guarded = made.getClass().getMethod("guarded", int.class, int.class);
            Set<Long> asked = new HashSet<>();
            for (ServerPlayer p : level.players()) for (int i = 0; i < 4; i++) {
                int x = p.getBlockX() + (i % 2 == 0 ? -200 : 200), z = p.getBlockZ() + (i < 2 ? -200 : 200);
                if (!asked.add((long) (x >> 11) << 32 | (z >> 11) & 0xFFFFFFFFL)) continue;
                for (Object g : (List<?>) guarded.invoke(made, x, z)) {
                    int[] a = (int[]) g;
                    out.add(new Post(new BlockPos(a[0], a[1], a[2]), a[3], a[4]));
                }
            }
        } catch (ReflectiveOperationException absent) {
            towns = false;
        }
        return out;
    }
}
