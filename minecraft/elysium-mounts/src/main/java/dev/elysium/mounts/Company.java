package dev.elysium.mounts;

import net.fabricmc.fabric.api.attachment.v1.AttachmentTarget;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.entity.animal.equine.AbstractHorse;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;

/** The server's part of riding: a mount waits where it was left, comes when whistled for, and tramples monsters. */
public final class Company {
    /** How far a whistle carries, in blocks. */
    static final double HEARD = 128;
    /** How far a mount strays from where its rider got off. */
    private static final int GRAZES = 7;

    private static final class Ride { AbstractHorse mount; Vec3 at; double pace; int aboard; }
    private static final class Call { AbstractHorse mount; int ticks, stuck; double best = 1e9; int tried; }
    private static final Map<UUID, Ride> RIDES = new HashMap<>();
    private static final Map<UUID, Call> CALLS = new HashMap<>();

    /** When a pat last added to each mount's trust, in ticks of the server. Kept by the mount, or getting off and on again would make the next one count. */
    private static final Map<UUID, Integer> PATTED = new HashMap<>();
    private static final int BETWEEN = 6000;
    private static final double PAT = 0.005;

    private Company() {}

    static void clear() { RIDES.clear(); CALLS.clear(); PATTED.clear(); WAYS.clear(); Afar.clear(); }

