package dev.elysium.sentry;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.FlyingMoveControl;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RangedAttackGoal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.monster.RangedAttackMob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * Vanilla parts wherever one exists: the wither's flying movement and pathfinding, RangedAttackGoal to close in and
 * shoot, the stock targeting goals. Our own: who counts as climbing, the ring patrol, and the warn-then-burst.
 */
public class Drone extends Monster implements RangedAttackMob {
    /** Seeds everything that differs between two drones, on both sides. */
    private static final EntityDataAccessor<Integer> LOOK = SynchedEntityData.defineId(Drone.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> CHARGING = SynchedEntityData.defineId(Drone.class, EntityDataSerializers.BOOLEAN);

    private static final EntityDataAccessor<Integer> TARGET = SynchedEntityData.defineId(Drone.class, EntityDataSerializers.INT);

    /** Ticks between the warning sound and the first round. Long enough to raise a shield or get behind something. */
    private static final int WARNING = 26;
    /** Breathing room after a burst, and how far off a glider can be when it takes aim. */
    private static final int RELOAD = 60;
    private static final float GLIDER_RANGE = 44;
    private static final float SPEED = 2.4f;                       // blocks per tick
    /** How far above the foot of the building someone has to be before the guards care. */
    private static final int CLIMB = 10;

    /** Blocks from the middle of the ball to each gun pod; matches gen_model.py. */
    public static final float PODS = 0.8f;

    private BlockPos foot;
    private int ring = 24, up = 20;
    private boolean clockwise;
    private int warning, rounds;
    private long reloaded;                                          // game time before which it cannot start again

    public Drone(EntityType<? extends Drone> type, Level level) {
        super(type, level);
        moveControl = new FlyingMoveControl<>(this, 10, true);
        setNoGravity(true);
    }

    public static AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 18).add(Attributes.ARMOR, 4)
                .add(Attributes.FLYING_SPEED, 0.6).add(Attributes.MOVEMENT_SPEED, 0.3).add(Attributes.FOLLOW_RANGE, 48);
    }

    void assign(Posts.Post post, int ring, int up, boolean clockwise, int look) {
        this.foot = post.foot();
        this.ring = ring;
        this.up = up;
        this.clockwise = clockwise;
        entityData.set(LOOK, look);
        setPersistenceRequired();
    }

    BlockPos postFoot() { return foot; }
    public int aimId() { return entityData.get(TARGET); }
    public int look() { return entityData.get(LOOK); }
    public boolean charging() { return entityData.get(CHARGING); }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(LOOK, 0);
        b.define(CHARGING, false);
        b.define(TARGET, -1);
    }

    @Override
    protected PathNavigation createNavigation(Level level) {
        FlyingPathNavigation nav = new FlyingPathNavigation(this, level);
        nav.setCanOpenDoors(false);
        return nav;
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(2, new RangedAttackGoal(this, 1.0, 80, 110, 30));
        goalSelector.addGoal(5, new Patrol());
        goalSelector.addGoal(7, new LookAtPlayerGoal(this, Player.class, 32));
        targetSelector.addGoal(1, new HurtByTargetGoal(this));
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 2, true, false,
                (target, level) -> climbing(target)));
    }

    /**
     * Outside and off the ground: either gliding or well up, with nothing between them and open air. Someone walking
     * the grounds, or climbing inside, is left alone.
     */
    private boolean climbing(LivingEntity who) {
        if (foot == null) return false;
        if (Math.hypot(who.getX() - foot.getX(), who.getZ() - foot.getZ()) > ring + 32) return false;
        int ground = foot.getY();
        return (who.isFallFlying() || who.getY() - ground >= CLIMB) && exposed(who);
    }

    /**
     * A ceiling close overhead is cover. So is the building's own shell: from anywhere inside it, a line pointing
     * away from the middle of the building hits a wall before it reaches the ring the drones fly. (Open sky is no
     * test here: a tower's crown shades its own walls from a long way up.)
     */
    private boolean exposed(LivingEntity who) {
        Vec3 eye = who.getEyePosition();
        if (!clear(who, eye, eye.add(0, 6, 0))) return false;
        Vec3 out = new Vec3(eye.x - foot.getX() - 0.5, 0, eye.z - foot.getZ() - 0.5);
        double reach = Math.max(4, ring - out.length());
        return clear(who, eye, eye.add(out.normalize().scale(reach)));
    }

    private boolean clear(LivingEntity who, Vec3 from, Vec3 to) {
        return level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, who))
                .getType() == HitResult.Type.MISS;
    }

    /** RangedAttackGoal calls this when it wants a shot. It only starts the warning; aiStep does the firing. */
    @Override
    public void performRangedAttack(LivingEntity target, float power) {
        if (warning > 0 || rounds > 0 || level().getGameTime() < reloaded) return;
        // never more than a pair on one person at a time, however many are near
        if (level().getEntitiesOfClass(Drone.class, target.getBoundingBox().inflate(64),
                k -> k != this && k.charging() && k.aimId() == target.getId()).size() >= 2) return;
        warning = WARNING;
        entityData.set(CHARGING, true);
        playSound(ElysiumSentry.CHARGE, 2.5f, 0.97f + random.nextFloat() * 0.06f);
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        if (foot == null) {                                   // summoned by hand: guard the ground underneath
            // the first floor below, not the heightmap: that would be the top of whatever hangs overhead
            BlockPos.MutableBlockPos floor = blockPosition().mutable();
            while (floor.getY() > level.getMinY() && level.getBlockState(floor).getCollisionShape(level, floor).isEmpty())
                floor.move(0, -1, 0);
            foot = floor.above().immutable();
            ring = 14;
            up = Math.max(6, getBlockY() - foot.getY());
            clockwise = random.nextBoolean();
            if (look() == 0) entityData.set(LOOK, random.nextInt());
        }
        LivingEntity target = getTarget();
        // Vanilla keeps a target once it has one; let go when they stop climbing, unless they are shooting back.
        if (target != null && tickCount % 20 == 0 && target != getLastHurtByMob() && !climbing(target)) setTarget(null);
        target = getTarget();
        // it says so when it spots someone and when it gives up, so you always know where you stand
        boolean was = aimId() >= 0;
        if (was != (target != null)) playSound(target != null ? ElysiumSentry.ALERT : ElysiumSentry.LOST, 1.8f, 1.0f);
        entityData.set(TARGET, target == null ? -1 : target.getId());
        if (target == null || !target.isAlive()) {
            warning = rounds = 0;
            entityData.set(CHARGING, false);
            return;
        }
        getLookControl().setLookAt(target, 30, 60);
        yBodyRot = net.minecraft.util.Mth.approachDegrees(yBodyRot, yHeadRot, 6);    // the ball turns lazily; the pods don't wait for it
        // RangedAttackGoal waits seconds before its first shot, and a glider is gone by then: take aim at once
        if (target.isFallFlying() && distanceTo(target) < GLIDER_RANGE && hasLineOfSight(target))
            performRangedAttack(target, 1);
        if (warning > 0) {
            if (warning % 3 == 0) sight(level, target);
            // the klaxon sounds twice: once as it takes aim, again halfway to firing
            if (warning == WARNING / 2) playSound(ElysiumSentry.CHARGE, 2.5f, 1.0f);
            if (--warning == 0) rounds = 4 + Math.floorMod(look(), 2) + random.nextInt(2);
        } else if (rounds > 0 && tickCount % 2 == 0) {
            fire(level, target);
            if (--rounds == 0) {
                entityData.set(CHARGING, false);
                reloaded = level.getGameTime() + RELOAD;
            }
        }
    }

    /** The end of the right (1) or left (-1) pod's barrels: beside the ball, pushed toward the target. */
    private Vec3 muzzle(LivingEntity target, int side) {
        Vec3 middle = position().add(0, getBbHeight() / 2, 0);
        Vec3 out = Vec3.directionFromRotation(0, yBodyRot + 90 * side).scale(PODS);
        Vec3 pod = middle.add(out);
        return pod.add(target.getBoundingBox().getCenter().subtract(pod).normalize().scale(1.0));
    }

    /** The visible half of the warning: a red aiming line. */
    private void sight(ServerLevel level, LivingEntity target) {
        Vec3 from = muzzle(target, warning % 2 == 0 ? 1 : -1), to = target.getBoundingBox().getCenter();
        Vec3 step = to.subtract(from).normalize();
        for (double d = 0.5; d < from.distanceTo(to) - 1.5; d += 1.2) {
            Vec3 p = from.add(step.scale(d));
            level.sendParticles(new DustParticleOptions(0xff3020, 0.6f), p.x, p.y, p.z, 1, 0, 0, 0, 0);
        }
    }

    private void fire(ServerLevel level, LivingEntity target) {
        Vec3 from = muzzle(target, rounds % 2 == 0 ? 1 : -1), to = target.getBoundingBox().getCenter();
        // lead the shot: where they will be when the round arrives. A sharp turn still dodges it.
        double flight = from.distanceTo(to) / SPEED;
        Vec3 aim = to.add(target.getKnownMovement().scale(flight * 0.8)).subtract(from);
        Slug slug = new Slug(ElysiumSentry.SLUG, level);
        slug.setOwner(this);
        slug.setPos(from.x, from.y, from.z);
        slug.shoot(aim.x, aim.y, aim.z, SPEED, 1.6f);
        level.addFreshEntity(slug);
        level.sendParticles(ParticleTypes.SMOKE, from.x, from.y, from.z, 2, 0.05, 0.05, 0.05, 0.01);
        playSound(ElysiumSentry.FIRE, 1.8f, 0.9f + random.nextFloat() * 0.2f);
    }

    /** Circle the building at this drone's own height and distance, bobbing a little. */
    private class Patrol extends Goal {
        Patrol() { setFlags(EnumSet.of(Flag.MOVE)); }

        @Override public boolean canUse() { return foot != null && getTarget() == null; }

        @Override
        public void tick() {
            if (tickCount % 10 != 0 && !getNavigation().isDone()) return;
            double a = Math.atan2(getZ() - foot.getZ(), getX() - foot.getX()) + (clockwise ? 0.35 : -0.35);
            double y = foot.getY() + up + 2.5 * Math.sin(tickCount * 0.02 + look());
            getMoveControl().setWantedPosition(foot.getX() + Math.cos(a) * ring, y, foot.getZ() + Math.sin(a) * ring, 0.45);
        }
    }

    @Override public boolean causeFallDamage(double distance, float multiplier, DamageSource source) { return false; }
    @Override protected void checkFallDamage(double y, boolean onGround, BlockState state, BlockPos pos) {}
    @Override protected SoundEvent getAmbientSound() { return ElysiumSentry.IDLE; }
    @Override protected SoundEvent getHurtSound(DamageSource source) { return ElysiumSentry.HURT; }
    @Override protected SoundEvent getDeathSound() { return ElysiumSentry.DEATH; }
    @Override public int getAmbientSoundInterval() { return 200; }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        super.addAdditionalSaveData(out);
        out.putInt("Look", look());
        if (foot == null) return;
        out.putLong("Foot", foot.asLong());
        out.putInt("Ring", ring);
        out.putInt("Up", up);
        out.putBoolean("Clockwise", clockwise);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        entityData.set(LOOK, in.getIntOr("Look", random.nextInt()));
        foot = in.getLong("Foot").map(BlockPos::of).orElse(null);
        ring = in.getIntOr("Ring", ring);
        up = in.getIntOr("Up", up);
        clockwise = in.getBooleanOr("Clockwise", false);
    }
}
