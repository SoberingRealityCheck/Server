package dev.elysium.netherlife;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.*;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Hangs from roots and roof and creeps along until it is over someone. It growls and bits of the ceiling come down a moment before
 * it does. Landing stuns it, so stepping aside opens it up; shot off its perch it falls harder and lies longer.
 */
public class DropBear extends Monster implements Pulse.Feels {
    private static final net.minecraft.tags.TagKey<EntityType<?>> PREY = net.minecraft.tags.TagKey.create(net.minecraft.core.registries.Registries.ENTITY_TYPE, Netherlife.id("dropbear_prey"));
    private static final EntityDataAccessor<Byte> DOING = SynchedEntityData.defineId(DropBear.class, EntityDataSerializers.BYTE);
    public static final byte WALK = 0, HANG = 1, GROWL = 2, DROP = 3, DAZED = 4, CLIMB = 5;
    /** Ticks of warning, and how far about its landing hurts. */
    private static final int WARNING = 22;
    private static final double CRASH = 2.3;

    public final Ease upside = new Ease(7), dazed = new Ease(5), growl = new Ease(6);
    private int age, rest = 60, dip;
    private double dropped;
    private boolean shotDown;
    private Vec3 creep;
    private LivingEntity mark, hunted;
    private BlockState shaken;

    public DropBear(EntityType<? extends DropBear> type, Level level) { super(type, level); xpReward = 8; }

