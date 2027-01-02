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
    private enum Where { FLOOR, AIR, CEILING, LAVA, ROOT }

    /** plenty: how many may be about a player where a cell is at its fullest; they come in groups of few to many. */
    private record Role(EntityType<? extends Mob> type, Where where, int plenty, int few, int many, double share) {}

    private static final int EVERY = 60, CELL = 96, HOUR = 20 * 60 * 15;
    private static final double ABOUT = 72;
    /** How far over the floor something may hang. */
    static final int HIGH = 110;
    private static Map<String, List<Role>> roles;

    private static Map<String, List<Role>> roles() {
        if (roles != null) return roles;
        Map<String, List<Role>> r = new HashMap<>();
        r.put("elysium_atlas:great_roots", List.of(
                new Role(Netherlife.MOTH, Where.AIR, 14, 2, 6, 0.75),
                new Role(Netherlife.TOAD, Where.FLOOR, 5, 1, 3, 0.6),
                new Role(Netherlife.DROPBEAR, Where.CEILING, 3, 1, 1, 0.6),
                new Role(Netherlife.MOSQUITO, Where.AIR, 6, 2, 4, 0.45),
                one("rootling", Where.ROOT, 5, 1, 3, 0.65), one("guard", Where.ROOT, 2, 1, 1, 0.5), one("feeler", Where.ROOT, 9, 2, 5, 0.7)));
        r.put("minecraft:soul_sand_valley", List.of(one("vulture", Where.AIR, 4, 1, 2, 0.7), one("vessel", Where.FLOOR, 3, 1, 1, 0.6)));
        r.put("elysium_atlas:slag_terraces", List.of(one("voline", Where.FLOOR, 9, 2, 5, 0.6), one("pyrno", Where.FLOOR, 4, 1, 3, 0.5), one("dwarf", Where.FLOOR, 3, 1, 2, 0.5), one("giant", Where.FLOOR, 1, 1, 1, 0.35)));
        r.put("minecraft:crimson_forest", List.of(one("cerobeetle", Where.FLOOR, 4, 1, 2, 0.6), one("whisperer", Where.FLOOR, 3, 1, 1, 0.55), one("shroomloin", Where.FLOOR, 4, 1, 3, 0.4)));
        r.put("minecraft:warped_forest", List.of(one("warpbeetle", Where.FLOOR, 7, 2, 4, 0.7), one("whisperer", Where.FLOOR, 2, 1, 1, 0.45), one("warphopper", Where.FLOOR, 4, 1, 3, 0.45)));
        r.put("biomesoplenty:crystalline_chasm", List.of(one("glowsquito", Where.AIR, 7, 2, 4, 0.6), one("blindsight", Where.FLOOR, 4, 1, 2, 0.6)));
        r.put("elysium_atlas:ice_line", List.of(one("froststalker", Where.FLOOR, 6, 3, 5, 0.45)));
        r.put("elysium_atlas:hanging_city", List.of(one("banshee", Where.AIR, 3, 1, 1, 0.55), one("carcass", Where.FLOOR, 7, 2, 4, 0.65), one("embody", Where.FLOOR, 5, 1, 3, 0.5)));
        r.put("elysium_atlas:folded_ground", List.of(one("stampede", Where.FLOOR, 8, 3, 6, 0.5), one("roller", Where.FLOOR, 4, 1, 2, 0.55)));
        r.put("elysium_atlas:spore_field", List.of(one("shroomloin", Where.FLOOR, 10, 2, 5, 0.7), one("warphopper", Where.FLOOR, 7, 2, 4, 0.65)));
        r.put("elysium_atlas:star_cavern", List.of(one("spectre", Where.AIR, 3, 1, 2, 0.6)));
        // the lava itself has its own, wherever the land about it isn't one of the quiet ones
        Role serpent = one("serpent", Where.LAVA, 1, 1, 1, 0.4);
        for (String biome : List.of("elysium_atlas:great_roots", "elysium_atlas:slag_terraces", "elysium_atlas:hanging_city", "elysium_atlas:ice_line", "minecraft:soul_sand_valley", "minecraft:crimson_forest", "minecraft:warped_forest", "minecraft:nether_wastes", "minecraft:basalt_deltas",
                "biomesoplenty:crystalline_chasm", "biomesoplenty:withered_abyss", "biomesoplenty:undergrowth", "biomesoplenty:visceral_heap", "biomesoplenty:erupting_inferno"))
            r.merge(biome, List.of(serpent), (a, b) -> java.util.stream.Stream.concat(a.stream(), b.stream()).toList());
        return roles = r;
    }

    private static Role one(String name, Where where, int plenty, int few, int many, double share) { return new Role(Netherlife.KINDS.get(name), where, plenty, few, many, share); }

    static void tick(ServerLevel level) {
        if (level.dimension() != Level.NETHER || level.getGameTime() % EVERY != 0 || !level.getGameRules().get(GameRules.SPAWN_MOBS)) return;
        for (ServerPlayer player : level.players()) {
            if (player.isSpectator()) continue;
            RandomSource r = level.getRandom();
            BlockPos at = about(player.blockPosition(), r);
            if (!level.isLoaded(at)) continue;
            List<Role> here = level.getBiome(at).unwrapKey().map(k -> roles().get(k.identifier().toString())).orElse(null);
            if (here == null) continue;
            for (Role role : here) {
                if (role.type.getCategory() == net.minecraft.world.entity.MobCategory.MONSTER && level.getDifficulty() == Difficulty.PEACEFUL) continue;
                int room = (int) Math.round(role.plenty * plenty(level, at, role)) - level.getEntities(role.type, new AABB(player.blockPosition()).inflate(ABOUT, 200, ABOUT), e -> true).size();
                if (room > 0) group(level, player.blockPosition(), at, role, Math.min(room, role.few + r.nextInt(role.many - role.few + 1)), r);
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

    private static BlockPos about(BlockPos player, RandomSource r) {
        double turn = r.nextDouble() * Math.PI * 2, far = 24 + r.nextDouble() * 30;
        return player.offset((int) (Math.cos(turn) * far), 0, (int) (Math.sin(turn) * far));
    }

    /** Most of the floor is lava, so it looks about until the first has found its place; the rest of the group stays near that one. */
    private static void group(ServerLevel level, BlockPos player, BlockPos about, Role role, int count, RandomSource r) {
        for (int i = 0, tries = 0; i < count && tries < 24; tries++) {
            if (i == 0 && tries > 0) about = about(player, r);
            BlockPos p = place(level, about.offset(r.nextInt(13) - 6, 0, r.nextInt(13) - 6), role.where, r);
            if (p == null || level.hasNearbyAlivePlayer(p.getX(), p.getY(), p.getZ(), 14)) continue;
            if (i == 0 && level.getBiome(p).unwrapKey().map(k -> roles().get(k.identifier().toString())).filter(l -> l.contains(role)).isEmpty()) continue;
            Mob mob = role.type.create(level, EntitySpawnReason.NATURAL);
            if (mob == null) return;
            mob.snapTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, 0, 0);      // some are of the biome they stand in
            mob.finalizeSpawn(level, level.getCurrentDifficultyAt(p), EntitySpawnReason.NATURAL, null);
            double y = role.where == Where.CEILING ? p.getY() + 1 - mob.getBbHeight() - 0.01 : p.getY();
            mob.snapTo(p.getX() + 0.5, y, p.getZ() + 0.5, r.nextFloat() * 360, 0);
            // the roof is rough: under the knobs about it, if need be
            for (int down = 0; down < 6 && role.where == Where.CEILING && !level.noCollision(mob); down++) mob.setPos(mob.getX(), mob.getY() - 0.5, mob.getZ());
            if (role.where != Where.LAVA && !level.noCollision(mob)) continue;
            if (mob instanceof DropBear bear) bear.hang();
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
            case LAVA -> {
                // wide and deep enough for something that size
                Double top = Serpent.surface(level, p.getX(), p.getY(), p.getZ());
                if (top == null) return null;
                for (int i = 0; i < 8; i++) {
                    Double near = Serpent.surface(level, p.getX() + 12 * Math.cos(i * 0.785), top, p.getZ() + 12 * Math.sin(i * 0.785));
                    if (near == null || Math.abs(near - top) > 0.1) return null;
                }
                BlockPos at = BlockPos.containing(p.getX(), top - 2.5, p.getZ());
                return level.getFluidState(at).isEmpty() ? null : at;
            }
            case FLOOR, ROOT -> {
                for (int dy = 14; dy > -60 && p.getY() + dy > level.getMinY(); dy--) {
                    BlockPos at = p.above(dy);
                    BlockState under = level.getBlockState(at.below());
                    if (open(level, at) && open(level, at.above()) && under.isFaceSturdy(level, at.below(), Direction.UP) && (where == Where.FLOOR || under.is(Pulse.ROOTS))) return at;
                }
            }
            case CEILING -> {
                // a root or roof over somewhere one can walk; any such gap in the column will do
                BlockPos found = null;
                int floor = Integer.MIN_VALUE, gaps = 0;
                for (int y = Math.max(level.getMinY(), p.getY() - 60); y < p.getY() + HIGH && y < level.getMaxY(); y++) {
                    BlockPos at = p.atY(y);
                    BlockState s = level.getBlockState(at);
                    if (!s.getFluidState().isEmpty()) { floor = Integer.MIN_VALUE; continue; }
                    if (s.getCollisionShape(level, at).isEmpty()) continue;
                    int gap = y - 1 - floor;
                    if (floor != Integer.MIN_VALUE && gap >= 7 && gap <= HIGH && s.isFaceSturdy(level, at, Direction.DOWN) && r.nextInt(++gaps) == 0) found = at.below();
                    floor = y;
                }
                return found;
            }
        }
        return null;
    }
}
