package dev.elysium.netherlife;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/** Soul sand valley. */
public final class Soul {
    private Soul() {}

    /**
     * Circles high up and comes only for the wounded. It screams, hangs for a moment, and dives at where its prey then is; a miss
     * leaves it floundering on the ground. What it drinks swells its heart, and a swollen heart holds a tear.
     */
    public static final class Vulture extends Foe {
        public static final int SCREAM = 1, DIVE = 2, DOWN = 3;
        private final double turn = random.nextBoolean() ? 1 : -1, phase = random.nextDouble() * 6.3;
        private Vec3 home, aim;

        public Vulture(EntityType<? extends Vulture> type, Level level) { super(type, level); xpReward = 6; }
        @Override protected boolean flies() { return true; }
        @Override protected boolean hunts(LivingEntity e) { return e.getHealth() < e.getMaxHealth() * 0.75; }

        @Override
        protected void live(ServerLevel level) {
            LivingEntity prey = getTarget();
            switch (doing()) {
                case SCREAM -> {
                    setDeltaMovement(getDeltaMovement().scale(0.7));
                    if (prey == null) { go(0); return; }
                    face(prey.position(), 20);
                    if (act().age < 24) return;
                    aim = prey.position().add(0, 0.2, 0);
                    setDeltaMovement(aim.subtract(position()).normalize().scale(0.95));
                    go(DIVE);
                }
                case DIVE -> {
                    for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(0.7), this::foe)) {
                        if (hit(level, e, 6, 0.5, 0.2)) { heal(5); mark(Math.min(2, mark() + 1)); level.sendParticles(ParticleTypes.SOUL, e.getX(), e.getY(0.6), e.getZ(), 12, 0.3, 0.4, 0.3, 0.03); }
                        act().rest = 120;
                        go(0);
                        return;
                    }
                    if (horizontalCollision || verticalCollision || position().distanceTo(aim) < 1 || act().age > 40) { thud(level, position(), 20); go(DOWN); }
                }
                case DOWN -> { setDeltaMovement(getDeltaMovement().x * 0.5, -0.4, getDeltaMovement().z * 0.5); if (act().age > 45) { act().rest = 80; go(0); } }
                default -> {
                    if (home == null || random.nextInt(600) == 0) home = position();
                    Vec3 mid = prey != null ? prey.position().add(0, 9, 0) : home;
                    double a = phase + turn * tickCount * 0.035, r = prey != null ? 8 : 12;
                    steer(mid.add(r * Math.cos(a), 1.5 * Math.sin(tickCount * 0.05 + phase), r * Math.sin(a)), 0.36, 0.1);
                    face(position().add(getDeltaMovement().scale(20)), 12);
                    if (horizontalCollision && prey == null) home = position().add(0, 2, 0);
                    if (prey != null && act().rest == 0 && distanceTo(prey) < 16 && hasLineOfSight(prey)) { playSound(voice("idle"), 3, 1.25f); go(SCREAM); }
                }
            }
        }

        @Override
        protected void dropCustomDeathLoot(ServerLevel level, DamageSource source, boolean byPlayer) {
            super.dropCustomDeathLoot(level, source, byPlayer);
            if (mark() > 0) spawnAtLocation(level, Items.GHAST_TEAR);
        }
    }

    /** A jar with something in it. It stands like one until somebody is near; blades glance off, a pickaxe or a blast breaks it. */
    public static final class Vessel extends Foe {
        public Vessel(EntityType<? extends Vessel> type, Level level) {
            super(type, level);
            xpReward = 10;
            act().reach = 3.4; act().arc = 80; act().damage = 9; act().push = 0.8; act().up = 0.3; act().windup = 26; act().cool = 45;
        }
        @Override protected double[] sizes() { return new double[]{0.9, 1.2}; }
        @Override protected boolean hunts(LivingEntity e) { return distanceTo(e) < 9; }
        @Override public boolean isPushable() { return false; }
        @Override protected void live(ServerLevel level) { fight(level); }
        @Override public void warn(ServerLevel level) { playSound(voice("warn"), 1.4f, 1); }
        @Override public void blow(ServerLevel level) { thud(level, ahead(1.8), 40); sweep(level); }

        private static boolean breaks(DamageSource s) { ItemStack w = s.getWeaponItem(); return s.is(DamageTypeTags.IS_EXPLOSION) || s.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || w != null && w.is(ItemTags.PICKAXES); }

        @Override
        public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
            boolean breaks = breaks(source);
            boolean hurt = super.hurtServer(level, source, breaks ? amount * 2.5f : amount * 0.35f);
            if (hurt) {
                playSound(breaks ? SoundEvents.DECORATED_POT_SHATTER : SoundEvents.DECORATED_POT_HIT, 1, 0.7f);
                level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, Blocks.TERRACOTTA.defaultBlockState()), getX(), getY(0.6), getZ(), breaks ? 40 : 5, 0.4, 0.5, 0.4, 0.1);
            }
            return hurt;
        }
    }
}
