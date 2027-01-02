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

/** Crystalline chasm and frozen rivers: those that lie in wait, and those that run you down. */
public final class Hunters {
    private Hunters() {}

    /** Hangs off, darts through, and is gone again. Whoever it stings glows, and everything else can see them. */
    public static final class Glowsquito extends Foe {
        public static final int AIM = 1, DART = 2;
        private final double phase = random.nextDouble() * 6.3;
        private Vec3 want;

        public Glowsquito(EntityType<? extends Glowsquito> type, Level level) { super(type, level); xpReward = 3; }
        @Override protected boolean flies() { return true; }
        @Override protected double[] sizes() { return new double[]{0.7, 1.1}; }
        @Override public int getAmbientSoundInterval() { return 50; }
        @Override protected float getSoundVolume() { return 0.5f; }

        @Override
        protected void live(ServerLevel level) {
            LivingEntity prey = getTarget();
            if (doing() == AIM) {
                setDeltaMovement(getDeltaMovement().scale(0.6));
                if (prey == null) { go(0); return; }
                face(prey.position(), 30);
                if (act().age < 13) return;
                setDeltaMovement(prey.position().add(0, prey.getBbHeight() * 0.6, 0).subtract(position()).normalize().scale(0.8));
                go(DART);
            } else if (doing() == DART) {
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(0.35), this::foe))
                    if (hit(level, e, 3, 0.1, 0)) { e.addEffect(new MobEffectInstance(MobEffects.GLOWING, 300), this); e.addEffect(new MobEffectInstance(MobEffects.POISON, 50), this); act().rest = 100; go(0); return; }
                if (act().age > 12 || horizontalCollision) { act().rest = 60; go(0); }
            } else {
                if (prey != null) {
                    double a = phase + tickCount * 0.05, r = act().rest > 0 ? 8 : 3.5;
                    want = prey.position().add(r * Math.cos(a), 2 + Math.sin(tickCount * 0.1 + phase), r * Math.sin(a));
                    if (act().rest == 0 && distanceTo(prey) < 5.5 && hasLineOfSight(prey)) { go(AIM); return; }
                } else if (want == null || want.distanceTo(position()) < 1.5 || random.nextInt(80) == 0) want = spot(level, 8, 4, false);
                steer(want == null ? position() : want, prey != null ? 0.32 : 0.15, 0.15);
                face(prey != null ? prey.position() : position().add(getDeltaMovement().scale(20)), 20);
            }
        }
    }

    /** Blind. It hears steps, not sneaking ones, opens its lid and leaps to where the last one was. */
    public static final class Blindsight extends Foe {
        public static final int OPEN = 1, LEAP = 2;
        private Vec3 heard;

        public Blindsight(EntityType<? extends Blindsight> type, Level level) { super(type, level); xpReward = 7; act().reach = 2; act().arc = 360; act().damage = 7; }
        @Override protected boolean hunts(LivingEntity e) { return hears(e); }
        private boolean hears(LivingEntity e) { return distanceTo(e) < 2.2 || !e.isCrouching() && e.getKnownMovement().horizontalDistanceSqr() > 0.002; }

        @Override
        protected void live(ServerLevel level) {
            LivingEntity prey = getTarget();
            if (prey != null && hears(prey)) heard = prey.position();
            else if (prey != null && tickCount % 20 == 0 && random.nextInt(4) == 0) setTarget(null);
            switch (doing()) {
                case OPEN -> {
                    if (heard == null) { go(0); return; }
                    if (act().age < 14) face(heard, 25);
                    if (act().age < 20) return;
                    Vec3 to = heard.subtract(position());
                    double far = Math.min(9, to.horizontalDistance());
                    setDeltaMovement(to.multiply(1, 0, 1).normalize().scale(far * 0.11).add(0, 0.42, 0));
                    playSound(voice("leap"), 1, 1);
                    go(LEAP);
                }
                case LEAP -> { if (act().age > 3 && (onGround() || act().age > 40)) { sweep(level); level.broadcastEntityEvent(this, (byte) 4); heard = null; act().rest = 50; go(0); } }
                default -> {
                    if (heard == null) return;
                    double d = position().distanceTo(heard);
                    if (d < 8 && act().rest == 0) { getNavigation().stop(); go(OPEN); }
                    else if (d > 5 && tickCount % 10 == 0) getNavigation().moveTo(heard.x, heard.y, heard.z, 0.9);
                }
            }
        }
        @Override public void travel(Vec3 input) { super.travel(input); }
    }

    /** Runs the frozen rivers in packs. They ring their prey and come in one at a time; none comes near a light held in the hand. */
    public static final class Froststalker extends Foe {
        public static final int CROUCH = 1, LEAP = 2;
        private final double turn = random.nextBoolean() ? 1 : -1, phase = random.nextDouble() * 6.3;

        public Froststalker(EntityType<? extends Froststalker> type, Level level) { super(type, level); xpReward = 6; }
        @Override protected double[] sizes() { return new double[]{0.9, 1.25}; }

        private boolean mine(ServerLevel level) { return level.getEntitiesOfClass(Froststalker.class, getBoundingBox().inflate(18), s -> s != this && s.doing() != 0).isEmpty(); }

        @Override
        protected void live(ServerLevel level) {
            LivingEntity prey = getTarget();
            if (prey == null || !prey.isAlive()) { if (doing() != 0) go(0); return; }
            boolean afraid = Moth.lit(prey.getMainHandItem()) || Moth.lit(prey.getOffhandItem());
            switch (doing()) {
                case CROUCH -> {
                    face(prey.position(), 25);
                    if (act().age < 15) return;
                    Vec3 to = prey.position().subtract(position());
                    setDeltaMovement(to.multiply(1, 0, 1).normalize().scale(Math.min(1.1, 0.25 + to.horizontalDistance() * 0.11)).add(0, 0.38, 0));
                    playSound(voice("idle"), 1.3f, 1.4f);
                    go(LEAP);
                }
                case LEAP -> {
                    for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(0.4), this::foe))
                        if (hit(level, e, 5, 0.35, 0.15)) { e.setTicksFrozen(Math.min(e.getTicksRequiredToFreeze() + 60, e.getTicksFrozen() + 120)); level.broadcastEntityEvent(this, (byte) 4); act().rest = 60; go(0); return; }
                    if (act().age > 4 && onGround() || act().age > 30) { act().rest = 45 + random.nextInt(40); go(0); }
                }
                default -> {
                    getLookControl().setLookAt(prey, 30, 30);
                    double d = distanceTo(prey);
                    if (!afraid && act().rest == 0 && d < 8 && hasLineOfSight(prey) && mine(level)) { getNavigation().stop(); go(CROUCH); return; }
                    if (tickCount % 8 != 0) return;
                    double a = phase + turn * tickCount * 0.02, r = afraid ? 11 : 5.5;
                    Vec3 at = prey.position().add(r * Math.cos(a), 0, r * Math.sin(a));
                    if (d > 14) getNavigation().moveTo(prey, 1.25); else getNavigation().moveTo(at.x, at.y, at.z, afraid ? 1 : 1.2);
                }
            }
        }
    }
}
