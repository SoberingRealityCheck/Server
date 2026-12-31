package dev.elysium.robots;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.control.BodyRotationControl;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * What the fighting machines share: a seed for everything that differs between two of them, whom they pick on (the
 * gun drones' rule and tags), one thing they are doing at a time, a turret that takes time to swing, and wear.
 */
public abstract class Machine extends Monster implements Seeded {
    private static final EntityDataAccessor<Integer> LOOK = SynchedEntityData.defineId(Machine.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> ACT = SynchedEntityData.defineId(Machine.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> YAW = SynchedEntityData.defineId(Machine.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> PITCH = SynchedEntityData.defineId(Machine.class, EntityDataSerializers.FLOAT);

    static final TagKey<EntityType<?>> MACHINES = tag("machines"), SPARED = tag("spared"), ROBOTS = tag("robot_enemies");

    private static TagKey<EntityType<?>> tag(String name) {
        return TagKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath("elysium", name));
    }

    /** The guarded building this one belongs to, or null if it was put here by hand. */
    BlockPos post;
    private int slot;
    /** Ticks spent on the present act, on both sides, and the act that clock belongs to. */
    protected int age;
    private int clocked;
    protected long rested;
    /** Where the turret points, in world degrees, the last two ticks. */
    protected float aimYaw, aimPitch, aimYawWas, aimPitchWas;
    private boolean aimed;

    protected Machine(EntityType<? extends Machine> type, Level level) {
        super(type, level);
    }

    static boolean is(Entity e, TagKey<EntityType<?>> tag) { return e.getType().builtInRegistryHolder().is(tag); }

    /** Players, villagers and anything hostile that isn't a machine; every peaceful creature of any mod is left alone. */
    static boolean fair(Entity e) {
        if (!(e instanceof LivingEntity) || is(e, MACHINES) || is(e, SPARED) || e instanceof TamableAnimal pet && pet.isTame()) return false;
        if (e instanceof Player p) return !p.isCreative() && !p.isSpectator();
        return e instanceof AbstractVillager || e instanceof Enemy || e.getType().getCategory() == MobCategory.MONSTER
                || ((LivingEntity) e).getLastHurtMob() instanceof Machine;
    }

    @Override public boolean canAttack(LivingEntity who) { return fair(who) && super.canAttack(who); }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(LOOK, random.nextInt());
        b.define(ACT, 0);
        b.define(YAW, 0f);
        b.define(PITCH, 0f);
    }

    @Override public int look() { return entityData.get(LOOK); }
    public int act() { return entityData.get(ACT); }
    public float age(float partial) { return age + partial; }
    public float aimYaw(float partial) { return Mth.rotLerp(partial, aimYawWas, aimYaw); }
    public float aimPitch(float partial) { return Mth.lerp(partial, aimPitchWas, aimPitch); }

    void guard(BlockPos post, int slot, int look) {
        this.post = post;
        this.slot = slot;
        entityData.set(LOOK, look);
        setPersistenceRequired();
    }

    protected void act(int next) {
        entityData.set(ACT, next);
        clocked = next;
        age = 0;
    }

    @Override
    public void remove(RemovalReason why) {
        if (why.shouldDestroy() && !isRemoved()) Garrison.gone(level(), post, slot);
        super.remove(why);
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        super.addAdditionalSaveData(out);
        out.putInt("look", look());
        out.putInt("slot", slot);
        if (post != null) out.store("post", BlockPos.CODEC, post);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        entityData.set(LOOK, in.getIntOr("look", look()));
        slot = in.getIntOr("slot", 0);
        post = in.read("post", BlockPos.CODEC).orElse(null);
    }

    @Override
    protected void registerGoals() {
        targetSelector.addGoal(1, new HurtByTargetGoal(this, Machine.class).setAlertOthers());
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 5, true, false, (who, level) -> fair(who)));
        targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, LivingEntity.class, 40, true, false,
                (who, level) -> !(who instanceof Player) && fair(who)));
    }

    /** The body faces exactly where it is turned: the armour is where it looks. */
    @Override
    protected BodyRotationControl createBodyControl() {
        return new BodyRotationControl(this) {
            @Override public void clientTick() { yBodyRot = getYRot(); }
        };
    }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide()) {
            entityData.set(YAW, aimYaw);
            entityData.set(PITCH, aimPitch);
            return;
        }
        if (act() != clocked) {
            clocked = act();
            age = 0;
        } else age++;
        aimYawWas = aimed ? aimYaw : entityData.get(YAW);
        aimPitchWas = aimed ? aimPitch : entityData.get(PITCH);
        aimYaw = entityData.get(YAW);
        aimPitch = entityData.get(PITCH);
        aimed = true;
        if (isAlive()) animate();
        else fall();
    }

    /** Whether it is in the middle of an attack, so that its fellows hold theirs. */
    protected boolean attacking() { return act() != 0; }
    /** Told of every blow of its own that went home. */
    protected void landed(float harm) { hits += harm; }
    protected float hits;
    private int rounds;
    /** Every few rounds of a burst to reach somebody count as one blow. */
    boolean counted() { return ++rounds % Round.BLOW == 0; }

    protected boolean strike(ServerLevel level, LivingEntity e, String how, float harm) {
        if (!e.hurtServer(level, new DamageSource(ElysiumRobots.damage(level, how), this), harm)) return false;
        if (e == getTarget()) landed(harm);
        return true;
    }

    /** One round out of a barrel, with its flash and its bark. */
    protected void shoot(ServerLevel level, Vec3 from, Vec3 way, float stray, float pitch) {
        Round r = new Round(ElysiumRobots.ROUND, level);
        r.setOwner(this);
        r.setPos(from);
        r.shoot(way.x, way.y, way.z, 2.6f, stray);
        level.addFreshEntity(r);
        level.sendParticles(ParticleTypes.SMALL_FLAME, from.x, from.y, from.z, 2, 0.05, 0.05, 0.05, 0.02);
        playSound(ElysiumRobots.GUN, 2.2f, pitch + random.nextFloat() * 0.12f);
    }

    /** One grenade, to come down on a spot in so many ticks, and the ring that says so. */
    protected void lob(ServerLevel level, Vec3 from, Vec3 at, int ticks, boolean small) {
        Shell s = new Shell(ElysiumRobots.SHELL, level);
        s.setOwner(this);
        s.setPos(from);
        if (small) s.small();
        s.setDeltaMovement(Shell.lob(from, at, ticks));
        level.addFreshEntity(s);
        Mark.put(level, at, small ? 1.9 : 3.2, ticks);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, from.x, from.y, from.z, 5, 0.15, 0.1, 0.15, 0.04);
        playSound(ElysiumRobots.CANNON, 2, 1.3f + random.nextFloat() * 0.2f);
    }

    /** The first thing to land on straight below a spot. */
    protected Vec3 under(Vec3 at, double most) {
        HitResult hit = level().clip(new ClipContext(at, at.subtract(0, most, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
        return hit.getType() == HitResult.Type.MISS ? at.subtract(0, most, 0) : hit.getLocation();
    }

    static void fling(LivingEntity e, Vec3 by) {
        e.push(by.scale(1 - e.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.KNOCKBACK_RESISTANCE)));
        e.hurtMarked = true;
    }

    /** Client only: one tick of the legs and springs, alive and shot down. */
    protected abstract void animate();
    protected abstract void fall();

    /** Swing the turret toward a spot, no faster than this many degrees a tick; returns how far off it still is. */
    protected float swing(Vec3 from, Vec3 at, float rate, float lowest, float highest) {
        Vec3 d = at.subtract(from);
        float yaw = (float) Math.toDegrees(Math.atan2(-d.x, d.z)), pitch = (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()));
        float offYaw = Mth.wrapDegrees(yaw - aimYaw), offPitch = pitch - aimPitch;
        aimYaw += Mth.clamp(offYaw * 0.35f, -rate, rate);
        aimPitch = Mth.clamp(aimPitch + Mth.clamp(offPitch * 0.35f, -rate, rate), lowest, highest);
        return Math.max(Math.abs(Mth.wrapDegrees(yaw - aimYaw)), Math.abs(pitch - aimPitch));
    }

    protected boolean clear(Vec3 from, Vec3 to) {
        return level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() == HitResult.Type.MISS;
    }

    /** The middle of the hull, where smoke and sparks come from. */
    protected abstract Vec3 heart();
    protected abstract int dying();

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        age++;
        float hurt = 1 - getHealth() / getMaxHealth();
        if (hurt < 0.5f || random.nextFloat() > (hurt - 0.4f) * 0.8f) return;
        Vec3 at = heart();
        double w = getBbWidth() * 0.25;
        level.sendParticles(random.nextInt(3) == 0 ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMOKE, at.x, at.y + 0.4, at.z, 1 + random.nextInt(3), w, 0.2, w, 0.01);
        if (random.nextInt(6) == 0) sparks(level, at, 4 + random.nextInt(5), w);
    }

    static void sparks(ServerLevel level, Vec3 at, int many, double wide) {
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, at.x, at.y, at.z, many, wide, wide, wide, 0.4);
    }

    /** Which way a blow comes from, as a direction out of the hull; null if it comes from nowhere in particular. */
    protected Vec3 blow(DamageSource source) {
        Entity direct = source.getDirectEntity();
        if (direct != null && direct != source.getEntity() && direct.getDeltaMovement().lengthSqr() > 0.01) {
            return direct.getDeltaMovement().normalize().scale(-1);
        }
        Vec3 from = direct instanceof LivingEntity l ? l.getEyePosition() : source.getSourcePosition();
        return from == null ? null : from.subtract(heart()).normalize();
    }

    /** How much of a blow gets through, and says so with the noise it makes. */
    protected abstract float through(ServerLevel level, DamageSource source, float amount);

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        if (source.getEntity() instanceof Machine) return false;
        boolean took = super.hurtServer(level, source, source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY)
                ? amount : through(level, source, amount));
        if (took) sparks(level, heart(), Math.min(24, 5 + (int) amount), getBbWidth() * 0.3);
        return took;
    }

    protected void clang(ServerLevel level, float pitch) { playSound(SoundEvents.ANVIL_LAND, 0.5f, pitch + random.nextFloat() * 0.2f); }

    /** Down in about a second, then a pop: no lingering. */
    @Override
    protected void tickDeath() {
        deathTime++;
        if (!(level() instanceof ServerLevel level)) return;
        Vec3 at = heart();
        level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y, at.z, 2, 0.4, 0.2, 0.4, 0.02);
        if (deathTime % 4 == 0) sparks(level, at, 8, 0.4);
        if (deathTime < dying()) return;
        sparks(level, at, 30 + random.nextInt(20), 0.5);
        level.sendParticles(ParticleTypes.SMALL_FLAME, at.x, at.y, at.z, 14 + random.nextInt(12), 0.5, 0.3, 0.5, 0.08);
        level.sendParticles(ParticleTypes.POOF, at.x, at.y, at.z, 30, 0.8, 0.5, 0.8, 0.05);
        playSound(SoundEvents.FIREWORK_ROCKET_BLAST, 1.5f, 0.55f + random.nextFloat() * 0.2f);
        remove(RemovalReason.KILLED);
    }

    @Override public boolean isPushable() { return false; }
    @Override public boolean isPushedByFluid() { return false; }
    @Override public boolean causeFallDamage(double distance, float multiplier, DamageSource source) { return false; }
    @Override protected SoundEvent getHurtSound(DamageSource source) { return ElysiumRobots.HURT; }
    @Override protected SoundEvent getDeathSound() { return ElysiumRobots.DEATH; }
}
