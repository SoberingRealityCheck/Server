package dev.elysium.fauna;

import com.mojang.serialization.Codec;
import dev.elysium.atlas.flora.Ground;
import dev.elysium.guide.Regions;
import dev.elysium.guide.Spyglass;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.random.Weighted;
import net.minecraft.util.random.WeightedList;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.SpawnPlacementTypes;
import net.minecraft.world.entity.SpawnPlacements;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MobSpawnSettings.SpawnerData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;

/** Gives every animal the form of the region it was born in, for life, and keeps animals out of regions where they don't live. */
public final class ElysiumFauna implements ModInitializer {
    public static final Logger LOG = LoggerFactory.getLogger("elysium_fauna");
    /** The form an animal was given, kept with it and known to every player near it. */
    public static AttachmentType<String> FORM;
    /** Birds on migration. */
    public static EntityType<Passage> PASSAGE;

    @Override
    public void onInitialize() {
        Forms.load();
        FORM = AttachmentRegistry.create(Identifier.fromNamespaceAndPath("elysium_fauna", "form"),
                b -> b.persistent(Codec.STRING).syncWith(ByteBufCodecs.STRING_UTF8, AttachmentSyncPredicate.all()));
        var key = ResourceKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath("elysium_fauna", "passage"));
        PASSAGE = Registry.register(BuiltInRegistries.ENTITY_TYPE, key, EntityType.Builder.<Passage>of(Passage::new, MobCategory.MISC).sized(14, 5).eyeHeight(2)
                .clientTrackingRange(16).updateInterval(4).fireImmune().noSave().build(key));
        ServerEntityEvents.ENTITY_LOAD.register(ElysiumFauna::settle);
        Migration.set();                                                    // after settle: it asks for the form
        CommandRegistrationCallback.EVENT.register((dispatcher, ctx, env) -> dispatcher.register(Commands.literal("migration")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS)).executes(c -> {
                    Passage flock = Migration.pass(c.getSource().getLevel(), c.getSource().getPosition(), region(c.getSource().getLevel(), c.getSource().getPosition().x, c.getSource().getPosition().z));
                    if (flock == null) c.getSource().sendFailure(Component.literal("No birds are on the move here today, or some are overhead already"));
                    else c.getSource().sendSuccess(() -> Component.literal(flock.birds() + " " + form(flock)), true);
                    return flock == null ? 0 : flock.birds();
                })));
        Spyglass.forms(ElysiumFauna::form);
        if (FabricLoader.getInstance().isModLoaded("elysium_seasonal_spawns")) HerdRule.set();
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            List<String> lost = lost(server);
            if (lost.isEmpty()) LOG.info("{} regional animals, and each can appear in its region", Forms.count());
            else LOG.error("{} of {} regional animals can never appear in their region: {}", lost.size(), Forms.count(), lost);
        });
        ServerTickEvents.END_SERVER_TICK.register(server -> {
            if (server.getTickCount() % 40 != 1) return;
            if (!Calendar.turn(server.overworld())) return;
            LISTS.clear();
            Migration.turn(server.overworld());
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> { LISTS.clear(); USUAL.clear(); all = null; Calendar.forget(); Migration.clear(); });
    }

    private static void settle(Entity e, ServerLevel level) {
        if (level.dimension() != Level.OVERWORLD || !(e instanceof LivingEntity) || e instanceof Player) return;
        AttachmentTarget keeper = (AttachmentTarget) e;
        String old = keeper.getAttached(FORM);
        if (old != null && Forms.get(old) != null) return;
        int region = region(level, e.getX(), e.getZ());
        Forms.Form form = company(e, level, region);
        if (form == null) {
            Spot spot = swims(e.getType()) ? Spot.WATER : shore(level, e.blockPosition()) ? Spot.SHORE : Spot.LAND;
            form = Forms.choose(e, region, Home.at(level, e.getBlockX(), e.getBlockZ(), spot));
        }
        else Forms.dress(e, form, region);
        if (form != null) keeper.setAttached(FORM, form.id());
    }

    /** What the rest of its school, flock or herd is, if it has just come with one: each of those is of one species. */
    private static Forms.Form company(Entity e, ServerLevel level, int region) {
        if (e.hasCustomName() || e instanceof net.minecraft.world.entity.TamableAnimal t && t.isTame()) return null;
        int young = e.getType().getCategory() == MobCategory.CREATURE ? 1200 : 2;      // a herd may take a minute to be all there
        for (Entity o : level.getEntities(e.getType(), e.getBoundingBox().inflate(32), o -> o != e && o.tickCount < young)) {
            Forms.Form form = Forms.get(form(o));
            if (form != null && form.region() == region) return form;
        }
        return null;
    }

    /** The id of an animal's form, or null. */
    public static String form(Entity e) { return ((AttachmentTarget) e).getAttached(FORM); }

    // ---- who lives where

    private static boolean told;

    /** The region of a place, or 0 when its land hasn't arrived yet: the animal is then given its form when it loads again. */
    static int region(ServerLevel level, double x, double z) {
        try {
            return Regions.at(level, x, z);
        } catch (RuntimeException e) {
            if (!told) LOG.warn("no region yet at {}, {}", x, z, e);
            told = true;
            return 0;
        }
    }

    /** Where an animal is to appear: away from water, beside it, or in it. */
    enum Spot { LAND, SHORE, WATER }

    private record Key(int region, MobCategory category, Spot spot, int place, Holder<Biome> biome, WeightedList<SpawnerData> list) {
        @Override public int hashCode() { return ((((region * 31 + category.ordinal()) * 3 + spot.ordinal()) * 128 + place) * 31 + System.identityHashCode(biome)) * 31 + System.identityHashCode(list); }
        @Override public boolean equals(Object o) { return o instanceof Key k && k.region == region && k.category == category && k.spot == spot && k.place == place && k.biome == biome && k.list == list; }
    }
    private static final Map<Key, WeightedList<SpawnerData>> LISTS = new ConcurrentHashMap<>();
    private static volatile Habitats all;

    /**
     * The animals that may appear at a place. The region's chapter in the Field Guide says who lives in the region; the biome says
     * which of them keep to this habitat and how common each is, and the seasons come after. Monsters are left alone, and so are
     * places without a written region.
     */
    public static WeightedList<SpawnerData> here(ServerLevel level, MobCategory category, BlockPos pos, Holder<Biome> biome, WeightedList<SpawnerData> list) {
        if (!Spawns.ANIMALS.contains(category.getName()) || level.dimension() != Level.OVERWORLD) return list;
        int region = region(level, pos.getX(), pos.getZ());
        if (!Forms.written(region)) return list;
        Spot spot = water(biome) ? Spot.WATER : shore(level, pos) ? Spot.SHORE : Spot.LAND;
        return LISTS.computeIfAbsent(new Key(region, category, spot, Home.at(level, pos.getX(), pos.getZ(), spot), biome, list), k -> list(level.getServer(), k, Calendar.now));
    }

    /** What a list amounts to in the mean of the year, without the herds. */
    private static final Map<Key, Double> USUAL = new ConcurrentHashMap<>();
    private static final int[] TERMS = {1, 5, 9, 13, 17, 21};

    /**
     * Whether an animal drawn here is to come after all. When most birds of a region have left, the few that stay would else be drawn
     * in their place, and a winter in the far north would be as full of birds as its summer, all of them ravens. Measured by the mean
     * of the year: where as many come as go, as on the Gulf Coast, there are as many birds as ever.
     */
    public static boolean comes(ServerLevel level, MobCategory category, BlockPos pos, SpawnerData drawn) {
        if (category != MobCategory.CREATURE || Calendar.now < 0 || level.dimension() != Level.OVERWORLD || herds(drawn.type())) return true;
        int region = region(level, pos.getX(), pos.getZ());
        if (!Forms.written(region)) return true;
        Holder<Biome> biome = level.getBiome(pos);
        Spot spot = water(biome) ? Spot.WATER : shore(level, pos) ? Spot.SHORE : Spot.LAND;
        Key k = new Key(region, category, spot, Home.at(level, pos.getX(), pos.getZ(), spot), biome, biome.value().getMobSettings().getMobs(category));
        double usual = USUAL.computeIfAbsent(k, x -> java.util.Arrays.stream(TERMS).mapToDouble(t -> single(list(level.getServer(), x, t))).average().orElse(0));
        return usual <= 0 || level.getRandom().nextDouble() * usual < single(here(level, category, pos, biome, k.list));
    }

    private static double single(WeightedList<SpawnerData> list) {
        return list.unwrap().stream().filter(w -> !herds(w.value().type())).mapToDouble(Weighted::weight).sum();
    }

    private static boolean water(Holder<Biome> biome) {
        return biome.is(BiomeTags.IS_RIVER) || biome.is(BiomeTags.IS_OCEAN) || biome.unwrapKey().map(k -> k.identifier().getPath().endsWith("river")).orElse(false);
    }

    /** Within 30 blocks of a river or lake. */
    private static boolean shore(ServerLevel level, BlockPos pos) {
        Ground ground = Ground.of((Level) level);
        try {
            return ground != null && ground.calm(pos.getX(), pos.getZ()) < 1;
        } catch (RuntimeException late) {
            return false;
        }
    }

    /**
     * Places that suit an animal of the region's chapter although its own rules turn them down. Fish want three blocks of
     * water and swim in two here; fireflies of Wilder Wild want a firefly bush and need only the dark; turtles want sand and
     * take any ground at the sea's edge.
     */
    public static boolean suits(EntityType<?> type, ServerLevelAccessor level, BlockPos pos) {
        String id = id(type);
        boolean fish = type.getCategory() == MobCategory.WATER_AMBIENT;
        if (!fish && !id.equals("wilderwild:firefly") && !id.equals("minecraft:turtle")) return false;
        int region = region(level.getLevel(), pos.getX(), pos.getZ());
        if (!Forms.written(region) || !Forms.of(region).containsKey(id)) return false;
        if (id.equals("wilderwild:firefly")) return level.getMaxLocalRawBrightness(pos) < 8;
        if (id.equals("minecraft:turtle")) return pos.getY() < level.getSeaLevel() + 4 && level.getMaxLocalRawBrightness(pos) > 8;
        if (!level.getFluidState(pos).is(FluidTags.WATER)) return false;
        if (!level.getFluidState(pos.below()).is(FluidTags.WATER) && !level.getFluidState(pos.above()).is(FluidTags.WATER)) return false;
        for (int up = 1; up <= 13; up++) if (!level.getFluidState(pos.above(up)).is(FluidTags.WATER)) return true;
        return false;
    }

    /** Each species' share of what spawns at a place, out of the herds or out of the rest, before the season's rules, and "" for the kinds of ground there. For tests. */
    public static Map<String, Double> odds(ServerLevel level, MobCategory category, BlockPos pos) {
        Holder<Biome> biome = level.getBiome(pos);
        Spot spot = water(biome) ? Spot.WATER : shore(level, pos) ? Spot.SHORE : Spot.LAND;
        int place = Home.at(level, pos.getX(), pos.getZ(), spot), region = region(level, pos.getX(), pos.getZ());
        Map<String, Double> out = new HashMap<>(Map.of("", (double) place));
        var list = here(level, category, pos, biome, biome.value().getMobSettings().getMobs(category)).unwrap();
        for (Weighted<SpawnerData> w : list) {
            boolean herd = herds(w.value().type());
            double all = list.stream().filter(o -> herds(o.value().type()) == herd).mapToInt(Weighted::weight).sum();
            Forms.odds(Forms.of(region).getOrDefault(id(w.value().type()), List.of()), place).forEach((form, share) -> out.merge((herd ? "herd " : "") + form, share * w.weight() / all, Double::sum));
        }
        return out;
    }

    /** Whether any region's chapter has this creature. */
    public static boolean regional(EntityType<?> type) { return Forms.regions().stream().anyMatch(r -> Forms.of(r).containsKey(id(type))); }

    private static String id(EntityType<?> type) { return BuiltInRegistries.ENTITY_TYPE.getKey(type).toString(); }
    private static boolean swims(EntityType<?> type) { return SpawnPlacements.getPlacementType(type) == SpawnPlacementTypes.IN_WATER; }
    /** Birds come in flocks of their own and the animals of the shore singly; the rest of the land animals come in herds. */
    private static boolean herds(EntityType<?> type) {
        String id = id(type);
        return type.getCategory() == MobCategory.CREATURE && !id.startsWith("birdsandflocks:") && !Forms.SHORE.contains(id);
    }
    /** Whether an animal of the region belongs at a spot whose biome doesn't list it. */
    private static boolean fits(Habitats habitats, EntityType<?> type, Key k) {
        boolean wet = swims(type) || Forms.SHORE.contains(id(type));
        if (k.spot == Spot.WATER) return wet;
        if (k.spot == Spot.SHORE && !herds(type)) return true;              // the green strip along water has a little of everything
        if (wet || habitats.brought.getOrDefault(k.region, Set.of()).contains(type)) return false;
        // No habitat of the region has it: those like one that has it somewhere else, or any at all.
        if (habitats.alike.getOrDefault(kind(k.biome), Set.of()).contains(type)) return true;
        return herds(type) && habitats.of.getOrDefault(k.region, Set.of()).stream().noneMatch(h -> habitats.alike.getOrDefault(h, Set.of()).contains(type));
    }

    private static WeightedList<SpawnerData> list(MinecraftServer server, Key k, int term) {
        Map<String, List<Forms.Form>> forms = Forms.of(k.region);
        Habitats habitats = habitats(server);
        Map<EntityType<?>, SpawnerData> who = new LinkedHashMap<>();
        Map<EntityType<?>, Double> weight = new HashMap<>();
        for (Weighted<SpawnerData> w : k.list.unwrap()) if (Home.present(forms.get(id(w.value().type())), k.place, term) > 0) {
            who.putIfAbsent(w.value().type(), w.value());
            weight.merge(w.value().type(), w.weight() * Math.min(1, Home.present(forms.get(id(w.value().type())), 0, term)), Double::sum);    // the last few of a kind are rarer
        }
        for (String id : new TreeSet<>(forms.keySet())) {
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getOptional(Identifier.parse(id)).orElse(null);
            if (type != null && type.getCategory() == k.category && Home.present(forms.get(id), k.place, term) > 0 && fits(habitats, type, k))
                who.putIfAbsent(type, habitats.groups.getOrDefault(type, new SpawnerData(type, 1, 2)));
        }
        // Herds are drawn apart from the rest.
        WeightedList.Builder<SpawnerData> out = WeightedList.builder();
        for (boolean herd : new boolean[]{true, false}) {
            List<EntityType<?>> all = who.keySet().stream().filter(t -> herds(t) == herd).toList();
            double[] w = Forms.floor(all.stream().mapToDouble(t -> weight.getOrDefault(t, 0.0) * Home.present(forms.get(id(t)), k.place, term) / Home.present(forms.get(id(t)), 0, term)).toArray(),
                    all.stream().mapToDouble(t -> Home.present(forms.get(id(t)), k.place, term)).toArray());
            for (int i = 0; i < w.length; i++) out.add(who.get(all.get(i)), (int) Math.ceil(10 * w[i]));
        }
        return out.build();
    }

    /**
     * What all biomes of the game say together. groups: how many of an animal come at a time, as most biomes have it. brought: the
     * animals some habitat of a region lists. alike: those listed by any biome of a kind, such as a shrubland. of: a region's kinds.
     */
    private record Habitats(Map<EntityType<?>, SpawnerData> groups, Map<Integer, Set<EntityType<?>>> brought, Map<String, Set<EntityType<?>>> alike, Map<Integer, Set<String>> of) {}

    private static Habitats habitats(MinecraftServer server) {
        Habitats known = all;
        if (known != null) return known;
        Map<EntityType<?>, Map<SpawnerData, Integer>> seen = new HashMap<>();
        known = new Habitats(new HashMap<>(), new HashMap<>(), new HashMap<>(), new HashMap<>());
        for (Holder<Biome> b : (Iterable<Holder.Reference<Biome>>) server.registryAccess().lookupOrThrow(Registries.BIOME).listElements()::iterator) {
            int region = eco(b);
            if (region > 0) known.of.computeIfAbsent(region, r -> new HashSet<>()).add(kind(b));
            for (MobCategory c : MobCategory.values()) for (Weighted<SpawnerData> w : b.value().getMobSettings().getMobs(c).unwrap()) {
                EntityType<?> type = w.value().type();
                seen.computeIfAbsent(type, t -> new HashMap<>()).merge(w.value(), 1, Integer::sum);
                known.alike.computeIfAbsent(kind(b), t -> new HashSet<>()).add(type);
                if (region > 0) known.brought.computeIfAbsent(region, r -> new HashSet<>()).add(type);
            }
        }
        for (var e : seen.entrySet()) known.groups.put(e.getKey(), e.getValue().entrySet().stream()
                .max(Map.Entry.<SpawnerData, Integer>comparingByValue().thenComparing(x -> -x.getKey().maxCount())).get().getKey());
        return all = known;
    }

    private static String path(Holder<Biome> biome) { return biome.unwrapKey().map(k -> k.identifier().toString()).orElse(""); }
    /** The region of a habitat of its own, "elysium:eco/429/terralith_shrubland_from_meadow", or 0. */
    private static int eco(Holder<Biome> biome) {
        String path = path(biome);
        return path.startsWith("elysium:eco/") ? Integer.parseInt(path.split("/")[1]) : 0;
    }
    /** "terralith_shrubland" for that one and for terralith:shrubland. */
    private static String kind(Holder<Biome> biome) {
        String path = path(biome);
        return path.startsWith("elysium:eco/") ? path.substring(path.lastIndexOf('/') + 1).split("_from_")[0] : path.replace(':', '_');
    }

    /** What herds may be at a place away from water. */
    static WeightedList<SpawnerData> herds(ServerLevel level, int x, int z, Holder<Biome> biome, WeightedList<SpawnerData> list) {
        int region = region(level, x, z);
        if (!Forms.written(region)) return list;
        return LISTS.computeIfAbsent(new Key(region, MobCategory.CREATURE, water(biome) ? Spot.WATER : Spot.LAND,
                Home.at(level, x, z, water(biome) ? Spot.WATER : Spot.LAND), biome, list), k -> list(level.getServer(), k, Calendar.now));
    }

    /**
     * The animals of the chapters that can't appear in any biome or season, "429 elysium_fauna:bass/rock_bass/429". Logged when the
     * server starts: the chapter and what spawns come from one list, so there should be none.
     */
    static List<String> lost(MinecraftServer server) {
        Map<Integer, List<Holder<Biome>>> land = new HashMap<>();
        List<Holder<Biome>> rivers = new ArrayList<>();
        server.registryAccess().lookupOrThrow(Registries.BIOME).listElements().forEach(b -> {
            if (eco(b) > 0) land.computeIfAbsent(eco(b), e -> new ArrayList<>()).add(b);
            else if (water(b) && !b.is(BiomeTags.IS_OCEAN)) rivers.add(b);
        });
        List<String> out = new ArrayList<>();
        for (int region : new TreeSet<>(Forms.regions())) {
            Set<String> can = new HashSet<>(Forms.SCENE);
            for (MobCategory c : MobCategory.values()) if (Spawns.ANIMALS.contains(c.getName())) for (Spot spot : Spot.values())
                for (Holder<Biome> b : spot == Spot.WATER ? rivers : land.getOrDefault(region, List.of()))
                    for (Weighted<SpawnerData> w : list(server, new Key(region, c, spot, 0, b, b.value().getMobSettings().getMobs(c)), Calendar.now).unwrap())
                        if (season.best(b, region, w.value().type()) > 0) can.add(id(w.value().type()));
            Set<String> missing = new TreeSet<>(), found = new HashSet<>();
            for (var e : Forms.of(region).entrySet()) for (Forms.Form f : e.getValue()) (can.contains(e.getKey()) && Calendar.ever(f) ? found : missing).add(f.id());
            missing.removeAll(found);
            for (String id : missing) out.add(region + " " + id);
        }
        return out;
    }

    private interface Season { double best(Holder<Biome> biome, int region, EntityType<?> type); }
    private static Season season = (biome, region, type) -> 1;

    /** Herds draw their animal from the biome's list themselves. In a class of its own: that mod is optional. */
    private static final class HerdRule {
        static void set() {
            season = elysium.seasonalspawns.SeasonalSpawns::bestChance;
            elysium.seasonalspawns.HerdSpawns.regional(new elysium.seasonalspawns.HerdSpawns.Regional() {
                @Override public WeightedList<SpawnerData> here(ServerLevel level, int x, int z, Holder<Biome> biome, WeightedList<SpawnerData> list) {
                    return ElysiumFauna.herds(level, x, z, biome, list);
                }
                @Override public int region(ServerLevel level, int x, int z) { return ElysiumFauna.region(level, x, z); }
                @Override public boolean herds(EntityType<?> type) { return !Forms.SHORE.contains(id(type)); }
            });
        }
    }

    private static final class Spawns {
        /** Modded categories with one creature each, such as rascals and glares, are no region's animals. */
        static final List<String> ANIMALS = List.of("creature", "ambient", "water_ambient", "water_creature", "axolotls", "wilderwild:butterfly", "wilderwild:firefly", "wilderwild:crab");
    }
}
