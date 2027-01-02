package dev.elysium.guide;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BambooStalkBlock;
import net.minecraft.world.level.block.BaseCoralPlantTypeBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CactusBlock;
import net.minecraft.world.level.block.ChorusPlantBlock;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.GlowLichenBlock;
import net.minecraft.world.level.block.GrowingPlantBlock;
import net.minecraft.world.level.block.HangingMossBlock;
import net.minecraft.world.level.block.SporeBlossomBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.VegetationBlock;
import net.minecraft.world.level.block.VineBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Works out which species a player is looking at through a spyglass. Aiming is forgiving: an animal counts if it is
 * within a few degrees of the crosshair beyond its own size, a plant if any of a bundle of rays passes through it, and
 * only solid blocks hide things. Grass, flowers and leaves in front are looked through.
 */
public final class Spyglass {
    public static final double RANGE = 128;
    /** How far off the crosshair an animal's edge may be, and how much further for the one already being watched. */
    public static final double AIM = Math.toRadians(2.2);
    private static final double STICK = Math.toRadians(1.2);
    /** Rings of plant rays around the crosshair, eight to a ring after the middle one. */
    private static final double[] RINGS = {0, Math.toRadians(0.8), Math.toRadians(1.8)};

    /**
     * A thing in view. entity is its network id, -1 for a plant, or DRAWN for a creature that is only drawn on the player's screen. point and size (half its width, blocks) place the
     * on-screen marker; extent is the height in blocks a photograph should take in around the point.
     */
    static final int DRAWN = -2;

    record Sighting(Guide.Species species, int eco, float distance, float extent, int entity, Vec3 point, float size) {}

    static Sighting look(ServerPlayer player, Progress progress, Sighting held, Net.Glimpse glimpse) {
        Level level = player.level();
        Vec3 from = player.getEyePosition(), aim = player.getViewVector(1);

        Entity animal = null;
        double off = Double.MAX_VALUE;
        double best = Double.MAX_VALUE;
        for (Entity e : level.getEntities(player, new AABB(from, from.add(aim.scale(RANGE))).inflate(8), Spyglass::wildlife)) {
            AABB box = e.getBoundingBox();
            Vec3 to = box.getCenter().subtract(from);
            double d = to.length();
            if (d < 0.5 || d > RANGE) continue;
            double angle = Math.acos(Math.max(-1, Math.min(1, aim.dot(to) / d)));
            double outside = Math.max(0, angle - Math.atan(0.5 * Math.max(box.getXsize(), box.getYsize()) / d));
            boolean same = held != null && held.entity() == e.getId();
            if (outside > AIM + (same ? STICK : 0)) continue;
            double score = outside + 0.15 * angle - (same ? STICK : 0);
            if (score >= best || !visible(level, from, e)) continue;
            animal = e;
            best = score;
            off = outside;
        }

        Sighting seenAnimal = animal == null ? null : animal(player, animal);
        Sighting drawn = glimpse == null ? null : drawn(player, glimpse);
        if (drawn != null) {
            double angle = Math.acos(Math.max(-1, Math.min(1, aim.dot(drawn.point().subtract(from)) / drawn.distance())));
            double outside = Math.max(0, angle - Math.atan(glimpse.size() / drawn.distance()));
            boolean same = held != null && held.species().id().equals(drawn.species().id());
            if (outside <= AIM + STICK && outside + 0.15 * angle - (same ? STICK : 0) < best) {
                seenAnimal = drawn;
                off = outside;
            }
        }
        if (seenAnimal != null && off == 0) return seenAnimal;
        Sighting plant = plant(player, progress, from, aim, held);
        if (seenAnimal == null) return plant;
        // Someone still studying this animal is not looking at the bush in front of it.
        if (held != null && held.entity() != -1 && held.species().id().equals(seenAnimal.species().id())
                && (Study.of(seenAnimal.species()).parts() & ~progress.parts(seenAnimal.species().id())) != 0) return seenAnimal;
        // A plant squarely under the crosshair that is still unrecorded beats an animal already recorded off to one side.
        if (plant != null && progress.species().containsKey(seenAnimal.species().id())
                && !progress.species().containsKey(plant.species().id())) return plant;
        return seenAnimal;
    }

