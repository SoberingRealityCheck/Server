package dev.elysium.moments;

import dev.elysium.guide.Almanac;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Pronghorn that move as one. They graze until somebody comes too close; heads go up and white rumps flash through the herd,
 * and then all of it runs, wheels, and settles again a good way off.
 */
final class Herd {
    private static final double SPEED = 0.6;                         // blocks a tick: twice a sprinting player
    private static final int LOOK = 600;                             // ticks between looks for a place to put one

    private static final Map<ServerLevel, List<Herd>> HERDS = new HashMap<>();
    private static final Map<UUID, Long> RESTS = new HashMap<>();

    private final List<Pronghorn> herd = new ArrayList<>();
    private final RandomSource r;
    private byte act = Pronghorn.GRAZE;
    private int ticks, age, length;
    private double heading, wheel, wheelFrom, wheelFor;
    private Vec3 lead = Vec3.ZERO;                                   // the point the herd is strung around while it runs

    private Herd(RandomSource r) { this.r = r; }

    static void clear() { HERDS.clear(); RESTS.clear(); }

    static void tick(ServerLevel level) {
        List<Herd> here = HERDS.computeIfAbsent(level, l -> new ArrayList<>());
        if (level.getGameTime() % LOOK == 77) for (ServerPlayer p : level.players()) look(level, p, here);
        here.removeIf(h -> !h.step(level));
    }

    private static void look(ServerLevel level, ServerPlayer p, List<Herd> here) {
        RandomSource r = level.getRandom();
        if (p.isSpectator() || Almanac.sun(level, p.blockPosition()) < 4) return;
        int region = Country.region(level, p.getX(), p.getZ());
        if (!Plan.PRONGHORN.contains(region)) return;
        if (r.nextDouble() >= (Country.recorded(p, "pronghorn", region) ? Plan.PRONGHORN_CHANCE : Plan.PRONGHORN_FIRST)) return;
        if (level.getGameTime() - RESTS.getOrDefault(p.getUUID(), -100000L) < 24000) return;
        if (here.stream().anyMatch(h -> h.middle().distanceToSqr(p.position()) < 400 * 400)) return;
        boolean winter = Almanac.season(level).equals("winter");
        // They band together in winter; some of what one meets is only a few animals.
        int count = r.nextDouble() < Plan.BAND ? 3 + r.nextInt(4) : winter ? 20 + r.nextInt(15) : 8 + r.nextInt(9);
        for (int i = 0; i < 30; i++) {
            double turn = r.nextDouble() * Math.PI * 2, far = 75 + r.nextDouble() * 50;
            if (place(level, (int) (p.getX() + Math.cos(turn) * far), (int) (p.getZ() + Math.sin(turn) * far), count, true) != null) {
                RESTS.put(p.getUUID(), level.getGameTime());
                return;
            }
        }
    }

    /** A herd on open ground, or null if this is not such a place. */
    static Herd place(ServerLevel level, int x, int z, int count, boolean picky) {
        BlockPos at = Country.stand(level, x, z);
        if (at == null || picky && (Country.trees(level, at, 25) > 0.05 || !Country.dry(level, x, z, 0.22))) return null;
        Herd h = new Herd(RandomSource.create(level.getRandom().nextLong()));
        double wide = 2.6 + Math.sqrt(count) * (1.5 + h.r.nextDouble() * 0.7), stretch = 1 + h.r.nextDouble() * 0.9;
        h.heading = h.r.nextDouble() * Math.PI * 2;
        for (int i = 0; i < count * 3 && h.herd.size() < count; i++) {
            double turn = h.r.nextDouble() * Math.PI * 2, far = Math.sqrt(h.r.nextDouble()) * wide;
            double along = Math.cos(turn) * far * stretch, across = Math.sin(turn) * far;
            BlockPos p = Country.stand(level, (int) Math.round(x + along), (int) Math.round(z + across));
            if (p == null) continue;
            Pronghorn one = ElysiumMoments.PRONGHORN.spawn(level, p, EntitySpawnReason.EVENT);
            if (one == null) continue;
            one.addTag(Country.TAG);
            one.herd = h;
            one.setYRot((float) (Math.toDegrees(h.heading) + h.r.nextGaussian() * 60));
            h.herd.add(one);
        }
        if (h.herd.isEmpty()) return null;
        HERDS.computeIfAbsent(level, l -> new ArrayList<>()).add(h);
        return h;
    }

    int size() { return herd.size(); }

    private Vec3 middle() {
        Vec3 sum = Vec3.ZERO;
        for (Pronghorn p : herd) sum = sum.add(p.position());
        return herd.isEmpty() ? lead : sum.scale(1.0 / herd.size());
    }

