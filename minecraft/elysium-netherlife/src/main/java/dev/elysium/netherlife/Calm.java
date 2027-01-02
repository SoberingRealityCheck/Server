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

/** Folded ground, spore fields and star caverns, where nothing hunts. */
public final class Calm {
    private Calm() {}

    /** Carries whoever climbs on with an empty hand, and the herd runs along, where the rider looks, until it has had enough. Stops at the edge of anything. */
    public static final class Stampede extends Beast {
        public static final int RUN = 1;
        private int wind = 20 * 50;
        public Stampede(EntityType<? extends Stampede> type, Level level) { super(type, level); }
        @Override protected double[] sizes() { return new double[]{0.75, 1.1}; }
        @Override protected boolean likes(ItemStack s) { return s.is(Items.CRIMSON_FUNGUS) || s.is(Items.WARPED_FUNGUS); }
        @Override public boolean rooted() { return false; }

        @Override
        protected boolean offered(ServerLevel level, Player by, InteractionHand hand, ItemStack held) {
            if (!held.isEmpty()) { take(by, hand, held); wind = 20 * 90; level.sendParticles(ParticleTypes.HAPPY_VILLAGER, getX(), getY(0.9), getZ(), 8, 0.5, 0.3, 0.5, 0); return true; }
            if (wind < 200 || !getPassengers().isEmpty()) { playSound(voice("hungry"), 1, 1); return true; }
            return by.startRiding(this);
        }

        @Override
        protected void live(ServerLevel level) {
            Entity rider = getFirstPassenger();
            if (rider == null) { if (wind < 20 * 50) wind++; if (doing() != 0 && act().age > 60) go(0); return; }
            if (--wind <= 0) { ejectPassengers(); playSound(voice("hungry"), 1, 1); go(0); return; }
            if (doing() != RUN) go(RUN);
            double yaw = Math.toRadians(rider.getYHeadRot());
            Vec3 way = new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
            Vec3 next = position().add(way.scale(2.5));
            if (rider.getXRot() > 55 || !ground(level, next)) { getMoveControl().setWantedPosition(getX(), getY(), getZ(), 0); getNavigation().stop(); return; }   // look down to stand still
            Vec3 on = position().add(way.scale(5));
            getMoveControl().setWantedPosition(on.x, getY(), on.z, 2.1);
            if (tickCount % 12 == 0) for (Stampede s : level.getEntitiesOfClass(Stampede.class, getBoundingBox().inflate(20), s -> s != this && s.getPassengers().isEmpty())) { s.go(RUN); s.getNavigation().moveTo(on.x + way.x * 6 + random.nextInt(9) - 4, on.y, on.z + way.z * 6 + random.nextInt(9) - 4, 2); }
        }

        private static boolean ground(ServerLevel level, Vec3 at) {
            for (int dy = 2; dy > -5; dy--) {
                BlockPos p = BlockPos.containing(at).above(dy);
                if (!level.getFluidState(p).isEmpty()) return false;
                if (!level.getBlockState(p).getCollisionShape(level, p).isEmpty()) return true;
            }
            return false;
        }
    }

    /** Curls up when struck, and its spikes do the rest. Dripstone befriends it, and a friend bowls over whoever fights you. */
    public static final class Roller extends Beast {
        public static final int CURL = 1, ROLL = 2, HIDE = 3;
        public Roller(EntityType<? extends Roller> type, Level level) { super(type, level); }
        @Override protected boolean likes(ItemStack s) { return s.is(Items.POINTED_DRIPSTONE); }

        @Override
        protected void registerGoals() {
            super.registerGoals();
            goalSelector.addGoal(5, new net.minecraft.world.entity.ai.goal.FollowOwnerGoal(this, 1.2, 9, 3));
            targetSelector.addGoal(1, new net.minecraft.world.entity.ai.goal.target.OwnerHurtByTargetGoal(this));
            targetSelector.addGoal(2, new net.minecraft.world.entity.ai.goal.target.OwnerHurtTargetGoal(this));
        }

