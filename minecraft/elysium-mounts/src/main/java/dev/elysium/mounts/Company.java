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

    private static final class Ride { AbstractHorse mount; Vec3 at; double pace, gone; int aboard; }
    private static final class Call { AbstractHorse mount; int ticks, stuck; double best = 1e9; }
    private static final Map<UUID, Ride> RIDES = new HashMap<>();
    private static final Map<UUID, Call> CALLS = new HashMap<>();

    /** When a pat last added to each mount's trust, in ticks of the server. Kept by the mount, or getting off and on again would make the next one count. */
    private static final Map<UUID, Integer> PATTED = new HashMap<>();
    private static final int BETWEEN = 600;

    private Company() {}

    static void clear() { RIDES.clear(); CALLS.clear(); PATTED.clear(); }

    static void tick(MinecraftServer server) {
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            AbstractHorse on = p.getVehicle() instanceof AbstractHorse h && h.getControllingPassenger() == p ? h : null;
            Ride ride = RIDES.get(p.getUUID());
            if (ride != null && ride.mount != on) {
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
                if (on.isTamed()) ((AttachmentTarget) p).setAttached(ElysiumMounts.LAST, on.getUUID());
            }
            Vec3 went = on.position().subtract(ride.at);
            ride.at = on.position();
            // Moves come from the rider's game, some ticks none and then several at once: the pace is evened out, the way is not.
            double far = went.horizontalDistance();
            if (far > 8) { ride.pace = 0; continue; }                     // put somewhere else
            ride.pace += (far - ride.pace) * 0.25;
            if (!aboard(ride, on)) ride.gone += far;                        // carried is not ridden
            if (ride.gone > 50) { learn(on, ride.gone / 6000); ride.gone = 0; }
            if (on.isSaddled() && far > 0.01 && !aboard(ride, on)) trample(p, on, went, ride.pace);
        }
        RIDES.keySet().removeIf(id -> server.getPlayerList().getPlayer(id) == null);
        for (Iterator<Map.Entry<UUID, Call>> i = CALLS.entrySet().iterator(); i.hasNext(); ) {
            var e = i.next();
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            if (p == null || !come(p, e.getValue())) i.remove();
        }
    }

    /** On a ship, or was a moment ago: it may be in the middle of a jump. */
    private static boolean aboard(Ride ride, AbstractHorse m) {
        if (ElysiumMounts.aboard(m)) ride.aboard = 20; else if (ride.aboard > 0) ride.aboard = m.onGround() ? 0 : ride.aboard - 1;
        return ride.aboard > 0;
    }

    /** Some of what is still missing to full trust: quick at first, slow at the end. */
    private static void learn(AbstractHorse mount, double part) {
        float trust = ElysiumMounts.trust(mount);
        ((AttachmentTarget) mount).setAttached(ElysiumMounts.TRUST, (float) (trust + (1 - trust) * Math.min(1, part * (Prayers.has(mount, Prayers.KINSHIP) ? 3 : 1))));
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
                    learn(m, 0.02);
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
            p.sendOverlayMessage(Component.translatable("elysium_mounts.no_answer"));
            return;
        }
        if (h.isLeashed()) { h.playAmbientSound(); return; }              // it answers, but it is tied up
        h.clearHome();
        h.setEating(false);
        h.playAmbientSound();
        Call call = new Call();
        call.mount = h;
        CALLS.put(p.getUUID(), call);
    }

    /** False once it is there, or cannot come. */
    private static boolean come(ServerPlayer p, Call c) {
        AbstractHorse h = c.mount;
        if (!h.isAlive() || h.isRemoved() || h.isVehicle() || h.isLeashed() || h.level() != p.level()) return false;
        double far = h.distanceTo(p);
        if (far < 3.5 || ++c.ticks > 1200) { h.getNavigation().stop(); h.setHomeTo(h.blockPosition(), GRAZES); return false; }
        if (c.ticks % 10 != 1) return true;
        if (far < c.best - 1) { c.best = far; c.stuck = 0; } else if (++c.stuck > 14) {
            h.setHomeTo(h.blockPosition(), GRAZES);
            p.sendOverlayMessage(Component.translatable("elysium_mounts.cannot_come"));
            return false;
        }
        double pace = far > 12 ? 1.7 : 1.1;
        if (far < 14 && h.getNavigation().moveTo(p, pace)) return true;
        Vec3 next = LandRandomPos.getPosTowards(h, 14, 8, p.position());
        if (next != null && (h.getNavigation().isDone() || c.ticks % 40 == 1)) h.getNavigation().moveTo(next.x, next.y, next.z, pace);
        return true;
    }
}