    /** Creatures of any mod, monsters and machines too, plus whatever the guide has a page for. */
    private static boolean wildlife(Entity e) {
        if (!e.isAlive() || e.isSpectator() || e.isInvisible()) return false;
        if (Study.alias(e.getType()) != null) return true;
        if (!(e instanceof Mob) && forms.apply(e) != null) return true;        // a flock passing over
        String type = type(e);
        return !Guide.unseen(type) && (e instanceof Mob || Guide.general(type) != null || Guide.listsEntity(type));
    }

    private static boolean visible(Level level, Vec3 from, Entity e) {
        AABB box = e.getBoundingBox();
        Vec3 centre = box.getCenter();
        return clear(level, from, centre) || clear(level, from, e.getEyePosition())
                || clear(level, from, new Vec3(centre.x, box.maxY, centre.z));
    }

    /** Whether only things that can be looked through lie between two points. */
    public static boolean clear(Level level, Vec3 from, Vec3 to) {
        return BlockGetter.traverseBlocks(from, to, level, (l, pos) ->
                !l.isLoaded(pos) || l.getBlockState(pos).isSolidRender() ? Boolean.FALSE : null, l -> Boolean.TRUE);
    }

    private static Function<Entity, String> forms = e -> null;

    /** For elysium_fauna: names the regional animal an entity is, by the id of its page, or null. */
    public static void forms(Function<Entity, String> form) { forms = form; }

    private static Sighting animal(ServerPlayer player, Entity e) {
        Level level = player.level();
        AABB box = e.getBoundingBox();
        double size = Math.max(box.getXsize(), box.getYsize());
        float extent = (float) size * 1.8f + 0.5f;
        float distance = (float) player.getEyePosition().distanceTo(box.getCenter());
        int eco = Regions.at(level, e.getX(), e.getZ());
        if (eco == 0) eco = Regions.at(level, player.getX(), player.getZ());
        Study.Alias alias = Study.alias(e.getType());
        String type = alias == null ? type(e) : alias.entity(), skin = skin(e);

        String form = forms.apply(e);
        Guide.Species s = form == null ? null : Locals.page(form);                  // the animal of the region it was born in
        if (s == null && skin != null) s = Guide.find(Guide.CHAPTERS.get(eco), skin, null);
        if (s == null && skin != null)                                              // a stray from another region is still itself
            for (Guide.Chapter c : Guide.CHAPTERS.values()) if ((s = Guide.find(c, skin, null)) != null) break;
        if (s == null) s = Guide.find(Guide.CHAPTERS.get(eco), null, type);         // the region's own page for the type first
        if (s == null)
            s = Guide.general(type);                                                // then the creature's own
        if (s == null)
            for (Guide.Chapter c : Guide.CHAPTERS.values()) if ((s = Guide.find(c, null, type)) != null) break;
        if (s == null) s = Guide.unlisted(type);                                    // no page: still worth recording
        return new Sighting(s, eco, distance, extent, e.getId(), box.getCenter(), (float) size / 2);
    }

    /** A creature another mod only draws on the player's own screen, where that player's game says it is. */
    private static Sighting drawn(ServerPlayer player, Net.Glimpse glimpse) {
        Guide.Species s = Guide.general(glimpse.species());
        String local = s == null ? null : Locals.stray(glimpse.species(), Regions.at(player.level(), glimpse.point().x, glimpse.point().z));
        if (local != null) s = Locals.page(local);
        Vec3 from = player.getEyePosition();
        double d = from.distanceTo(glimpse.point());
        if (s == null || !(d > 0.5 && d < RANGE) || !(glimpse.size() > 0 && glimpse.size() < 3) || !clear(player.level(), from, glimpse.point())) return null;
        int eco = Regions.at(player.level(), glimpse.point().x, glimpse.point().z);
        return new Sighting(s, eco, (float) d, glimpse.size() * 3.6f + 0.5f, DRAWN, glimpse.point(), glimpse.size());
    }