    static AttributeSupplier.Builder stats() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 30).add(Attributes.MOVEMENT_SPEED, 0.27).add(Attributes.ATTACK_DAMAGE, 5)
                .add(Attributes.FOLLOW_RANGE, 28).add(Attributes.KNOCKBACK_RESISTANCE, 0.6);
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(0, new FloatGoal(this));
        goalSelector.addGoal(1, new MeleeAttackGoal(this, 1.15, true));
        goalSelector.addGoal(2, new RandomStrollGoal(this, 0.8));
        goalSelector.addGoal(3, new RandomLookAroundGoal(this));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(DOING, WALK);
    }

    public byte doing() { return entityData.get(DOING); }
    private void go(byte what) { entityData.set(DOING, what); age = 0; setNoGravity(what == HANG || what == GROWL || what == CLIMB); }
    private boolean up() { byte d = doing(); return d == HANG || d == GROWL; }
    private boolean mindless() { return doing() != WALK; }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) {
            byte d = doing();
            upside.to(d == HANG || d == GROWL || d == CLIMB && onCeiling());
            dazed.to(d == DAZED);
            growl.to(d == GROWL || d == DROP);
        }
    }

    private BlockPos grip() { return BlockPos.containing(getX(), getBoundingBox().maxY + 0.3, getZ()); }
    /** Anything over any part of its back will do to hold on to. */
    private boolean onCeiling() {
        AABB b = getBoundingBox();
        return !level().noCollision(this, new AABB(b.minX, b.maxY, b.minZ, b.maxX, b.maxY + 0.15, b.maxZ));
    }

    /** A pulse goes by far below, and it can't quite keep still. Look up. */
    @Override public double over() { return Cast.HIGH; }
    @Override
    public void feel(ServerLevel level, Pulse p, BlockPos where) {
        if (!up() || p.kind.ordinal() < Pulse.Kind.STAMP.ordinal()) return;
        level.broadcastEntityEvent(this, Acting.TWITCH);
        playSound(Netherlife.SOUNDS.get("dropbear.idle"), 3, 1.5f);
        crumbs(level);
        BlockState s = level.getBlockState(grip());
        if (!s.isAir() && getY() - where.getY() > 12) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s), getX(), where.getY() + 7, getZ(), 14, 0.6, 1.5, 0.6, 0);
    }

    void hang() { go(HANG); }

    /** Blocks of air between it and the ceiling above, or -1 when there is none within reach. */
    private int toCeiling(int most) {
        for (int i = 0; i <= most; i++) {
            BlockPos p = grip().above(i);
            BlockState s = level().getBlockState(p);
            if (s.isFaceSturdy(level(), p, Direction.DOWN)) return i;
            if (!s.getCollisionShape(level(), p).isEmpty()) return -1;
        }
        return -1;
    }

    private LivingEntity below(ServerLevel level) {
        LivingEntity best = null;
        double near = 1e9;
        for (Player p : level.players()) {
            if (p.isCreative() || p.isSpectator() || !p.isAlive() || Serpent.carried(p) || p.getY() > getY() - 2 || getY() - p.getY() > Cast.HIGH) continue;
            double d = p.position().subtract(position()).horizontalDistance();
            if (d < 26 && d < near) { near = d; best = p; }
        }
        // nobody? then what goes about below, if it happens to pass close by
        if (best == null && tickCount % 10 == 0) for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(7, 0, 7).expandTowards(0, -Cast.HIGH, 0), e -> e.is(PREY) && e.getKnownMovement().horizontalDistanceSqr() > 1e-4)) return hunted = e;
        if (best == null && hunted != null && hunted.isAlive() && hunted.getY() < getY() - 2 && hunted.position().subtract(position()).horizontalDistance() < 12) return hunted;
        hunted = null;
        return best;
    }

    private boolean clear(ServerLevel level, Vec3 to) {
        return level.clip(new ClipContext(position(), to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() == HitResult.Type.MISS;
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        age++;
        switch (doing()) {
            case HANG -> hang(level);
            case GROWL -> {
                setDeltaMovement(0, 0.1, 0);
                setYHeadRot(yBodyRot);
                if (age % 3 == 1) crumbs(level);
                if (age >= WARNING) { dropped = getY(); shotDown = false; go(DROP); }
            }
            case DROP -> {
                if (!shotDown && age % 3 == 1) crumbs(level);
                if (onGround() || isInLava() || isInWater() || age > 200) land(level); }
            case DAZED -> { setDeltaMovement(getDeltaMovement().multiply(0.5, 1, 0.5)); if (age > (shotDown ? 70 : 36)) { rest = 160; go(WALK); } }
            case CLIMB -> {
                setDeltaMovement(getDeltaMovement().multiply(0.6, 0, 0.6).add(0, Math.min(1, 0.3 + age * 0.02), 0));
                if (onCeiling() || verticalCollision && !onGround()) { rest = 60; go(onCeiling() ? HANG : WALK); }
                else if (age > 170) go(WALK);
            }
            default -> {
                if (rest > 0) rest--;
                // back up when it can't get at anyone, or has nobody to fight
                if (rest == 0 && age % 20 == 0 && (onGround() || isInLava()) && (getTarget() == null || !getTarget().isAlive() || distanceTo(getTarget()) > 9) && toCeiling(Cast.HIGH) > 1) { playSound(SoundEvents.RAVAGER_STEP, 1, 1.3f); go(CLIMB); }
            }
        }
    }

    private void hang(ServerLevel level) {
        if (rest > 0) rest--;
        if (dip > 0) { dip--; age = 0; }
        else if (!onCeiling()) {
            int gap = toCeiling(5);
            if (gap < 0 && age > 12) {
                // crept off an edge: on up to whatever is over that, or down
                dropped = getY(); shotDown = false; creep = null;
                go(toCeiling(Cast.HIGH) > 0 ? CLIMB : DROP);
                return;
            }
            setDeltaMovement(getDeltaMovement().multiply(0.5, 0, 0.5).add(0, 0.25, 0));
            if (gap >= 0) age = 0;
            return;
        }
        age = 0;
        LivingEntity prey = below(level);
        Vec3 to = null;
        if (prey != null) {
            to = prey.position().subtract(position()).multiply(1, 0, 1);
            if (to.length() > 3) getLookControl().setLookAt(prey, 30, 60); else setYHeadRot(yBodyRot);     // straight overhead its head would spin
            if (to.length() < 1.6 && rest == 0 && clear(level, prey.getEyePosition())) {
                go(GROWL);
                playSound(Netherlife.SOUNDS.get("dropbear.idle"), 7, 0.7f);      // heard from the floor, however high it is
                mark = prey;
                return;
            }
        } else {
            if (creep == null || random.nextInt(120) == 0) creep = random.nextInt(3) == 0 ? new Vec3(random.nextGaussian(), 0, random.nextGaussian()).scale(8) : Vec3.ZERO;
            to = creep;
        }
        if (to.length() > 0.4) {
            Vec3 v = to.normalize().scale(prey != null ? 0.13 : 0.05);
            if (horizontalCollision) dip = 9;                        // a knob in the way: down and under it
            setDeltaMovement(v.x, dip > 0 ? -0.14 : 0.08, v.z);
            float yaw = (float) Math.toDegrees(Math.atan2(v.z, v.x)) - 90;
            setYRot(yaw); setYBodyRot(yaw);
            if (prey == null) { setYHeadRot(yaw); creep = creep.subtract(v); }
        } else setDeltaMovement(0, 0.08, 0);
    }

    private void crumbs(ServerLevel level) {
        BlockState s = level.getBlockState(grip());
        if (!s.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.FALLING_DUST, s), getX(), getY(), getZ(), 9, 0.6, 0.1, 0.6, 0);
        if (!s.isAir()) { level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s), getX(), getY(), getZ(), 9, 0.6, 0.1, 0.6, 0); shaken = s; }
        // from far up the first bits come down ahead of it, where it will land
        if (mark != null && mark.isAlive() && shaken != null && getY() - mark.getY() > 12)
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, shaken), getX(), mark.getY() + 7, getZ(), 10, 0.6, 1.5, 0.6, 0);
    }

    private void land(ServerLevel level) {
        double fell = dropped - getY();
        if (fell > 1.5) {
            playSound(SoundEvents.MACE_SMASH_GROUND, 1, 0.8f);
            BlockState s = level.getBlockState(blockPosition().below());
            if (!s.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, s), getX(), getY() + 0.1, getZ(), 50, 1.1, 0.1, 1.1, 0.1);
            if (!shotDown) for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(CRASH, 1, CRASH), e -> e != this && !(e instanceof DropBear) && !Serpent.carried(e))) {
                if (!e.hurtServer(level, damageSources().mobAttack(this), 7)) continue;
                Vec3 away = e.position().subtract(position()).multiply(1, 0, 1).normalize();
                e.push(away.x * 0.6, 0.35, away.z * 0.6);
                e.hurtMarked = true;
            }
        }
        if (shotDown && fell > 3) super.hurtServer(level, damageSources().fall(), (float) Math.min(14, fell));
        go(DAZED);
        Player p = level.getNearestPlayer(this, 16);
        if (p != null && !p.isCreative() && !Serpent.carried(p)) setTarget(p);
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        boolean hurt = super.hurtServer(level, source, amount);
        if (hurt && up() && isAlive()) { dropped = getY(); shotDown = true; go(DROP); }
        return hurt;
    }

    @Override public boolean doHurtTarget(ServerLevel level, Entity e) { level.broadcastEntityEvent(this, (byte) 4); return super.doHurtTarget(level, e); }

    /** Client: when the last swipe began. */
    public int swiped = -100, twitched = -100;
    @Override public void handleEntityEvent(byte id) { if (id == 4) swiped = tickCount; else if (id == Acting.TWITCH) twitched = tickCount; else super.handleEntityEvent(id); }

    /** On the ceiling and in the air it goes where it is pushed; only on its feet does it walk. */
    @Override
    public void travel(Vec3 input) {
        if (up() || doing() == CLIMB) move(MoverType.SELF, getDeltaMovement());
        else super.travel(mindless() ? Vec3.ZERO : input);
    }

    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance d, EntitySpawnReason why, SpawnGroupData group) {
        getAttribute(Attributes.SCALE).setBaseValue(0.85 + random.nextDouble() * 0.35);
        if (onCeiling()) go(HANG);
        return super.finalizeSpawn(level, d, why, group);
    }

    @Override protected void addAdditionalSaveData(ValueOutput out) { super.addAdditionalSaveData(out); out.putBoolean("Hanging", up()); }
    @Override protected void readAdditionalSaveData(ValueInput in) { super.readAdditionalSaveData(in); if (in.getBooleanOr("Hanging", false)) go(HANG); }

    @Override public boolean causeFallDamage(double distance, float multiplier, DamageSource source) { return false; }
    @Override public int getAmbientSoundInterval() { return 240; }
    @Override protected SoundEvent getAmbientSound() { return Netherlife.SOUNDS.get("dropbear.idle"); }
    @Override protected SoundEvent getHurtSound(DamageSource s) { return Netherlife.SOUNDS.get("dropbear.hurt"); }
    @Override protected SoundEvent getDeathSound() { return Netherlife.SOUNDS.get("dropbear.hurt"); }
}
