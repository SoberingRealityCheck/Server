package dev.elysium.robots;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/**
 * Where these five live. The 1:1 world's generator names the places (haunts(): masts, deep water, greens in ruined towns,
 * bridges, plains), each of which has one machine, placed once and remembered in the Garrison's roster. Other worlds have none.
 */
final class Homes {
    private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger(ElysiumRobots.ID);
    /** How near somebody comes before a place gets its machine. The colossus is meant to be seen from afar. */
    private static final int NEAR = 112, FAR = 260;
    private static final Block[] FLOWERS = {Blocks.CORNFLOWER, Blocks.OXEYE_DAISY, Blocks.POPPY, Blocks.ALLIUM, Blocks.AZURE_BLUET, Blocks.DANDELION, Blocks.LILY_OF_THE_VALLEY, Blocks.OAK_SAPLING};

    record Home(String kind, BlockPos at) {}

    private static boolean absent;

    static void tick(ServerLevel level) {
        if (absent || level.dimension() != Level.OVERWORLD || level.getGameTime() % 40 != 27 || level.getDifficulty() == Difficulty.PEACEFUL) return;
        for (Home h : about(level)) for (ServerPlayer who : level.players()) {
            if (Math.hypot(who.getX() - h.at.getX(), who.getZ() - h.at.getZ()) > (h.kind.equals("plain") ? FAR : NEAR)) continue;
            fill(level, h);
            break;
        }
    }

    private static EntityType<? extends Machine> lives(String kind) {
        return switch (kind) {
            case "mast" -> NextRobots.CLIMBER;
            case "water" -> NextRobots.DREDGER;
            case "green" -> NextRobots.GARDENER;
            case "bridge" -> NextRobots.LINEMAN;
            case "plain" -> NextRobots.COLOSSUS;
            default -> null;
        };
    }

