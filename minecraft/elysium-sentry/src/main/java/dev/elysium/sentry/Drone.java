package dev.elysium.sentry;

import net.minecraft.core.BlockPos;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.entity.SpawnGroupData;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.DifficultyInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.util.Mth;
import net.minecraft.tags.TagKey;
import net.minecraft.resources.Identifier;
import net.minecraft.core.registries.Registries;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.BodyRotationControl;
import net.minecraft.world.entity.ai.control.FlyingMoveControl;
import net.minecraft.world.entity.ai.control.LookControl;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.HurtByTargetGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.navigation.FlyingPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * Vanilla parts wherever one exists: flying pathfinding and the stock targeting goals. Our own: how it moves on
 * patrol and in a fight, and the warn-then-burst. Picks on players, villagers and hostile mobs; machines
 * ({@code elysium:machines}) and peaceful creatures are left alone.
 */
public class Drone extends Monster {
    /** Seeds everything that differs between two drones, on both sides. */
    private static final EntityDataAccessor<Integer> LOOK = SynchedEntityData.defineId(Drone.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> CHARGING = SynchedEntityData.defineId(Drone.class, EntityDataSerializers.BOOLEAN);

    private static final EntityDataAccessor<Integer> TARGET = SynchedEntityData.defineId(Drone.class, EntityDataSerializers.INT);

    /** Where each gun points, relative to the body, in degrees: yaw and pitch of the right pod, then the left. */
    private static final EntityDataAccessor<Float>[] GUNS = guns();

    @SuppressWarnings("unchecked")
    private static EntityDataAccessor<Float>[] guns() {
        EntityDataAccessor<Float>[] all = new EntityDataAccessor[4];
        for (int i = 0; i < 4; i++) all[i] = SynchedEntityData.defineId(Drone.class, EntityDataSerializers.FLOAT);
        return all;
    }

    /** Ticks between the warning sound and the first round. Long enough to raise a shield or get behind something. */
    public static final int WARNING = 26;
    /** Breathing room after a burst, and how far off a glider can be when it takes aim. */
    private static final int RELOAD = 45;
    private static final float RANGE = 44;
    private static final float SPEED = 3.2f;                       // blocks per tick
    /** Rounds leave three to a tick. Most of the miss is the guns lagging, so the spread itself is modest. */
    private static final float SPREAD = 3.5f;
    private static final TagKey<EntityType<?>> MACHINES =
            TagKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath("elysium", "machines"));
    private static final TagKey<EntityType<?>> SPARED =
            TagKey.create(Registries.ENTITY_TYPE, Identifier.fromNamespaceAndPath("elysium", "spared"));
    /** How far past their ring the guards pick fights, and how much further they will follow one. */
    private static final int REACH = 32, LEASH = 24;

    /** Blocks from the middle of the ball to each gun pod; matches gen_model.py. */
    public static final float PODS = 0.8f;

    private BlockPos foot;
    private int ring = 24, up = 20;
    private boolean clockwise;
    private boolean roam;                                           // no building: wander about where it started
    private boolean indoor;                                         // in a room: low, close and short bursts
    private boolean spawned;                                        // came out of a trial spawner
    /** How far above the floor a ceiling still counts as being indoors, and the patrol's reach in a room. */
    private static final int CEILING = 9, ROOM = 8;
    /** How far below a drone summoned by hand looks for a floor. */
    private static final int DROP = 128;
    private int warning, rounds, landed;
    private long reloaded;                                          // game time before which it cannot start again

    private Aim aim;                                                // server only
    private Vec3 burn = Vec3.ZERO;                                  // what the rockets add each tick they are lit
    private int burning, coasting;
    /** How little speed the air takes off a drone in a tick, outdoors and in a room. */
    private static final double GLIDE = 0.965, ROOM_GLIDE = 0.92;
    /** Client only: the last two ticks of each gun angle, and how the body is leaning, for smooth drawing. */
    private final float[] gunWas = new float[4], gunIs = new float[4];
    private float bankWas, bank, tiltWas, tilt;
    private Vec3 went = Vec3.ZERO;
    private int charged;

