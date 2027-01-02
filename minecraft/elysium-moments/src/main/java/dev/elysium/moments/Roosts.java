package dev.elysium.moments;

import dev.elysium.guide.Almanac;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The cranes of the Middle Rio Grande. Real ones winter there from November to the end of January, tens of thousands about the
 * Bosque del Apache: so a flock stands at that place every night of those weeks, and at a few others up the river that change.
 * On most mornings they trickle away; now and then the whole roost goes up at once.
 */
final class Roosts {
    private static final double SEEN = 330;

    private static final class Roost {
        final int x, z;
        final long seed;
        BlockPos at;
        CraneFlock flock;
        boolean dry;                     // no water after all
        boolean left;                    // gone for the day
        double lift;                     // the sun's height at which they go
        Roost(int x, int z, long seed) { this.x = x; this.z = z; this.seed = seed; }
    }

    private static final Map<ServerLevel, List<Roost>> ROOSTS = new HashMap<>();
    private static final Map<ServerLevel, Integer> TERMS = new HashMap<>();

    static void clear() { ROOSTS.clear(); TERMS.clear(); }

    static void tick(ServerLevel level) {
        if (level.getGameTime() % 20 != 3 || level.players().isEmpty()) return;
        int term = Almanac.term(level);
        List<Roost> all = ROOSTS.computeIfAbsent(level, l -> new ArrayList<>());
        if (TERMS.getOrDefault(level, -2) != term) {
            TERMS.put(level, term);
            all.removeIf(r -> r.flock == null || r.flock.isRemoved());
            if (Plan.CRANE_TERMS.contains(term)) choose(level, term, all);
        }
        for (Roost r : all) tick(level, r);
        if (Plan.CRANE_TERMS.contains(term) && level.getGameTime() % 600 == 3) for (ServerPlayer p : level.players()) forage(level, p, all);
        if (level.getGameTime() % 600 == 303) for (ServerPlayer p : level.players()) meadow(level, p, term);
    }

    /** Away from the Rio Grande they nest or rest in wet meadows, a pair or a few together. */
    private static void meadow(ServerLevel level, ServerPlayer p, int term) {
        int region = Country.region(level, p.getX(), p.getZ());
        int[] stay = Plan.MEADOWS.get(region);
        if (stay == null || term < stay[0] || term > stay[1] || p.isSpectator() || Almanac.sun(level, p.blockPosition()) < 4) return;
        RandomSource r = level.getRandom();
        if (r.nextDouble() >= (Country.recorded(p, "crane", region) ? Plan.CRANE_AGAIN : Plan.CRANE_FIRST)) return;
        if (!level.getEntitiesOfClass(Crane.class, p.getBoundingBox().inflate(200)).isEmpty()) return;
        for (int i = 0; i < 60; i++) {
            double turn = r.nextDouble() * Math.PI * 2, far = 45 + r.nextDouble() * 60;
            int x = (int) (p.getX() + Math.cos(turn) * far), z = (int) (p.getZ() + Math.sin(turn) * far);
            if (near(level, x, z) < 1 && group(level, x, z, r.nextInt(3) == 0 ? 4 + r.nextInt(6) : 2, true) > 0) return;
        }
    }

    /** This fortnight's places: the ones they always use, and others along the river. */
    private static void choose(ServerLevel level, int term, List<Roost> all) {
        RandomSource r = RandomSource.create(level.getSeed() * 31 + term * 7919L);
        List<int[]> places = new ArrayList<>(Plan.ALWAYS);
        for (int i = 0; i < Plan.OTHERS; i++) {
            int leg = r.nextInt(Plan.RIVER.size() - 1);
            int[] a = Plan.RIVER.get(leg), b = Plan.RIVER.get(leg + 1);
            double t = r.nextDouble();
            places.add(new int[]{(int) (a[0] + (b[0] - a[0]) * t), (int) (a[1] + (b[1] - a[1]) * t)});
        }
        for (int[] p : places) all.add(new Roost(p[0], p[1], r.nextLong()));
    }

    /** The shallowest, wettest ground within a walk of the place on the map. The river keeps its own course, so it is looked for. */
    private static BlockPos settle(ServerLevel level, Roost roost) {
        for (int i = 0; i < 9; i++)                                  // the whole of it has to be there to be compared
            if (Double.isNaN(Country.height(level, roost.x + (i % 3 - 1) * 1600, roost.z + (i / 3 - 1) * 1600))) return null;
        RandomSource r = RandomSource.create(roost.seed);
        int best = -1, bx = roost.x, bz = roost.z;
        for (int i = 0; i < 260; i++) {
            double turn = r.nextDouble() * Math.PI * 2, far = r.nextDouble() * (i < 60 ? 160 : 1600);
            int x = roost.x + (int) (Math.cos(turn) * far), z = roost.z + (int) (Math.sin(turn) * far), wet = 0;
            if (!Country.wet(level, x, z)) continue;
            for (int k = 0; k < 12; k++) {
                double a = k * Math.PI / 6, reach = k % 2 == 0 ? 11 : 24;
                if (Country.wet(level, x + (int) (Math.cos(a) * reach), z + (int) (Math.sin(a) * reach))) wet++;
            }
            wet += 4 * (1 - near(level, x, z));                       // damp meadow is wet too: rather by the river itself
            if (wet > best) { best = wet; bx = x; bz = z; }
            if (wet >= 13 && i > 40) break;
        }
        roost.dry = best < 0;
        double y = Country.height(level, bx, bz);
        return Double.isNaN(y) ? null : BlockPos.containing(bx, y, bz);
    }

