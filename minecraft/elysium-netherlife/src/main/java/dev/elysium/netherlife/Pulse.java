package dev.elysium.netherlife;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import java.util.*;

/**
 * What roots feel. A step, a landing or a cut runs outward through the bark, block by block, and lights it on the way; whatever is
 * {@link Feels} and near enough when it goes by makes of it what it will. It knows nothing of who listens, and nothing of the great
 * roots: any block in the tag elysium_netherlife:roots carries it.
 */
public final class Pulse {
    public static final TagKey<Block> ROOTS = TagKey.create(Registries.BLOCK, Netherlife.id("roots")), TREASURES = TagKey.create(Registries.BLOCK, Netherlife.id("root_treasures"));

    /** STAND: the weight of somebody who doesn't move. HURT: something the roots care for was hurt. SHOW: a rootling points something out. */
    public enum Kind {
        STAND(2), STEP(3), STAMP(11), DRINK(6), SHOW(8), CUT(16), HURT(20);
        final int reach;
        Kind(int reach) { this.reach = reach; }
    }

    public interface Feels {
        void feel(ServerLevel level, Pulse pulse, BlockPos where);
        /** How far off the bark it still feels one, to the side or below, and above. */
        default double ear() { return 3; }
        default double over() { return 3; }
    }

    private static final int MOST = 700;
    private static final Map<ServerLevel, List<Pulse>> RUNNING = new WeakHashMap<>();
    private static final Map<Player, Tread> TREADS = new WeakHashMap<>();

    public final Kind kind;
    public final Entity by;
    public final BlockPos from;
    private List<BlockPos> front = new ArrayList<>();
    private final Set<BlockPos> seen = new HashSet<>();
    private final Set<Mob> told = new HashSet<>();
    private int far;

    private Pulse(Kind kind, BlockPos from, Entity by) { this.kind = kind; this.from = from; this.by = by; front.add(from); seen.add(from); }

    public static boolean carries(BlockState s) { return s.is(ROOTS); }

    /** Nothing happens where there is no root. */
    public static boolean start(ServerLevel level, BlockPos at, Kind kind, Entity by) {
        if (!carries(level.getBlockState(at))) return false;
        begin(level, at, kind, by);
        return true;
    }
    private static void begin(ServerLevel level, BlockPos at, Kind kind, Entity by) { RUNNING.computeIfAbsent(level, l -> new ArrayList<>()).add(new Pulse(kind, at.immutable(), by)); }

    /** A block of root that is already gone: its neighbours carry on from there. */
    public static void cut(ServerLevel level, BlockPos at, Entity by) { begin(level, at, Kind.CUT, by); }

    private static boolean bare(ServerLevel level, BlockPos p, Direction d) { BlockPos q = p.relative(d); return !level.getBlockState(q).isSolidRender(); }

    /** One block further; false when it has run out. */
    private boolean run(ServerLevel level) {
        var r = level.getRandom();
        AABB about = null;
        for (BlockPos p : front) {
            AABB b = new AABB(p);
            about = about == null ? b : about.minmax(b);
            float keep = kind == Kind.STAND ? 0.7f : kind == Kind.STEP ? 0.8f - 0.18f * far : 0.9f - 0.5f * far / kind.reach;
            for (Direction d : Direction.values())
                if (bare(level, p, d) && r.nextFloat() < keep) level.sendParticles(Netherlife.GLOW, p.getX() + 0.5 + d.getStepX() * 0.515, p.getY() + 0.5 + d.getStepY() * 0.515, p.getZ() + 0.5 + d.getStepZ() * 0.515, 0, d.getStepX(), d.getStepY(), d.getStepZ(), 1);
        }
        for (Mob m : level.getEntitiesOfClass(Mob.class, new AABB(about.minX - 16, about.minY - 16, about.minZ - 16, about.maxX + 16, about.maxY + Cast.HIGH, about.maxZ + 16), m -> m instanceof Feels && m != by && !told.contains(m))) {
            Feels f = (Feels) m;
            for (BlockPos p : front) {
                double up = m.getY() - p.getY(), dx = m.getX() - p.getX() - 0.5, dz = m.getZ() - p.getZ() - 0.5;
                if (dx * dx + dz * dz > f.ear() * f.ear() || up > f.over() + 1 || up < -f.ear()) continue;
                told.add(m);
                f.feel(level, this, p);
                break;
            }
        }
        if (++far > kind.reach || seen.size() > MOST) return false;
        List<BlockPos> next = new ArrayList<>();
        for (BlockPos p : front) for (BlockPos q : BlockPos.betweenClosed(p.offset(-1, -1, -1), p.offset(1, 1, 1))) {
            if (seen.contains(q) || !level.isLoaded(q) || !carries(level.getBlockState(q))) continue;
            boolean open = false;       // it keeps to the bark
            for (Direction d : Direction.values()) if (bare(level, q, d)) { open = true; break; }
            if (!open) continue;
            BlockPos at = q.immutable();
            seen.add(at);
            next.add(at);
        }
        front = next;
        return !next.isEmpty();
    }

    static void tick(ServerLevel level) {
        List<Pulse> all = RUNNING.get(level);
        // what one of them wakes may start another, so this goes by a copy
        if (all != null && !all.isEmpty()) for (Pulse p : List.copyOf(all)) if ((p.kind.ordinal() > Kind.STEP.ordinal() || level.getGameTime() % 2 == 0) && !p.run(level)) all.remove(p);
        for (Player p : level.players()) if (!p.isSpectator()) TREADS.computeIfAbsent(p, x -> new Tread()).tick(level, p);
    }

    /** How somebody goes: step by step, down from a jump, or not at all. Sneaking tells the roots nothing. */
    private static final class Tread {
        private BlockPos last = BlockPos.ZERO;
        private double top = -1e9;
        private int still;

        void tick(ServerLevel level, Player p) {
            if (!p.onGround()) { top = Math.max(top, p.getY()); return; }
            boolean landed = top - p.getY() > 0.9;
            top = -1e9;
            if (p.isCrouching()) { last = BlockPos.ZERO; return; }
            BlockPos on = BlockPos.containing(p.getX(), p.getY() - 0.2, p.getZ());
            if (landed) { start(level, on, Kind.STAMP, p); last = on; still = 0; }
            else if (!on.equals(last)) { start(level, on, Kind.STEP, p); last = on; still = 0; }
            else if (++still % 50 == 0) start(level, on, Kind.STAND, p);
        }
    }
}
