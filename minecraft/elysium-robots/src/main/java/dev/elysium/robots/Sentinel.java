package dev.elysium.robots;

import net.minecraft.core.BlockPos;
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
 * A gun on a stalk that can't move from where it stands, so it makes up for that with what it carries and what it
 * learns. A heavy gun for somebody in the open: its lamp blinks quicker and a whine climbs while it takes aim, then
 * lamp, sound and barrel all stop dead, and most of a second later it fires where it was pointing. Whoever moves then is missed. A machine gun for somebody running about nearer to, missiles over the top for somebody in
 * cover, and charges dropped about its feet for somebody right under it. Out of rounds, it opens up to cool.
 */
public class Sentinel extends Machine {
    public static final int WATCH = 0, TRACK = 1, LOCK = 2, FIRE = 3, VENT = 4, PULSE = 5, SPIN = 6, BURST = 7, POD = 8, SALVO = 9;

    static final float LANCE_HIT = 11;
    public static final int TRACK_TICKS = 28, LOCK_TICKS = 36, FIRE_TICKS = 7, VENT_TICKS = 72, PULSE_TICKS = 16,
            SPIN_TICKS = 16, BURST_TICKS = 56, POD_TICKS = 34, SALVO_TICKS = 44;
    private static final int MAGAZINE = 3, MISSILES = 2, APART = 28;
    /** How long it holds dead still before the heavy gun fires. */
    public static final int STILL = 15;
    public static final double RANGE = 56;
    private static final float TRACKING = 4.2f, LOCKED = 1.6f, HOSE = 1.5f, UP = -75, DOWN = 48;
    private static final float CLOSED = 0.5f, OPEN = 2, BEHIND = 1.5f, ENOUGH = 22;
    /** The head's height once it has risen, and how far in front of it the lance ends. */
    public static final double HEAD = 3.3, MUZZLE = 1.95;

    private static final java.util.List<Mind.Move> MOVES = java.util.List.of(
            new Mind.Move(TRACK, 0, m -> m.seen ? 0.8 * Mind.within(m.far, 7, RANGE, 4) * (m.guarding ? 0.6 : 1) : 0),
            new Mind.Move(SPIN, 90, m -> m.seen ? Mind.within(m.far, 3, 30, 5) * (0.5 + 3 * Math.min(0.2, Math.abs(m.circling)) + 0.4 * m.rushes) : 0),
            new Mind.Move(POD, 320, m -> m.far < 6 ? 0 : m.hidden > 12 && m.hidden < 400 ? 1.1 : m.seen ? 0.25 + 0.45 * m.shoots + 0.4 * m.hides : 0),
            new Mind.Move(PULSE, 90, m -> m.above > 3 ? 0 : 1.3 * Mind.within(m.far, 0, 3.6, 1)));

