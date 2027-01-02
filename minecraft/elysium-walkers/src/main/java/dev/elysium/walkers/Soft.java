package dev.elysium.walkers;

import dev.ryanhcode.sable.api.physics.callback.BlockSubLevelCollisionCallback;
import dev.ryanhcode.sable.companion.math.JOMLConversion;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.physics.callback.FragileBlockCallback;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.*;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.shapes.*;

/** What gives way to a walker instead of stopping it: leaves, cobwebs and the like. Nothing that lies flat on the ground may be one, such as snow: the physics drops what touches a block just under another, so the ground would no longer hold. It rustles and stays as it is. For other craft nothing changes. */
public final class Soft {
    public static final TagKey<Block> TAG = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("elysium_walkers", "soft"));
    private static final BlockSubLevelCollisionCallback.CollisionResult THROUGH = new BlockSubLevelCollisionCallback.CollisionResult(JOMLConversion.ZERO, true);
    /** The chunks that hold the blocks of walkers, by where Sable keeps them; in which level, and until which tick. */
    private record Until(ServerLevel level, int tick) {}
    private static final Map<Long, Until> OURS = new ConcurrentHashMap<>();
    /** What was brushed against since the last tick. */
    private record Brush(ServerLevel level, BlockPos at) {}
    private static final Queue<Brush> BRUSHED = new ConcurrentLinkedQueue<>();
    private static volatile int waiting;

    /**
     * What happens when something touches a block that Sable lets craft break, or that is soft. Called by the physics for every touch, so it does
     * next to nothing. Walkers go through soft things and stand on the rest, such as ice and glass; they break neither.
     */
    public static BlockSubLevelCollisionCallback of(BlockState state, BlockSubLevelCollisionCallback own) {
        boolean soft = is(state);
        if (!soft && !(own instanceof FragileBlockCallback)) return own;
        return (hit, other, where, hard) -> {
            Until ours = other == null ? null : OURS.get(ChunkPos.pack(other.getX() >> 4, other.getZ() >> 4));
            if (ours == null) return own == null ? BlockSubLevelCollisionCallback.CollisionResult.NONE : own.sable$onCollision(hit, other, where, hard);
            if (!soft) return BlockSubLevelCollisionCallback.CollisionResult.NONE;
            if (hard > 1.5 && waiting < 24) { waiting++; BRUSHED.add(new Brush(ours.level, hit)); }
            return THROUGH;
        };
    }

    private Soft() {}

    public static boolean is(BlockState state) { return state.is(TAG); }

    /** The shape, a twentieth of a block short all round. */
    public static VoxelShape apart(VoxelShape shape) {
        VoxelShape all = Shapes.empty();
        for (AABB b : shape.toAabbs()) all = Shapes.or(all, Shapes.create(b.deflate(Math.min(0.05, b.getXsize() / 4), Math.min(0.05, b.getYsize() / 4), Math.min(0.05, b.getZsize() / 4))));
        return all;
    }

    /** Lets this part of a walker through for the next few seconds. */
    static void let(ServerLevel level, ServerSubLevel part, int now) {
        var box = part.getPlot().getBoundingBox();
        for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++) for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++) OURS.put(ChunkPos.pack(x, z), new Until(level, now + 100));
    }

    /** Rustles what was brushed against, a few spots a tick. */
    static void rustle(int now) {
        if (now % 100 == 0) OURS.values().removeIf(until -> until.tick < now);
        waiting = 0;
        int n = 0;
        for (Brush b; (b = BRUSHED.poll()) != null; ) {
            ServerLevel level = b.level;
            BlockPos p = b.at;
            if (n >= 4 || !level.isLoaded(p)) continue;
            BlockState state = level.getBlockState(p);
            if (!is(state) || level.getRandom().nextInt(3) != 0) continue;
            n++;
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), p.getX() + 0.5, p.getY() + 0.3, p.getZ() + 0.5, 5, 0.4, 0.3, 0.4, 0.02);
            if (n == 1) level.playSound(null, p, state.getSoundType().getStepSound(), SoundSource.BLOCKS, 0.5F, 0.8F + 0.3F * level.getRandom().nextFloat());
        }
    }
}
