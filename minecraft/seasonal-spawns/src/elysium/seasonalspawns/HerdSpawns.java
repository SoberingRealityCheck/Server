package elysium.seasonalspawns;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.random.Weighted;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MobSpawnSettings.SpawnerData;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Puts the sightings of Herds into the game. A herd appears in one of two ways:
 *
 *   - its spot lies in a chunk that is being made: the chunk places the whole herd at once;
 *   - its land exists already: the game's spawn tick may place animals close to the spot, out of
 *     the player's sight, until the herd is complete.
 *
 * A herd is placed once. One that has been hunted down does not grow back; the cell draws
 * again within the hour.
 */
public final class HerdSpawns {

    /** The spawn tick may start this near a herd's spot. */
    private static final int REACH = 20;
    /** Members of a herd are looked for this far from its spot. */
    private static final int SPREAD = 48;
    /** A new chunk stops trying after this many groups, as when its spot is a cliff or a pond. */
    private static final int TRIES = 12;
    private static final int REMEMBERED = 4096;

    private static final class Herd {
        final EntityType<?> type;
        final int size;
        int placed;
        int tries;
        boolean counted;
        String look;

        Herd(EntityType<?> type, int size) {
            this.type = type;
            this.size = size;
        }

        /** Whether its new chunk should go on placing it. */
        synchronized boolean trying() {
            return placed < size && tries <= TRIES;
        }

        synchronized int missing() {
            return size - placed;
        }
    }