    private boolean step(ServerLevel level) {
        herd.removeIf(p -> !p.isAlive() || p.isRemoved());
        if (herd.isEmpty()) return false;
        age++;
        ticks++;
        Vec3 middle = middle();
        double near = Double.MAX_VALUE;
        ServerPlayer threat = null;
        double alarm = 0;
        if (age % 4 == 0) for (ServerPlayer p : level.players()) {
            double d = Math.sqrt(herd.stream().mapToDouble(e -> e.distanceToSqr(p)).min().orElse(1e12));
            near = Math.min(near, d);
            if (p.isSpectator()) continue;
            double keep = p.isShiftKeyDown() ? 14 : p.isSprinting() || p.isPassenger() || p.isFallFlying() ? 55 : 38;
            if (d / keep < 1 && (threat == null || keep - d > alarm)) { threat = p; alarm = keep - d; }
        }
        if (age % 4 == 0 && (near > 230 || near > 120 && (age > 9600 || Almanac.sun(level, BlockPos.containing(middle)) < -6))) {
            herd.forEach(Pronghorn::discard);
            return false;
        }
        switch (act) {
            case Pronghorn.GRAZE -> {
                if (threat != null) startle(threat.position(), 12 + r.nextInt(16));
                else graze(level, middle);
            }
            case Pronghorn.ALERT -> {
                for (Pronghorn p : herd) if (ticks == p.late) { p.getNavigation().stop(); p.act(Pronghorn.ALERT); }
                if (ticks > length) bolt(middle);
            }
            default -> run(level);
        }
        return true;
    }

    private void graze(ServerLevel level, Vec3 middle) {
        for (Pronghorn p : herd) {
            if (r.nextInt(70) == 0) p.act(r.nextInt(5) < 3 ? Pronghorn.GRAZE : Pronghorn.STAND);
            if (r.nextInt(170) != 0 || !p.getNavigation().isDone()) continue;
            double wide = 3 + Math.sqrt(herd.size()) * 2;
            BlockPos to = BlockPos.containing(middle.x + r.nextGaussian() * wide, middle.y, middle.z + r.nextGaussian() * wide);
            p.act(Pronghorn.STAND);
            p.getNavigation().moveTo(to.getX(), Mth.floor(p.getY()), to.getZ(), 0.6);
        }
    }

    /** Something came too near. The alarm runs through the herd from the side it came from. */
    void startle(Vec3 from, int wait) {
        if (act == Pronghorn.RUN || act == Pronghorn.ALERT) return;
        Vec3 middle = middle();
        act = Pronghorn.ALERT;
        ticks = 0;
        length = wait;
        heading = Math.atan2(middle.z - from.z, middle.x - from.x) + (r.nextDouble() - 0.5) * 1.1;
        double first = herd.stream().mapToDouble(p -> p.position().distanceTo(from)).min().orElse(0);
        for (Pronghorn p : herd) {
            p.late = 1 + (int) ((p.position().distanceTo(from) - first) * 0.7) + r.nextInt(3);
            p.getLookControl().setLookAt(from.x, from.y + 1.5, from.z, 60, 40);
        }
    }

    private void bolt(Vec3 middle) {
        act = Pronghorn.RUN;
        ticks = 0;
        length = 280 + r.nextInt(170);
        wheel = (r.nextBoolean() ? 1 : -1) * Math.toRadians(70 + r.nextInt(61));
        wheelFrom = length * (0.2 + r.nextDouble() * 0.2);
        wheelFor = 55 + r.nextInt(60);
        lead = middle;
        for (Pronghorn p : herd) {
            Vec3 off = p.position().subtract(middle);
            double c = Math.cos(heading), s = Math.sin(heading);
            // strung out a little along the run and drawn in at the sides, everyone keeping about the side it was on
            p.along = (off.x * c + off.z * s) * 1.1 + r.nextGaussian() * 0.8;
            p.across = (-off.x * s + off.z * c) * 0.72 + r.nextGaussian() * 0.5;
            p.late = r.nextInt(9);
        }
    }

    private void run(ServerLevel level) {
        double ease = Math.min(1, ticks / 22.0) * Mth.clamp((length - ticks) / 45.0, 0, 1);
        if (ticks > wheelFrom && ticks < wheelFrom + wheelFor) heading += wheel / wheelFor;
        // Water or a drop ahead: turn along it.
        for (int far = 14; far <= 34 && ticks % 3 == 0; far += 10) {
            int x = (int) (lead.x + Math.cos(heading) * far), z = (int) (lead.z + Math.sin(heading) * far);
            if (!Country.dry(level, x, z, 0.75)) { heading += Math.signum(wheel) * 0.16; break; }
        }
        double c = Math.cos(heading), s = Math.sin(heading);
        lead = lead.add(c * SPEED * ease, 0, s * SPEED * ease);
        for (Pronghorn p : herd) {
            if (ticks < p.late) continue;
            p.act(ticks > length - 12 ? Pronghorn.STAND : Pronghorn.RUN);
            double sway = Math.sin((ticks + p.getId() * 13) * 0.045) * 0.7;
            double wx = lead.x + c * p.along - s * (p.across + sway), wz = lead.z + s * p.along + c * (p.across + sway);
            Vec3 pull = new Vec3((wx - p.getX()) * 0.06, 0, (wz - p.getZ()) * 0.06);
            if (pull.lengthSqr() > 0.09) pull = pull.normalize().scale(0.3);
            Vec3 stride = new Vec3(c * SPEED * ease, 0, s * SPEED * ease).add(pull.scale(0.3 + 0.7 * ease));
            // keep off the one in front
            for (Pronghorn q : herd) {
                double dx = p.getX() - q.getX(), dz = p.getZ() - q.getZ(), d = dx * dx + dz * dz;
                if (q != p && d < 2.6 && d > 1e-4) stride = stride.add(dx * 0.05 / d, 0, dz * 0.05 / d);
            }
            p.stride = p.stride.lerp(stride, 0.22);
        }
        if (ticks < length) return;
        act = Pronghorn.GRAZE;
        ticks = 0;
        for (Pronghorn p : herd) { p.act(Pronghorn.STAND); p.stride = Vec3.ZERO; }
    }

}