    /** The species id of the regional skin an animal wears, or null. */
    static String skin(Entity e) {
        Study.Alias alias = Study.alias(e.getType());
        return alias == null ? Guide.SKINS.get(variant(e)) : alias.species();
    }

    static String type(Entity e) { return BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString(); }

    /** The regional skin an animal wears: Naturalist's variant name, or the vanilla variant of cows, pigs and wolves. */
    private static String variant(Entity e) {
        for (var type : List.of(DataComponents.COW_VARIANT, DataComponents.PIG_VARIANT, DataComponents.WOLF_VARIANT)) {
            var holder = e.get(type);
            if (holder != null) return holder.unwrapKey().map(k -> k.identifier().toString()).orElse(null);
        }
        try {
            Method m = e.getClass().getMethod("getVariantString");     // by reflection: the guide runs without Naturalist
            return (String) m.invoke(e);
        } catch (ReflectiveOperationException ex) {
            return null;
        }
    }

    // ---- plants

    private record Found(Guide.Species species, int eco, BlockPos pos, double score) {}

    /** One look's memory, so a tree crossed by many rays is only examined once. */
    private static final class Search {
        final Level level;
        final Progress progress;
        final Sighting held;
        final int here;
        final Set<BlockPos> seen = new HashSet<>();
        final Map<String, Set<String>> around = new HashMap<>();
        Found best;

        Search(Level level, Progress progress, Sighting held, int here) {
            this.level = level;
            this.progress = progress;
            this.held = held;
            this.here = here;
        }
    }

    private static Sighting plant(ServerPlayer player, Progress progress, Vec3 from, Vec3 aim, Sighting held) {
        Level level = player.level();
        Search search = new Search(level, progress, held, Regions.at(level, player.getX(), player.getZ()));
        Vec3 right = aim.cross(new Vec3(0, 1, 0));
        right = right.lengthSqr() < 1e-6 ? new Vec3(1, 0, 0) : right.normalize();
        Vec3 up = right.cross(aim);
        for (int ring = 0; ring < RINGS.length; ring++) {
            for (int i = 0; i < (ring == 0 ? 1 : 8); i++) {
                double turn = i * Math.PI / 4, spread = Math.tan(RINGS[ring]);
                Vec3 dir = aim.add(right.scale(Math.cos(turn) * spread)).add(up.scale(Math.sin(turn) * spread)).normalize();
                ray(search, from, from.add(dir.scale(RANGE)), ring);
            }
        }
        Found f = search.best;
        if (f == null) return null;
        Guide.Species s = f.species();
        boolean tree = !s.wood().isEmpty() || !s.leaves().isEmpty();
        float extent = tree ? treeExtent(level, f.pos(), s) : 2.5f;
        Vec3 point = Vec3.atCenterOf(f.pos()).add(0, tree ? 0 : -0.15, 0);      // flowers sit low in their block
        return new Sighting(s, f.eco(), (float) from.distanceTo(point), extent, -1, point, tree ? 1.2f : 0.45f);
    }

