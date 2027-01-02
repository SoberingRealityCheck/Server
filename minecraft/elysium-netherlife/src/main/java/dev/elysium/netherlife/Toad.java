package dev.elysium.netherlife;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.cubemob.MagmaCube;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.EnumSet;

/**
 * Lives on mosquitoes and small magma cubes, which it takes with its tongue; a magma cube comes back out as a shroomlight.
 * Magma cream befriends it, and a friend keeps the mosquitoes off its owner.
 */
public class Toad extends TamableAnimal {
    private static final EntityDataAccessor<Integer> PREY = SynchedEntityData.defineId(Toad.class, EntityDataSerializers.INT);
    /** How far the tongue goes, and how many ticks it is out. */
    private static final double REACH = 7;
    private static final int OUT = 9;

    public final Ease tongue = new Ease(3), sit = new Ease(6);
    private int full, moths;
    private static final net.minecraft.tags.TagKey<EntityType<?>> FOOD = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Netherlife.id("toad_food"));

    public Toad(EntityType<? extends Toad> type, Level level) { super(type, level); }

    static AttributeSupplier.Builder stats() {
        return Animal.createAnimalAttributes().add(Attributes.MAX_HEALTH, 24).add(Attributes.MOVEMENT_SPEED, 0.28).add(Attributes.FOLLOW_RANGE, 20);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new Snap());
        goalSelector.addGoal(2, new SitWhenOrderedToGoal(this));
        goalSelector.addGoal(3, new TemptGoal(this, 1.1, this::isFood, false));
        goalSelector.addGoal(4, new FollowOwnerGoal(this, 1.2, 9, 3));
        // where moths gather, toads do
        goalSelector.addGoal(5, new Goal() {
            private Moth moth;
            { setFlags(EnumSet.of(Flag.MOVE)); }
            @Override public boolean canUse() {
                if (isTame() || random.nextInt(10) != 0) return false;
                moth = level().getEntitiesOfClass(Moth.class, getBoundingBox().inflate(18, 10, 18), Moth::drawn).stream().min(Comparator.comparingDouble(Toad.this::distanceToSqr)).orElse(null);
                return moth != null && far() > 5;
            }
            @Override public boolean requiresUpdateEveryTick() { return true; }
            private double far() { return moth.position().subtract(position()).horizontalDistance(); }
            @Override public boolean canContinueToUse() { return moth.isAlive() && moth.drawn() && far() > 4; }
            @Override public void tick() { if (tickCount % 10 == 0) getNavigation().moveTo(moth.getX(), getY(), moth.getZ(), 1); }
            @Override public void stop() { getNavigation().stop(); }
        });
        goalSelector.addGoal(6, new RandomStrollGoal(this, 0.8, 90));
        goalSelector.addGoal(6, new LookAtPlayerGoal(this, Player.class, 8));
        goalSelector.addGoal(7, new RandomLookAroundGoal(this));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(PREY, -1);
    }

    /** What its tongue is on, as the client sees it. */
    public LivingEntity prey() { int i = entityData.get(PREY); return i == -1 ? null : level().getEntity(i) instanceof LivingEntity e ? e : null; }

    @Override
    public void tick() {
        super.tick();
        if (full > 0) full--;
        if (moths > 0) moths--;
        if (level().isClientSide()) { tongue.to(entityData.get(PREY) != -1); sit.to(isInSittingPose()); }
    }

    private boolean eats(LivingEntity e) { return e.isAlive() && (e instanceof MagmaCube m ? m.getSize() == 1 : e.is(FOOD) && (!(e instanceof Moth) || !isTame() && moths == 0)); }

    private void swallow(ServerLevel level, LivingEntity e) {
        boolean cube = e instanceof MagmaCube;
        if (e instanceof Moth) moths = 2400 + random.nextInt(2400);        // one now and then: it mostly sits and watches them
        level.sendParticles(ParticleTypes.POOF, e.getX(), e.getY(0.5), e.getZ(), 4, 0.1, 0.1, 0.1, 0.01);
        e.discard();
        heal(4);
        full = isTame() ? 30 : 200 + random.nextInt(600);
        playSound(SoundEvents.FROG_EAT, 1, 0.7f);
        if (cube) spawnAtLocation(level, Items.SHROOMLIGHT);
    }

    @Override public boolean isFood(ItemStack stack) { return stack.is(Items.MAGMA_CREAM); }

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (isFood(held) && (!isTame() || getHealth() < getMaxHealth())) {
            if (level() instanceof ServerLevel level) {
                usePlayerItem(player, hand, held);
                playSound(SoundEvents.FROG_EAT, 1, 0.8f);
                if (isTame()) heal(8);
                else if (random.nextInt(3) == 0) { tame(player); navigation.stop(); level.broadcastEntityEvent(this, (byte) 7); }
                else level.broadcastEntityEvent(this, (byte) 6);
            }
            return InteractionResult.SUCCESS;
        }
        if (isTame() && isOwnedBy(player) && !isFood(held)) {
            if (!level().isClientSide()) { setOrderedToSit(!isOrderedToSit()); navigation.stop(); }
            return InteractionResult.SUCCESS;
        }
        return super.mobInteract(player, hand);
    }

    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance d, EntitySpawnReason why, SpawnGroupData group) {
        getAttribute(Attributes.SCALE).setBaseValue(0.75 + random.nextDouble() * 0.5);
        return super.finalizeSpawn(level, d, why, group);
    }

    @Override public boolean removeWhenFarAway(double d) { return !isTame() && !hasCustomName(); }
    @Override public boolean causeFallDamage(double distance, float multiplier, DamageSource source) { return super.causeFallDamage(distance - 6, multiplier, source); }
    @Override public AgeableMob getBreedOffspring(ServerLevel level, AgeableMob other) { return null; }
    @Override public boolean canMate(Animal other) { return false; }
    @Override public int getAmbientSoundInterval() { return 260; }
    @Override protected SoundEvent getAmbientSound() { return Netherlife.SOUNDS.get("toad.idle"); }
    @Override protected SoundEvent getHurtSound(DamageSource s) { return Netherlife.SOUNDS.get("toad.hurt"); }
    @Override protected SoundEvent getDeathSound() { return Netherlife.SOUNDS.get("toad.hurt"); }

    /** Turns to what flies by and takes it. Sitting doesn't stop it. */
    private final class Snap extends Goal {
        private LivingEntity at;
        private int age;

        Snap() { setFlags(EnumSet.of(Flag.LOOK)); }

        @Override
        public boolean canUse() {
            if (full > 0) return false;
            at = level().getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(REACH), e -> eats(e) && hasLineOfSight(e)).stream()
                    .min(Comparator.comparingDouble(Toad.this::distanceToSqr)).orElse(null);
            return at != null;
        }

        @Override public boolean canContinueToUse() { return age < OUT && at != null && at.isAlive(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void start() { age = 0; entityData.set(PREY, at.getId()); playSound(SoundEvents.FROG_TONGUE, 1, 0.8f); }
        @Override public void stop() { entityData.set(PREY, -1); at = null; if (full == 0) full = 20; }

        @Override
        public void tick() {
            Vec3 to = at.position().subtract(position());
            float yaw = (float) Math.toDegrees(Math.atan2(to.z, to.x)) - 90;
            setYRot(yaw); setYBodyRot(yaw); setYHeadRot(yaw);
            getLookControl().setLookAt(at, 60, 60);
            if (++age > 3) { at.setDeltaMovement(getEyePosition().subtract(at.position()).scale(0.35)); at.hurtMarked = true; }
            if (age >= OUT - 1 && at.isAlive() && level() instanceof ServerLevel level) swallow(level, at);
        }
    }
}
