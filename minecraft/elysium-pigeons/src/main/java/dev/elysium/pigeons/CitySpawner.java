package dev.elysium.pigeons;

import dev.birdsandflocks.variant.fabric.mc26_2.bird.SmallBird;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;

import java.util.ArrayList;
import java.util.List;

/**
 * Now and then puts a small flock of pigeons on a rooftop near a player in a ruined city (see {@link City}). They are meant to
 * be an occasional find: few per area, and nearly always on a roof well above the street. Pigeons with no player
 * nearby are removed, so a city never fills up with saved birds.
 */
public final class CitySpawner {
    private CitySpawner() {}

    /** Every INTERVAL ticks each player has a CHANCE of getting a new flock, while fewer than CAP are around. */
    private static final int INTERVAL = 200;
    private static final float CHANCE = 0.25f;
    private static final int COLUMNS = 48, MIN_DIST = 24, MAX_DIST = 64;
    private static final int COUNT_RADIUS = 96, CAP = 6, DESPAWN_DIST = 128;
    private static final int FLOCK_MIN = 2, FLOCK_MAX = 4;
    /** A roof is the top of a column at least this far above the ground, or above the lowest sampled column where that is unknown. */
    private static final int ROOF_HEIGHT = 12;
    /** Share of flocks that may sit anywhere with footing, street and upper floors included. */
    private static final float STRAY = 0.05f;

    static void tick(ServerLevel level) {
        if (level.getGameTime() % INTERVAL != 0 || !level.tickRateManager().runsNormally()) return;
        cull(level);
        if (!level.getGameRules().get(GameRules.SPAWN_MOBS)) return;
        for (ServerPlayer player : level.players())
            if (!player.isSpectator() && level.getRandom().nextFloat() < CHANCE) trySpawn(level, player);
    }

    private static void cull(ServerLevel level) {
        List<SmallBird> gone = new ArrayList<>();
        for (Entity e : level.getAllEntities()) {
            if (e == null || e.getType() != ElysiumPigeons.PIGEON || e.hasCustomName()) continue;
            boolean near = false;
            for (ServerPlayer p : level.players())
                if (Math.hypot(p.getX() - e.getX(), p.getZ() - e.getZ()) < DESPAWN_DIST) { near = true; break; }     // towers are taller than that
            if (!near) gone.add((SmallBird) e);
        }
        gone.forEach(Entity::discard);
    }

    private static void trySpawn(ServerLevel level, ServerPlayer player) {
        AABB around = player.getBoundingBox().inflate(COUNT_RADIUS, 512, COUNT_RADIUS);
        int have = level.getEntitiesOfClass(SmallBird.class, around, b -> b.getType() == ElysiumPigeons.PIGEON).size();
        if (have >= CAP) return;

        City city = City.of(level);
        RandomSource random = level.getRandom();
        List<BlockPos> columns = new ArrayList<>(COLUMNS);
        int street = Integer.MAX_VALUE;
        for (int i = 0; i < COLUMNS; i++) {
            double angle = random.nextDouble() * Math.PI * 2;
            double dist = MIN_DIST + random.nextDouble() * (MAX_DIST - MIN_DIST);
            int x = (int) Math.floor(player.getX() + Math.cos(angle) * dist);
            int z = (int) Math.floor(player.getZ() + Math.sin(angle) * dist);
            if (!level.hasChunk(x >> 4, z >> 4)) continue;
            BlockPos top = new BlockPos(x, level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z), z);
            if (!level.isPositionEntityTicking(top) || !city.at(top)) continue;
            columns.add(top);
            street = Math.min(street, top.getY());
        }
        if (columns.isEmpty()) return;

        // Higher roofs are likelier: weight by height above the street.
        boolean stray = random.nextFloat() < STRAY;
        record Perch(BlockPos at, int street, int weight) {}
        List<Perch> perches = new ArrayList<>();
        int total = 0;
        for (BlockPos top : columns) {
            if (!perch(level, top)) continue;
            int foot = city.street(top);
            if (foot == City.UNKNOWN) foot = street;
            int height = top.getY() - foot;
            if (!stray && height < ROOF_HEIGHT) continue;
            perches.add(new Perch(top, foot, Math.max(1, height)));
            total += Math.max(1, height);
        }
        if (perches.isEmpty()) return;

        int pick = random.nextInt(total);
        int i = 0;
        while ((pick -= perches.get(i).weight()) >= 0) i++;
        int size = FLOCK_MIN + random.nextInt(FLOCK_MAX - FLOCK_MIN + 1);
        flock(level, perches.get(i).at(), Math.min(CAP - have, size), stray ? Integer.MIN_VALUE : perches.get(i).street() + ROOF_HEIGHT);
    }

    /** Spawns up to {@code size} pigeons on the roof around the anchor, none below {@code floor}, as one flock. */
    private static void flock(ServerLevel level, BlockPos anchor, int size, int floor) {
        RandomSource random = level.getRandom();
        SpawnGroupData group = null;
        for (int tries = 0, placed = 0; tries < size * 6 && placed < size; tries++) {
            BlockPos at = tries == 0 ? anchor : anchor.offset(random.nextInt(7) - 3, random.nextInt(3) - 1, random.nextInt(7) - 3);
            if (!level.hasChunkAt(at) || at.getY() < floor) continue;
            // Under open sky only, unless this is a stray flock.
            if (floor != Integer.MIN_VALUE && at.getY() < level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ())) continue;
            if (!perch(level, at)) continue;
            SmallBird bird = ElysiumPigeons.PIGEON.create(level, EntitySpawnReason.NATURAL);
            if (bird == null) return;
            bird.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, random.nextFloat() * 360, 0);
            if (!level.noCollision(bird)) continue;
            group = bird.finalizeSpawn(level, level.getCurrentDifficultyAt(at), EntitySpawnReason.NATURAL, group);
            level.addFreshEntity(bird);
            placed++;
        }
    }

    /** Room for a bird at {@code pos}, on something it can stand on that is no tree. */
    private static boolean perch(ServerLevel level, BlockPos pos) {
        if (!level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) return false;
        if (!level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()) return false;
        if (level.getBlockState(pos.below()).is(BlockTags.LOGS) || level.getBlockState(pos.below()).is(BlockTags.LEAVES)) return false;
        FluidState here = level.getFluidState(pos), below = level.getFluidState(pos.below());
        return here.isEmpty() && below.isEmpty()
                && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
    }
}