    private static void ray(Search search, Vec3 from, Vec3 to, int ring) {
        int[] hits = {0};
        BlockGetter.traverseBlocks(from, to, search.level, (level, pos) -> {
            if (!level.isLoaded(pos)) return Boolean.TRUE;
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) return null;
            if (consider(search, pos.immutable(), ring, hits[0])) hits[0]++;
            if (!state.isSolidRender()) return hits[0] >= 3 ? Boolean.TRUE : null;
            // Solid ground ends the ray. From far off the crosshair easily lands just under a small plant.
            consider(search, pos.above(), ring, hits[0]);
            return Boolean.TRUE;
        }, level -> Boolean.TRUE);
    }

    /**
     * Matches one block against the region's plants. A tree must also have its own wood and leaves around the block, so a
     * bare leaf or log is matched by the whole tree. Ties go to a species not yet recorded, then to the commoner one.
     */
    private static boolean consider(Search search, BlockPos pos, int ring, int depth) {
        Level level = search.level;
        if (!level.isLoaded(pos) || level.getBlockState(pos).isAir()) return false;
        int eco = Regions.at(level, pos.getX(), pos.getZ());
        if (eco == 0) eco = search.here;
        Guide.Chapter chapter = Guide.CHAPTERS.get(eco);
        String target = id(level, pos);
        if (chapter == null || !chapter.plantBlocks().contains(target)) {
            // None of the region's species, but a plant all the same: a crop, a flower somebody planted, a water weed.
            if (!wild(level.getBlockState(pos).getBlock()) || Guide.unseen(target) || !search.seen.add(pos)) return false;
            Guide.Species s = Guide.plant(target);
            double score = 0.5 + score(search, s, ring, depth);
            if (search.best == null || score < search.best.score()) search.best = new Found(s, eco, pos, score);
            return true;
        }
        if (!search.seen.add(pos)) return false;
        boolean matched = false;
        for (Guide.Species s : chapter.species()) {
            if (s.animal()) continue;
            int strength;
            if (s.blocks().contains(target)) {
                strength = 1;
            } else if (s.wood().contains(target) || s.leaves().contains(target)) {
                // one survey per 4-block cube and block is enough
                Set<String> around = search.around.computeIfAbsent(
                        target + (pos.getX() >> 2) + "," + (pos.getY() >> 2) + "," + (pos.getZ() >> 2), k -> around(level, pos, target));
                boolean wood = s.wood().stream().anyMatch(around::contains);
                boolean leaves = s.leaves().stream().anyMatch(around::contains);
                strength = wood && leaves ? 3 : leaves ? 2 : s.leaves().isEmpty() ? 1 : 0;      // bare wood is a fence post or a house, or a dead tree
            } else continue;
            if (strength == 0) continue;
            matched = true;
            double score = score(search, s, ring, depth) - strength * 0.1;
            if (search.best == null || score < search.best.score()) search.best = new Found(s, eco, pos, score);
        }
        return matched;
    }

    private static double score(Search search, Guide.Species s, int ring, int depth) {
        return ring * 2 + depth * 0.3 - Math.min(s.abundance(), 100) / 1000
                + (search.progress.species().containsKey(s.id()) ? 1 : 0)
                - (search.held != null && search.held.species().id().equals(s.id()) ? 1.5 : 0);
    }

    /** Any mod's plants, told by the kind of block. Leaves are left out: a tree is known by its region's species. */
    private static boolean wild(Block b) {
        return b instanceof VegetationBlock || b instanceof GrowingPlantBlock || b instanceof CactusBlock || b instanceof SugarCaneBlock
                || b instanceof BambooStalkBlock || b instanceof VineBlock || b instanceof BaseCoralPlantTypeBlock || b instanceof CocoaBlock
                || b instanceof SporeBlossomBlock || b instanceof HangingMossBlock || b instanceof ChorusPlantBlock || b instanceof GlowLichenBlock;
    }

    /** Twice the longer reach from the block in view to the top or foot of the tree around it. */
    private static float treeExtent(Level level, BlockPos pos, Guide.Species s) {
        int up = 0, down = 0;
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-3, -24, -3), pos.offset(3, 30, 3))) {
            if (!level.isLoaded(p)) continue;
            String b = id(level, p);
            if (!s.wood().contains(b) && !s.leaves().contains(b)) continue;
            up = Math.max(up, p.getY() - pos.getY());
            down = Math.max(down, pos.getY() - p.getY());
        }
        return Math.min(48, Math.max(6, 2 * Math.max(up, down) + 3));
    }

    /** The blocks near the one in view. A tall tree's bare trunk can be far below its crown, so wood looks higher. */
    private static Set<String> around(Level level, BlockPos pos, String target) {
        int up = target.endsWith("_leaves") || target.endsWith("_fronds") ? 6 : 24;
        Set<String> out = new HashSet<>();
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-3, -6, -3), pos.offset(3, up, 3)))
            if (level.isLoaded(p)) out.add(id(level, p));
        return out;
    }

    private static final Map<Block, String> IDS = new HashMap<>();

    private static String id(Level level, BlockPos pos) {
        return IDS.computeIfAbsent(level.getBlockState(pos).getBlock(), b -> BuiltInRegistries.BLOCK.getKey(b).toString());
    }

    private Spyglass() {}
}
