package dev.elysium.netherlife;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.phys.AABB;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Who lives where. The game's own spawner only knows floors, and most of these live in the air or under a root, so this does the
 * placing. How many there are goes by the place and the hour: every cell of land draws its own plenty for each kind, and draws
 * again some minutes later, so one hollow swarms while the next is still.
 */
final class Cast {
    private enum Where { FLOOR, AIR, CEILING }

    /** plenty: how many may be about a player where a cell is at its fullest; they come in groups of few to many. */
    private record Role(EntityType<? extends Mob> type, Where where, int plenty, int few, int many, double share) {}

    private static final int EVERY = 60, CELL = 96, HOUR = 20 * 60 * 15;
    private static final double ABOUT = 72;
    private static Map<String, List<Role>> roles;

    private static Map<String, List<Role>> roles() {
        if (roles != null) return roles;
        Map<String, List<Role>> r = new HashMap<>();
        r.put("elysium_atlas:great_roots", List.of(
                new Role(Netherlife.MOTH, Where.AIR, 14, 2, 6, 0.75),
                new Role(Netherlife.TOAD, Where.FLOOR, 5, 1, 3, 0.6),
                new Role(Netherlife.DROPBEAR, Where.CEILING, 3, 1, 1, 0.5),
                new Role(Netherlife.MOSQUITO, Where.AIR, 6, 2, 4, 0.45)));
        return roles = r;
    }

    static void tick(ServerLevel level) {
        if (level.dimension() != Level.NETHER || level.getGameTime() % EVERY != 0 || !level.getGameRules().get(GameRules.SPAWN_MOBS)) return;
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator()) continue;
            RandomSource r = level.getRandom();
            double turn = r.nextDouble() * Math.PI * 2, far = 24 + r.nextDouble() * 30;
            BlockPos at = player.blockPosition().offset((int) (Math.cos(turn) * far), 0, (int) (Math.sin(turn) * far));
            if (!level.isLoaded(at)) continue;
            List<Role> here = level.getBiome(at).unwrapKey().map(k -> roles().get(k.identifier().toString())).orElse(null);
            if (here == null) continue;
            for (Role role : here) {
                if (role.type.getCategory() == net.minecraft.world.entity.MobCategory.MONSTER && level.getDifficulty() == Difficulty.PEACEFUL) continue;
                int room = (int) Math.round(role.plenty * plenty(level, at, role)) - level.getEntities(role.type, new AABB(player.blockPosition()).inflate(ABOUT), e -> true).size();
                if (room > 0) group(level, at, role, Math.min(room, role.few + r.nextInt(role.many - role.few + 1)), r);
            }
        }
    }

    /** 0 in the cells that have none just now, otherwise a quarter to one. */
    private static double plenty(ServerLevel level, BlockPos at, Role role) {
        long cell = Math.floorDiv(at.getX(), CELL) * 341873128712L + Math.floorDiv(at.getZ(), CELL) * 132897987541L + level.getSeed() + role.type.getDescriptionId().hashCode() * 31L;
        long offset = RandomSource.create(cell).nextInt(HOUR);       // the cells don't all change at once
        RandomSource r = RandomSource.create(cell ^ (level.getGameTime() + offset) / HOUR * 0x9E3779B97F4A7C15L);
        r.nextInt();
        return r.nextDouble() < role.share ? 0.25 + 0.75 * r.nextDouble() : 0;
    }

    private static void group(ServerLevel level, BlockPos about, Role role, int count, RandomSource r) {
        for (int i = 0, tries = 0; i < count && tries < count * 8; tries++) {
            BlockPos p = place(level, about.offset(r.nextInt(13) - 6, 0, r.nextInt(13) - 6), role.where, r);
            if (p == null || level.hasNearbyAlivePlayer(p.getX(), p.getY(), p.getZ(), 14)) continue;
            Mob mob = role.type.create(level, EntitySpawnReason.NATURAL);
            if (mob == null) return;
            double y = role.where == Where.CEILING ? p.getY() + 1 - mob.getBbHeight() - 0.01 : p.getY();
            mob.snapTo(p.getX() + 0.5, y, p.getZ() + 0.5, r.nextFloat() * 360, 0);
            if (!level.noCollision(mob)) continue;
            mob.finalizeSpawn(level, level.getCurrentDifficultyAt(p), EntitySpawnReason.NATURAL, null);
            if (role.where == Where.CEILING) mob.setPos(mob.getX(), p.getY() + 1 - mob.getBbHeight() - 0.01, mob.getZ());
            level.addFreshEntity(mob);
            i++;
        }
    }

    private static boolean open(ServerLevel level, BlockPos p) { return level.getBlockState(p).isAir(); }

    private static BlockPos place(ServerLevel level, BlockPos p, Where where, RandomSource r) {
        if (!level.isLoaded(p)) return null;
        switch (where) {
            case AIR -> {
                BlockPos at = p.above(r.nextInt(22) - 5);
                return open(level, at) && open(level, at.above()) && level.getFluidState(at.below(2)).isEmpty() ? at : null;
            }
            case FLOOR -> {
                for (int dy = 14; dy > -20; dy--) {
                    BlockPos at = p.above(dy);
                    BlockState under = level.getBlockState(at.below());
                    if (open(level, at) && open(level, at.above()) && under.isFaceSturdy(level, at.below(), Direction.UP)) return at;
                }
            }
            case CEILING -> {
                // from a random height up, so low roots get their share as well as the roof
                boolean air = false;
                for (int dy = 3 + r.nextInt(12); dy < 50; dy++) {
                    BlockPos at = p.above(dy);
                    if (open(level, at)) { air = true; continue; }
                    if (air && level.getBlockState(at).isFaceSturdy(level, at, Direction.DOWN) && open(level, at.below(2)) && open(level, at.below(4))) return at.below();
                    air = false;
                }
            }
        }
        return null;
    }
}
