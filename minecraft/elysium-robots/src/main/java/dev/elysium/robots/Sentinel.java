package dev.elysium.robots;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.LookControl;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * A lance on a stalk that can't move from where it stands. It follows you with a thin light, the light steadies, and
 * then it fires: one heavy shot, down the line it was pointing along. Far off it is too quick to outrun, so use cover,
 * a shield, or a longer bow; near to, its head can't keep up with somebody circling it. After each shot it opens up
 * to cool and shows its core.
 */
public class Sentinel extends Machine {
    public static final int WATCH = 0, TRACK = 1, LOCK = 2, FIRE = 3, VENT = 4, PULSE = 5;

    static final float LANCE_HIT = 17, PULSE_HIT = 6;
    public static final int TRACK_TICKS = 46, LOCK_TICKS = 18, FIRE_TICKS = 7, VENT_TICKS = 76, PULSE_TICKS = 14;
    public static final double RANGE = 72;
    private static final float TRACKING = 3.4f, LOCKED = 0.95f, UP = -75, DOWN = 48;
    private static final float CLOSED = 0.5f, OPEN = 2;
    /** The head's height once it has risen, and how far in front of it the lance ends. */
    public static final double HEAD = 3.3, MUZZLE = 1.95;

    private int crowded;
    private float idle, idlePitch;

    // Client only.
    public final Stance.Spring rise = new Stance.Spring(0.08, 0.78), open = new Stance.Spring(0.14, 0.7), kick = new Stance.Spring(0.2, 0.66);
    public Vec3[] claws;
    private Cable[] cables;

    public Sentinel(EntityType<? extends Sentinel> type, Level level) {
        super(type, level);
        lookControl = new LookControl(this) {
            @Override public void tick() { }
        };
        xpReward = 15;
    }

