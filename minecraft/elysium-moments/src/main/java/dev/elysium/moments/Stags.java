package dev.elysium.moments;

import dev.elysium.atlas.flora.Ground;
import dev.elysium.guide.Almanac;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Autumn dawns in elk country: one stag on a high place some way off. At first he is only a voice, called from where he will
 * stand; the animal itself is there by the time anyone can see the spot.
 */
final class Stags {
    /** When in the morning, by the sun's height in degrees, and how far away. */
    private static final double FIRST = -12, LAST = 26, NEAREST = 130, FARTHEST = 290;

    private static final class Stag {
        final int x, z;
        final double y;
        final float voice;
        final boolean rival;
        int next;
        Elk bull, other;
        Stag(int x, int z, double y, RandomSource r) {
            this.x = x;
            this.z = z;
            this.y = y;
            voice = 0.93f + r.nextFloat() * 0.14f;
            rival = r.nextDouble() < Plan.RIVAL;
            next = 40 + r.nextInt(300);
        }
    }

    private static final Map<ServerLevel, List<Stag>> STAGS = new HashMap<>();
    /** When each player was last seen in elk country at first light. */
    private static final Map<UUID, Long> DAWNS = new HashMap<>();

    static void clear() { STAGS.clear(); DAWNS.clear(); }

    static void tick(ServerLevel level) {
        List<Stag> here = STAGS.computeIfAbsent(level, l -> new ArrayList<>());
        if (level.getGameTime() % 40 == 0) for (ServerPlayer p : level.players()) dawn(level, p, here);
        here.removeIf(s -> !tick(level, s));
    }

    private static void dawn(ServerLevel level, ServerPlayer p, List<Stag> here) {
        if (p.isSpectator() || !Plan.ELK_TERMS.contains(Almanac.term(level)) || !Plan.ELK.contains(Country.region(level, p.getX(), p.getZ()))) return;
        float sun = Almanac.sun(level, p.blockPosition());
        if (sun < FIRST || sun > 4 || !Almanac.morning(level, p.blockPosition())) return;
        long now = level.getGameTime();
        Long last = DAWNS.put(p.getUUID(), now);
        if (last != null && now - last < 6000) return;                            // this dawn is already decided
        if (level.getRandom().nextDouble() >= Plan.ELK_CHANCE) return;
        if (here.stream().anyMatch(s -> p.distanceToSqr(s.x, p.getY(), s.z) < 500 * 500)) return;    // friends share one
        Stag s = place(level, p.position(), level.getRandom());
        if (s != null) here.add(s);
    }

    /** The highest-standing dry ground about, over the land around it, that is not a cliff. */
    private static Stag place(ServerLevel level, Vec3 from, RandomSource r) {
        Ground g = Ground.of((Level) level);
        if (g == null) return null;
        int bx = 0, bz = 0;
        double best = -Double.MAX_VALUE;
        try {
            for (int i = 0; i < 60; i++) {
                double turn = r.nextDouble() * Math.PI * 2, far = NEAREST + r.nextDouble() * (FARTHEST - NEAREST);
                int x = (int) (from.x + Math.cos(turn) * far), z = (int) (from.z + Math.sin(turn) * far);
                if (g.wet(x, z) || g.slope(x, z) > 0.5 || !Plan.ELK.contains(g.ecoregion(x, z))) continue;
                double score = -g.shelter(x, z) * 2 + (g.elevation(x, z) - from.y) / 40 + r.nextDouble();
                if (score > best) { best = score; bx = x; bz = z; }
            }
            return best == -Double.MAX_VALUE ? null : new Stag(bx, bz, g.elevation(bx, bz), r);
        } catch (RuntimeException late) {
            return null;
        }
    }

    private static boolean tick(ServerLevel level, Stag s) {
        BlockPos at = s.bull == null ? BlockPos.containing(s.x, s.y, s.z) : s.bull.blockPosition();
        double near = level.players().stream().mapToDouble(p -> p.distanceToSqr(at.getX(), p.getY(), at.getZ())).min().orElse(Double.MAX_VALUE);
        boolean over = Almanac.sun(level, at) > LAST || Almanac.sun(level, at) < FIRST - 6;
        if (near > 620 * 620 || over && (s.bull == null || near > 110 * 110) || s.bull != null && !s.bull.isAlive()) {
            for (Elk e : new Elk[]{s.bull, s.other}) if (e != null && e.isAlive()) e.discard();
            return false;
        }
        if (s.bull != null) {
            s.bull.rutting = !over;
            if (s.other != null && (s.other.isRemoved() || s.other.distanceTo(s.bull) > 70)) {
                if (!s.other.isRemoved() && level.getNearestPlayer(s.other, 60) == null) s.other.discard();
                if (s.other.isRemoved()) s.other = null;
            }
            return true;
        }
        if (--s.next <= 0) {
            Sounds.bugle(level, new Vec3(s.x, s.y + 2, s.z), s.voice);
            s.next = 400 + level.getRandom().nextInt(560);
        }
        if (level.getGameTime() % 20 == 0) {
            s.bull = stand(level, s.x, s.z, 14);
            if (s.bull != null && s.rival) {
                double turn = level.getRandom().nextDouble() * Math.PI * 2;
                s.other = stand(level, s.x + (int) (Math.cos(turn) * 45), s.z + (int) (Math.sin(turn) * 45), 20);
                if (s.other != null) s.bull.meet(s.other);
            }
        }
        return true;
    }

    static Elk stand(ServerLevel level, int x, int z, int around) {
        RandomSource r = level.getRandom();
        for (int i = 0; i < 24; i++) {
            int dx = i == 0 ? 0 : r.nextInt(2 * around + 1) - around, dz = i == 0 ? 0 : r.nextInt(2 * around + 1) - around;
            BlockPos p = Country.stand(level, x + dx, z + dz);
            if (p == null) continue;
            Elk elk = ElysiumMoments.ELK.spawn(level, p, EntitySpawnReason.EVENT);
            if (elk != null) elk.addTag(Country.TAG);
            return elk;
        }
        return null;
    }

    private Stags() {}
}
