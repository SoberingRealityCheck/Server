package dev.elysium.walkers;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Reads a walker out of the blocks around a connector: a body, and limbs that begin at a joint and are cut at each further one. */
final class Blueprint {
    static final int MOST = 6000;

    record Part(BlockPos joint, LegJointBlock.Mode mode, Set<BlockPos> blocks) { }
    static final class Wrong extends Exception {
        final Component why;
        Wrong(String key, Object... args) { why = Component.translatable("message.elysium_walkers." + key, args); }
    }

    final Set<BlockPos> body;
    final List<List<Part>> limbs = new ArrayList<>();
    private final BlockGetter level;

    Blueprint(BlockGetter level, BlockPos core) throws Wrong {
        this.level = level;
        Set<BlockPos> hips = new LinkedHashSet<>();
        body = flood(core, Set.of(), hips);
        Set<BlockPos> used = new HashSet<>(body);
        for (BlockPos hip : hips) {
            if (used.contains(hip)) continue;
            List<Part> limb = new ArrayList<>();
            BlockPos next = hip;
            while (next != null) {
                Set<BlockPos> further = new LinkedHashSet<>();
                Set<BlockPos> blocks = flood(next, used, further);
                used.addAll(blocks);
                limb.add(new Part(next, level.getBlockState(next).getValue(LegJointBlock.MODE), blocks));
                further.removeAll(used);
                further.removeAll(hips);
                if (further.size() > 1) throw new Wrong("forked", at(next));
                next = further.isEmpty() ? null : further.iterator().next();
            }
            limbs.add(limb);
        }
        // An arm with an elbow can drag a body along by itself.
        if (limbs.stream().noneMatch(l -> l.size() > 1)) throw new Wrong("no_legs");
    }

    List<BlockPos> feet(List<Part> limb) {
        return limb.getLast().blocks().stream().filter(p -> level.getBlockState(p).getBlock() instanceof FootBlock).toList();
    }

    /** The limb as it is remembered, measured from {@code core}. The parts get their names last, since that may take the blocks out of the level. */
    Limb.Built measure(List<Part> limb, BlockPos core, Supplier<List<UUID>> names) {
        List<BlockPos> feet = feet(limb);
        List<Vec3> sole = new ArrayList<>();
        double half = 0;
        if (!feet.isEmpty() && limb.size() > 1) {
            int low = feet.stream().mapToInt(BlockPos::getY).min().orElseThrow();
            List<BlockPos> under = feet.stream().filter(p -> p.getY() == low).toList();
            double x = under.stream().mapToInt(BlockPos::getX).average().orElseThrow(), z = under.stream().mapToInt(BlockPos::getZ).average().orElseThrow();
            sole.add(new Vec3(x - core.getX(), low - core.getY() - 0.5, z - core.getZ()));
            for (BlockPos p : under) half = Math.max(half, Math.max(Math.abs(p.getX() - x), Math.abs(p.getZ() - z)));
            half += 0.35;
        }
        Vec3 tip = tip(limb.getLast(), core);
        return new Limb.Built(names.get(), limb.stream().map(p -> Vec3.atLowerCornerOf(p.joint().subtract(core))).toList(), limb.stream().map(p -> p.mode().ordinal()).toList(),
                sole, half, tip, sole.isEmpty() && tip.y >= limb.getFirst().joint().getY() - core.getY(), List.of());
    }

    /** The block furthest from the last joint, which is what a hand or a tool is fixed to. */
    private static Vec3 tip(Part last, BlockPos core) {
        BlockPos far = last.blocks().stream().max(java.util.Comparator.comparingDouble(p -> p.distSqr(last.joint()))).orElse(last.joint());
        return Vec3.atLowerCornerOf((far.equals(last.joint()) ? far.below() : far).subtract(core));
    }

    static String at(BlockPos p) { return p.getX() + " " + p.getY() + " " + p.getZ(); }

    /** Everything joined face to face with {@code start}. Stops at joints, and never goes down or out from a foot, which is what stands on the land. */
    private Set<BlockPos> flood(BlockPos start, Set<BlockPos> taken, Set<BlockPos> joints) throws Wrong {
        Set<BlockPos> found = new LinkedHashSet<>();
        ArrayDeque<BlockPos> open = new ArrayDeque<>();
        found.add(start);
        open.add(start);
        while (!open.isEmpty()) {
            BlockPos at = open.poll();
            boolean foot = level.getBlockState(at).getBlock() instanceof FootBlock;
            for (Direction d : Direction.values()) {
                BlockPos next = at.relative(d);
                if (found.contains(next) || taken.contains(next)) continue;
                BlockState state = level.getBlockState(next);
                if (state.isAir() || state.liquid()) continue;
                boolean toFoot = state.getBlock() instanceof FootBlock;
                if (foot && d != Direction.UP && !toFoot || toFoot && d == Direction.UP) continue;
                // Grass and flowers around the feet belong to the land.
                if (state.canBeReplaced()) continue;
                if (state.getBlock() instanceof LegJointBlock) { joints.add(next); continue; }
                if (state.getDestroySpeed(level, next) < 0) throw new Wrong("too_big", at(next));
                found.add(next);
                open.add(next);
                if (found.size() > MOST) throw new Wrong("too_big", at(next));
            }
        }
        return found;
    }
}
