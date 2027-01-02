package dev.elysium.netherlife;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** What keeps the hanging cities. */
public final class City {
    private City() {}

    /** Floats just out of reach. The rods about it race before it screams: get behind something, or hit it and the scream is lost. */
    public static final class Banshee extends Foe {
        public static final int SPIN = 1, STUNNED = 3;
        private Vec3 want;
        private final double phase = random.nextDouble() * 6.3;

        public Banshee(EntityType<? extends Banshee> type, Level level) { super(type, level); xpReward = 10; }
        @Override protected boolean flies() { return true; }

        @Override
        protected void live(ServerLevel level) {
            LivingEntity prey = getTarget();
            switch (doing()) {
                case SPIN -> {
                    setDeltaMovement(getDeltaMovement().scale(0.8));
                    if (prey == null) { go(0); return; }
                    face(prey.position(), 15);
                    if (act().age % 8 == 0) playSound(SoundEvents.NOTE_BLOCK_CHIME.value(), 1.5f, 0.6f + act().age * 0.03f);
                    if (act().age < 42) return;
                    playSound(voice("scream"), 2.5f, 1);
                    Vec3 mouth = getEyePosition(), way = prey.getEyePosition().subtract(mouth).normalize();
                    for (int i = 1; i < 14; i++) { Vec3 p = mouth.add(way.scale(i)); level.sendParticles(ParticleTypes.SONIC_BOOM, p.x, p.y, p.z, i % 4 == 0 ? 1 : 0, 0, 0, 0, 0); level.sendParticles(ParticleTypes.SOUL, p.x, p.y, p.z, 3, i * 0.08, i * 0.08, i * 0.08, 0.02); }
                    for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(16), this::foe)) {
                        Vec3 to = e.getEyePosition().subtract(mouth);
                        if (to.length() < 15 && to.normalize().dot(way) > 0.85 && hasLineOfSight(e) && hit(level, e, 5, 0.6, 0.15)) e.addEffect(new MobEffectInstance(MobEffects.DARKNESS, 90), this);
                    }
                    act().rest = 130;
                    go(0);
                }
                case STUNNED -> { steer(position().add(0, -3, 0), 0.12, 0.1); if (act().age > 50) { act().rest = 60; go(0); } }
                default -> {
                    if (prey != null) {
                        double a = phase + tickCount * 0.02;
                        steer(prey.position().add(7 * Math.cos(a), 3 + Math.sin(tickCount * 0.06), 7 * Math.sin(a)), 0.24, 0.1);
                        face(prey.position(), 15);
                        if (act().rest == 0 && distanceTo(prey) < 12 && hasLineOfSight(prey)) go(SPIN);
                    } else {
                        if (want == null || want.distanceTo(position()) < 1.5 || random.nextInt(120) == 0) want = spot(level, 9, 4, true);
                        steer(want == null ? position() : want, 0.12, 0.08);
                        face(position().add(getDeltaMovement().scale(20)), 10);
                    }
                }
            }
        }

        @Override
        public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
            boolean hurt = super.hurtServer(level, source, amount);
            if (hurt && doing() == SPIN && isAlive()) { playSound(voice("stun"), 1.5f, 1); go(STUNNED); }
            return hurt;
        }
    }

    /** Falls in a heap, and gets up again unless somebody sees to the heap. */
    public static final class Carcass extends Foe {
        public static final int HEAP = 3;

        public Carcass(EntityType<? extends Carcass> type, Level level) {
            super(type, level);
            xpReward = 7;
            act().reach = 2.3; act().damage = 5; act().windup = 12; act().cool = 20; act().pace = 1.1;
        }
        @Override protected double[] sizes() { return new double[]{0.95, 1.15}; }

        @Override
        protected void live(ServerLevel level) {
            if (doing() != HEAP) { fight(level); return; }
            if (act().age % 6 == 0) level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, getX(), getY() + 0.2, getZ(), 2 + act().age / 20, 0.3, 0.1, 0.3, 0.01);
            if (act().age < 90) return;
            mark(1);
            setHealth(getMaxHealth() * 0.6f);
            playSound(voice("rise"), 1.3f, 1);
            act().rest = 15;
            go(0);
        }

        @Override
        public void die(DamageSource source) {
            if (mark() == 0 && doing() != HEAP && !source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)) {
                setHealth(1);
                getNavigation().stop();
                playSound(voice("die"), 1, 1.1f);
                go(HEAP);
                return;
            }
            super.die(source);
        }
        @Override public boolean isPushable() { return doing() != HEAP && super.isPushable(); }
    }

    /** A soul that found a body of sand. It sinks away and comes up behind you; the ground smokes blue where it will. */
    public static final class Embody extends Foe {
        public static final int CLAW = 1, SINK = 2, RISE = 3;
        public Embody(EntityType<? extends Embody> type, Level level) { super(type, level); xpReward = 4; act().reach = 1.9; act().damage = 4; act().windup = 10; act().cool = 24; act().pace = 1.1; }

        private Vec3 behind(ServerLevel level, LivingEntity prey) {
            double yaw = Math.toRadians(prey.getYRot());
            Vec3 at = prey.position().add(Math.sin(yaw) * 2, 0, -Math.cos(yaw) * 2);
            for (int dy = 1; dy > -3; dy--) {
                BlockPos p = BlockPos.containing(at).above(dy);
                if (level.getBlockState(p).getCollisionShape(level, p).isEmpty() && level.getFluidState(p).isEmpty() && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), net.minecraft.core.Direction.UP)) return Vec3.atBottomCenterOf(p);
            }
            return null;
        }

        @Override
        protected void live(ServerLevel level) {
            LivingEntity prey = getTarget();
            if (doing() == SINK) {
                level.sendParticles(ParticleTypes.SOUL, getX(), getY() + 0.1, getZ(), 2, 0.3, 0, 0.3, 0.01);
                if (act().age < 16) return;
                Vec3 to = prey == null ? null : behind(level, prey);
                if (to != null) { snapTo(to.x, to.y, to.z); face(prey.position(), 360); }
                go(RISE);
            } else if (doing() == RISE) {
                level.sendParticles(ParticleTypes.SOUL, getX(), getY() + 0.1, getZ(), 4, 0.35, 0, 0.35, 0.02);
                if (act().age == 1) playSound(SoundEvents.SOUL_ESCAPE.value(), 2, 1);
                if (act().age < 18) return;
                sweep(level);
                level.broadcastEntityEvent(this, (byte) 4);
                act().rest = 30;
                mark(0);
                go(0);
            } else {
                if (doing() == 0 && prey != null && act().rest == 0 && distanceTo(prey) > 4 && distanceTo(prey) < 14 && onGround() && random.nextInt(25) == 0) { getNavigation().stop(); go(SINK); return; }
                fight(level);
            }
        }
        /** Under the ground nothing touches it. */
        @Override public boolean hurtServer(ServerLevel level, DamageSource source, float amount) { return (doing() != SINK || act().age < 8) && super.hurtServer(level, source, amount); }
    }
}
