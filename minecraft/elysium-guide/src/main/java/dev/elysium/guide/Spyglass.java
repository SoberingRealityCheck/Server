package dev.elysium.guide;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.lang.reflect.Method;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Works out which recorded species a player is looking at through a spyglass. */
final class Spyglass {
    static final double RANGE = 96;

    /** distance to the target and the height (blocks) a photograph should take in, centred on the crosshair. */
    record Sighting(Guide.Species species, int eco, float distance, float extent) {}

    static Sighting look(ServerPlayer player, Progress progress) {
        Level level = player.level();
        Vec3 from = player.getEyePosition(), to = from.add(player.getViewVector(1).scale(RANGE));
        HitResult block = player.pick(RANGE, 1, false);
        double limit = block.getType() == HitResult.Type.MISS ? RANGE * RANGE : block.getLocation().distanceToSqr(from);
        EntityHitResult mob = ProjectileUtil.getEntityHitResult(player, from, to,
                new AABB(from, to).inflate(1), e -> e instanceof LivingEntity && !e.isSpectator() && !e.isInvisible(), limit);
        if (mob != null) return animal(level, mob.getEntity(), (float) from.distanceTo(mob.getLocation()));
        if (block instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK) return plant(level, hit.getBlockPos(), progress, (float) Math.sqrt(limit));
        return null;
    }

    private static Sighting animal(Level level, Entity e, float distance) {
        float extent = (float) Math.max(e.getBbWidth(), e.getBbHeight()) * 1.8f + 0.5f;
        int eco = Regions.at(level, e.getX(), e.getZ());
        Guide.Chapter chapter = Guide.CHAPTERS.get(eco);
        if (chapter == null) return null;
        String type = BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString();
        String skin = Guide.SKINS.get(variant(e));
        for (Guide.Species s : chapter.species())        // the exact skin first
            if (skin != null && s.id().equals(skin)) return new Sighting(s, eco, distance, extent);
        for (Guide.Species s : chapter.species())        // then the region's animal of this type
            if (type.equals(s.entity())) return new Sighting(s, eco, distance, extent);
        return null;
    }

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

    /**
     * Candidates are the region's plants built from the block in view. A tree must also have its own wood and
     * leaves around that block, so a bare leaf or log is matched by the whole tree. Ties go to a species the
     * player has not recorded, then to the commoner one.
     */
    private static Sighting plant(Level level, BlockPos pos, Progress progress, float distance) {
        int eco = Regions.at(level, pos.getX(), pos.getZ());
        Guide.Chapter chapter = Guide.CHAPTERS.get(eco);
        if (chapter == null) return null;
        String target = id(level, pos);
        Set<String> around = null;
        Guide.Species best = null;
        double bestScore = 0;
        for (Guide.Species s : chapter.species()) {
            if (s.animal()) continue;
            double score;
            if (s.blocks().contains(target)) {
                score = 1;
            } else if (s.wood().contains(target) || s.leaves().contains(target)) {
                if (around == null) around = around(level, pos, target);
                boolean wood = s.wood().stream().anyMatch(around::contains);
                boolean leaves = s.leaves().stream().anyMatch(around::contains);
                score = wood && leaves ? 3 : leaves ? 2 : 0;          // bare wood is a fence post or a house
            } else continue;
            if (score == 0) continue;
            score += (progress.species().containsKey(s.id()) ? 0 : 0.5) + Math.min(s.abundance(), 100) / 1000;
            if (score > bestScore) { best = s; bestScore = score; }
        }
        if (best == null) return null;
        float extent = best.wood().isEmpty() && best.leaves().isEmpty() ? 2.5f : treeExtent(level, pos, best);
        return new Sighting(best, eco, distance, extent);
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
        int up = target.endsWith("_leaves") ? 6 : 24;
        Set<String> out = new HashSet<>();
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-3, -6, -3), pos.offset(3, up, 3)))
            if (level.isLoaded(p)) out.add(id(level, p));
        return out;
    }

    private static String id(Level level, BlockPos pos) {
        return BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()).toString();
    }

    private Spyglass() {}
}
