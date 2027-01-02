package elysium.seasonalspawns;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import elysium.seasonalspawns.mixin.NaturalSpawnerAccessor;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.MobSpawnSettings.SpawnerData;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The part that touches the game. It stays thin on purpose. Every
 * decision about a number lives in Rules, which has no Minecraft in it.
 *
 * What it does, in order:
 *   1. Reads config/elysium-seasonal-spawns/*.rules at startup and on /reload.
 *   2. NaturalSpawnerMixin calls allows() each time the game has picked
 *      a land animal to spawn.
 *   3. allows() asks Ecliptic Seasons for the season, works out which biome
 *      groups the spot is in, asks Rules for a chance, and rolls.
 *   4. A failed roll cancels that one spawn. Nothing else changes.
 *   5. Land animals (not birds) go by HerdSpawns instead: rare, but in herds.
 *
 * Hack: this only filters picks the game already made. It cannot add an
 * animal, and it cannot push a chance above the pack's normal. To get
 * "more deer in autumn", lower everything else, or raise the base rate
 * with the min_animals_near_player gamerule.
 */
public final class SeasonalSpawns implements ModInitializer {

    public static final Logger LOGGER = LoggerFactory.getLogger("elysium-seasonal-spawns");
    private static final String CONFIG_FOLDER = "elysium-seasonal-spawns";

    private static volatile Rules rules = Rules.EMPTY;
    /** Null when there is no density.properties. Then nothing is thinned. */
    private static volatile Density density;
    /** On while a command samples the mix of a biome, which herds would hide. */
    private static boolean sampling;

    // World generation threads read these too. Both are cleared on every reload.
    private static final Map<Identifier, Set<String>> GROUPS_OF_BIOME = new ConcurrentHashMap<>();
    private static final Map<EntityType<?>, String> ID_OF_TYPE = new ConcurrentHashMap<>();
    /** animal id -> {allowed, vetoed}. For /seasonalspawns stats. */
    private static final Map<String, long[]> STATS = new TreeMap<>();