    public Drone(EntityType<? extends Drone> type, Level level) {
        super(type, level);
        moveControl = new FlyingMoveControl<>(this, 10, true);
        setNoGravity(true);
        // the eye is ours to turn: vanilla's would level it and swing it back every tick
        lookControl = new LookControl(this) {
            @Override public void tick() {}
        };
    }

    public static AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 18).add(Attributes.ARMOR, 4)
                .add(Attributes.FLYING_SPEED, 0.6).add(Attributes.MOVEMENT_SPEED, 0.3).add(Attributes.FOLLOW_RANGE, 48);
    }

    @Override
    public SpawnGroupData finalizeSpawn(ServerLevelAccessor level, DifficultyInstance difficulty, EntitySpawnReason why,
                                        SpawnGroupData data) {
        spawned = why == EntitySpawnReason.TRIAL_SPAWNER;
        return super.finalizeSpawn(level, difficulty, why, data);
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
        for (EntityDataAccessor<Float> gun : GUNS) b.define(gun, 0f);
    }

    /** The body faces exactly where the drone is turned: nothing trails behind it. */
    @Override
    protected BodyRotationControl createBodyControl() {
        return new BodyRotationControl(this) {
            @Override public void clientTick() { yBodyRot = getYRot(); }
        };
    }

    public float gunYaw(int i, float partial) { return Mth.lerp(partial, gunWas[i * 2], gunIs[i * 2]); }
    public float gunPitch(int i, float partial) { return Mth.lerp(partial, gunWas[i * 2 + 1], gunIs[i * 2 + 1]); }
    /** Degrees it leans into a turn or a sideways drift, right side down. */
    public float bank(float partial) { return Mth.lerp(partial, bankWas, bank); }
    /** Degrees it tips its nose down to push forward. */
    public float tilt(float partial) { return Mth.lerp(partial, tiltWas, tilt); }
    /** Ticks since it began to take aim. */
    public int charged() { return charged; }

    @Override
    public void tick() {
        super.tick();
        if (!level().isClientSide()) return;
        for (int i = 0; i < 4; i++) {
            gunWas[i] = gunIs[i];
            gunIs[i] = entityData.get(GUNS[i]);
        }
        charged = charging() ? charged + 1 : 0;
        Vec3 moved = new Vec3(getX() - xo, 0, getZ() - zo);
        double ahead = moved.dot(Vec3.directionFromRotation(0, getYRot()));
        double right = moved.dot(Vec3.directionFromRotation(0, getYRot() + 90));
        float turning = Mth.wrapDegrees(yBodyRot - yBodyRotO);
        // a burn rocks it: the hull kicks over before the speed has built up
        Vec3 push = moved.subtract(went);
        went = moved;
        double pushAhead = push.dot(Vec3.directionFromRotation(0, getYRot()));
        double pushRight = push.dot(Vec3.directionFromRotation(0, getYRot() + 90));
        bankWas = bank;
        tiltWas = tilt;
        boolean falling = !isAlive();
        bank += ((falling ? 0 : Mth.clamp((float) (turning * 2.5 + right * 40 + pushRight * 250), -34, 34)) - bank) * 0.25f;
        tilt += ((falling ? 0 : Mth.clamp((float) (ahead * 35 + pushAhead * 300), -22, 30)) - tilt) * 0.25f;
    }

    @Override
    protected PathNavigation createNavigation(Level level) {
        FlyingPathNavigation nav = new FlyingPathNavigation(this, level);
        nav.setCanOpenDoors(false);
        return nav;
    }

    @Override
    protected void registerGoals() {
        goalSelector.addGoal(2, new Engage());
        goalSelector.addGoal(5, new Patrol());
        // hit one and the others nearby come too, as with any mob
        targetSelector.addGoal(1, new HurtByTargetGoal(this, Drone.class).setAlertOthers());
        targetSelector.addGoal(2, new NearestAttackableTargetGoal<>(this, Player.class, 2, true, false,
                (target, level) -> nearPost(target, REACH)));
        // everything else is checked rarely: there is a lot of it
        targetSelector.addGoal(3, new NearestAttackableTargetGoal<>(this, LivingEntity.class, 40, true, false,
                (target, level) -> !(target instanceof Player) && nearPost(target, REACH)));
    }

    static boolean isMachine(Entity e) { return e.getType().builtInRegistryHolder().is(MACHINES); }

    /** Hostile by class but not to be shot by a pet: golems' kin and peaceful mobs filed as monsters. */
    static boolean isMachineFriend(Entity e) { return e.getType().builtInRegistryHolder().is(SPARED); }

    /**
     * What a drone picks on unprovoked: players, villagers and anything hostile. A rule, not a list, so creatures
     * from any mod are covered: everything peaceful is left alone.
     */
    static boolean isFairGame(Entity e) {
        if (isMachine(e) || e instanceof TamableAnimal pet && pet.isTame()) return false;
        // peaceful things the game files under monsters
        if (e.getType().builtInRegistryHolder().is(SPARED)) return false;
        return e instanceof Player || e instanceof AbstractVillager || e instanceof Enemy
                || e.getType().getCategory() == MobCategory.MONSTER;
    }

    /** Fair game, or something that has attacked a drone: what may be shot, and what rounds do not pass through. */
    static boolean mayShoot(Entity e) {
        return isFairGame(e) || !isMachine(e) && e instanceof LivingEntity l && l.getLastHurtMob() instanceof Drone;
    }

    @Override
    public boolean canAttack(LivingEntity who) { return mayShoot(who) && super.canAttack(who); }

    private boolean nearPost(LivingEntity who, int past) {
        return foot == null || Math.hypot(who.getX() - foot.getX(), who.getZ() - foot.getZ()) <= ring + past;
    }

    /** Starts the warning; customServerAiStep does the firing. */
    private void takeAim(LivingEntity target) {
        if (warning > 0 || rounds > 0 || level().getGameTime() < reloaded) return;
        // a pair on any one target, however many are near: the rest wait their turn until one of the pair is free again
        if (level().getEntitiesOfClass(Drone.class, target.getBoundingBox().inflate(64),
                k -> k != this && (k.charging() || level().getGameTime() < k.reloaded) && k.aimId() == target.getId()).size() >= 2) return;
        warning = WARNING;
        entityData.set(CHARGING, true);
        playSound(ElysiumSentry.CHARGE, 3f, 0.97f + random.nextFloat() * 0.06f);
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        if (foot == null) {                                   // summoned by hand: guard the ground underneath
            // the first floor below, not the heightmap: that would be the top of whatever hangs overhead
            BlockPos.MutableBlockPos floor = blockPosition().mutable();
            // over a deep drop there may be none in reach: then it guards the air it was put in
            int down = 0;
            while (down < DROP && level.getBlockState(floor).getCollisionShape(level, floor).isEmpty()) {
                floor.move(0, -1, 0);
                down++;
            }
            foot = down < DROP ? floor.above().immutable() : blockPosition().below(20);
            ring = 14;
            roam = true;
            setPersistenceRequired();
            up = Math.max(6, getBlockY() - foot.getY());
            // from a trial spawner, or with a roof close over the floor: a room, not a building to circle
            indoor = spawned || !clear(Vec3.atCenterOf(foot), Vec3.atCenterOf(foot).add(0, CEILING, 0));
            if (indoor) {
                ring = ROOM;
                up = 2;
            }
            clockwise = random.nextBoolean();
            if (look() == 0) entityData.set(LOOK, random.nextInt());
        }
        wounds(level);
        LivingEntity target = getTarget();
        // don't get led away from the building
        if (target != null && tickCount % 20 == 0 && !nearPost(target, REACH + LEASH)) setTarget(null);
        target = getTarget();
        // it says so when it spots someone and when it gives up, so you always know where you stand
        boolean was = aimId() >= 0;
        if (was != (target != null)) playSound(target != null ? ElysiumSentry.ALERT : ElysiumSentry.LOST, 1.8f, getVoicePitch());
        if (target == null || aimId() != target.getId()) aim().forget();
        entityData.set(TARGET, target == null ? -1 : target.getId());
        if (target == null || !target.isAlive()) {
            warning = rounds = 0;
            entityData.set(CHARGING, false);
            turnHead(level, null);
            swingGuns(level);
            return;
        }
        boolean sees = hasLineOfSight(target);
        // behind cover it goes on believing they are where it last saw them
        if (sees) aim().watch(target.getBoundingBox().getCenter());
        fly(target);
        // the eye stays on them while it can see them; once it loses them it searches
        turnHead(level, sees || position().distanceToSqr(aim().lastSeen() == null ? position() : aim().lastSeen()) > 36
                ? aim().believed() : null);
        swingGuns(level);
        if (sees && distanceTo(target) < RANGE) takeAim(target);
        if (warning > 0) {
            gather(level, target);
            // the klaxon sounds twice: once as it takes aim, again halfway to firing
            if (warning == WARNING / 2) playSound(ElysiumSentry.CHARGE, 3f, 1.0f);
            if (--warning == 0) {
                rounds = indoor ? 18 + random.nextInt(5) : 40 + Math.floorMod(look(), 7) + random.nextInt(6);
                playSound(ElysiumSentry.FIRE, 3f, 0.94f + random.nextFloat() * 0.1f);    // one sound for the whole burst
            }
        } else if (rounds > 0) {
            for (int i = 0; i < 3 && rounds > 0; i++, rounds--) fire(level, target);
            if (rounds == 0) {
                entityData.set(CHARGING, false);
                reloaded = level.getGameTime() + RELOAD + random.nextInt(30);
            }
        }
    }

    /** Counts a round that hit; true for every nth, which does the harm of them all. */
    boolean landed(int nth) { return ++landed % nth == 0; }

    private Aim aim() {
        if (aim == null) aim = new Aim(look(), getYRot());
        return aim;
    }

    /**
     * In a fight the body faces where it is flying, leaning toward the target: hardly at all when travelling fast,
     * wholly when it hangs still, and more while it is trying to shoot.
     */
    private void fly(LivingEntity target) {
        Vec3 seen = aim().lastSeen() != null ? aim().lastSeen() : target.getBoundingBox().getCenter();
        Vec3 moving = getDeltaMovement().multiply(1, 0, 1);
        Vec3 toward = seen.subtract(position()).multiply(1, 0, 1).normalize();
        Vec3 heading = moving.add(toward.scale(charging() ? 0.6 : 0.2));
        // out of sight and there already: swing about, looking for them
        float search = !hasLineOfSight(target) && position().distanceToSqr(seen) < 36 ? Mth.sin(tickCount * 0.07f) * 110 : 0;
        setYRot(aim().face((float) Math.toDegrees(Math.atan2(-heading.x, heading.z)) + search));
        yBodyRot = getYRot();
    }

    /** The eye: where the searchlight points, so it is exactly the entity's head yaw and pitch. */
    private void turnHead(ServerLevel level, Vec3 at) {
        aim().look(position().add(0, getBbHeight() / 2, 0), at, getYRot(), level.getGameTime());
        yHeadRot = Mth.wrapDegrees(getYRot() + aim().headYaw());
        setXRot(aim().headPitch());
    }

    private void swingGuns(ServerLevel level) {
        for (int i = 0; i < 2; i++) {
            aim().track(i, pod(i), getYRot(), level.getGameTime(), SPEED);
            entityData.set(GUNS[i * 2], aim().yaw(i));
            entityData.set(GUNS[i * 2 + 1], aim().pitch(i));
        }
    }

    /** The pivot of a gun: 0 is the pod on its left flank, 1 on its right, as the model has them. */
    private Vec3 pod(int i) {
        return position().add(0, getBbHeight() / 2, 0)
                .add(Vec3.directionFromRotation(0, getYRot() + (i == 0 ? -90 : 90)).scale(PODS));
    }

    /** Which way a barrel really points, on either side. */
    public Vec3 barrel(int i, float partial) {
        boolean client = level().isClientSide();
        float yaw = client ? gunYaw(i, partial) : aim().yaw(i), pitch = client ? gunPitch(i, partial) : aim().pitch(i);
        float facing = client ? Mth.rotLerp(partial, yBodyRotO, yBodyRot) : getYRot();
        return Vec3.directionFromRotation(pitch, facing + yaw);
    }

    /** Embers closing on the eye as it charges: readable from the side, where the aiming line is not. */
    private void gather(ServerLevel level, LivingEntity target) {
        Vec3 eye = position().add(0, getBbHeight() / 2, 0)
                .add(target.getBoundingBox().getCenter().subtract(position()).normalize().scale(0.65));
        double reach = 0.15 + 0.9 * warning / WARNING;
        for (int i = 0; i < 2; i++) {
            double a = random.nextDouble() * Math.PI * 2, b = random.nextDouble() * Math.PI - Math.PI / 2;
            level.sendParticles(new DustParticleOptions(0xff8020, 0.5f + random.nextFloat() * 0.4f),
                    eye.x + Math.cos(a) * Math.cos(b) * reach, eye.y + Math.sin(b) * reach,
                    eye.z + Math.sin(a) * Math.cos(b) * reach, 1, 0, 0, 0, 0);
        }
    }

    /** Below half health it smokes and spits sparks, more the worse it is: you can see that the fight is working. */
    private void wounds(ServerLevel level) {
        float hurt = 1 - getHealth() / getMaxHealth();
        if (hurt < 0.5f || random.nextFloat() > (hurt - 0.4f) * 0.7f) return;
        double y = getY() + getBbHeight() / 2;
        level.sendParticles(random.nextInt(3) == 0 ? ParticleTypes.LARGE_SMOKE : ParticleTypes.SMOKE,
                getX(), y + 0.3, getZ(), 1 + random.nextInt(2), 0.15, 0.1, 0.15, 0.01);
        if (random.nextInt(5) == 0) {
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), y, getZ(), 3 + random.nextInt(4), 0.25, 0.2, 0.25, 0.3);
            playSound(SoundEvents.REDSTONE_TORCH_BURNOUT, 0.6f, 1.3f + random.nextFloat() * 0.5f);
        }
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        boolean took = super.hurtServer(level, source, amount);
        if (took) {
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + getBbHeight() / 2, getZ(),
                    Math.min(20, 4 + (int) amount + random.nextInt(4)), 0.2, 0.2, 0.2, 0.5);
        }
        return took;
    }

    /** Shot down: the lift cuts out, it is knocked sideways, and it drops spinning until it pops. */
    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (level().isClientSide()) return;
        setNoGravity(false);
        double a = random.nextDouble() * Math.PI * 2;
        setDeltaMovement(getDeltaMovement().add(Math.cos(a) * 0.25, 0.1 + random.nextDouble() * 0.15, Math.sin(a) * 0.25));
    }

    @Override
    protected void tickDeath() {
        if (level() instanceof ServerLevel level) {
            double y = getY() + getBbHeight() / 2;
            level.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), y, getZ(), 1, 0.1, 0.1, 0.1, 0.01);
            if (deathTime % 3 == 0) level.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), y, getZ(), 4, 0.2, 0.2, 0.2, 0.4);
            if (deathTime >= 19) {
                level.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), y, getZ(), 18 + random.nextInt(14), 0.1, 0.1, 0.1, 0.9);
                level.sendParticles(ParticleTypes.SMALL_FLAME, getX(), y, getZ(), 8 + random.nextInt(8), 0.15, 0.15, 0.15, 0.08);
                playSound(SoundEvents.FIREWORK_ROCKET_BLAST, 1.2f, 0.7f + random.nextFloat() * 0.3f);
            }
        }
        super.tickDeath();
    }

    /** A round leaves along the barrel. A gun that has not caught up misses. */
    private void fire(ServerLevel level, LivingEntity target) {
        int i = rounds % 2;
        Vec3 way = barrel(i, 1), from = pod(i).add(way);
        // the pods stick out sideways: in a doorway one of them may be looking at the frame
        if (indoor && !clear(from, from.add(way.scale(Math.max(1, from.distanceTo(target.position()) - 1))))) return;
        Slug slug = new Slug(ElysiumSentry.SLUG, level);
        slug.setOwner(this);
        slug.setPos(from.x, from.y, from.z);
        slug.shoot(way.x, way.y, way.z, SPEED, SPREAD);
        level.addFreshEntity(slug);
        if (rounds % 4 == 0) level.sendParticles(ParticleTypes.SMOKE, from.x, from.y, from.z, 1, 0.05, 0.05, 0.05, 0.01);
    }

    private boolean clear(Vec3 from, Vec3 to) {
        return level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this))
                .getType() == HitResult.Type.MISS;
    }

    /** Somewhere in a room it can fly straight to: in sight, and the whole of it fits. */
    private boolean reachable(Vec3 to) {
        Vec3 mid = new Vec3(0, getBbHeight() / 2, 0);
        return clear(position().add(mid), to.add(mid)) && level().noCollision(this, getBoundingBox().move(to.subtract(position())));
    }

    /**
     * Head for a spot on rockets. It can only decide how fast it would like to be going; the burns that get it there
     * come in bursts, so it lurches, coasts past, and has to kick itself back.
     */
    private void steer(Vec3 to, double top) {
        Vec3 gap = to.subtract(position());
        thrust(gap.normalize().scale(Math.min(top, gap.length() * 0.07)));
    }

    /** One tick of the rockets: keep burning, sit out the gap, or light them if its speed is far enough off. */
    private void thrust(Vec3 wanted) {
        Aim a = aim();
        if (burning > 0) {
            burning--;
            setDeltaMovement(getDeltaMovement().add(burn));
            exhaust();
            return;
        }
        // nothing holds it up between burns: it sags, and catches itself
        setDeltaMovement(getDeltaMovement().add(0, indoor ? -0.002 : -0.005, 0));
        if (coasting > 0) {
            coasting--;
            return;
        }
        Vec3 off = wanted.subtract(getDeltaMovement());
        if (off.length() < a.slack * (indoor ? 0.6 : 1)) return;
        burning = 3 + random.nextInt(4);
        double stray = a.stray * (indoor ? 0.4 : 1);
        Vec3 way = off.normalize().add((random.nextDouble() - 0.5) * stray * 2, (random.nextDouble() - 0.5) * stray,
                (random.nextDouble() - 0.5) * stray * 2).normalize();
        // never quite the right amount: some burns fall short, some overdo it
        double push = Math.min(off.length() * (0.8 + random.nextDouble() * 0.7) / burning,
                a.thrust * (indoor ? 0.5 : 1));
        burn = way.scale(push);
        coasting = a.pause + random.nextInt(5) - (getTarget() != null ? 2 : 0);
        a.jolt((random.nextFloat() - 0.5f) * 3, (random.nextFloat() - 0.5f) * 2);
        float hard = (float) (push / a.thrust);
        playSound(ElysiumSentry.THRUST, 0.3f + 0.7f * hard, getVoicePitch());
    }

    /** Flame and smoke thrown out behind the burn, so you can see which way it has just kicked. */
    private void exhaust() {
        if (!(level() instanceof ServerLevel level)) return;
        Vec3 back = burn.normalize().scale(-1);
        Vec3 at = position().add(0, getBbHeight() / 2, 0).add(back.scale(0.75));
        // a count of zero makes the particle fly along the offset instead of scattering
        for (int i = 0; i < 2; i++) {
            level.sendParticles(ParticleTypes.SMALL_FLAME, at.x + random.nextGaussian() * 0.08,
                    at.y + random.nextGaussian() * 0.08, at.z + random.nextGaussian() * 0.08, 0,
                    back.x, back.y, back.z, 0.12 + random.nextDouble() * 0.12);
        }
        if (random.nextBoolean()) level.sendParticles(ParticleTypes.SMOKE, at.x, at.y, at.z, 0, back.x, back.y, back.z, 0.08);
    }

    /** It keeps its speed: thin drag, not the heavy braking mobs get. Path following still moves the vanilla way. */
    @Override
    public void travel(Vec3 input) {
        if (!isAlive() || isInWater() || isInLava() || !getNavigation().isDone()) {
            super.travel(input);
            return;
        }
        if (getDeltaMovement().length() > 0.8) setDeltaMovement(getDeltaMovement().normalize().scale(0.8));
        move(MoverType.SELF, getDeltaMovement());
        setDeltaMovement(getDeltaMovement().scale(indoor ? ROOM_GLIDE : GLIDE));
    }

    /**
     * In a fight: hang above and off to one side of the target, shifting round it now and then. Never settles to the
     * ground, never crowds, and never goes far from the building. Out of sight, it finds a way there.
     */
    private class Engage extends Goal {
        private double bearing, out, height;
        private int shift;

        Engage() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }

        @Override public boolean canUse() { return getTarget() != null && getTarget().isAlive(); }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void start() { shift = 0; }
        @Override public void stop() { getNavigation().stop(); }

        @Override
        public void tick() {
            LivingEntity target = getTarget();
            if (target == null) return;
            if (--shift <= 0) {
                shift = 30 + random.nextInt(50);
                bearing = Math.atan2(getZ() - target.getZ(), getX() - target.getX()) + random.nextDouble() * 1.6 - 0.8;
                out = indoor ? 4 + random.nextDouble() * 5 : 7 + random.nextDouble() * 6;
                height = indoor ? 1 + random.nextDouble() * 2 : 3 + random.nextDouble() * 5;
            }
            if (!hasLineOfSight(target)) {
                Vec3 last = aim().lastSeen() != null ? aim().lastSeen() : target.position();
                if (getNavigation().isDone()) getNavigation().moveTo(last.x, last.y + 2, last.z, 1);
                return;
            }
            getNavigation().stop();
            Vec3 to = target.position().add(Math.cos(bearing) * out, height, Math.sin(bearing) * out);
            if (foot != null) {                                     // the leash
                Vec3 from = new Vec3(to.x - foot.getX() - 0.5, 0, to.z - foot.getZ() - 0.5);
                double far = ring + LEASH;
                if (from.length() > far) to = to.subtract(from.scale(1 - far / from.length()));
            }
            if (horizontalCollision) shift = 0;
            if (indoor && !reachable(to)) {                         // hold here and try another side next tick
                shift = 0;
                setDeltaMovement(getDeltaMovement().scale(0.8));
                return;
            }
            steer(to, indoor ? 0.25 : 0.6);
        }
    }

    /**
     * Fly to a spot, hang there looking about, pick the next. Round a building that means working along the ring at
     * changing heights, mostly one way, sometimes doubling back; without one it means drifting about where it started.
     */
    private class Patrol extends Goal {
        private Vec3 to;
        private int pause, patience;
        private float glance;

        Patrol() { setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK)); }

        @Override public boolean canUse() { return foot != null && getTarget() == null; }
        @Override public boolean requiresUpdateEveryTick() { return true; }
        @Override public void start() { to = null; pause = 0; getNavigation().stop(); }

        @Override
        public void tick() {
            if (pause > 0) {
                // hold still and swing the eye to a new bearing now and then
                thrust(Vec3.ZERO);
                if (--pause % 25 == 0) glance = getYRot() + random.nextInt(181) - 90;
                face(glance, 4);
                return;
            }
            if (to == null) {
                to = next();
                if (to == null) {                                    // nothing open that way: wait and look about
                    pause = 20;
                    return;
                }
                patience = 240;
            }
            Vec3 gap = to.subtract(position());
            if (gap.length() < 2.5 || --patience <= 0 || horizontalCollision) {
                if (patience > 0 && !horizontalCollision) pause = random.nextInt(3) == 0 ? 60 + random.nextInt(60) : random.nextInt(25);
                glance = getYRot();
                to = null;
                return;
            }
            steer(to, indoor ? 0.18 : 0.45);
            face((float) Math.toDegrees(Math.atan2(-gap.x, gap.z)), 8);
        }

        private void face(float yaw, float rate) {
            setYRot(Mth.approachDegrees(getYRot(), yaw, rate));
            yBodyRot = getYRot();
        }

        private Vec3 next() {
            Vec3 middle = Vec3.atBottomCenterOf(foot);
            if (indoor) {
                for (int i = 0; i < 12; i++) {
                    Vec3 at = position().add(random.nextInt(11) - 5, 0, random.nextInt(11) - 5);
                    if (Math.hypot(at.x - middle.x, at.z - middle.z) > ring) continue;
                    // 1 to 4 blocks over whatever floor is under that spot
                    BlockPos.MutableBlockPos floor = BlockPos.containing(at.x, getY() + 0.5, at.z).mutable();
                    int drop = 0;
                    while (drop++ < 7 && level().getBlockState(floor).getCollisionShape(level(), floor).isEmpty())
                        floor.move(0, -1, 0);
                    if (drop > 7) continue;
                    Vec3 spot = new Vec3(at.x, floor.getY() + 2 + random.nextDouble() * 3, at.z);
                    if (reachable(spot)) return spot;
                }
                return null;
            }
            if (roam) {
                double a = random.nextDouble() * Math.PI * 2, out = random.nextDouble() * ring;
                return middle.add(Math.cos(a) * out, Math.max(4, up + random.nextInt(9) - 4), Math.sin(a) * out);
            }
            if (random.nextInt(6) == 0) clockwise = !clockwise;
            // short legs: a long chord would cut in through the building
            double a = Math.atan2(getZ() - middle.z, getX() - middle.x) + (clockwise ? 1 : -1) * (0.35 + random.nextDouble() * 0.6);
            double out = ring + random.nextInt(9) - 4;
            return new Vec3(middle.x + Math.cos(a) * out, foot.getY() + Math.max(8, up + random.nextInt(25) - 12),
                    middle.z + Math.sin(a) * out);
        }
    }

    // the move control switches the no-gravity flag off whenever it has no order, which let drones sink to the ground
    @Override protected double getDefaultGravity() { return isDeadOrDying() ? 0.08 : 0; }
    @Override public boolean causeFallDamage(double distance, float multiplier, DamageSource source) { return false; }
    @Override protected void checkFallDamage(double y, boolean onGround, BlockState state, BlockPos pos) {}
    @Override protected SoundEvent getAmbientSound() { return ElysiumSentry.IDLE; }
    @Override protected SoundEvent getHurtSound(DamageSource source) { return ElysiumSentry.HURT; }
    @Override protected SoundEvent getDeathSound() { return ElysiumSentry.DEATH; }
    @Override public int getAmbientSoundInterval() { return 200; }
    /** Each drone has its own voice, from its look seed, with a little drift from one call to the next. */
    @Override public float getVoicePitch() {
        return 0.9f + Math.floorMod(look(), 21) * 0.01f + (random.nextFloat() - 0.5f) * 0.04f;
    }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        super.addAdditionalSaveData(out);
        out.putInt("Look", look());
        if (foot == null) return;
        out.store("Post", BlockPos.CODEC, foot);
        out.putInt("Ring", ring);
        out.putInt("Up", up);
        out.putBoolean("Clockwise", clockwise);
        out.putBoolean("Roam", roam);
        out.putBoolean("Indoor", indoor);
        out.putBoolean("Spawned", spawned);
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        entityData.set(LOOK, in.getIntOr("Look", random.nextInt()));
        // "Foot" is the older form, a packed long, which cannot hold heights past 2047
        foot = in.read("Post", BlockPos.CODEC).or(() -> in.getLong("Foot").map(BlockPos::of)).orElse(null);
        ring = in.getIntOr("Ring", ring);
        up = in.getIntOr("Up", up);
        clockwise = in.getBooleanOr("Clockwise", false);
        roam = in.getBooleanOr("Roam", ring == 14);
        indoor = in.getBooleanOr("Indoor", false);
        spawned = in.getBooleanOr("Spawned", false);
    }
}
