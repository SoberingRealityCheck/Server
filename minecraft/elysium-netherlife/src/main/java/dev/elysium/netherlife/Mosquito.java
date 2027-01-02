package dev.elysium.netherlife;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.phys.Vec3;

/** Lands on someone and drinks, four sips at most, then makes off slow and heavy. Whoever swats it while it is full gets the blood back. */
public class Mosquito extends Monster {
    private static final EntityDataAccessor<Integer> HOST = SynchedEntityData.defineId(Mosquito.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> BLOOD = SynchedEntityData.defineId(Mosquito.class, EntityDataSerializers.INT);
    private static final int FULL = 4, SIP = 22;

    public final Ease perched = new Ease(4);
    private int rest = 20 + random.nextInt(40), sips;
    private Vec3 goal;
    private final double phase = random.nextDouble() * 6.3;

    public Mosquito(EntityType<? extends Mosquito> type, Level level) { super(type, level); setNoGravity(true); xpReward = 3; }

    static AttributeSupplier.Builder stats() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 8).add(Attributes.ATTACK_DAMAGE, 1).add(Attributes.FOLLOW_RANGE, 24);
    }

    @Override
    protected void registerGoals() {
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, true));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(HOST, -1);
        b.define(BLOOD, 0);
    }

    public int blood() { return entityData.get(BLOOD); }
    public LivingEntity host() { int i = entityData.get(HOST); return i != -1 && level().getEntity(i) instanceof LivingEntity e && e.isAlive() ? e : null; }

    @Override
    public void tick() {
        super.tick();
        LivingEntity on = host();
        if (on != null) {
            // both sides put it there themselves: nothing rides, so the host's own screen sees it too
            double a = Math.toRadians(on.yBodyRot);
            setPos(on.getX() - Math.sin(a) * 0.75, on.getY() + on.getBbHeight() * 0.45, on.getZ() + Math.cos(a) * 0.75);
            setYRot(on.yBodyRot); setYBodyRot(on.yBodyRot); setYHeadRot(on.yBodyRot);
            setDeltaMovement(Vec3.ZERO);
        }
        if (level().isClientSide()) perched.to(on != null);
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        if (rest > 0) rest--;
        LivingEntity on = host();
        if (on != null) {
            if (++sips % SIP == 0) {
                on.hurtServer(level, damageSources().mobAttack(this), (float) getAttributeValue(Attributes.ATTACK_DAMAGE));
                playSound(SoundEvents.HONEY_DRINK.value(), 0.6f, 1.5f);
                entityData.set(BLOOD, blood() + 1);
            }
            if (blood() >= FULL || on instanceof Player p && (p.isCreative() || p.isSpectator())) leave();
            return;
        }
        if (entityData.get(HOST) != -1) leave();
        if (blood() > 0 && rest == 0) { entityData.set(BLOOD, blood() - 1); rest = 100; }
        LivingEntity prey = getTarget();
        boolean thirsty = prey != null && prey.isAlive() && blood() == 0;
        Vec3 want;
        if (thirsty) {
            want = prey.position().add(0, prey.getBbHeight() * 0.6, 0);
            double far = want.distanceTo(position());
            // it weaves on the way in, and hangs off until it dares
            double side = Math.sin(tickCount * 0.21 + phase) * Math.min(3, far * 0.45);
            Vec3 to = want.subtract(position());
            want = want.add(new Vec3(-to.z, 0, to.x).normalize().scale(side)).add(0, rest > 0 ? 3 : 0, 0);
            if (far < 1.3 && rest == 0) { entityData.set(HOST, prey.getId()); sips = 0; return; }
        } else {
            if (goal == null || goal.distanceTo(position()) < 1.5 || random.nextInt(60) == 0) {
                Vec3 away = prey != null ? position().subtract(prey.position()).normalize().scale(9) : Vec3.ZERO;
                var p = net.minecraft.core.BlockPos.containing(position().add(away).add(random.nextInt(13) - 6, random.nextInt(7) - 3 + (prey != null ? 3 : 0), random.nextInt(13) - 6));
                goal = level.isLoaded(p) && level.getBlockState(p).isAir() && level.getFluidState(p.below(3)).isEmpty() ? Vec3.atCenterOf(p) : null;
            }
            want = goal == null ? position() : goal;
        }
        Vec3 to = want.subtract(position());
        double far = to.length(), pace = (thirsty ? 0.34 : 0.18) * (1 - blood() * 0.13);
        Vec3 push = far < 0.05 ? Vec3.ZERO : to.scale(Math.min(pace, far * 0.3) / far);
        setDeltaMovement(getDeltaMovement().lerp(push, 0.16));
        Vec3 face = thirsty ? prey.position().subtract(position()) : getDeltaMovement();
        if (face.horizontalDistanceSqr() > 1e-4) { float yaw = net.minecraft.util.Mth.rotLerp(0.3f, getYRot(), (float) Math.toDegrees(Math.atan2(face.z, face.x)) - 90); setYRot(yaw); setYBodyRot(yaw); setYHeadRot(yaw); }
    }

    private void leave() {
        entityData.set(HOST, -1);
        rest = blood() > 0 ? 160 : 60;
        goal = null;
        setDeltaMovement(random.nextGaussian() * 0.1, 0.3, random.nextGaussian() * 0.1);
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        boolean hurt = super.hurtServer(level, source, amount);
        if (hurt && host() != null) leave();
        return hurt;
    }

    @Override
    public void die(DamageSource source) {
        if (blood() > 0 && source.getEntity() instanceof LivingEntity who) {
            who.heal(blood() * 1.5f);
            // what it spills, a root below drinks: a short way, the way its killer looks
            if (level() instanceof ServerLevel level) for (int down = 0; down < 5; down++) {
                var p = blockPosition().below(down);
                if (level.getBlockState(p).isAir()) continue;
                if (Pulse.carries(level.getBlockState(p))) Reach.drink(level, p, Reach.way(who.getYHeadRot()), 2 + blood() + random.nextInt(4), who);
                break;
            }
        }
        super.die(source);
    }

    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance d, EntitySpawnReason why, SpawnGroupData group) {
        getAttribute(Attributes.SCALE).setBaseValue(0.6 + random.nextDouble() * 0.45);
        return super.finalizeSpawn(level, d, why, group);
    }

    @Override public void travel(Vec3 input) { move(MoverType.SELF, getDeltaMovement()); }
    @Override public boolean isPushable() { return false; }
    @Override protected void pushEntities() {}
    @Override public boolean causeFallDamage(double distance, float multiplier, DamageSource source) { return false; }
    @Override protected float getSoundVolume() { return 0.5f; }
    @Override public int getAmbientSoundInterval() { return 50; }
    @Override protected SoundEvent getAmbientSound() { return Netherlife.SOUNDS.get("mosquito.loop"); }
    @Override protected SoundEvent getHurtSound(DamageSource s) { return Netherlife.SOUNDS.get("mosquito.hurt"); }
    @Override protected SoundEvent getDeathSound() { return Netherlife.SOUNDS.get("mosquito.die"); }
}