    @Override
    public void onInitialize() {
        reload();
        // The cap table reads every biome, so it waits until the server's registries and tags exist.
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            verifyCapHook();
            CapacityTable.rebuild(server, rules);
        });
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resources, success) -> {
            reload();
            CapacityTable.rebuild(server, rules);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> HerdSpawns.forget());
        CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, selection) -> registerCommands(dispatcher));
    }

    /**
     * Mixins are applied when a class first loads. The cap calculator would not load until
     * the first player walks around, so a broken cap hook would hide until then. Load it now.
     * If the hook is wrong the server stops here with a clear message, like the spawn hook does.
     */
    private static void verifyCapHook() {
        try {
            Class.forName("net.minecraft.world.level.LocalMobCapCalculator");
            Class<?> counts = Class.forName("net.minecraft.world.level.LocalMobCapCalculator$MobCounts");
            if (!elysium.seasonalspawns.mixin.MobCountsAccessor.class.isAssignableFrom(counts)) {
                throw new IllegalStateException("the MobCounts accessor was not applied");
            }
            LOGGER.info("Creature cap hook applied.");
        } catch (Throwable t) {
            LOGGER.error("The creature cap hook did not apply. Minecraft probably changed LocalMobCapCalculator.", t);
            throw new IllegalStateException("elysium-seasonal-spawns: creature cap hook failed", t);
        }
    }

    // ---- loading -------------------------------------------------------

    /** Returns true if the files loaded. On any mistake it logs every one and keeps the old rules. */
    static boolean reload() {
        Path dir = FabricLoader.getInstance().getConfigDir().resolve(CONFIG_FOLDER);
        if (!Files.isDirectory(dir)) {
            LOGGER.warn("No rules folder at {}. Seasonal spawns are off.", dir);
            return false;
        }
        RuleParser.Result result;
        try {
            result = RuleParser.parse(Table.readDir(dir));
        } catch (IOException e) {
            LOGGER.error("Could not read {}: {}", dir, e.toString());
            return false;
        }
        if (!result.errors().isEmpty()) {
            LOGGER.error("=== {} problem(s) in {}. Keeping the previous rules ({} animals). ===",
                    result.errors().size(), dir, rules.animals().size());
            result.errors().forEach(LOGGER::error);
            return false;
        }
        if (!loadDensity(dir)) {
            return false;
        }
        rules = result.rules();
        GROUPS_OF_BIOME.clear();
        ID_OF_TYPE.clear();
        LOGGER.info("Loaded {} sections, {} animals, {} biome groups from {}",
                rules.sections().size(), rules.animals().size(), rules.groups().size(), dir);
        return true;
    }

    // ---- the decision --------------------------------------------------

    /**
     * Which mob categories the rules may veto. Everything that is an animal, not a monster.
     * MONSTER and MISC (villagers, iron golems and the like) are left out on purpose.
     * Rules go by entity id, so an animal is covered whatever category its mod picked.
     * The biome-by-biome creature cap (CapacityTable) is a separate thing and stays CREATURE only.
     */
    public static boolean covers(MobCategory category) {
        return category != MobCategory.MONSTER && category != MobCategory.MISC;
    }

    /** Called by the mixin. True means go ahead with the spawn. */
    public static boolean allows(ServerLevel level, BlockPos pos, EntityType<?> type, MobCategory category,
                                 RandomSource random) {
        Density.Patch patch = patchAt(level, pos, category);
        if (patch != null && patch.quiet() && !sampling) {
            return false;
        }
        double chance = chanceAt(level, pos, type) * weightFactorAt(level, pos, type, category);
        if (chance >= 1.0) {
            return true;
        }
        boolean ok = random.nextDouble() < chance;
        STATS.computeIfAbsent(idOf(type), k -> new long[2])[ok ? 0 : 1]++;
        return ok;
    }

    // ---- density -------------------------------------------------------

    /**
     * Density thins the peaceful mobs of the Overworld. Unlike covers() it takes in the
     * categories that mods add, and leaves out only monsters and MISC. Other dimensions
     * are left alone: striders are how players cross the Nether's lava.
     */
    private static Density densityFor(ServerLevel level, MobCategory category) {
        boolean thinned = category != MobCategory.MONSTER && category != MobCategory.MISC
                && level.dimension() == Level.OVERWORLD;
        return thinned ? density : null;
    }

    /** How land animals are met in this level, or null when the plain rules apply to them. */
    static Herds herdsFor(ServerLevel level) {
        Density current = densityFor(level, MobCategory.CREATURE);
        return current == null || sampling ? null : current.herds();
    }

    private static Density.Patch patchAt(ServerLevel level, BlockPos pos, MobCategory category) {
        Density current = densityFor(level, category);
        return current == null ? null
                : current.patch(level.getSeed(), category.getName(), pos.getX(), pos.getZ(), level.getGameTime());
    }

    /** Called by NaturalSpawnerMixin. The listed group size, cut to what this patch allows. */
    public static int groupSize(ServerLevel level, BlockPos pos, SpawnerData animal, MobCategory category, int listed) {
        Herds herds = category == MobCategory.CREATURE ? herdsFor(level) : null;
        if (herds != null && HerdSpawns.covers(herds, animal.type())) {
            return Math.max(1, HerdSpawns.missing(level, herds, pos));
        }
        Density.Patch patch = patchAt(level, pos, category);
        return patch == null ? listed : Math.min(listed, patch.groupLimit());
    }

    /**
     * Called by NaturalSpawnerMixin with what the game picked at random for this spot. The answer
     * is what may spawn, if anything.
     */
    public static Optional<SpawnerData> pick(ServerLevel level, BlockPos pos, MobCategory category, SpawnerData picked,
                                             RandomSource random) {
        Herds herds = category == MobCategory.CREATURE ? herdsFor(level) : null;
        if (herds != null && HerdSpawns.covers(herds, picked.type())) {
            return HerdSpawns.pick(level, herds, pos, picked);
        }
        return allows(level, pos, picked.type(), category, random) ? Optional.of(picked) : Optional.empty();
    }

    /**
     * Called by NaturalSpawnerMixin when a new chunk places its first animals: the chance that it
     * places a group, asked again after each one. Runs on world generation threads.
     */
    public static float generationChance(ServerLevel level, Holder<Biome> biome, ChunkPos chunk, float listed) {
        Herds herds = herdsFor(level);
        if (herds != null && HerdSpawns.owed(level, herds, biome, chunk)) {
            return 1;
        }
        Density.Patch patch = patchAt(level, chunk.getMiddleBlockPosition(0), MobCategory.CREATURE);
        return patch != null && patch.quiet() ? 0 : listed;
    }

    /** Called by NaturalSpawnerMixin. How many animals a new chunk places in one go. */
    public static int generatedGroup(ServerLevel level, Holder<Biome> biome, ChunkPos chunk, SpawnerData animal, int listed) {
        Herds herds = herdsFor(level);
        if (herds != null && HerdSpawns.covers(herds, animal.type())) {
            return HerdSpawns.missing(level, herds, biome, chunk);
        }
        Density.Patch patch = patchAt(level, chunk.getMiddleBlockPosition(0), MobCategory.CREATURE);
        return patch == null ? listed : Math.min(listed, patch.groupLimit());
    }

    /**
     * Called by LocalMobCapCalculatorMixin: how many of a category this player's area may
     * hold, or -1 to use the game's own cap. A thinned cap never drops under 1.
     */
    public static double capFor(ServerPlayer player, MobCategory category) {
        double cap = category == MobCategory.CREATURE ? CapacityTable.capFor(player, rules) : -1;
        Density current = densityFor(player.level(), category);
        if (current == null) {
            return cap;
        }
        double base = cap < 0 ? category.getMaxInstancesPerChunk() : cap;
        return Math.max(1, base * current.category(category.getName()).scale());
    }

    private static boolean loadDensity(Path dir) {
        Path file = dir.resolve("density.properties");
        if (!Files.exists(file)) {
            density = null;
            return true;
        }
        Properties properties = new Properties();
        try (Reader in = Files.newBufferedReader(file)) {
            properties.load(in);
        } catch (IOException e) {
            LOGGER.error("Could not read {}: {}", file, e.toString());
            return false;
        }
        Density.Result result = Density.parse(properties);
        if (!result.errors().isEmpty()) {
            result.errors().forEach(error -> LOGGER.error("density.properties: {}", error));
            return false;
        }
        density = result.density();
        return true;
    }

    /**
     * The extra chance from a section's 'weight =' cap. Needs the weight this biome lists for the
     * animal, so it scans the biome's spawn list. Only animals with a cap pay for that scan.
     * 1.0 when there is no cap, or the biome does not list the animal (a structure spawn).
     */
    static double weightFactorAt(ServerLevel level, BlockPos pos, EntityType<?> type, MobCategory category) {
        Rules current = rules;
        String id = idOf(type);
        Rules.Section section = current.sectionOf(id);
        if (section == null || section.weight() == null) {
            return 1.0;
        }
        for (var w : level.getBiome(pos).value().getMobSettings().getMobs(category).unwrap()) {
            if (w.value().type() == type) {
                return current.weightFactor(id, w.weight());
            }
        }
        return 1.0;
    }

    /** 1.0 when no rule applies, or when the dimension has no seasons. */
    public static double chanceAt(ServerLevel level, BlockPos pos, EntityType<?> type) {
        Holder<Biome> biome = level.getBiome(pos);
        return chanceAt(level, biome, HerdSpawns.region(level, pos.getX(), pos.getZ(), biome), type);
    }

    private static double chanceAt(ServerLevel level, Holder<Biome> biome, int region, EntityType<?> type) {
        Rules current = rules;
        String id = idOf(type);
        if (current.sectionOf(id) == null || !Seasons.hasSeasons(level)) {
            return 1.0;
        }
        boolean tropical = Seasons.usesTropicalSeasons(biome, region);
        return current.chance(id, groupsOf(biome), tropical, Seasons.phase(level, tropical, region));
    }

    /** The best chance any season gives an animal in a biome: 0 for one that is switched off there. */
    public static double bestChance(Holder<Biome> biome, int region, EntityType<?> type) {
        Rules current = rules;
        boolean tropical = Seasons.usesTropicalSeasons(biome, region);
        double best = 0;
        for (int phase = 0; phase < (tropical ? Rules.TROPICAL_SEASONS : Rules.SEASONS).size(); phase++) {
            best = Math.max(best, current.chance(idOf(type), groupsOf(biome), tropical, phase));
        }
        return best;
    }

    /** The weight an animal has in a biome right now: as listed, held to its cap, times its season's chance. */
    static double weightNow(ServerLevel level, Holder<Biome> biome, int region, EntityType<?> type, int listed) {
        return listed * rules.weightFactor(idOf(type), listed) * chanceAt(level, biome, region, type);
    }

    static String idOfType(EntityType<?> type) {
        return idOf(type);
    }

    private static String idOf(EntityType<?> type) {
        return ID_OF_TYPE.computeIfAbsent(type, t -> BuiltInRegistries.ENTITY_TYPE.getKey(t).toString());
    }

    private static Set<String> groupsOf(Holder<Biome> biome) {
        Identifier key = biome.unwrapKey().map(ResourceKey::identifier).orElse(null);
        if (key == null) {
            return Set.of(); // an inline biome with no registry name. Only 'any' rows can match it.
        }
        return GROUPS_OF_BIOME.computeIfAbsent(key, k -> computeGroups(biome));
    }

    static Set<String> computeGroups(Holder<Biome> biome) {
        Set<String> found = new HashSet<>();
        for (Rules.Group group : rules.groups().values()) {
            for (String matcher : group.matchers()) {
                boolean hit = matcher.startsWith("#")
                        ? biome.is(TagKey.create(Registries.BIOME, Identifier.parse(matcher.substring(1))))
                        : biome.is(Identifier.parse(matcher));
                if (hit) {
                    found.add(group.name());
                    break;
                }
            }
        }
        return found;
    }

    // ---- commands ------------------------------------------------------

    private static void registerCommands(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("seasonalspawns")
                .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                .then(Commands.literal("here").executes(c -> say(c.getSource(), here(c.getSource()))))
                .then(Commands.literal("stats").executes(c -> say(c.getSource(), stats())))
                .then(Commands.literal("audit").executes(c -> say(c.getSource(), audit(c.getSource()))))
                .then(Commands.literal("animals").executes(c -> say(c.getSource(), animals(c.getSource()))))
                .then(Commands.literal("sample")
                        .executes(c -> say(c.getSource(), sample(c.getSource(), 1000, MobCategory.CREATURE)))
                        .then(Commands.argument("count", IntegerArgumentType.integer(1, 20000))
                                .executes(c -> say(c.getSource(),
                                        sample(c.getSource(), IntegerArgumentType.getInteger(c, "count"),
                                                MobCategory.CREATURE)))
                                // category is the game's own name: creature, ambient, water_creature,
                                // water_ambient, underground_water_creature, axolotls
                                .then(Commands.argument("category", StringArgumentType.word())
                                        .executes(c -> say(c.getSource(),
                                                sample(c.getSource(), IntegerArgumentType.getInteger(c, "count"),
                                                        categoryNamed(StringArgumentType.getString(c, "category"))))))))
                .then(Commands.literal("shares").executes(c -> say(c.getSource(), shares(c.getSource()))))
                .then(Commands.literal("capacity").executes(c -> say(c.getSource(), capacity())))
                .then(Commands.literal("reload").executes(c -> {
                    boolean ok = reload();
                    if (ok) {
                        CapacityTable.rebuild(c.getSource().getServer(), rules);
                    }
                    return say(c.getSource(), List.of(ok
                            ? "Reloaded " + rules.animals().size() + " animals."
                            : "Reload failed. Kept the old rules. The problems are in the server log."));
                })));
    }

    private static int say(CommandSourceStack source, List<String> lines) {
        for (String line : lines) {
            source.sendSuccess(() -> Component.literal(line), false);
        }
        return lines.size();
    }

    /** What the rules say at the sender's feet. The main tuning tool. */
    private static List<String> here(CommandSourceStack source) {
        ServerLevel level = source.getLevel();
        BlockPos pos = BlockPos.containing(source.getPosition());
        List<String> out = new java.util.ArrayList<>();
        if (!Seasons.hasSeasons(level)) {
            out.add("This dimension has no seasons, so no rule applies here.");
            return out;
        }
        Holder<Biome> biome = level.getBiome(pos);
        int region = HerdSpawns.region(level, pos.getX(), pos.getZ(), biome);
        boolean tropical = Seasons.usesTropicalSeasons(biome, region);
        int phase = Seasons.phase(level, tropical, region);
        String phaseName = tropical ? Rules.TROPICAL_SEASONS.get(phase) : Rules.SEASONS.get(phase);
        out.add((tropical ? "Tropical biome, " : "Standard biome, ") + phaseName + ". Biome: "
                + biome.unwrapKey().map(k -> k.identifier().toString()).orElse("(unnamed)"));
        out.add("Groups: " + String.join(", ", new java.util.TreeSet<>(groupsOf(biome))));
        out.add("Chance a picked spawn goes ahead (1.00 is normal). Only animals that differ:");
        int shown = 0;
        for (String animal : new java.util.TreeSet<>(rules.animals())) {
            double c = rules.chance(animal, groupsOf(biome), tropical, phase);
            if (c < 1.0) {
                Rules.Section s = rules.sectionOf(animal);
                out.add(String.format("  %-34s %.2f   [%s, %s]", animal, c, s.name(), s.confidence().name().toLowerCase()));
                shown++;
            }
        }
        if (shown == 0) {
            out.add("  (none. Every animal is at 1.00 here)");
        }
        out.addAll(capHere(source, level, pos));
        out.add(HerdSpawns.nearest(level, pos));
        return out;
    }

    /** The land-animal cap at the sender's spot, and how many animals are near. */
    private static List<String> capHere(CommandSourceStack source, ServerLevel level, BlockPos pos) {
        List<String> out = new java.util.ArrayList<>();
        if (!CapacityTable.enabled()) {
            out.add("Creature cap: off (no [capacity] section). The game's own cap applies.");
            return out;
        }
        int base = MobCategory.CREATURE.getMaxInstancesPerChunk();
        double area = CapacityTable.areaFraction(level, pos);
        if (area < 0) {
            out.add("Creature cap: no land around here, so the game's own cap (" + base + ") applies.");
            return out;
        }
        double floor = rules.capacity().floor();
        double cap = Capacity.cap(base, area, floor);
        var near = level.getEntitiesOfClass(net.minecraft.world.entity.Mob.class,
                new net.minecraft.world.phys.AABB(pos).inflate(128),
                m -> m.getType().getCategory() == MobCategory.CREATURE
                        && !m.isPersistenceRequired() && !m.requiresCustomPersistence());
        out.add(String.format("Creature cap here: %.1f of a base %d (area average %.2f of the reference, floor %.0f). "
                + "Animals counted within 128 blocks: %d.", cap, base, area, floor, near.size()));
        return out;
    }

    /** The whole table goes to the server log. The chat gets the reference and the extremes. */
    private static List<String> capacity() {
        List<String> out = new java.util.ArrayList<>();
        if (!CapacityTable.enabled()) {
            out.add("Creature cap is off. Add a [capacity] section to capacity.rules to turn it on.");
            return out;
        }
        Rules.CapacitySettings s = rules.capacity();
        out.add(CapacityTable.referenceNote());
        out.add(String.format("Base cap %d (from Respawning Animals). Lowest cap %.0f.",
                MobCategory.CREATURE.getMaxInstancesPerChunk(), s.floor()));
        List<String> lines = CapacityTable.lines();
        LOGGER.info("--- creature cap table: biome, fraction of the reference by season ---");
        lines.forEach(LOGGER::info);
        out.add(lines.size() + " land biomes. Richest five, then poorest five (fractions of the reference):");
        for (int i = 0; i < Math.min(5, lines.size()); i++) {
            out.add("  " + lines.get(i));
        }
        out.add("  ...");
        for (int i = Math.max(5, lines.size() - 5); i < lines.size(); i++) {
            out.add("  " + lines.get(i));
        }
        out.add("The full list is in the server log.");
        return out;
    }

    /**
     * Asks the game's own picker for a land animal many times at the sender's feet,
     * with the rules switched on, and shows what came out. This is the mix the
     * spawner would try here right now. A pick the rules vetoed counts as "none".
     * Samples add to /seasonalspawns stats.
     */
    private static List<String> sample(CommandSourceStack source, int count, MobCategory category) {
        ServerLevel level = source.getLevel();
        BlockPos pos = BlockPos.containing(source.getPosition());
        Map<String, Integer> seen = tally(level, pos, category, count);
        List<String> out = new java.util.ArrayList<>();
        out.add(count + " " + category.getName() + " picks at " + pos.toShortString() + ":");
        seen.entrySet().stream()
                .sorted((a, b) -> b.getValue() - a.getValue())
                .forEach(e -> out.add(String.format("  %-40s %5d  %4.1f%%", e.getKey(), e.getValue(),
                        100.0 * e.getValue() / count)));
        return out;
    }

    /** How often each animal comes out of so many picks at a place, this season. Herds and quiet patches are left out, which would hide the mix. */
    public static Map<String, Integer> tally(ServerLevel level, BlockPos pos, MobCategory category, int count) {
        Map<String, Integer> seen = new TreeMap<>();
        sampling = true;
        for (int i = 0; i < count; i++) {
            var picked = NaturalSpawnerAccessor.elysium$pick(level, level.structureManager(),
                    level.getChunkSource().getGenerator(), category, level.getRandom(), pos);
            seen.merge(picked.map(p -> idOf(p.type())).orElse("(nothing: vetoed, or no animals here)"), 1, Integer::sum);
        }
        sampling = false;
        return seen;
    }

    /** The category with this game name, or CREATURE if there is none (a typo should not crash). */
    private static MobCategory categoryNamed(String name) {
        for (MobCategory c : MobCategory.values()) {
            if (c.getName().equalsIgnoreCase(name)) {
                return c;
            }
        }
        return MobCategory.CREATURE;
    }

    /**
     * Every animal that appears in any biome's spawn list, by category, and whether a rule
     * covers it. This is the "what did I miss" tool. The full list goes to the server log.
     * It only sees animals that spawn by biome. Structure-only spawns do not show up.
     */
    private static List<String> animals(CommandSourceStack source) {
        var biomes = source.getServer().registryAccess().lookupOrThrow(Registries.BIOME);
        Map<String, Map<String, Integer>> byCategory = new TreeMap<>();
        for (Holder.Reference<Biome> holder : (Iterable<Holder.Reference<Biome>>) biomes.listElements()::iterator) {
            for (MobCategory category : MobCategory.values()) {
                if (!covers(category)) {
                    continue;
                }
                for (var w : holder.value().getMobSettings().getMobs(category).unwrap()) {
                    byCategory.computeIfAbsent(category.getName(), k -> new TreeMap<>())
                            .merge(idOf(w.value().type()), 1, Integer::sum);
                }
            }
        }
        List<String> out = new java.util.ArrayList<>();
        int unruled = 0;
        LOGGER.info("--- animals in biome spawn lists: category, id, biomes it spawns in, rule? ---");
        for (var cat : byCategory.entrySet()) {
            for (var e : cat.getValue().entrySet()) {
                boolean ruled = rules.sectionOf(e.getKey()) != null;
                if (!ruled) {
                    unruled++;
                }
                LOGGER.info("{} {} in {} biomes {}", cat.getKey(), e.getKey(), e.getValue(),
                        ruled ? "[rule]" : "[NO RULE]");
            }
            out.add(String.format("%-28s %3d animals", cat.getKey(), cat.getValue().size()));
        }
        out.add(unruled + " have no rule. The full list is in the server log.");
        return out;
    }

    /**
     * Writes one CSV row for every animal, biome and season, with the numbers the spawner uses:
     * the weight the biome lists, the weight after a 'weight =' cap, the average group size, and
     * the seasonal chance. Nothing is worked out here. dev/shares.py turns the file into shares,
     * a heatmap and an outlier list. Keeping the maths out of the game means a human can redo it
     * in a spreadsheet.
     *
     * Hack: every biome counts the same, however much of the world it covers. Biomes from the
     * Nether and End are in the file too (the python script drops the ones without seasons).
     */
    private static List<String> shares(CommandSourceStack source) {
        var biomes = source.getServer().registryAccess().lookupOrThrow(Registries.BIOME);
        Path out = FabricLoader.getInstance().getGameDir().resolve("seasonal-spawns-shares.csv");
        StringBuilder csv = new StringBuilder(
                "category,biome,tropical,season,animal,weight_listed,weight_capped,mean_group,chance\n");
        int rows = 0;
        for (Holder.Reference<Biome> holder : (Iterable<Holder.Reference<Biome>>) biomes.listElements()::iterator) {
            Set<String> groups = computeGroups(holder);
            boolean tropical = Seasons.usesTropicalSeasons(holder);
            List<String> names = tropical ? Rules.TROPICAL_SEASONS : Rules.SEASONS;
            for (MobCategory category : MobCategory.values()) {
                if (!covers(category)) {
                    continue;
                }
                for (var w : holder.value().getMobSettings().getMobs(category).unwrap()) {
                    String id = idOf(w.value().type());
                    double group = (w.value().minCount() + w.value().maxCount()) / 2.0;
                    for (int p = 0; p < names.size(); p++) {
                        csv.append(String.format("%s,%s,%s,%s,%s,%d,%d,%.2f,%.3f%n", category.getName(),
                                holder.key().identifier(), tropical, names.get(p), id, w.weight(),
                                rules.cappedWeight(id, w.weight()), group,
                                rules.chance(id, groups, tropical, p)));
                        rows++;
                    }
                }
            }
        }
        try {
            Files.writeString(out, csv.toString());
        } catch (IOException e) {
            return List.of("Could not write " + out + ": " + e);
        }
        return List.of("Wrote " + rows + " rows to " + out,
                "Next: python3 dev/shares.py " + out);
    }

    private static List<String> stats() {
        List<String> out = new java.util.ArrayList<>();
        out.add("Spawns the rules decided on since startup (allowed / vetoed):");
        if (STATS.isEmpty()) {
            out.add("  (none yet)");
        }
        STATS.forEach((animal, n) -> out.add(String.format("  %-34s %6d / %-6d  (%.0f%% allowed)",
                animal, n[0], n[1], 100.0 * n[0] / Math.max(1, n[0] + n[1]))));
        return out;
    }

    /** Lists every biome and its groups to the server log. Shows biomes no group covers. */
    private static List<String> audit(CommandSourceStack source) {
        var biomes = source.getServer().registryAccess().lookupOrThrow(Registries.BIOME);
        int uncovered = 0;
        int total = 0;
        LOGGER.info("--- biome audit: biome -> groups ---");
        for (Holder.Reference<Biome> holder : (Iterable<Holder.Reference<Biome>>) biomes.listElements()::iterator) {
            Set<String> groups = new java.util.TreeSet<>(computeGroups(holder));
            total++;
            if (groups.isEmpty()) {
                uncovered++;
            }
            LOGGER.info("{} -> {}{}", holder.key().identifier(), groups.isEmpty() ? "(none)" : groups,
                    Seasons.usesTropicalSeasons(holder) ? "  [tropical]" : "");
        }
        return List.of(total + " biomes. " + uncovered + " are in no group (only 'any' rows reach them).",
                "The full list is in the server log.");
    }
}
