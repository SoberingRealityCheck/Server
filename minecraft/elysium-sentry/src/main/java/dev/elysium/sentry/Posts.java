package dev.elysium.sentry;

import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Where guards live. A post is a building: its foot, how far out the drones circle and how high it goes. The atlas
 * mod's warp stations are posts on their own, and so are some tall ruins of the 1:1 world's towns; {@code /sentry post} adds others (lost on restart, the drones are not).
 * How many drones, their heights, headings and looks all come from the world seed and the post's position.
 */
public final class Posts {
    public record Post(BlockPos foot, int radius, int height) {}

    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("elysium_sentry");

    /** A lost drone is replaced after this long, so clearing a tower stays cleared for a while. */
    private static final long REPLACE_TICKS = 20 * 60 * 10;
    private static final List<Post> MANUAL = new ArrayList<>();
    private static final Map<BlockPos, Long> FILLED = new HashMap<>();
    private static List<Post> stations;
    private static net.minecraft.server.MinecraftServer server;

    private Posts() {}

    static int add(ServerLevel level, Post p) {
        MANUAL.add(p);
        return fill(level, p);
    }

    static void tick(ServerLevel level) {
        if (level.dimension() != Level.OVERWORLD) return;
        if (server != level.getServer()) {                         // a new world in the same client: forget the old one
            server = level.getServer();
            MANUAL.clear();
            FILLED.clear();
            stations = null;
            towns = true;
        }
        if (level.getGameTime() % 40 != 0) return;
        if (stations == null) stations = atlasStations();
        for (List<Post> list : List.of(stations, MANUAL, towers(level)))
            for (Post p : list) {
                Long last = FILLED.get(p.foot());
                if (last != null && level.getGameTime() - last < REPLACE_TICKS) continue;
                if (near(level, p)) fill(level, p);
            }
    }

    private static boolean near(ServerLevel level, Post p) {
        for (ServerPlayer pl : level.players())
            if (Math.hypot(pl.getX() - p.foot().getX(), pl.getZ() - p.foot().getZ()) < p.radius() + 64) return true;
        return false;
    }

    /** Spawns the drones the post is missing; returns how many. */
    private static int fill(ServerLevel level, Post p) {
        Random r = new Random(level.getSeed() ^ p.foot().asLong());
        int want = 2 + p.height() / 60 + r.nextInt(2);
        int have = level.getEntities(ElysiumSentry.DRONE, k -> p.foot().equals(k.postFoot())).size();
        // Only with the whole ring loaded: otherwise drones already there go uncounted and get doubled, or the far
        // side of the tower is left empty until the replacement timer runs out.
        for (int i = 0; i < 8; i++) {
            double a = i * Math.PI / 4;
            BlockPos edge = p.foot().offset((int) (Math.cos(a) * p.radius()), 0, (int) (Math.sin(a) * p.radius()));
            if (!level.isPositionEntityTicking(edge) || !level.areEntitiesLoaded(ChunkPos.pack(edge))) return 0;
        }
        int made = 0;
        double turn = r.nextDouble() * Math.PI * 2;
        for (int i = 0; i < want; i++) {
            // one band of the height each, so they never bunch up
            int up = 12 + (int) ((p.height() - 12) * (i + 0.2 + 0.6 * r.nextDouble()) / want);
            int ring = p.radius() + r.nextInt(9) - 4;
            double a = turn + i * 2.4 + r.nextDouble();
            BlockPos at = p.foot().offset((int) (Math.cos(a) * ring), up, (int) (Math.sin(a) * ring));
            boolean clockwise = r.nextBoolean();
            if (i < have) continue;
            Drone k = ElysiumSentry.DRONE.create(level, EntitySpawnReason.STRUCTURE);
            if (k == null) continue;
            k.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, (float) Math.toDegrees(a), 0);
            k.assign(p, ring, up, clockwise, r.nextInt());
            if (!level.noCollision(k)) continue;
            level.addFreshEntity(k);
            made++;
        }
        if (made > 0) LOG.info("{} drones posted at {} ({} wanted)", made, p.foot().toShortString(), want);
        if (have + made >= want) FILLED.put(p.foot(), level.getGameTime());
        return made;
    }

    /**
     * Guarded ruins near the players of a 1:1 world, by reflection so this mod runs without its generator:
     * Ground.LEVELS.get(level).towns().guarded(x, z), one int[]{x, y, z, radius, height} a building.
     */
    private static List<Post> towers(ServerLevel level) {
        if (!towns || level.players().isEmpty()) return List.of();
        List<Post> out = new ArrayList<>();
        try {
            Object ground = ((Map<?, ?>) Class.forName("dev.elysium.atlas.flora.Ground").getField("LEVELS").get(null)).get(level);
            if (ground == null) return out;
            Object made = ground.getClass().getMethod("towns").invoke(ground);
            var guarded = made.getClass().getMethod("guarded", int.class, int.class);
            java.util.Set<Long> asked = new java.util.HashSet<>();
            for (ServerPlayer p : level.players()) for (int i = 0; i < 4; i++) {
                int x = p.getBlockX() + (i % 2 == 0 ? -200 : 200), z = p.getBlockZ() + (i < 2 ? -200 : 200);
                if (!asked.add((long) (x >> 11) << 32 | (z >> 11) & 0xFFFFFFFFL)) continue;
                for (Object g : (List<?>) guarded.invoke(made, x, z)) {
                    int[] a = (int[]) g;
                    out.add(new Post(new BlockPos(a[0], a[1], a[2]), a[3], a[4]));
                }
            }
        } catch (ReflectiveOperationException absent) {
            towns = false;                                          // no 1:1 generator here
        }
        return out;
    }
    private static boolean towns = true;

    /** elysium_atlas Sites.stations(), by reflection so this mod runs without the atlas. */
    private static List<Post> atlasStations() {
        List<Post> out = new ArrayList<>();
        if (!FabricLoader.getInstance().isModLoaded("elysium_atlas")) return out;
        try {
            Class<?> sites = Class.forName("dev.elysium.atlas.site.Sites");
            for (Object s : (List<?>) sites.getMethod("stations").invoke(null)) {
                int x = get(s, "centreX"), y = get(s, "baseY"), z = get(s, "centreZ");
                int top = get(s, "y0") + get(s, "sy");
                // outside the shaft (36 blocks at most between 20 and 200 up; only the low buttresses reach farther)
                out.add(new Post(new BlockPos(x, y, z), 44, Math.clamp(top - y - 10, 48, 190)));
            }
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("elysium_atlas site list changed shape", e);
        }
        return out;
    }

    private static int get(Object record, String name) throws ReflectiveOperationException {
        return (int) record.getClass().getMethod(name).invoke(record);
    }
}