    private static void fill(ServerLevel level, Home h) {
        EntityType<? extends Machine> type = lives(h.kind);
        if (type == null) return;
        Garrison.Roster kept = Garrison.roster(level);
        long[] slots = kept.slots.get(h.at.asLong());
        if (slots != null && slots[0] > level.getGameTime()) return;
        // The colossus shows from ground that is loaded, long before anything moves there.
        if (h.kind.equals("plain") ? !level.isLoaded(h.at) : !Garrison.ready(level, h.at) || !Garrison.ready(level, h.at.below(8)) || h.kind.equals("mast") && !level.isLoaded(h.at.above(40))) return;
        Random r = new Random(level.getSeed() ^ h.at.asLong() * 31 + (slots == null ? 0 : slots[0]));
        BlockPos at = spot(level, h);
        Machine m = at == null ? null : type.create(level, EntitySpawnReason.STRUCTURE);
        if (slots == null) kept.slots.put(h.at.asLong(), slots = new long[1]);
        kept.setDirty();
        slots[0] = level.getGameTime() + Garrison.REPLACE;          // where there is no room, look again much later
        if (m == null) {
            StringBuilder column = new StringBuilder();          // to see why, from the log alone
            for (int up = 4; up >= -8; up--) column.append(' ').append(BuiltInRegistries.BLOCK.getKey(level.getBlockState(h.at.above(up)).getBlock()).getPath());
            LOG.info("no room for a {} at {}, from above:{}", BuiltInRegistries.ENTITY_TYPE.getKey(type).getPath(), h.at.toShortString(), column);
            return;
        }
        m.guard(h.at, 0, r.nextInt());
        m.snapTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, r.nextFloat() * 360, 0);
        if (h.kind.equals("green")) plant(level, at, r);
        level.addFreshEntity(m);
        slots[0] = Garrison.Roster.ALIVE;
        LOG.info("{} at {}", BuiltInRegistries.ENTITY_TYPE.getKey(type).getPath(), at.toShortString());
    }

    /** Where in its home it starts, or null if the place is not what it was thought to be. */
    private static BlockPos spot(ServerLevel level, Home h) {
        return switch (h.kind) {
            case "mast" -> {
                // over the hut at its foot; some of the mast may be missing, or somebody took it down
                for (int up = 9; up < 40; up++) if (Climber.mast(level.getBlockState(h.at.above(up)))) yield h.at.above(up);
                yield null;
            }
            case "water" -> {
                for (int up = 3; up > -8; up--) if (level.getFluidState(h.at.above(up)).is(FluidTags.WATER)) yield level.getFluidState(h.at.above(up - 3)).is(FluidTags.WATER) ? h.at.above(up) : null;
                yield null;
            }
            case "bridge" -> {
                BlockPos floor = Garrison.floor(level, h.at, 6);
                yield floor != null && Lineman.beams(level, floor) ? floor : null;
            }
            case "plain" -> h.at;
            default -> Garrison.floor(level, h.at, 12);
        };
    }

    /** The beds it has kept: rings round its place, broken up, of two or three kinds each. Only on grass, only where nothing grows. */
    private static void plant(ServerLevel level, BlockPos home, Random r) {
        double ring = 4 + r.nextDouble() * 2, turn = r.nextDouble() * 6.3, wave = 0.5 + r.nextDouble();
        int lobes = 2 + r.nextInt(4);
        Block[] of = {FLOWERS[r.nextInt(FLOWERS.length)], FLOWERS[r.nextInt(FLOWERS.length)], FLOWERS[r.nextInt(FLOWERS.length)]};
        for (int dx = -9; dx <= 9; dx++) for (int dz = -9; dz <= 9; dz++) {
            double a = Math.atan2(dz, dx) + turn, off = Math.hypot(dx, dz) - ring - wave * Math.sin(lobes * a);
            if (Math.abs(off) > 1.3 || Math.sin(lobes * a + 1) < -0.45 || r.nextInt(5) < 2) continue;
            BlockPos at = Garrison.floor(level, home.offset(dx, 0, dz), 4);
            if (at == null) continue;
            BlockState there = level.getBlockState(at);
            if (!level.getBlockState(at.below()).is(Blocks.GRASS_BLOCK) || !there.isAir() && (!there.canBeReplaced() || !there.getFluidState().isEmpty() || there.is(BlockTags.FLOWERS))) continue;
            // tall grass comes out whole
            if (!level.getBlockState(at.above()).isAir()) level.setBlock(at.above(), Blocks.AIR.defaultBlockState(), 2 | 16);
            level.setBlock(at, of[Math.floorMod((int) Math.floor(a * lobes / 6.29 * 3), 3)].defaultBlockState(), 2 | 16);
        }
    }

    /** What haunts().about(x, z) of the 1:1 generator has near the players, by reflection so that this mod runs without it. */
    private static List<Home> about(ServerLevel level) {
        List<Home> out = new ArrayList<>();
        try {
            Object ground = ((Map<?, ?>) Class.forName("dev.elysium.atlas.flora.Ground").getField("LEVELS").get(null)).get(level);
            if (ground == null) return out;
            Object haunts = ground.getClass().getMethod("haunts").invoke(ground);
            Method near = haunts.getClass().getMethod("about", int.class, int.class);
            Set<Long> asked = new HashSet<>();
            for (ServerPlayer p : level.players()) for (int i = 0; i < 4; i++) {
                int x = p.getBlockX() + (i % 2 == 0 ? -FAR : FAR), z = p.getBlockZ() + (i < 2 ? -FAR : FAR);
                if (!asked.add((long) (x >> 11) << 32 | (z >> 11) & 0xFFFFFFFFL)) continue;
                for (Object h : (List<?>) near.invoke(haunts, x, z)) out.add(new Home((String) get(h, "kind"), new BlockPos((int) get(h, "x"), (int) get(h, "y"), (int) get(h, "z"))));
            }
        } catch (ReflectiveOperationException none) {
            absent = true;
            LOG.info("no homes for climbers, dredgers, gardeners, linemen or colossi here");
        }
        return out;
    }

    private static Object get(Object record, String name) throws ReflectiveOperationException { return record.getClass().getMethod(name).invoke(record); }
}