    /** 0 at open water, 1 away from it. */
    private static double near(ServerLevel level, int x, int z) {
        try {
            return dev.elysium.atlas.flora.Ground.of((net.minecraft.world.level.Level) level).calm(x, z);
        } catch (RuntimeException late) {
            return 1;
        }
    }

    /** The middle of the widest shallows about, now that the blocks themselves are there to look at; the same place if there are none. */
    private static BlockPos shallows(ServerLevel level, BlockPos at) {
        RandomSource r = level.getRandom();
        BlockPos found = at;
        int best = 3;
        for (int i = 0; i < 220; i++) {
            double turn = r.nextDouble() * Math.PI * 2, far = Math.sqrt(r.nextDouble()) * 110;
            int x = at.getX() + (int) (Math.cos(turn) * far), z = at.getZ() + (int) (Math.sin(turn) * far), score = depth(level, x, z, at.getY());
            if (score == 0) continue;
            for (int k = 0; k < 14; k++) {
                double a = k * Math.PI / 7, reach = 7 + k % 3 * 9;
                score += depth(level, x + (int) (Math.cos(a) * reach), z + (int) (Math.sin(a) * reach), at.getY());
            }
            if (score > best) { best = score; found = Country.top(level, x, z, at.getY()); }
        }
        return found == null ? at : found;
    }

    /** 3 for water a crane can stand in, 1 for deeper water, 0 for land. */
    private static int depth(ServerLevel level, int x, int z, int y) {
        BlockPos p = Country.top(level, x, z, y);
        if (p == null || level.getFluidState(p.below()).isEmpty()) return 0;
        return level.getFluidState(p.below(2)).isEmpty() ? 3 : 1;
    }

    private static void tick(ServerLevel level, Roost r) {
        ServerPlayer near = null;
        double best = 2600 * 2600;
        for (ServerPlayer p : level.players()) {
            double dx = p.getX() - (r.at == null ? r.x : r.at.getX()), dz = p.getZ() - (r.at == null ? r.z : r.at.getZ());
            if (dx * dx + dz * dz < best) { best = dx * dx + dz * dz; near = p; }
        }
        if (near == null) return;
        if (r.dry) return;
        if (r.at == null) { r.at = settle(level, r); return; }
        float sun = Almanac.sun(level, r.at);
        boolean morning = Almanac.morning(level, r.at);
        if (r.flock != null && !r.flock.isRemoved()) {
            if (!r.flock.staying()) r.left = true;
            else if (morning && sun > r.lift) {
                if (level.getRandom().nextDouble() < Plan.LIFTOFF) r.flock.leave();
                else r.flock.drift(420 + level.getRandom().nextInt(420));
            }
            else if (best > 460 * 460) r.flock.discard();
            return;
        }
        r.flock = null;
        if (sun > 10) { r.left = false; r.lift = level.getRandom().nextDouble() * 8 - 2; }
        boolean evening = !morning && sun < -0.5 && sun > -9, night = sun <= -9 || morning && sun < r.lift - 1.5;
        if (r.left || best > SEEN * SEEN || !evening && !night) return;
        BlockPos at = Country.top(level, r.at.getX(), r.at.getZ(), r.at.getY());
        if (at == null || !level.isPositionEntityTicking(at)) return;
        r.at = at = shallows(level, at);
        r.flock = CraneFlock.place(level, at, 220 + level.getRandom().nextInt(200), evening);
    }

    /** By day they feed in small groups on the open ground around. */
    private static void forage(ServerLevel level, ServerPlayer p, List<Roost> all) {
        RandomSource r = level.getRandom();
        if (p.isSpectator() || r.nextDouble() >= Plan.FORAGE || Almanac.sun(level, p.blockPosition()) < 6) return;
        if (all.stream().noneMatch(s -> Math.hypot(p.getX() - s.x, p.getZ() - s.z) < 3000)) return;
        if (!level.getEntitiesOfClass(Crane.class, p.getBoundingBox().inflate(200)).isEmpty()) return;
        for (int i = 0; i < 24; i++) {
            double turn = r.nextDouble() * Math.PI * 2, far = 50 + r.nextDouble() * 50;
            if (group(level, (int) (p.getX() + Math.cos(turn) * far), (int) (p.getZ() + Math.sin(turn) * far), 2 + r.nextInt(8), true) > 0) return;
        }
    }

    static int group(ServerLevel level, int x, int z, int count, boolean picky) {
        BlockPos at = Country.stand(level, x, z);
        if (at == null || picky && Country.trees(level, at, 15) > 0.08) return 0;
        RandomSource r = level.getRandom();
        int made = 0;
        for (int i = 0; i < count * 3 && made < count; i++) {
            BlockPos p = Country.stand(level, x + (int) (r.nextGaussian() * 6), z + (int) (r.nextGaussian() * 6));
            Crane c = p == null ? null : ElysiumMoments.CRANE.spawn(level, p, EntitySpawnReason.EVENT);
            if (c == null) continue;
            c.addTag(Country.TAG);
            made++;
        }
        return made;
    }

    /** The nearest place cranes sleep at these days, or null. */
    static BlockPos nearest(ServerLevel level, Vec3 to) {
        return ROOSTS.getOrDefault(level, List.of()).stream().filter(r -> r.at != null && !r.dry).map(r -> r.at)
                .min(java.util.Comparator.comparingDouble(at -> at.distToCenterSqr(to))).orElse(null);
    }

    private Roosts() {}
}