    static void tick(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            AbstractHorse on = p.getVehicle() instanceof AbstractHorse h && h.getControllingPassenger() == p ? h : null;
            Ride ride = RIDES.get(p.getUUID());
            if (ride != null && ride.mount != on) {
                if (ride.mount.isAlive() && !ride.mount.isRemoved()) Afar.ridden(ride.mount, p);
                if (ride.mount.isAlive() && ride.mount.isTamed()) ride.mount.setHomeTo(ride.mount.blockPosition(), GRAZES);
                RIDES.remove(p.getUUID());
                ride = null;
            }
            if (on == null) continue;
            if (ride == null) {
                RIDES.put(p.getUUID(), ride = new Ride());
                ride.mount = on;
                ride.at = on.position();
                on.clearHome();
                CALLS.remove(p.getUUID());
                Afar.ridden(on, p);
                if (on.isTamed()) ((AttachmentTarget) p).setAttached(ElysiumMounts.LAST, on.getUUID());
            }
            Vec3 went = on.position().subtract(ride.at);
            ride.at = on.position();
            // Moves come from the rider's game, some ticks none and then several at once: the pace is evened out, the way is not.
            double far = went.horizontalDistance();
            if (far > 8) { ride.pace = 0; continue; }                     // put somewhere else
            ride.pace += (far - ride.pace) * 0.25;
            if (server.getTickCount() % 20 == 0) travel(on, on.position(), aboard(ride, on), server.getTickCount());
            if (on.isSaddled() && far > 0.01 && !aboard(ride, on)) trample(p, on, went, ride.pace);
        }
        RIDES.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
        for (Iterator<Map.Entry<UUID, Call>> i = CALLS.entrySet().iterator(); i.hasNext(); ) {
            var e = i.next();
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p == null || !come(p, e.getValue())) i.remove();
        }
    }

    /** It sets out to its rider. */
    static void coming(ServerPlayer p, AbstractHorse h) {
        h.clearHome();
        h.setEating(false);
        Call call = new Call();
        call.mount = h;
        CALLS.put(p.getUUID(), call);
    }

    static boolean comingToOther(ServerPlayer p, UUID mount) {
        for (var c : CALLS.entrySet()) if (!c.getKey().equals(p.getUUID()) && c.getValue().mount.getUUID().equals(mount)) return true;
        return false;
    }

    /** On a ship, or was a moment ago: it may be in the middle of a jump. */
    private static boolean aboard(Ride ride, AbstractHorse m) {
        if (ElysiumMounts.aboard(m)) ride.aboard = 20; else if (ride.aboard > 0) ride.aboard = m.onGround() ? 0 : ride.aboard - 1;
        return ride.aboard > 0;
    }

    /** Where each mount has lately been on its way, a mark every LEG blocks. Kept by the mount, as getting off and on is not a new way. */
    private static final class Way { final ArrayDeque<Vec3> marks = new ArrayDeque<>(); Vec3 at; int since; }
    private static final Map<UUID, Way> WAYS = new HashMap<>();
    private static final int LEG = 48, MARKS = 32;
    /** Seconds of riding that teach it a certain part of the rest: full trust takes four hours. */
    private static final double SLOW = 4730;

    /**
     * Trust grows with the time it is on its way somewhere: a leg counts once it is LEG blocks from every one of the last marks, so laps
     * of less than a mile and a ship that carries it teach it nothing. Any pace from a trot up counts alike; slower, it goes by the distance.
     */
    private static void travel(AbstractHorse m, Vec3 at, boolean carried, int now) {
        Way way = WAYS.computeIfAbsent(m.getUUID(), id -> new Way());
        boolean moved = way.at != null && way.at.distanceToSqr(at) > LEG * LEG;                            // put somewhere else
        way.at = at;
        if (carried || moved || way.marks.isEmpty()) { way.marks.clear(); way.marks.add(at); way.since = now; return; }
        for (Vec3 mark : way.marks) if (mark.distanceToSqr(at) < LEG * LEG) return;
        learn(m, Math.min((now - way.since) / 20.0, LEG / 5.0) / SLOW);
        way.marks.add(at);
        way.since = now;
        if (way.marks.size() > MARKS) way.marks.removeFirst();
    }

    /** Some of what is still missing to full trust: quick at first, slow at the end. It is aimed a little past full, so as to get there. */
    private static void learn(AbstractHorse mount, double part) {
        float trust = ElysiumMounts.trust(mount);
        double more = (1.05 - trust) * Math.min(1, part * (Prayers.has(mount, Prayers.KINSHIP) ? 1.2 : 1));
        ((AttachmentTarget) mount).setAttached(ElysiumMounts.TRUST, (float) Math.min(1, trust + more));
    }

    /** For tests: what so many seconds at ten blocks a second teach it round a ring of this radius. */
    public static String laps(AbstractHorse m, double radius, int seconds) {
        WAYS.remove(m.getUUID());
        for (int s = 0; s < seconds; s++) travel(m, new Vec3(Math.cos(s * 10 / radius) * radius, 64, Math.sin(s * 10 / radius) * radius), false, s * 20);
        WAYS.remove(m.getUUID());
        return String.format("%d s round a ring of %.0f: trust %.3f", seconds, radius, ElysiumMounts.trust(m));
    }

    /** For tests: what so many seconds on the way and so many pats would teach it. */
    public static String lesson(AbstractHorse m, int seconds, int pats) {
        for (int i = 0; i < seconds; i += 8) learn(m, 8 / SLOW);
        for (int i = 0; i < pats; i++) learn(m, PAT);
        return String.format("after %d s and %d pats: trust %.3f", seconds, pats, ElysiumMounts.trust(m));
    }

    static void act(ServerPlayer p, byte what) {
        Ride ride = RIDES.get(p.getUUID());
        if (ride == null || ride.mount != p.getVehicle()) return;
        AbstractHorse m = ride.mount;
        switch (what) {
            case ElysiumMounts.Act.SNORT -> m.playSound(m instanceof Elk ? SoundEvents.HORSE_BREATHE : SoundEvents.HORSE_ANGRY, 0.7f, 0.9f + m.getRandom().nextFloat() * 0.2f);
            case ElysiumMounts.Act.REAR -> m.makeMad();
            case ElysiumMounts.Act.PAT -> {
                // Every pat is answered. One that adds to its trust gets its voice and hearts, one for each fifth of trust it has.
                int now = p.level().getServer().getTickCount();
                PATTED.values().removeIf(at -> now - at > BETWEEN);
                boolean counts = PATTED.putIfAbsent(m.getUUID(), now) == null;
                m.level().playSound(null, m, SoundEvents.ARMOR_EQUIP_LEATHER.value(), m.getSoundSource(), 0.5f, 1.3f + m.getRandom().nextFloat() * 0.2f);
                if (counts) {
                    learn(m, PAT);
                    m.playAmbientSound();
                    Vec3 neck = m.position().add(Vec3.directionFromRotation(0, m.getYRot()).scale(2.2)).add(0, m.getBbHeight() + 0.7, 0);
                    ((ServerLevel) m.level()).sendParticles(net.minecraft.core.particles.ParticleTypes.HEART, neck.x, neck.y, neck.z, Math.max(1, (int) Math.ceil(ElysiumMounts.trust(m) * 5)), 0.35, 0.2, 0.35, 0.02);
                } else m.playSound(SoundEvents.HORSE_BREATHE, 1, 0.85f + m.getRandom().nextFloat() * 0.15f);
                net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking.send(p, new ElysiumMounts.Patted(counts));
            }
            case ElysiumMounts.Act.GRAZE -> { if (m.level().getBlockState(m.blockPosition().below()).is(net.minecraft.world.level.block.Blocks.GRASS_BLOCK)) m.setEating(true); }
            case ElysiumMounts.Act.LOOK_UP -> m.setEating(false);
            default -> {}
        }
    }

    /** What stands in the way of a running mount is knocked aside. Only monsters, and whatever is after the rider. */
    private static void trample(ServerPlayer rider, AbstractHorse mount, Vec3 went, double pace) {
        if (pace < 0.3) return;
        double speed = Math.min(pace, 1);
        ServerLevel level = rider.level();
        Vec3 way = new Vec3(went.x, 0, went.z).normalize();
        boolean elk = mount instanceof Elk;
        AABB reach = mount.getBoundingBox().inflate(0.35, 0, 0.35).expandTowards(way.scale(0.9)).expandTowards(went.scale(-1));
        for (LivingEntity hit : level.getEntitiesOfClass(LivingEntity.class, reach, t -> t != rider && t != mount && t.isAlive() && t.getVehicle() != mount
                && (t instanceof Enemy || t instanceof Mob m && m.getTarget() == rider))) {
            float harm = (float) (speed * (elk ? 14 : 7) * (elk && ((Elk) mount).isBull() ? 1.25 : 1) * (Prayers.has(mount, Prayers.WARHORSE) ? 1.6 : 1));
            var kind = level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(ElysiumMounts.TRAMPLE);
            if (!hit.hurtServer(level, new DamageSource(kind, mount, rider), harm)) continue;
            // Off to the side it already stands on, so the way ahead clears.
            Vec3 off = hit.position().subtract(mount.position());
            double side = Math.signum(way.x * off.z - way.z * off.x);
            if (side == 0) side = 1;
            Vec3 push = new Vec3(way.x * 0.6 - way.z * side, 0, way.z * 0.6 + way.x * side).normalize();
            double firm = 1 - hit.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE), hard = (elk ? 0.95 : 0.6) * firm;
            hit.setDeltaMovement(push.x * hard, 0.32 * firm, push.z * hard);
            hit.hurtMarked = true;
            level.playSound(null, hit.blockPosition(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 0.8f, elk ? 0.7f : 0.9f);
        }
    }

    static void whistle(ServerPlayer p) {
        if (p.isPassenger()) return;
        ServerLevel level = p.level();
        level.playSound(null, p.blockPosition(), SoundEvents.NOTE_BLOCK_FLUTE.value(), SoundSource.PLAYERS, 1, 1.6f);
        UUID last = ((AttachmentTarget) p).getAttached(ElysiumMounts.LAST);
        Entity found = last == null ? null : level.getEntity(last);
        if (!(found instanceof AbstractHorse h) || !h.isAlive() || h.isVehicle() || h.distanceTo(p) > HEARD) {
            String said = found != null && found.isVehicle() ? "in_use" : Afar.call(p, last);
            if (said != null) Afar.answer(p, last, said);
            return;
        }
        if (Afar.taken(p, last)) return;
        h.playAmbientSound();
        if (h.isLeashed()) return;              // it answers, but it is tied up
        coming(p, h);
    }

    /** False once it is there, or cannot come. */
    private static boolean come(ServerPlayer p, Call c) {
        AbstractHorse h = c.mount;
        if (!h.isAlive() || h.isRemoved() || h.isVehicle() || h.isLeashed() || h.level() != p.level()) return false;
        double far = h.distanceTo(p);
        if (far < 3.5 || ++c.ticks > 1200) { h.getNavigation().stop(); h.setHomeTo(h.blockPosition(), GRAZES); return false; }
        if (c.ticks % 10 != 1) return true;
        if (far > HEARD && Afar.blessed(h) && Afar.bring(p, h, 0)) { c.best = 1e9; return true; }       // its rider has gone on meanwhile
        if (far < c.best - 1) { c.best = far; c.stuck = 0; } else if (++c.stuck > 14) {
            // No fence or canyon keeps a blessed one: it finds another way round, out of sight.
            if (c.tried < 3 && Afar.blessed(h) && Afar.bring(p, h, ++c.tried)) { c.best = 1e9; c.stuck = 0; return true; }
            h.setHomeTo(h.blockPosition(), GRAZES);
            Afar.cry(p, h.position(), h instanceof Elk ? SoundEvents.HORSE_BREATHE : SoundEvents.HORSE_ANGRY, 0.7f, 0.9f);        // it has given up
            return false;
        }
        double pace = far > 12 ? 1.7 : 1.1;
        if (far < 14 && h.getNavigation().moveTo(p, pace)) return true;
        Vec3 next = LandRandomPos.getPosTowards(h, 14, 8, p.position());
        if (next != null && (h.getNavigation().isDone() || c.ticks % 40 == 1)) h.getNavigation().moveTo(next.x, next.y, next.z, pace);
        return true;
    }
}