    private Mind mind;
    private int shots, fired;
    private float opened;
    /** When it will know whether its missiles found them. */
    private long away;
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
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 60).add(Attributes.ARMOR, 6)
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
        if (mind == null) mind = new Mind(random);
        LivingEntity target = getTarget();
        if (target != null && !target.isAlive()) target = null;
        Vec3 head = head();
        if (target == null) mind.forget(); else mind.watch(this, target, hasLineOfSight(target));
        boolean sees = target != null && mind.seen;
        Vec3 at = target == null ? null : target.getBoundingBox().getCenter();
        long now = level.getGameTime();
        if (away != 0 && now >= away) {
            away = 0;
            mind.tried(POD, hits > 0);
        }
        switch (act()) {
            case TRACK -> {
                if (!sees) {
                    if (age > TRACK_TICKS + 20 || target == null) rest(4);
                    return;
                }
                float off = swing(head, at, TRACKING, UP, DOWN);
                if (age >= TRACK_TICKS && off < 5) {
                    playSound(ElysiumRobots.WIND, 4, 1);
                    act(LOCK);
                }
            }
            case LOCK -> {
                // it holds dead still at the end: that is the moment to move, or to have the shield up
                if (sees && age < LOCK_TICKS - STILL) swing(head, at, LOCKED, UP, DOWN);
                if (age == LOCK_TICKS - STILL) playSound(ElysiumRobots.SEAT, 4.5f, 1);
                if (age >= LOCK_TICKS) fire(level, target);
            }
            case FIRE -> {
                if (age < FIRE_TICKS) return;
                if (shots >= MAGAZINE) vent(); else if (sees) { playSound(ElysiumRobots.WIND, 4, 1); act(LOCK); } else rest(6);
            }
            case SPIN -> {
                if (sees) swing(head, at, TRACKING, UP, DOWN);
                if (age >= SPIN_TICKS) { hits = 0; act(BURST); }
            }
            case BURST -> {
                if (sees) swing(head, at.add(target.getKnownMovement().multiply(1, 0, 1).scale(0.8 * mind.far / 2.6)), HOSE, UP, DOWN);
                if (age % 2 == 0) {
                    Vec3 way = way(), m = gun();
                    Round r = new Round(ElysiumRobots.ROUND, level);
                    r.setOwner(this);
                    r.setPos(m);
                    r.shoot(way.x, way.y, way.z, 2.6f, 2.4f);
                    level.addFreshEntity(r);
                    level.sendParticles(ParticleTypes.SMALL_FLAME, m.x, m.y, m.z, 2, 0.05, 0.05, 0.05, 0.02);
                    playSound(ElysiumRobots.GUN, 2.2f, 1.02f + random.nextFloat() * 0.12f);
                }
                if (age >= BURST_TICKS || mind.hidden > 14) {
                    mind.tried(SPIN, hits > 0);
                    if (++shots >= MAGAZINE) vent(); else rest(12);
                }
            }
            case POD -> {
                aimPitch += (-52 - aimPitch) * 0.2f;
                if (age >= POD_TICKS) { hits = 0; fired = 0; act(SALVO); }
            }
            case SALVO -> {
                if (age % APART == 1 && fired < MISSILES && target != null) {
                    double side = (fired % 2 == 0 ? 1 : -1) * (0.15 + 0.1 * random.nextDouble());
                    Vec3 from = head.add(Stance.turned(-0.75, 0.35, 0.3, aimYaw));
                    Missile m = new Missile(ElysiumRobots.MISSILE, level);
                    m.setOwner(this);
                    m.send(from, Stance.turned(side, 0.75, 0.2, aimYaw), target);
                    level.addFreshEntity(m);
                    level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, from.x, from.y, from.z, 3, 0.1, 0.1, 0.1, 0.03);
                    playSound(net.minecraft.sounds.SoundEvents.FIREWORK_ROCKET_LAUNCH, 3, 0.55f + random.nextFloat() * 0.15f);
                    fired++;
                }
                if (age >= SALVO_TICKS) {
                    away = now + 160;
                    shots++;
                    if (shots >= MAGAZINE) vent(); else rest(60);
                }
            }
            case VENT -> {
                aimPitch += (18 - aimPitch) * 0.05f;
                if (age % 5 == 0) {
                    Vec3 back = head.subtract(way().scale(0.7));
                    level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, back.x, back.y, back.z, 1, 0.1, 0.1, 0.1, 0.02);
                    level.sendParticles(ParticleTypes.LAVA, back.x, back.y, back.z, 1, 0.1, 0.1, 0.1, 0);
                }
                // it claps shut again once that has cost it enough
                if (age >= VENT_TICKS || age > 14 && opened - getHealth() > ENOUGH) {
                    playSound(ElysiumRobots.LOAD, 2, 1.2f);
                    rest(6);
                }
            }
            case PULSE -> { if (age >= PULSE_TICKS) mines(level); }
            default -> {
                if (target != null) {
                    if (mind.hidden < 60) swing(head, sees ? at : mind.lastSeen.add(0, 1, 0), TRACKING * 0.7f, UP, DOWN);
                    if (now < rested) return;
                    Mind.Move m = mind.choose(MOVES, now, x -> true);
                    if (m == null) return;
                    switch (m.act()) {
                        case TRACK -> playSound(ElysiumRobots.WARN, 3, 0.8f);
                        case SPIN -> playSound(ElysiumRobots.SPIN, 2.5f, 1.15f);
                        case POD -> playSound(ElysiumRobots.LOAD, 3, 0.85f);
                        default -> playSound(ElysiumRobots.WARN, 1.8f, 1.5f);
                    }
                    if (m.act() == PULSE) for (int i = 0; i < 5; i++) Mark.put(level, mine(i), 1.7, PULSE_TICKS + 16);
                    act(m.act());
                    return;
                }
                if (tickCount % 70 == 0) {                           // looks about: a slow sweep, then somewhere else
                    idle = aimYaw + (random.nextFloat() - 0.5f) * 160;
                    idlePitch = random.nextFloat() * 24 - 8;
                }
                if (tickCount % 200 == 0) shots = 0;
                aimYaw += Mth.clamp((idle - aimYaw) * 0.06f, -1.1f, 1.1f);
                aimPitch += (idlePitch - aimPitch) * 0.04f;
            }
        }
    }

    @Override protected boolean attacking() { return act() != WATCH && act() != VENT; }

    private void rest(int ticks) {
        act(WATCH);
        rested = level().getGameTime() + ticks + random.nextInt(10);
    }

    private void vent() {
        shots = 0;
        opened = getHealth();
        playSound(ElysiumRobots.VENT, 2.5f, 0.8f);
        act(VENT);
    }

    private Vec3 gun() { return head().add(Stance.turned(0.75, 0, 0.2, aimYaw)).add(way().scale(1)); }

    /** Five spots about its foot, not quite where they were last time. */
    private Vec3 mine(int i) {
        double a = i * Math.PI * 2 / 5 + (look() + tickCount / 400 & 15) * 0.4;
        Vec3 at = position().add(Math.cos(a) * 2.6, 0, Math.sin(a) * 2.6);
        BlockPos p = Garrison.floor(level(), BlockPos.containing(at), 4);
        return p == null ? at : new Vec3(at.x, p.getY(), at.z);
    }

    /** Thrown up and out, down on the rings already on the ground. */
    private void mines(ServerLevel level) {
        for (int i = 0; i < 5; i++) {
            Shell s = new Shell(ElysiumRobots.SHELL, level);
            s.setOwner(this);
            Vec3 from = position().add(0, 2.2, 0);
            s.setPos(from);
            s.small();
            s.setDeltaMovement(Shell.lob(from, mine(i), 16));
            level.addFreshEntity(s);
        }
        playSound(ElysiumRobots.CANNON, 2, 1.5f);
        rest(24);
    }

    private Vec3 way() { return Vec3.directionFromRotation(aimPitch, aimYaw); }

    /** Along the line it points, to the first block, then to the first body. */
    static Vec3 reach(Level level, Entity from, Vec3 start, Vec3 way) {
        return level.clip(new ClipContext(start, start.add(way.scale(RANGE)), ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, from)).getLocation();
    }

    /** Where a shot ends, as the client draws it. */
    public Vec3 lightEnd(Vec3 start, Vec3 way) { return reach(level(), this, start, way); }

    /**
     * How brightly its lamp burns: blinks that come quicker and quicker while it takes aim, then steady and full for as
     * long as it holds still. 0 when the heavy gun is not in use.
     */
    public float lamp(float partial) {
        float t = age(partial);
        if (act() == TRACK) return (int) (t / 7) % 2 == 0 ? 0.45f : 0.1f;
        if (act() != LOCK) return 0;
        float wind = LOCK_TICKS - STILL;
        if (t >= wind) return 1;
        double turn = 2.5 * t / wind + 3.5 * t * t / (wind * wind);
        return turn - Math.floor(turn) < 0.5 ? 0.35f + 0.3f * t / wind : 0.08f;
    }

    private void fire(ServerLevel level, LivingEntity target) {
        Vec3 way = way(), start = head().add(way.scale(MUZZLE)), end = reach(level, this, start, way);
        playSound(ElysiumRobots.CANNON, 4, 0.75f + random.nextFloat() * 0.08f);
        level.sendParticles(ParticleTypes.EXPLOSION, start.x, start.y, start.z, 1, 0, 0, 0, 0);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, start.x, start.y, start.z, 10, 0.2, 0.2, 0.2, 0.05);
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
            if (first.hurtServer(level, source, LANCE_HIT)) fling(first, way.scale(0.7).add(0, 0.2, 0));
            end = start.add(way.scale(Math.sqrt(near)));
        }
        level.sendParticles(ParticleTypes.EXPLOSION, end.x, end.y, end.z, 1, 0, 0, 0, 0);
        BlockPos struck = BlockPos.containing(end.add(way.scale(0.1)));
        if (!level.getBlockState(struck).isAir()) level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(ParticleTypes.BLOCK, level.getBlockState(struck)), end.x, end.y, end.z, 30, 0.3, 0.3, 0.3, 0.2);
        sparks(level, end, 26, 0.15);
        boolean hit = first != null && first == target;
        mind.tried(TRACK, hit);
        shots++;
        act(FIRE);
    }

    @Override
    protected float through(ServerLevel level, DamageSource source, float amount) {
        if (blow(source) == null) return amount;
        if (act() == VENT) {
            Vec3 h = head();
            level.sendParticles(ParticleTypes.FLAME, h.x, h.y, h.z, 14, 0.3, 0.3, 0.3, 0.08);
            playSound(ElysiumRobots.VENT, 1.5f, 1.1f + random.nextFloat() * 0.2f);
            return amount * OPEN;
        }
        Vec3 from = blow(source);
        if (from.multiply(1, 0, 1).normalize().dot(Vec3.directionFromRotation(0, aimYaw)) < -0.4) {     // the works show at the back of its head
            sparks(level, head().subtract(way().scale(0.7)), 10, 0.2);
            return amount * BEHIND;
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
        open.to(act() == VENT ? 1.05 : act() == LOCK ? 0.12 + 0.05 * Math.sin(tickCount * 2.2) : 0);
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
