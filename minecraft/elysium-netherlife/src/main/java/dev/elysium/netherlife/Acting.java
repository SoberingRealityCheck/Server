package dev.elysium.netherlife;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** What monsters and animals have in common: one thing done at a time (0 is its ordinary life), and blows one can see coming. */
public interface Acting {
    Act act();
    byte doing();
    /** A kind, a charge, a mood: what it means is the creature's own business. */
    byte mark();
    void go(int what);
    void mark(int what);

    /** An entity event: it stirs where it sleeps. */
    byte TWITCH = 61;

    private Mob me() { return (Mob) this; }

    default boolean rooted() { return doing() != 0; }

    default void face(Vec3 at, float most) {
        Vec3 to = at.subtract(me().position());
        if (to.horizontalDistanceSqr() < 1e-4) return;
        float yaw = Mth.approachDegrees(me().getYRot(), (float) Math.toDegrees(Math.atan2(to.z, to.x)) - 90, most);
        me().setYRot(yaw); me().setYBodyRot(yaw); me().setYHeadRot(yaw);
    }

    /** Whom its blows are for: not its own kind, nor whatever else happens to stand there. */
    default boolean foe(LivingEntity e) {
        return e != this && e.isAlive() && !(e instanceof Player p && (p.isCreative() || p.isSpectator()))
                && (e == me().getTarget() || e instanceof Player && !(this instanceof TamableAnimal) || e instanceof TamableAnimal t && t.isTame() && !(this instanceof TamableAnimal));
    }

    default boolean hit(ServerLevel level, LivingEntity e, double damage, double push, double up) {
        if (!e.hurtServer(level, me().damageSources().mobAttack(me()), (float) damage)) return false;
        Vec3 away = e.position().subtract(me().position()).multiply(1, 0, 1).normalize();
        e.push(away.x * push, up, away.z * push);
        e.hurtMarked = true;
        return true;
    }

    /** Strikes whoever is before it; true if it hit anyone. */
    default boolean sweep(ServerLevel level) {
        Act a = act();
        boolean any = false;
        double yaw = Math.toRadians(me().yBodyRot);
        Vec3 ahead = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, me().getBoundingBox().inflate(a.reach + 1, 1.5, a.reach + 1), this::foe)) {
            Vec3 to = e.position().subtract(me().position()).multiply(1, 0, 1);
            if (to.length() > a.reach + e.getBbWidth() / 2 + 0.3) continue;
            if (to.length() > 0.6 && to.normalize().dot(ahead) < Math.cos(Math.toRadians(a.arc / 2))) continue;
            any |= hit(level, e, a.damage, a.push, a.up);
        }
        return any;
    }

    /** Walks up to its foe, draws back, and strikes where the foe was a moment before: a step aside is enough. */
    default void fight(ServerLevel level) {
        Act a = act();
        LivingEntity prey = me().getTarget();
        if (doing() == 0) {
            if (prey == null || !prey.isAlive()) return;
            me().getLookControl().setLookAt(prey, 30, 30);
            if (me().distanceTo(prey) - prey.getBbWidth() / 2 < a.reach * 0.85 && a.rest == 0 && me().hasLineOfSight(prey)) { me().getNavigation().stop(); go(1); warn(level); }
            else if (me().tickCount % 8 == 0) me().getNavigation().moveTo(prey, a.pace);
        } else if (doing() == 1) {
            if (prey != null && a.age < a.windup * 2 / 3) face(prey.position(), 20);
            if (a.age >= a.windup) { blow(level); level.broadcastEntityEvent(me(), (byte) 4); a.rest = a.cool; go(0); }
        }
    }

    default void warn(ServerLevel level) {}
    default void blow(ServerLevel level) { sweep(level); }

    /** The ground jumps where a heavy blow lands. */
    default void thud(ServerLevel level, Vec3 at, int bits) {
        BlockState s = level.getBlockState(BlockPos.containing(at).below());
        if (!s.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s), at.x, at.y + 0.1, at.z, bits, 0.9, 0.1, 0.9, 0.1);
        level.playSound(null, at.x, at.y, at.z, SoundEvents.MACE_SMASH_GROUND, me().getSoundSource(), 0.8f, 0.8f);
    }

    default Vec3 ahead(double far) { double yaw = Math.toRadians(me().yBodyRot); return me().position().add(-Math.sin(yaw) * far, 0, Math.cos(yaw) * far); }

    /** Flying: leans its way toward a place, no faster than pace. */
    default void steer(Vec3 want, double pace, double quick) {
        Vec3 to = want.subtract(me().position());
        double far = to.length();
        Vec3 push = far < 0.05 ? Vec3.ZERO : to.scale(Math.min(pace, far * 0.25) / far);
        me().setDeltaMovement(me().getDeltaMovement().lerp(push, quick));
    }

    /** An open spot about here to drift to, not over lava unless it doesn't mind; null when this try finds none. */
    default Vec3 spot(ServerLevel level, int wide, int high, boolean lava) {
        var r = me().getRandom();
        BlockPos p = me().blockPosition().offset(r.nextInt(wide * 2 + 1) - wide, r.nextInt(high * 2 + 1) - high, r.nextInt(wide * 2 + 1) - wide);
        return level.isLoaded(p) && level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir() && level.getBlockState(p.below()).isAir() && (lava || level.getFluidState(p.below(3)).isEmpty()) ? Vec3.atCenterOf(p) : null;
    }
}