        @Override
        protected boolean offered(ServerLevel level, Player by, InteractionHand hand, ItemStack held) {
            if (held.isEmpty()) { if (isOwnedBy(by)) { setOrderedToSit(!isOrderedToSit()); go(isOrderedToSit() ? HIDE : 0); return true; } return false; }
            take(by, hand, held);
            if (isTame()) heal(8);
            else if (random.nextInt(3) == 0) { tame(by); level.broadcastEntityEvent(this, (byte) 7); }
            else level.broadcastEntityEvent(this, (byte) 6);
            return true;
        }

        @Override
        protected void live(ServerLevel level) {
            LivingEntity prey = getTarget();
            switch (doing()) {
                case CURL -> {
                    if (prey == null) { go(0); return; }
                    face(prey.position(), 40);
                    if (act().age > 12) { playSound(voice("roll"), 1, 1); go(ROLL); }
                }
                case ROLL -> {
                    if (prey != null && act().age < 20) face(prey.position(), 8);
                    Vec3 way = ahead(1).subtract(position());
                    setDeltaMovement(way.x * 0.62, getDeltaMovement().y, way.z * 0.62);
                    for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(0.5), this::foe)) if (hit(level, e, 8, 1, 0.45)) { act().rest = 40; go(0); return; }
                    if (horizontalCollision && act().age > 3 || act().age > 34) { act().rest = 40; go(0); }
                }
                case HIDE -> { if (!isOrderedToSit() && act().age > 70) go(0); }
                default -> {
                    if (prey == null || !isTame()) return;
                    if (act().rest == 0 && distanceTo(prey) < 12 && hasLineOfSight(prey) && Math.abs(prey.getY() - getY()) < 2) { getNavigation().stop(); go(CURL); }
                    else if (tickCount % 10 == 0) getNavigation().moveTo(prey, 1.3);
                }
            }
        }

        @Override public float maxUpStep() { return doing() == ROLL ? 1.1f : super.maxUpStep(); }
        @Override public void travel(Vec3 input) { super.travel(input); }

        @Override
        public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
            boolean curled = doing() != 0;
            if (curled && source.getDirectEntity() instanceof LivingEntity e) e.hurtServer(level, damageSources().thorns(this), 3);
            boolean hurt = super.hurtServer(level, source, curled ? amount * 0.3f : amount);
            if (hurt && !curled && !isTame()) { getNavigation().stop(); go(HIDE); }
            return hurt;
        }
    }

    /** Stands about on its stilts and now and then springs over your head. Share a mushroom with it and you can, for a while. */
    public static final class Warphopper extends Beast {
        public static final int SPRING = 1;
        public Warphopper(EntityType<? extends Warphopper> type, Level level) { super(type, level); }
        @Override protected double[] sizes() { return new double[]{0.7, 1.2}; }
        @Override protected boolean likes(ItemStack s) { return s.is(Items.RED_MUSHROOM) || s.is(Items.BROWN_MUSHROOM) || s.is(Items.WARPED_FUNGUS) || s.is(Items.CRIMSON_FUNGUS); }

        private void spring(Vec3 way, double far) {
            getNavigation().stop();
            setDeltaMovement(way.x * far, 0.95, way.z * far);
            playSound(SoundEvents.GOAT_LONG_JUMP, 0.8f, 0.8f);
            go(SPRING);
        }

        @Override
        protected boolean offered(ServerLevel level, Player by, InteractionHand hand, ItemStack held) {
            if (held.isEmpty()) return false;
            take(by, hand, held);
            by.addEffect(new MobEffectInstance(MobEffects.JUMP_BOOST, 20 * 60, 4), this);
            by.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 20 * 60), this);
            level.sendParticles(ParticleTypes.WARPED_SPORE, by.getX(), by.getY(0.5), by.getZ(), 40, 0.5, 0.8, 0.5, 0.05);
            if (onGround()) spring(Vec3.ZERO, 0);
            return true;
        }

        @Override
        protected void live(ServerLevel level) {
            if (doing() == SPRING) { if (getDeltaMovement().y < 0) setDeltaMovement(getDeltaMovement().multiply(1, 0.8, 1)); if (act().age > 5 && onGround() || act().age > 100) go(0); return; }
            if (!onGround() || random.nextInt(500) != 0) return;
            double a = random.nextDouble() * 6.3;
            Vec3 way = new Vec3(Math.cos(a), 0, Math.sin(a));
            BlockPos to = BlockPos.containing(position().add(way.scale(9)));
            for (int dy = 2; dy > -3; dy--) if (level.getBlockState(to.above(dy)).isAir() && level.getBlockState(to.above(dy).below()).isFaceSturdy(level, to.above(dy).below(), net.minecraft.core.Direction.UP)) { spring(way, 0.55); return; }
        }

        @Override
        public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
            boolean hurt = super.hurtServer(level, source, amount);
            if (hurt && onGround() && doing() == 0) spring(source.getEntity() == null ? Vec3.ZERO : position().subtract(source.getEntity().position()).multiply(1, 0, 1).normalize(), 0.7);
            return hurt;
        }
        @Override public boolean causeFallDamage(double distance, float multiplier, DamageSource source) { return false; }
    }

    /** Sails under the star caverns' roof. Put a lead on one and it tows you, leaning a little the way you look. */
    public static final class Spectre extends Beast {
        public static final int TOW = 1;
        private double heading = random.nextDouble() * 6.3;
        private ItemStack lead = ItemStack.EMPTY;
        public Spectre(EntityType<? extends Spectre> type, Level level) { super(type, level); }
        @Override protected boolean flies() { return true; }
        @Override protected double[] sizes() { return new double[]{0.8, 1.7}; }
        @Override protected boolean likes(ItemStack s) { return s.is(Items.LEAD); }
        @Override public boolean canBeLeashed() { return false; }       // it is the one that pulls

        @Override
        protected boolean offered(ServerLevel level, Player by, InteractionHand hand, ItemStack held) {
            if (held.isEmpty() || !getPassengers().isEmpty()) return false;
            ItemStack one = held.copyWithCount(1);
            if (!by.startRiding(this)) return false;
            usePlayerItem(by, hand, held);
            lead = one;
            playSound(SoundEvents.LEAD_TIED, 1, 1);
            go(TOW);
            return true;
        }

        @Override
        protected void live(ServerLevel level) {
            Entity rider = getFirstPassenger();
            double pace = 0.16, rise = 0.25 * Math.sin(tickCount * 0.013 + getId());
            if (rider != null) {
                double look = Math.toRadians(rider.getYHeadRot() + 90), off = Math.atan2(Math.sin(look - heading), Math.cos(look - heading));
                heading += Math.clamp(off, -0.045, 0.045);
                rise = Math.clamp(-rider.getXRot() / 60.0, -0.7, 0.7);
                pace = 0.5;
                if (act().age > 20 * 60) ejectPassengers();
            } else { if (doing() != 0) go(0); heading += random.nextGaussian() * 0.012; }
            Vec3 way = new Vec3(Math.cos(heading), rise, Math.sin(heading));
            var wall = level.clip(new net.minecraft.world.level.ClipContext(position(), position().add(way.scale(rider != null ? 7 : 10)), net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.ANY, this));
            if (wall.getType() != net.minecraft.world.phys.HitResult.Type.MISS) { heading += 0.09; way = new Vec3(Math.cos(heading), 0.3, Math.sin(heading)); pace *= 0.6; }
            steer(position().add(way.scale(5)), pace, 0.08);
            face(position().add(getDeltaMovement().scale(20)), 8);
        }

        private void untie() { if (!lead.isEmpty() && level() instanceof ServerLevel level) spawnAtLocation(level, lead); lead = ItemStack.EMPTY; }
        @Override protected void removePassenger(Entity e) { super.removePassenger(e); if (e instanceof Player p && !level().isClientSide()) { p.addEffect(new MobEffectInstance(MobEffects.SLOW_FALLING, 400)); if (p.isAlive() && !lead.isEmpty() && p.getInventory().add(lead)) lead = ItemStack.EMPTY; untie(); } }
        @Override public void die(DamageSource s) { untie(); super.die(s); }
    }
}