    private static final Map<Long, Herd> HERDS = Collections.synchronizedMap(new LinkedHashMap<>() {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, Herd> eldest) {
            return size() > REMEMBERED;
        }
    });

    /** For elysium_fauna, which knows each region's animals. */
    public interface Regional {
        /** The land animals of this place, out of those its biome lists and those of the region it leaves out. */
        WeightedList<SpawnerData> here(ServerLevel level, int x, int z, Holder<Biome> biome, WeightedList<SpawnerData> list);

        /** The ecoregion of a place, or 0. */
        int region(ServerLevel level, int x, int z);

        /** Whether this animal comes in herds. Those of the water's edge don't: a herd's spot is seldom there. */
        boolean herds(EntityType<?> type);
    }

    private static Regional regional = new Regional() {
        @Override public WeightedList<SpawnerData> here(ServerLevel level, int x, int z, Holder<Biome> biome,
                                                        WeightedList<SpawnerData> list) {
            return list;
        }

        @Override public int region(ServerLevel level, int x, int z) {
            return 0;
        }

        @Override public boolean herds(EntityType<?> type) {
            return true;
        }
    };

    public static void regional(Regional rule) {
        regional = rule;
    }

    /** A place's region: its biome's, or for a river, which has one biome everywhere, the land's around it. */
    static int region(ServerLevel level, int x, int z, Holder<Biome> biome) {
        int region = Seasons.region(biome);
        return region != 0 ? region : regional.region(level, x, z);
    }

    /** Whether an animal is met as a herd, or by the quiet and lively patches like birds. */
    static boolean covers(Herds herds, EntityType<?> type) {
        return herds.covers(SeasonalSpawns.idOfType(type)) && regional.herds(type);
    }

    private static List<Weighted<SpawnerData>> here(ServerLevel level, int x, int z, Holder<Biome> biome) {
        return regional.here(level, x, z, biome, biome.value().getMobSettings().getMobs(MobCategory.CREATURE)).unwrap();
    }

    private HerdSpawns() {}

    static void forget() {
        HERDS.clear();
    }

    // ---- the spawn tick ------------------------------------------------

    /** The animal of the herd that belongs here, or nothing: away from herds no land animal appears. */
    static Optional<SpawnerData> pick(ServerLevel level, Herds herds, BlockPos pos, SpawnerData picked) {
        Holder<Biome> biome = level.getBiome(pos);
        List<SpawnerData> listed = listed(level, herds, pos.getX(), pos.getZ(), biome);
        if (!listed.contains(picked)) {
            return Optional.of(picked); // a structure's own animals
        }
        Herd herd = near(level, herds, pos, biome);
        if (herd == null) {
            return Optional.empty();
        }
        countOnce(level, herd, pos);
        return herd.missing() <= 0 ? Optional.empty() : listed.stream().filter(a -> a.type() == herd.type).findFirst();
    }

    static int missing(ServerLevel level, Herds herds, BlockPos pos) {
        Herd herd = near(level, herds, pos, level.getBiome(pos));
        return herd == null ? 1 : Math.max(1, herd.missing());
    }

    private static Herd near(ServerLevel level, Herds herds, BlockPos pos, Holder<Biome> biome) {
        return herd(level, herds, biome, herds.in(level.getSeed(), pos.getX() - REACH, pos.getZ() - REACH,
                pos.getX() + REACH, pos.getZ() + REACH, level.getGameTime()));
    }

    /** After a restart nothing is remembered, so a herd that already stands there is counted first. */
    private static void countOnce(ServerLevel level, Herd herd, BlockPos pos) {
        if (herd.counted) {
            return;
        }
        herd.counted = true;
        int there = level.getEntities(herd.type, new AABB(pos).inflate(SPREAD), Entity::isAlive).size();
        synchronized (herd) {
            herd.placed = Math.max(herd.placed, there);
        }
    }

    // ---- a new chunk ---------------------------------------------------

    /** Whether this new chunk still has animals of a herd to place. */
    static boolean owed(ServerLevel level, Herds herds, Holder<Biome> biome, ChunkPos chunk) {
        Herd herd = in(level, herds, biome, chunk);
        if (herd == null) {
            return false;
        }
        synchronized (herd) {
            if (herd.trying()) {
                herd.tries++;
            }
            return herd.trying();
        }
    }

    static int missing(ServerLevel level, Herds herds, Holder<Biome> biome, ChunkPos chunk) {
        Herd herd = in(level, herds, biome, chunk);
        return herd == null ? 1 : Math.max(1, herd.missing());
    }

    /**
     * Called by NaturalSpawnerMixin when a new chunk places a group: the herd's animal while there
     * is one to place, else the game's random pick if that is an animal herds leave out, a bird.
     */
    public static Optional<SpawnerData> generated(ServerLevel level, Holder<Biome> biome, ChunkPos chunk,
                                                  Supplier<Optional<SpawnerData>> random) {
        Herds herds = SeasonalSpawns.herdsFor(level);
        if (herds == null) {
            return random.get();
        }
        Herd herd = in(level, herds, biome, chunk);
        if (herd != null && herd.trying()) {
            return listed(level, herds, chunk.getMiddleBlockX(), chunk.getMiddleBlockZ(), biome).stream().filter(a -> a.type() == herd.type).findFirst();
        }
        List<Weighted<SpawnerData>> here = here(level, chunk.getMiddleBlockX(), chunk.getMiddleBlockZ(), biome);
        return random.get().filter(a -> !herds.covers(SeasonalSpawns.idOfType(a.type()))
                && here.stream().anyMatch(w -> w.value().type() == a.type()));
    }

    /** Called by NaturalSpawnerMixin: the ground is right for a herd's animal, however dark it is under the trees. */
    public static boolean standsHere(ServerLevelAccessor level, EntityType<?> type, BlockPos pos) {
        Herds herds = SeasonalSpawns.herdsFor(level.getLevel());
        return herds != null && covers(herds, type)
                && level.getBlockState(pos.below()).is(BlockTags.ANIMALS_SPAWNABLE_ON);
    }

    private static Herd in(ServerLevel level, Herds herds, Holder<Biome> biome, ChunkPos chunk) {
        return herd(level, herds, biome, herds.in(level.getSeed(), chunk.getMinBlockX(), chunk.getMinBlockZ(),
                chunk.getMaxBlockX(), chunk.getMaxBlockZ(), level.getGameTime()));
    }

    // ---- both ----------------------------------------------------------

    /** Called by NaturalSpawnerMixin just before an animal joins the world. */
    public static void placing(ServerLevel level, Entity animal) {
        Herds herds = animal.getType().getCategory() == MobCategory.CREATURE ? SeasonalSpawns.herdsFor(level) : null;
        if (herds == null) {
            return;
        }
        BlockPos at = animal.blockPosition();
        for (Herds.Sighting sighting : herds.within(level.getSeed(), at.getX() - SPREAD, at.getZ() - SPREAD,
                at.getX() + SPREAD, at.getZ() + SPREAD, level.getGameTime())) {
            Herd herd = HERDS.get(sighting.key());
            if (herd != null && herd.type == animal.getType() && herd.missing() > 0) {
                synchronized (herd) {
                    herd.placed++;
                    herd.look = Looks.match(animal, herd.look);
                }
                return;
            }
        }
    }

    private static Herd herd(ServerLevel level, Herds herds, Holder<Biome> biome, Herds.Sighting sighting) {
        return sighting == null ? null : HERDS.computeIfAbsent(sighting.key(), key -> draw(level, herds, biome, sighting));
    }

    /** Draws the animal by its weight in the biome this season, and how many. Null where nothing lives. */
    private static Herd draw(ServerLevel level, Herds herds, Holder<Biome> biome, Herds.Sighting sighting) {
        List<SpawnerData> animals = new ArrayList<>();
        List<Double> weights = new ArrayList<>();
        double total = 0;
        for (var entry : here(level, sighting.x(), sighting.z(), biome)) {
            EntityType<?> type = entry.value().type();
            double weight = covers(herds, type)
                    ? SeasonalSpawns.weightNow(level, biome, region(level, sighting.x(), sighting.z(), biome), type, entry.weight()) : 0;
            if (weight > 0) {
                animals.add(entry.value());
                weights.add(weight);
                total += weight;
            }
        }
        if (animals.isEmpty()) {
            return null;
        }
        double left = sighting.kind() * total;
        int i = 0;
        while (i < animals.size() - 1 && (left -= weights.get(i)) >= 0) {
            i++;
        }
        SpawnerData animal = animals.get(i);
        return new Herd(animal.type(), herds.size(sighting, SeasonalSpawns.idOfType(animal.type()),
                animal.minCount(), animal.maxCount()));
    }

    private static List<SpawnerData> listed(ServerLevel level, Herds herds, int x, int z, Holder<Biome> biome) {
        List<SpawnerData> found = new ArrayList<>();
        for (var entry : here(level, x, z, biome)) {
            if (covers(herds, entry.value().type())) {
                found.add(entry.value());
            }
        }
        return found;
    }

    /** Where herds are due near a place, the closest first. For tests. */
    public static List<BlockPos> due(ServerLevel level, BlockPos pos, int far) {
        Herds herds = SeasonalSpawns.herdsFor(level);
        if (herds == null) return List.of();
        return herds.within(level.getSeed(), pos.getX() - far, pos.getZ() - far, pos.getX() + far, pos.getZ() + far, level.getGameTime())
                .stream().map(s -> new BlockPos(s.x(), pos.getY(), s.z())).sorted(java.util.Comparator.comparingDouble(s -> s.distSqr(pos))).toList();
    }

    /** For /seasonalspawns here: the closest sighting at the moment. */
    static String nearest(ServerLevel level, BlockPos pos) {
        Herds herds = SeasonalSpawns.herdsFor(level);
        if (herds == null) {
            return "Herds: off (no herd settings in density.properties, or not the Overworld).";
        }
        int far = 2000;
        return herds.within(level.getSeed(), pos.getX() - far, pos.getZ() - far, pos.getX() + far, pos.getZ() + far,
                        level.getGameTime()).stream()
                .min(java.util.Comparator.comparingDouble(s -> Math.hypot(s.x() - pos.getX(), s.z() - pos.getZ())))
                .map(s -> {
                    Herd herd = HERDS.get(s.key());
                    return String.format("Nearest sighting: %d, %d (%.0f blocks), %s", s.x(), s.z(),
                            Math.hypot(s.x() - pos.getX(), s.z() - pos.getZ()), herd == null ? "not drawn yet"
                                    : herd.placed + " of " + herd.size + " " + SeasonalSpawns.idOfType(herd.type));
                })
                .orElse("Nearest sighting: none within " + far + " blocks.");
    }
}