    public static AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 50).add(Attributes.ARMOR, 6)
                .add(Attributes.FOLLOW_RANGE, RANGE).add(Attributes.KNOCKBACK_RESISTANCE, 1).add(Attributes.MOVEMENT_SPEED, 0);
    }

    @Override public int dying() { return 22; }
    @Override public Vec3 heart() { return position().add(0, 2.6, 0); }
    public Vec3 head() { return position().add(0, HEAD, 0); }

    /** It stands where it stands: only the ground going from under it moves it. */
    @Override
    public void travel(Vec3 input) {
        setDeltaMovement(0, onGround() ? -0.05 : getDeltaMovement().y - 0.08, 0);
        move(MoverType.SELF, getDeltaMovement());
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        LivingEntity target = getTarget();
        if (target != null && !target.isAlive()) target = null;
        Vec3 head = head();
        boolean sees = target != null && hasLineOfSight(target);
        Vec3 at = target == null ? null : target.getBoundingBox().getCenter();
        if (target != null && act() != PULSE && act() != FIRE) {
            crowded = distanceTo(target) < 3.4 ? crowded + 1 : 0;
            if (crowded > 45 && act() != VENT) {
                playSound(ElysiumRobots.WARN, 1.6f, 1.4f);
                crowded = 0;
                act(PULSE);
            }
        }
        switch (act()) {
            case TRACK -> {
                if (!sees) {
                    if (age > TRACK_TICKS + 60 || target == null) act(WATCH);
                    return;
                }
                float off = swing(head, at, TRACKING, UP, DOWN);
                if (age >= TRACK_TICKS && off < 5) {
                    playSound(ElysiumRobots.LOCK, 3, 1);
                    act(LOCK);
                }
            }
            case LOCK -> {
                // it holds true for the last instant: that is the moment to move, or to have the shield up
                if (sees && age < LOCK_TICKS - 2) swing(head, at, LOCKED, UP, DOWN);
                if (age >= LOCK_TICKS) fire(level);
            }
            case FIRE -> { if (age >= FIRE_TICKS) act(VENT); }
            case VENT -> {
                aimPitch += (18 - aimPitch) * 0.05f;
                if (age % 5 == 0) {
                    Vec3 back = head.subtract(way().scale(0.7));
                    level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, back.x, back.y, back.z, 1, 0.1, 0.1, 0.1, 0.02);
                }
                if (age >= VENT_TICKS) act(WATCH);
            }
            case PULSE -> { if (age >= PULSE_TICKS) pulse(level); }
            default -> {
                if (sees && level.getGameTime() >= rested) {
                    playSound(ElysiumRobots.WARN, 3, 0.8f);
                    act(TRACK);
                } else if (tickCount % 70 == 0) {                    // looks about: a slow sweep, then somewhere else
                    idle = aimYaw + (random.nextFloat() - 0.5f) * 160;
                    idlePitch = random.nextFloat() * 24 - 8;
                }
                aimYaw += Mth.clamp((idle - aimYaw) * 0.06f, -1.1f, 1.1f);
                aimPitch += (idlePitch - aimPitch) * 0.04f;
            }
        }
    }

    private Vec3 way() { return Vec3.directionFromRotation(aimPitch, aimYaw); }

    /** Along the line it points, to the first block, then to the first body. */
    static Vec3 reach(Level level, Entity from, Vec3 start, Vec3 way) {
        return level.clip(new ClipContext(start, start.add(way.scale(RANGE)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, from)).getLocation();
    }

    /** Where the light ends, as the client draws it. */
    public Vec3 lightEnd(Vec3 start, Vec3 way) {
        Vec3 end = reach(level(), this, start, way);
        if (act() == FIRE) return end;
        for (LivingEntity e : level().getEntitiesOfClass(LivingEntity.class, new AABB(start, end).inflate(0.5), e -> e != this && !e.isSpectator())) {
            end = e.getBoundingBox().clip(start, end).orElse(end);
        }
        return end;
    }

    private void fire(ServerLevel level) {
        Vec3 way = way(), start = head().add(way.scale(MUZZLE)), end = reach(level, this, start, way);
        playSound(ElysiumRobots.LANCE, 4, 0.95f + random.nextFloat() * 0.1f);
        DamageSource source = new DamageSource(ElysiumRobots.damage(level, "lance"), this);
        LivingEntity first = null;
        double near = Double.MAX_VALUE;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(start, end).inflate(1), Machine::fair)) {
            var hit = e.getBoundingBox().inflate(0.22).clip(start, end);
            if (hit.isEmpty() || hit.get().distanceToSqr(start) >= near) continue;
            near = hit.get().distanceToSqr(start);
            first = e;
        }
        if (first != null) {
            first.hurtServer(level, source, LANCE_HIT);
            Walker.fling(first, way.scale(0.7).add(0, 0.2, 0));
            end = start.add(way.scale(Math.sqrt(near)));
        }
        level.sendParticles(ParticleTypes.EXPLOSION, end.x, end.y, end.z, 1, 0, 0, 0, 0);
        sparks(level, end, 26, 0.15);
        act(FIRE);
    }

    private void pulse(ServerLevel level) {
        playSound(ElysiumRobots.SLAM, 2, 1.4f);
        level.sendParticles(ParticleTypes.GUST_EMITTER_SMALL, getX(), getY() + 1, getZ(), 1, 0, 0, 0, 0);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(4), Machine::fair)) {
            e.hurtServer(level, new DamageSource(ElysiumRobots.damage(level, "stomp"), this), PULSE_HIT);
            Walker.fling(e, e.position().subtract(position()).multiply(1, 0, 1).normalize().scale(1.15).add(0, 0.45, 0));
        }
        rested = level.getGameTime() + 20;
        act(WATCH);
    }

    @Override
    protected float through(ServerLevel level, DamageSource source, float amount) {
        if (blow(source) == null) return amount;
        if (act() == VENT || act() == FIRE) {
            Vec3 h = head();
            level.sendParticles(ParticleTypes.FLAME, h.x, h.y, h.z, 14, 0.3, 0.3, 0.3, 0.08);
            playSound(ElysiumRobots.VENT, 1.5f, 1.1f + random.nextFloat() * 0.2f);
            return amount * OPEN;
        }
        clang(level, 1.6f);
        return amount * CLOSED;
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        act(WATCH);
    }

    // ------------------------------------------------------------------ client

    public Cable[] cables() { return cables; }

    /** Its feet are driven into whatever ground there is, each leg as long as that takes. */
    private void plant() {
        RandomSource r = RandomSource.create(look());
        claws = new Vec3[3 + r.nextInt(3)];
        double turn = r.nextDouble() * 6.28;
        for (int i = 0; i < claws.length; i++) {
            double a = turn + (i + (r.nextDouble() - 0.5) * 0.35) * Math.PI * 2 / claws.length, out = 1.5 + r.nextDouble() * 0.7;
            Vec3 spot = position().add(Math.cos(a) * out, 0, Math.sin(a) * out);
            var hit = level().clip(new ClipContext(spot.add(0, 1.2, 0), spot.add(0, -2.2, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this));
            claws[i] = hit.isInside() ? spot : hit.getLocation();
        }
        cables = new Cable[r.nextInt(3)];
        for (int i = 0; i < cables.length; i++) cables[i] = new Cable((r.nextDouble() - 0.5) * 0.6, -0.55, -0.2, 0.7 + r.nextDouble() * 0.8, 5);
        rise.at = rise.was = 0.2;
    }

    @Override
    protected void animate() {
        if (tickCount < 2) return;
        if (claws == null || tickCount % 100 == 0 && onGround() && claws[0].distanceTo(position()) > 5) plant();
        boolean awake = act() != WATCH;
        rise.to(awake ? act() == VENT ? 0.6 : 1 : 0.22 + 0.04 * Math.sin(tickCount * 0.05));
        // the petals stir while it charges, spread to cool, and clap shut
        open.to(act() == VENT || act() == FIRE ? 1.05 : act() == LOCK ? 0.12 + 0.05 * Math.sin(tickCount * 2.2) : 0);
        if (act() == FIRE && age == 0) kick.speed += 0.45;
        if (hurtTime == hurtDuration && hurtTime > 0) kick.speed += 0.12;
        kick.to(0);
        hang(getY() + 0.05);
    }

    private void hang(double floor) {
        for (Cable c : cables) c.tick(position().add(0, headHeight(1) + c.y, 0).add(Stance.turned(c.x, 0, c.z, aimYaw)), floor);
    }

    /** How high the head is now, over its foot. */
    public double headHeight(float partial) { return 1.95 + (HEAD - 1.95) * rise.get(partial); }

    @Override
    protected void fall() {
        if (claws == null) return;
        rise.to(-0.75);
        open.to(0.9);
        kick.to(0.3);
        aimPitchWas = aimPitch;
        aimPitch = Math.min(80, aimPitch + 6);
        hang(getY() + 0.05);
    }

    @Override protected net.minecraft.sounds.SoundEvent getAmbientSound() { return ElysiumRobots.TICKING; }
    @Override public int getAmbientSoundInterval() { return 160; }
}
