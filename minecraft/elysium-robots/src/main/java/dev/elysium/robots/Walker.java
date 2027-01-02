package dev.elysium.robots;

import net.fabricmc.fabric.api.networking.v1.PlayerLookup;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3d;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;

import static dev.elysium.robots.Mind.within;

/**
 * An armoured walker, standing on real physics ({@link Rig}). A force shield covers its front and nothing gets through
 * until that breaks; the radiator on its back glows and is where to hit it. Its gun only points ahead and it turns
 * slower than a player runs round it close by, so it keeps its distance, backs off and picks its moments. It charges:
 * step aside and it runs on past, shield down and back open. It learns who it is fighting ({@link Mind}): what keeps
 * missing it stops doing, somebody who hides is shelled out, somebody who shoots is rushed.
 */
public class Walker extends Machine {
    public static final int FIGHT = 0, SPIN = 1, BURST = 2, LOAD = 3, LOB = 4, REAR = 5, PAW = 6, CHARGE = 7, SPENT = 8,
            RAISE = 9, SWIPE = 10, COIL = 11, KICK = 12, CROUCH = 13, LEAP = 14, LANDED = 15, BUCK = 16, DOWN = 17;

    // Knobs. Damage is before armour, on normal difficulty; ticks; blocks a second.
    static final float STOMP_HIT = 12, CHARGE_HIT = 15, SWIPE_HIT = 7, KICK_HIT = 8, LAND_HIT = 13;
    public static final int SPIN_TICKS = 18, BURST_TICKS = 44, LOAD_TICKS = 20, LOB_TICKS = 42, REAR_TICKS = 16, PAW_TICKS = 24, CHARGE_TICKS = 38, SPENT_TICKS = 62,
            RAISE_TICKS = 10, SWIPE_TICKS = 8, COIL_TICKS = 13, KICK_TICKS = 6, CROUCH_TICKS = 18, LANDED_TICKS = 28, BUCK_TICKS = 12;
    private static final double STROLL = 1.8, STALK = 3.6, PRESS = 5.2, RUSH = 13, STOMP_REACH = 5, LAND_REACH = 3.6;
    /** Degrees a tick: turning to face, and with the gun going. */
    private static final float TURN = 2.7f, SLOW = 1.1f, GUN = 1.7f, ARC = 48, UP = -32, DOWN_ = 35;
    private static final float SHIELD_HOLDS = 36, FRONT = 62, BACK = 118, BARED = 1.8f, OPENING = 34;
    static final double RIDE = 2.4;
    /** Ways of fighting. */
    private static final int CLOSE = 0, CIRCLE = 1, STAND_OFF = 2, COVER = 3, FLUSH = 4;

    private static final EntityDataAccessor<Float> SHIELD = SynchedEntityData.defineId(Walker.class, EntityDataSerializers.FLOAT);
    /** Counts blows on the shield in the low bits; the direction of the last, in degrees off the nose, above them. */
    private static final EntityDataAccessor<Integer> STRUCK = SynchedEntityData.defineId(Walker.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> LAME = SynchedEntityData.defineId(Walker.class, EntityDataSerializers.INT);

    private static final List<Mind.Move> MOVES = List.of(
            new Mind.Move(SPIN, 70, m -> m.seen && Math.abs(m.off) < 60 ? 0.75 * within(m.far, 6, 26, 4) * (m.guarding ? 0.4 : 1) * (1 + 0.4 * m.rushes) : 0),
            new Mind.Move(LOAD, 150, m -> within(m.far, 8, 30, 3) * (m.hidden > 15 ? m.hidden < 240 ? 1 : 0.6 : m.above > 2.5 ? 0.9 : m.mending ? 0.8 : 0.3 + 0.4 * m.hides)),
            new Mind.Move(REAR, 60, m -> m.above > 2 ? 0 : 0.85 * within(m.far, 0, 3.8, 1.2) * (m.airborne ? 0.5 : 1)),
            new Mind.Move(PAW, 110, m -> !m.seen || Math.abs(m.off) > 30 || Math.abs(m.above) > 1.6 ? 0 : within(m.far, 6, 18, 2) * (m.mending ? 1.3 : m.drawing ? 1.1 : 0.8 + 0.4 * m.shoots)),
            new Mind.Move(RAISE, 35, m -> Math.abs(m.off) > 65 || m.above > 2.5 ? 0 : (0.7 + 0.6 * m.guards) * within(m.far, 0, 4, 0.8)),
            new Mind.Move(COIL, 90, m -> Math.abs(m.off) < 105 || m.above > 2 ? 0 : 0.8 * within(m.far, 0, 3.8, 0.8)),
            new Mind.Move(CROUCH, 140, m -> m.above > 7 ? 0 : within(m.far, 6, 17, 2) * (m.above > 1.6 ? 1 : m.mending ? 0.9 : 0.35 + 0.5 * m.shoots + 0.3 * m.hides)));

    private Mind mind;
    private Ways ways;
    private Rig rig;
    /** The feet: on the server they lead the physics, the client has only what it is told. */
    private Stance stance;
    private float shield = SHIELD_HOLDS;
    private long struck, shieldBack, routed;
    private int ridden, backstabs, tail, side = 1;
    private float opened;
    private boolean smoked, late, wall;
    private Vec3 want = Vec3.ZERO, spot = Vec3.ZERO, charge = Vec3.ZERO, cover, angle;
    private double dodged;
    private List<Machine> mates = List.of();
    private final float[] legs = new float[6];

    // Client only.
    private Body body, bodyWas, told;
    private Cable[] cables;
    private int flash, blows;
    public float thigh, shin;

    public Walker(EntityType<? extends Walker> type, Level level) {
        super(type, level);
        moveControl = new Tread();
        noPhysics = true;
        setNoGravity(true);
        xpReward = 25;
    }

    public static AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 90).add(Attributes.ARMOR, 6)
                .add(Attributes.MOVEMENT_SPEED, 0.17).add(Attributes.FOLLOW_RANGE, 44).add(Attributes.KNOCKBACK_RESISTANCE, 1)
                .add(Attributes.STEP_HEIGHT, 1.6);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(SHIELD, 1f);
        b.define(STRUCK, 0);
        b.define(LAME, 0);
    }

    @Override
    protected void registerGoals() {
        super.registerGoals();
        goalSelector.addGoal(5, new Rounds());
    }

    @Override public int dying() { return 34; }
    @Override public Vec3 heart() { return position().add(0, 2.3, 0); }
    @Override protected boolean attacking() { return act() != FIGHT && act() != SPENT && act() != LANDED && act() != DOWN; }
    private Vec3 facing() { return Vec3.directionFromRotation(0, getYRot()); }

    /** Its back is open: shield out, lids up, and it can't turn. */
    public boolean bared() { return act() == SPENT || act() == LANDED || act() == DOWN; }
    /** 0 with the shield out, else how much of it is left. */
    public float shield() { return bared() || !isAlive() ? 0 : entityData.get(SHIELD); }
    /** 1 just after a blow on the shield, falling to 0. */
    public float flash(float partial) { return Math.max(0, (flash - partial) / 9f); }
    public float flashAt() { return entityData.get(STRUCK) >> 8; }

    // ------------------------------------------------------------------ the body

    private Rig rig(ServerLevel level) {
        if (rig != null && !rig.gone()) return rig;
        if (rig != null) rig.remove();
        assemble();
        List<Rig.Leg> parts = new ArrayList<>();
        stance.tick(level, position(), getYRot(), Vec3.ZERO, RIDE, 0, p -> { });
        for (Stance.Foot f : stance.feet) {
            Rig.Leg l = new Rig.Leg(new Vector3d(1.05 * Math.signum(f.x), -0.25, Mth.clamp(f.z * 0.62, -1.15, 1.15)), thigh, shin);
            l.goal.set(f.tip.x, f.tip.y + 0.17, f.tip.z);
            l.goalWas.set(l.goal);
            parts.add(l);
        }
        return rig = new Rig(level, new Vec3(getX(), stance.ground + RIDE, getZ()), -Math.toRadians(getYRot()), new Vector3d(1.45, 0.9, 1.85), 12, parts);
    }

    /** The feet choose where to stand, the physics is told, and the game's own idea of where it is follows the hull. */
    private void stand(ServerLevel level) {
        Rig r = rig(level);
        r.tick();
        Vec3 at = r.at(), speed = r.speed();
        double ride = RIDE, pitch = 0, roll = 0;
        switch (act()) {
            case SPIN, BURST -> ride -= 0.2;
            case LOAD, LOB -> { ride -= 0.75; pitch = -0.12; }
            case REAR -> { ride += 0.25; pitch = -0.45 * Math.min(1, age / 8.0); }
            case PAW -> { ride -= 0.5; pitch = 0.2; }
            case CHARGE -> pitch = 0.2;
            case SPENT -> { ride -= wall ? 0.9 : 0.55; pitch = 0.16 + 0.03 * Math.sin(age * 0.6); }
            case RAISE -> roll = -0.16 * side;
            case SWIPE -> roll = 0.12 * side;
            case COIL -> pitch = 0.22;
            case CROUCH -> ride -= 1.0 * Math.min(1, age / 9.0);
            case LANDED -> { ride -= 0.7; pitch = 0.1; }
            case BUCK -> ride -= 0.7;
            default -> { }
        }
        Vec3 feet = new Vec3(at.x, at.y - (stance.ground == 0 ? RIDE : Mth.clamp(at.y - stance.ground, RIDE - 1.3, RIDE + 0.4)), at.z);
        poseFeet();
        Vec3 going = new Vec3(speed.x, 0, speed.z).scale(0.05);
        stance.wish = want.scale(0.05);
        stance.tick(level, feet, r.facing(), going, ride, 0, this::landedFoot);
        boolean fallen = act() == DOWN || !isAlive();
        for (int i = 0; i < r.legs.size(); i++) {
            Rig.Leg l = r.legs.get(i);
            Stance.Foot f = stance.feet[i];
            l.goalWas.set(l.goal);
            l.goal.set(f.tip.x, f.tip.y + 0.17, f.tip.z);
            l.planted = f.planted() && f.sure && !r.aloft() && at.y - f.tip.y < thigh + shin;
            l.load = f.load;
        }
        r.go.set(want.x, 0, want.z);
        r.height = stance.ground + ride;
        r.pitch = stance.slopePitch + pitch;
        r.roll = stance.slopeRoll + roll;
        r.grip = act() == CHARGE ? 1.8 : act() == SPENT && !wall ? 0.35 : 1;
        r.limp = fallen;
        r.help = switch (act()) { case REAR, KICK, BUCK -> 0.5; default -> 0; };
        setPos(at.x, Math.max(at.y - RIDE, fallen ? stance.ground - 0.4 : -1e9), at.z);
        setDeltaMovement(speed.scale(0.05));
        setOnGround(r.standing() > 0);
        if (!fallen) {
            setYRot(r.facing());
            yBodyRot = yHeadRot = getYRot();
        }
        int lame = 0;
        for (int i = 0; i < r.legs.size(); i++) if (r.legs.get(i).lame > 0) lame |= 1 << i;
        entityData.set(LAME, lame);
        tell(r);
    }

    private void tell(Rig r) {
        Vec3 at = r.at();
        var q = r.hull.getPose().orientation();
        Vec3[] joints = new Vec3[r.legs.size() * 2];
        for (int i = 0; i < r.legs.size(); i++) {
            Vec3[] leg = r.legs.get(i).shown(r);
            joints[i * 2] = leg[0].subtract(at);
            joints[i * 2 + 1] = leg[1].subtract(at);
        }
        Body b = new Body(getId(), at, new org.joml.Quaternionf((float) q.x(), (float) q.y(), (float) q.z(), (float) q.w()), joints);
        for (var p : PlayerLookup.tracking(this)) ServerPlayNetworking.send(p, b);
    }

    /** Feet that are doing something other than standing. */
    private void poseFeet() {
        for (Stance.Foot f : stance.feet) f.hoist = null;
        float yaw = getYRot();
        int last = stance.feet.length;
        Vec3 at = position();
        switch (act()) {
            case REAR -> {
                if (age < REAR_TICKS + tail) for (int i = 0; i < 2; i++) {
                    Stance.Foot f = stance.feet[i];
                    f.hoist = at.add(Stance.turned(f.x * 0.8, 1.9 + 0.15 * Math.sin(age * 1.3 + i), f.z + 0.7, yaw));
                }
            }
            case PAW -> {                                            // rakes the ground with one forefoot
                Stance.Foot f = stance.feet[side > 0 ? 0 : 1];
                if (age < PAW_TICKS - 5) f.hoist = at.add(Stance.turned(f.x, 0.35 + 0.3 * Math.sin(age * 0.9), f.z + 0.6 * Math.cos(age * 0.9), yaw));
            }
            case RAISE, SWIPE -> {
                Stance.Foot f = stance.feet[side > 0 ? 0 : 1];
                double t = act() == RAISE ? 0 : Math.min(1, (age + 1) / 5.0), a = Mth.lerp(t, 1.5, -0.9) * side;
                f.hoist = at.add(Stance.turned(Math.sin(a) * 3.1, act() == RAISE ? 1.6 : 0.75, 0.9 + Math.cos(a) * 2.4, yaw));
            }
            case COIL, KICK -> {
                Stance.Foot f = stance.feet[last - (side > 0 ? 2 : 1)];
                f.hoist = act() == COIL ? at.add(Stance.turned(f.x * 0.8, 1.5, f.z + 1.1, yaw)) : at.add(Stance.turned(f.x * 0.9, 1.1, f.z - 2.4, yaw));
            }
            default -> { }
        }
    }

    private void landedFoot(Vec3 at) {
        if (!(level() instanceof ServerLevel level)) return;
        BlockState ground = level.getBlockState(BlockPos.containing(at.x, at.y - 0.1, at.z));
        if (ground.isAir()) return;
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, ground), at.x, at.y + 0.1, at.z, 7, 0.3, 0.05, 0.3, 0.08);
        level.playSound(null, at.x, at.y, at.z, ElysiumRobots.STEP, SoundSource.HOSTILE, 0.8f, 0.85f + random.nextFloat() * 0.3f);
        level.playSound(null, at.x, at.y, at.z, ground.getSoundType().getStepSound(), SoundSource.HOSTILE, 0.7f, 0.6f);
    }

    @Override public void travel(Vec3 input) { }
    @Override public boolean isInWall() { return false; }

    @Override
    public void onRemoval(RemovalReason why) {
        if (rig != null) rig.remove();
        rig = null;
        super.onRemoval(why);
    }

    // ------------------------------------------------------------------ fighting

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        if (mind == null) {
            mind = new Mind(random);
            ways = new Ways(5, random);
        }
        long now = level.getGameTime();
        LivingEntity target = getTarget();
        if (target != null && !target.isAlive()) target = null;
        if (target != null) mind.watch(this, target, hasLineOfSight(target));
        else mind.forget();
        if (tickCount % 10 == 0) mates = target == null ? List.of() : Squad.beside(this, target);
        if (shield <= 0 ? now >= shieldBack : now - struck > 100) shield = Math.min(SHIELD_HOLDS, Math.max(shield, 4) + 0.25f);
        entityData.set(SHIELD, Math.max(0, shield / SHIELD_HOLDS));
        if (tickCount % 40 == 0 && backstabs > 0) backstabs--;
        want = Vec3.ZERO;
        if (rig != null && rig.tilt() > 1.0 && act() != DOWN) knocked();
        act(level, target, now);
        stand(level);
    }

    private void act(ServerLevel level, LivingEntity target, long now) {
        switch (act()) {
            case SPIN -> {
                track(target, 3.2f, SLOW * 2);
                press(level, target);
                Vec3 m = muzzle();
                if (age % 2 == 0) level.sendParticles(ParticleTypes.SMALL_FLAME, m.x, m.y, m.z, 1, 0.06, 0.06, 0.06, 0.01);
                if (target == null) rest(10);
                else if (age >= SPIN_TICKS) { hits = 0; act(BURST); }
            }
            case BURST -> burst(level, target);
            case LOAD -> {
                if (target != null) face(mind.lastSeen, SLOW * 2);
                if (age >= LOAD_TICKS) { hits = 0; act(LOB); }
            }
            case LOB -> lob(level);
            case REAR -> {
                if (target != null && age < 8) face(target.position(), TURN);
                // somebody who always jumps: it hangs there a moment longer, and stamps as they come down
                if (late && age == REAR_TICKS - 3) playSound(ElysiumRobots.SWING, 1.6f, 0.6f);
                if (age >= REAR_TICKS + tail) stomp(level);
            }
            case PAW -> {
                if (target != null && age < PAW_TICKS - 6) face(target.position(), TURN * 1.6f);
                if (age % 3 == 0) dust(level, position().add(facing().scale(1.8)), 6, 0.5);
                if (age >= PAW_TICKS) {
                    hits = 0;
                    charge = facing();
                    playSound(ElysiumRobots.RAM, 2.5f, getVoicePitch());
                    act(CHARGE);
                }
            }
            case CHARGE -> charge(level, target);
            case SPENT -> {
                want = wall ? Vec3.ZERO : charge.scale(Math.max(0, 5 - age * 0.35));
                if (!wall && age < 18) dust(level, position(), 4, 1.2);
                if (age % 6 == 0) {
                    Vec3 v = back();
                    level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, v.x, v.y, v.z, 1, 0.25, 0.15, 0.25, 0.02);
                    level.sendParticles(ParticleTypes.LAVA, v.x, v.y, v.z, 2, 0.35, 0.2, 0.35, 0);
                }
                if (age == 1) {
                    playSound(ElysiumRobots.VENT, 2.5f, 0.7f);
                    opened = getHealth();
                }
                // enough of that: a hind leg comes up, and whoever stays behind it is kicked
                if (age > 12 && opened - getHealth() > OPENING) {
                    side = random.nextBoolean() ? 1 : -1;
                    playSound(ElysiumRobots.SWING, 1.6f, 0.75f);
                    act(COIL);
                    return;
                }
                if (age >= SPENT_TICKS + (wall ? 28 : 0)) {
                    playSound(ElysiumRobots.KINDLE, 1.8f, 1);
                    rest(8);
                }
            }
            case RAISE -> {
                if (target != null) face(target.position(), TURN * 0.7f);
                if (age >= RAISE_TICKS) { hits = 0; act(SWIPE); }
            }
            case SWIPE -> {
                if (age == 3) swipe(level);
                if (age >= SWIPE_TICKS) { learn(RAISE); rest(10); }
            }
            case COIL -> { if (age >= COIL_TICKS) { hits = 0; act(KICK); } }
            case KICK -> {
                if (age == 2) kick(level);
                if (age >= KICK_TICKS) { learn(COIL); rest(8); }
            }
            case CROUCH -> {
                if (target != null) face(target.position(), TURN);
                if (age >= CROUCH_TICKS) leap(level);
            }
            case LEAP -> fly(level);
            case LANDED -> { if (age >= LANDED_TICKS) rest(6); }
            case BUCK -> { if (age >= BUCK_TICKS) buck(level); }
            case DOWN -> { if (age >= 36) rest(14); }
            default -> fight(level, target, now);
        }
    }

    private void rest(int ticks) {
        act(FIGHT);
        // quicker on the draw as it is worn down
        rested = level().getGameTime() + ticks + random.nextInt(12) - (int) (6 * (1 - getHealth() / getMaxHealth()));
    }

    private void learn(int move) {
        mind.tried(move, hits > 0);
        ways.dealt(hits);
        hits = 0;
    }

    /** Turn towards a spot, so many degrees this tick. */
    private void face(Vec3 at, float rate) { if (rig != null) head((float) Math.toDegrees(Math.atan2(-(at.x - getX()), at.z - getZ())), rate); }

    private void head(float yaw, float rate) {
        if (rig == null) return;
        float now = (float) -Math.toDegrees(rig.yaw);
        rig.yaw = -Math.toRadians(now + Mth.clamp(Mth.wrapDegrees(yaw - now), -rate, rate));
    }

    /** Somewhere on its back for a mite to hold on, or null while it is in no state to be climbed. */
    Vec3 perch(int berth) {
        return rig == null || !isAlive() || bared() || act() == CHARGE || act() == LEAP || act() == BUCK ? null : rig.on(berth % 2 == 0 ? 0.75 : -0.75, 0.95, 0.4 - (berth / 2) * 0.9);
    }

    /** A lame leg mended a little sooner. */
    void splint(int ticks) { if (rig != null) for (Rig.Leg l : rig.legs) if (l.lame > 0) l.lame = Math.max(0, l.lame - ticks); }

    /** Eyes and gun on them, as far round as the gun goes, and the hull after it. */
    private float track(LivingEntity target, float gun, float hull) {
        if (target == null) return 180;
        face(target.position(), hull);
        float off = swing(cradle(), target.getBoundingBox().getCenter(), gun, UP, DOWN_);
        aimYaw = getYRot() + Mth.clamp(Mth.wrapDegrees(aimYaw - getYRot()), -ARC, ARC);
        return off;
    }

    private Vec3 cradle() { return rig == null ? position().add(0, 1.45, 0) : rig.on(0, -0.95, 1.15); }
    private Vec3 muzzle() { return cradle().add(Vec3.directionFromRotation(aimPitch, aimYaw).scale(1.6)); }
    private Vec3 back() { return rig == null ? heart() : rig.on(0, 0.3, -1.95); }

    // ---- between attacks

    private void fight(ServerLevel level, LivingEntity target, long now) {
        ridden = level.getEntitiesOfClass(LivingEntity.class, top(), e -> e != this && fair(e)).isEmpty() ? Math.max(0, ridden - 2) : ridden + 1;
        if (ridden > 60) {
            ridden = 0;
            playSound(ElysiumRobots.WARN, 2, 1.25f);
            act(BUCK);
            return;
        }
        if (target == null) {
            swing(cradle(), cradle().add(facing()), 2, UP, DOWN_);
            follow(STROLL, 2);
            return;
        }
        if (mind.hidden < 40) track(target, 4, TURN); else face(mind.lastSeen, TURN);
        if (!smoked && getHealth() < getMaxHealth() * 0.42) smoke(level, target);
        double weak = 1 - getHealth() / getMaxHealth(), sheltered = shield > SHIELD_HOLDS * 0.3 ? 1 : 0;
        if (tickCount % 5 == 0) ways.think(now, new double[] {
                0.35 + 0.6 * mind.shoots + 0.3 * mind.guards + 0.25 * sheltered - 0.3 * weak,
                0.55 + 0.2 * mind.rushes,
                0.35 + 0.5 * mind.rushes * (1 - mind.shoots) + 0.3 * weak,
                mind.seen && (mind.shoots > 0.2 || mind.perches > 0.3 || sheltered == 0) && hideout(level, target) ? 0.75 + (sheltered == 0 ? 0.5 : 0) : 0,
                mind.hidden > 30 ? 2.5 : 0});
        keep(level, target, now);
        if (now < rested || !Squad.turn(mates)) return;
        Mind.Move m = mind.choose(MOVES, now, this::ready);
        if (m == null) {
            rested = now + 4;
            return;
        }
        begin(level, m.act());
    }

    private boolean ready(Mind.Move m) {
        return switch (m.act()) {
            case SPIN -> clear(muzzle(), mind.target.getBoundingBox().getCenter());
            case PAW -> open((ServerLevel) level(), mind.target.position(), 12);
            // whoever gets behind it has earned a few blows before it learns to kick
            case COIL -> backstabs >= 3;
            case CROUCH -> rig != null && rig.standing() == rig.legs.size() && landing((ServerLevel) level()) != null && headroom((ServerLevel) level());
            default -> true;
        };
    }

    private void begin(ServerLevel level, int move) {
        side = random.nextBoolean() ? 1 : -1;
        switch (move) {
            case SPIN -> playSound(ElysiumRobots.SPIN, 2.5f, getVoicePitch());
            case LOAD -> playSound(ElysiumRobots.LOAD, 2.5f, getVoicePitch());
            case REAR -> {
                late = mind.hops > 0.25 && mind.luck(REAR) < 0.5 && random.nextInt(3) > 0;
                tail = late ? 9 : 0;
                playSound(ElysiumRobots.REAR, 1.8f, getVoicePitch());
            }
            case PAW -> playSound(ElysiumRobots.RAKE, 3, getVoicePitch());
            case RAISE -> {
                side = mind.off < 0 ? 1 : -1;
                playSound(ElysiumRobots.SWING, 1.4f, 1);
            }
            case COIL -> {
                side = mind.off < 0 ? 1 : -1;
                playSound(ElysiumRobots.SWING, 1.4f, 0.75f);
            }
            case CROUCH -> {
                spot = landing(level);
                Mark.put(level, spot, LAND_REACH, CROUCH_TICKS + flight());
                playSound(ElysiumRobots.COIL, 2.5f, getVoicePitch());
            }
            default -> { }
        }
        act(move);
    }

    /** Where it would like to be, by the way it is fighting just now. */
    private void keep(ServerLevel level, LivingEntity target, long now) {
        Vec3 to = target.position().subtract(position()).multiply(1, 0, 1), way = to.normalize(), round = new Vec3(-way.z, 0, way.x);
        double far = mind.far;
        // round the way that meets them head on; with company, round to where the others aren't
        int turn = Squad.spread(this, target, mates);
        if (turn == 0) turn = Math.abs(mind.circling) > 0.06 ? (mind.circling > 0 ? 1 : -1) : side;
        if (random.nextInt(110) == 0) side = -side;
        boolean behind = Math.abs(mind.off) > 75 && far < 6;
        switch (ways.now()) {
            case CLOSE -> {
                if (behind) steer(level, way.scale(-1), PRESS);         // got round it: it makes room rather than chase its tail
                else if (far > 3.4) approach(level, target, now, far > 8 ? PRESS : STALK);
            }
            case CIRCLE -> steer(level, round.scale(turn).add(way.scale(Mth.clamp((far - 8) * 0.35, -1, 1))).normalize(), behind ? PRESS : STALK);
            case STAND_OFF -> {
                if (far < 12) steer(level, way.scale(-1).add(round.scale(turn * 0.6)).normalize(), far < 7 ? PRESS : STALK);
                else if (far > 18) approach(level, target, now, STALK);
                else steer(level, round.scale(turn), STROLL);
            }
            case COVER -> {
                if (cover == null) return;
                if (cover.distanceTo(position()) > 1.5) route(cover, now, PRESS);
            }
            default -> {
                // round to where it can see behind whatever they are behind
                if (angle == null || angle.distanceTo(position()) < 1.5 || !clear(angle.add(0, 2.4, 0), target.getEyePosition())) angle = angle(level, target);
                route(angle == null ? target.position() : angle, now, PRESS);
            }
        }
    }

    /** Of a few places round them that they can be seen from, the nearest. */
    private Vec3 angle(ServerLevel level, LivingEntity target) {
        Vec3 best = null;
        for (int i = 0; i < 6; i++) {
            double a = random.nextDouble() * Math.PI * 2, r = 5 + random.nextDouble() * 6;
            BlockPos p = Garrison.floor(level, BlockPos.containing(target.getX() + Math.cos(a) * r, target.getY(), target.getZ() + Math.sin(a) * r), 5);
            if (p == null) continue;
            Vec3 at = Vec3.atBottomCenterOf(p);
            if ((best == null || at.distanceTo(position()) < best.distanceTo(position())) && clear(at.add(0, 2.4, 0), target.getEyePosition())) best = at;
        }
        return best;
    }

    private void approach(ServerLevel level, LivingEntity target, long now, double speed) {
        if (mind.seen && open(level, target.position(), 6)) want = target.position().subtract(position()).multiply(1, 0, 1).normalize().scale(speed);
        else route(target.position(), now, speed);
    }

    /** That way if the ground allows, else as near to it as it does. */
    private void steer(ServerLevel level, Vec3 way, double speed) {
        for (int turn : new int[] {0, 40, -40, 80, -80, 125, -125}) {
            Vec3 w = way.yRot((float) Math.toRadians(turn));
            if (!open(level, position().add(w.scale(3.5)), 3.5)) continue;
            want = w.scale(speed);
            return;
        }
    }

    private void route(Vec3 to, long now, double speed) {
        if (now > routed || getNavigation().isDone()) {
            routed = now + 35;
            getNavigation().moveTo(to.x, to.y, to.z, 1);
        }
        follow(speed, TURN);
    }

    /** Along the path the game's own pathfinding laid. */
    private void follow(double speed, float turn) {
        if (getNavigation().isDone() || !(moveControl instanceof Tread t) || !t.asked) return;
        Vec3 to = new Vec3(t.getWantedX() - getX(), 0, t.getWantedZ() - getZ());
        if (to.length() < 0.15) return;
        want = to.normalize().scale(speed);
        if (mind.target == null || mind.hidden > 40) face(position().add(to), turn);
    }

    /** Somewhere near that they can't see, kept for as long as it holds. */
    private boolean hideout(ServerLevel level, LivingEntity target) {
        if (cover != null && !seen(target, cover) && cover.distanceTo(position()) < 20) return true;
        cover = null;
        for (int i = 0; i < 5; i++) {
            double a = random.nextDouble() * Math.PI * 2, r = 5 + random.nextDouble() * 11;
            BlockPos p = Garrison.floor(level, BlockPos.containing(getX() + Math.cos(a) * r, getY(), getZ() + Math.sin(a) * r), 5);
            if (p == null || seen(target, Vec3.atBottomCenterOf(p))) continue;
            cover = Vec3.atBottomCenterOf(p);
            return true;
        }
        return false;
    }

    private boolean seen(LivingEntity by, Vec3 at) { return clear(by.getEyePosition(), at.add(0, 2.6, 0)); }

    /** Badly hurt, once: a wall of smoke, and away to the nearest friend or cover to come again. */
    private void smoke(ServerLevel level, LivingEntity target) {
        smoked = true;
        Vec3 way = target.position().subtract(position()).multiply(1, 0, 1).normalize();
        for (int i = 0; i < 34; i++) {
            Vec3 p = position().add(way.yRot((random.nextFloat() - 0.5f) * 2.6f).scale(2 + random.nextDouble() * 2.5));
            level.sendParticles(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, p.x, p.y + random.nextDouble() * 3, p.z, 1, 0.3, 0.3, 0.3, 0.01);
        }
        playSound(ElysiumRobots.VENT, 3, 0.6f);
        ways.rethink();
        shield = Math.max(shield, SHIELD_HOLDS * 0.5f);
        rested = level.getGameTime() + 50;
    }

    /** Whether the next few blocks that way can simply be walked: nothing higher than it steps, no drop it would mind. */
    private boolean open(ServerLevel level, Vec3 to, double most) {
        Vec3 way = to.subtract(position()).multiply(1, 0, 1);
        double reach = Math.min(most, way.length()), floor = getY();
        way = way.normalize();
        AABB box = getBoundingBox().deflate(0.1, 0, 0.1);
        for (double d = 1; d <= reach; d++) {
            AABB there = box.move(way.x * d, floor - getY(), way.z * d);
            double up = 0;
            while (up <= 1.5 && !level.noCollision(this, there.move(0, up + 0.01, 0))) up += 0.5;
            if (up > 1.5) return false;
            if (up == 0) {
                double down = 0;
                while (down < 3 && level.noCollision(this, there.move(0, -down - 0.5, 0))) down += 0.5;
                if (down >= 3 || level.containsAnyLiquid(there.move(0, -down - 0.5, 0))) return false;
                up = -down;
            }
            floor += up;
        }
        return true;
    }

    // ---- attacks

    /** A long burst that walks after them: outrun it, get behind something, or be inside its arc. */
    private void burst(ServerLevel level, LivingEntity target) {
        track(target, GUN, SLOW);
        press(level, target);
        if (age % 2 == 0) {
            Vec3 way = Vec3.directionFromRotation(aimPitch, aimYaw), m = muzzle();
            Round r = new Round(ElysiumRobots.ROUND, level);
            r.setOwner(this);
            r.setPos(m);
            r.shoot(way.x, way.y, way.z, 2.6f, 2.2f);
            level.addFreshEntity(r);
            level.sendParticles(ParticleTypes.SMALL_FLAME, m.x, m.y, m.z, 2, 0.05, 0.05, 0.05, 0.02);
            playSound(ElysiumRobots.GUN, 2.2f, 0.92f + random.nextFloat() * 0.12f);
            if (rig != null) rig.shove(m, way.scale(-0.05));
        }
        boolean lost = target == null || Math.abs(mind.off) > ARC + 25 || mind.hidden > 12;
        if (age >= BURST_TICKS || lost && age > 14) {
            learn(SPIN);
            rest(14);
        }
    }

    /** Firing on the move: in on somebody far, back from somebody near. */
    private void press(ServerLevel level, LivingEntity target) {
        if (target == null || !mind.seen) return;
        Vec3 way = target.position().subtract(position()).multiply(1, 0, 1).normalize();
        if (mind.far < 9) steer(level, way.scale(-1), STROLL);
        else if (mind.far > 12) steer(level, way.add(new Vec3(-way.z, 0, way.x).scale(side * 0.4)).normalize(), STROLL * 1.3);
    }

    private void lob(ServerLevel level) {
        LivingEntity t = mind.target;
        if (age % 6 == 1 && age < 25) {
            int n = age / 6;
            Vec3 at = mind.lastSeen;
            // one where they are, then ahead of them, then where they would back off to
            if (t != null && mind.seen) at = at.add(t.getKnownMovement().multiply(1, 0, 1).scale(n == 0 ? 6 : 22));
            if (n > 0) at = at.add((random.nextDouble() - 0.5) * 7, 0, (random.nextDouble() - 0.5) * 7);
            at = ground(level, at);
            int ticks = 26 + random.nextInt(8);
            Vec3 from = rig == null ? heart() : rig.on(0, 1.2, -0.7);
            Shell s = new Shell(ElysiumRobots.SHELL, level);
            s.setOwner(this);
            s.setPos(from);
            s.setDeltaMovement(Shell.lob(from, at, ticks));
            level.addFreshEntity(s);
            Mark.put(level, at, 3.2, ticks);
            level.sendParticles(ParticleTypes.LARGE_SMOKE, from.x, from.y, from.z, 6, 0.15, 0.1, 0.15, 0.04);
            playSound(ElysiumRobots.CANNON, 2.2f, 1.25f + random.nextFloat() * 0.15f);
            if (rig != null) rig.shove(from, new Vec3(0, -0.8, 0));
        }
        if (age >= LOB_TICKS) {
            learn(LOAD);
            rest(4);
        }
    }

    private static Vec3 ground(ServerLevel level, Vec3 at) {
        BlockPos p = Garrison.floor(level, BlockPos.containing(at), 6);
        return p == null ? at : new Vec3(at.x, p.getY(), at.z);
    }

    /** The shock runs along the ground: whoever is in the air as it passes is not hit. */
    private void stomp(ServerLevel level) {
        hits = 0;
        shock(level, STOMP_REACH, STOMP_HIT);
        learn(REAR);
        rest(16);
    }

    private void shock(ServerLevel level, double reach, float harm) {
        playSound(ElysiumRobots.SLAM, 2.5f, 0.9f + random.nextFloat() * 0.15f);
        dust(level, position(), 50, reach * 0.8);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(reach, 1, reach), Machine::fair)) {
            Vec3 out = e.position().subtract(position()).multiply(1, 0, 1);
            if (!e.onGround() || out.length() > reach || e.getY() > getY() + 2) continue;
            strike(level, e, "stomp", (float) (harm * (1 - out.length() / reach * 0.5)));
            fling(e, out.normalize().scale(0.5).add(0, 0.5, 0));
        }
    }

    private void dust(ServerLevel level, Vec3 at, int many, double wide) {
        BlockState floor = level.getBlockState(BlockPos.containing(at.x, at.y - 0.5, at.z));
        if (floor.isAir()) return;
        for (int i = 0; i < many; i++) {
            double a = random.nextDouble() * Math.PI * 2, r = wide * Math.sqrt(random.nextDouble());
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, floor), at.x + Math.cos(a) * r, at.y + 0.15, at.z + Math.sin(a) * r, 1, 0.1, 0.1, 0.1, 0.15);
        }
    }

    /**
     * Straight through them and on. It bends its line only a little: more on the side they have been stepping to,
     * once it has seen them do it.
     */
    private void charge(ServerLevel level, LivingEntity target) {
        if (target != null && age < 12 && mind.far > 3) {
            Vec3 way = target.position().subtract(position()).multiply(1, 0, 1).normalize(), aside = new Vec3(-way.z, 0, way.x);
            face(target.position().add(aside.scale(dodged)), 1.1f);
        }
        charge = facing();
        want = charge.scale(RUSH);
        double speed = rig == null ? RUSH : rig.speed().horizontalDistance();
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(0.35, 0, 0.35).move(charge.scale(0.6)), Machine::fair)) {
            if (e.getY() > getBoundingBox().maxY - 0.5) continue;
            if (strike(level, e, "ram", CHARGE_HIT)) fling(e, charge.scale(1.1).add(0, 0.45, 0));
        }
        if (age % 2 == 0) dust(level, position(), 5, 1.4);
        boolean past = target != null && target.position().subtract(position()).dot(charge) < -4.5;
        boolean hit = age > 7 && speed < 4.5, edge = !open(level, position().add(charge.scale(3)), 3) && !hit && falls(level, charge);
        if (hit) {
            playSound(ElysiumRobots.SLAM, 3, 0.7f);
            sparks(level, position().add(charge.scale(1.8)).add(0, 2, 0), 30, 0.6);
        }
        if (!hit && !past && !edge && age < CHARGE_TICKS) return;
        if (hits <= 0 && target != null) {
            Vec3 to = target.position().subtract(position());
            double lean = -charge.z * to.x + charge.x * to.z;
            dodged = Mth.clamp(dodged * 0.5 + Math.signum(lean) * 1.1, -1.8, 1.8);
        }
        learn(PAW);
        wall = hit;
        act(SPENT);
    }

    private boolean falls(ServerLevel level, Vec3 way) {
        AABB there = getBoundingBox().deflate(0.3, 0, 0.3).move(way.scale(3));
        return level.noCollision(this, there.move(0, -1.5, 0)) && level.noCollision(this, there.move(0, -3, 0));
    }

    /** A forefoot swept across in front of it. It knocks a raised shield aside. */
    private void swipe(ServerLevel level) {
        playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 1.5f, 0.55f);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(3), Machine::fair)) {
            Vec3 to = e.position().subtract(position()).multiply(1, 0, 1);
            if (to.length() > 4.8 || to.normalize().dot(facing()) < 0.35 || e.getY() > getY() + 2.4) continue;
            strike(level, e, "stomp", SWIPE_HIT);
            fling(e, Stance.turned(-side * 0.55, 0.3, 0.45, getYRot()));
        }
    }

    private void kick(ServerLevel level) {
        playSound(ElysiumRobots.SLAM, 1.5f, 1.3f);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(3), Machine::fair)) {
            Vec3 to = e.position().subtract(position()).multiply(1, 0, 1);
            if (to.length() > 4.8 || to.normalize().dot(facing()) > -0.45 || e.getY() > getY() + 2.4) continue;
            strike(level, e, "ram", KICK_HIT);
            fling(e, to.normalize().scale(1).add(0, 0.35, 0));
        }
        backstabs = 0;
    }

    @Override public float getSecondsToDisableBlocking() { return act() == SWIPE || act() == CHARGE ? 4 : super.getSecondsToDisableBlocking(); }

    private int flight() { return (int) Mth.clamp(mind.far * 1.5, 14, 24); }

    /** Where a jump would come down: on them, or where they are off to. */
    private Vec3 landing(ServerLevel level) {
        LivingEntity t = mind.target;
        if (t == null) return null;
        Vec3 at = t.position().add(t.getKnownMovement().multiply(1, 0, 1).scale(12));
        BlockPos p = Garrison.floor(level, BlockPos.containing(at), 4);
        if (p == null || !level.noCollision(this, getBoundingBox().move(new Vec3(at.x, p.getY() + 1.6, at.z).subtract(position())))) return null;
        return new Vec3(at.x, p.getY(), at.z);
    }

    private boolean headroom(ServerLevel level) { return level.noCollision(this, getBoundingBox().move(0, 1.6, 0).expandTowards(0, 3.5, 0)); }

    private void leap(ServerLevel level) {
        double g = rig.gravity(), t = flight() / 20.0;
        Vec3 d = spot.subtract(position());
        rig.leap(new Vec3(d.x / t, (d.y + 0.5 * g * t * t) / t, d.z / t), t * 0.75);
        want = new Vec3(d.x / t, 0, d.z / t);
        dust(level, position(), 30, 2);
        playSound(ElysiumRobots.RAM, 2, 1.35f);
        hits = 0;
        act(LEAP);
    }

    private void fly(ServerLevel level) {
        want = rig.aloft() ? rig.speed().multiply(1, 0, 1) : Vec3.ZERO;
        if (rig.aloft() || rig.at().y > stance.ground + RIDE + 0.5 && age < 60) return;
        shock(level, LAND_REACH, LAND_HIT);
        learn(CROUCH);
        act(LANDED);
    }

    private AABB top() {
        AABB b = getBoundingBox();
        return new AABB(b.minX, b.maxY - 0.1, b.minZ, b.maxX, b.maxY + 0.6, b.maxZ);
    }

    private void buck(ServerLevel level) {
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, top(), Machine::fair)) {
            fling(e, e.position().subtract(position()).multiply(1, 0, 1).normalize().scale(0.7).add(0, 0.95, 0));
        }
        if (rig != null) rig.shove(rig.at(), new Vec3(0, 3, 0));
        playSound(ElysiumRobots.RAM, 2, 1.3f);
        rest(16);
    }

    private void knocked() {
        playSound(ElysiumRobots.SLAM, 2.5f, 0.75f);
        wall = false;
        act(DOWN);
    }

    // ---- being hit

    @Override
    protected float through(ServerLevel level, DamageSource source, float amount) {
        Vec3 way = blow(source);
        if (way == null) return amount;
        float yaw = getYRot(), from = Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-way.x, way.z)) - yaw), off = Math.abs(from);
        if (rig != null) rig.shove(heart().add(way), way.multiply(1, 0.3, 1).scale(-Math.min(6, amount * 0.07)));
        if (shield() > 0 && off < FRONT) {
            struck = level.getGameTime();
            shield -= source.isDirect() ? amount : amount * 0.45f;
            entityData.set(STRUCK, (int) from << 8 | (entityData.get(STRUCK) + 1 & 0xFF));
            playSound(ElysiumRobots.HUM, 1.5f, 0.9f + random.nextFloat() * 0.2f);
            if (shield <= 0) {
                shield = 0;
                shieldBack = level.getGameTime() + 220;
                playSound(ElysiumRobots.SHATTER, 3, 1);
                sparks(level, position().add(facing().scale(2.2)).add(0, 2, 0), 40, 1);
                wall = false;
                charge = facing().scale(-0.4);
                act(SPENT);
            }
            return 0;
        }
        if (low(source)) wear(level, way, amount);
        if (off > BACK) {
            Vec3 v = back();
            level.sendParticles(ParticleTypes.FLAME, v.x, v.y, v.z, 14, 0.3, 0.2, 0.3, 0.08);
            playSound(ElysiumRobots.VENT, 1.5f, 0.9f + random.nextFloat() * 0.2f);
            backstabs++;
            amount *= BARED;
        } else clang(level, 1.3f);
        if (ways != null) ways.taken(amount);
        return amount;
    }

    /** Whether a blow went in under the hull, among the legs. */
    private boolean low(DamageSource source) {
        double under = getY() + RIDE - 1;
        Entity direct = source.getDirectEntity();
        if (direct == null) return false;
        if (direct instanceof LivingEntity l) return l.getEyeY() + l.getLookAngle().y * Math.max(0.5, l.distanceTo(this) - 1) < under;
        return direct.getY() < under;
    }

    /** Enough blows to one leg and it gives way for a while. */
    private void wear(ServerLevel level, Vec3 way, float amount) {
        if (rig == null) return;
        int best = 0;
        double most = -9;
        for (int i = 0; i < rig.legs.size(); i++) {
            double dot = Stance.turned(stance.feet[i].x, 0, stance.feet[i].z, getYRot()).normalize().dot(way);
            if (dot > most) { most = dot; best = i; }
        }
        legs[best] += amount;
        if (legs[best] < 18 || rig.legs.get(best).lame > 0) return;
        legs[best] = 0;
        rig.legs.get(best).lame = 110;
        Vec3 k = rig.legs.get(best).knee();
        sparks(level, k, 30, 0.2);
        level.sendParticles(ParticleTypes.LARGE_SMOKE, k.x, k.y, k.z, 8, 0.1, 0.1, 0.1, 0.03);
        playSound(ElysiumRobots.HURT, 2.5f, 0.6f);
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        // what the shield stops is no blow at all: no flash, and no moment's immunity to hide the next one behind
        if (source.getEntity() instanceof Machine || !isAlive()) return false;
        Vec3 way = source.is(net.minecraft.tags.DamageTypeTags.BYPASSES_INVULNERABILITY) ? null : blow(source);
        if (way != null && shield() > 0 && Math.abs(Mth.wrapDegrees(Math.toDegrees(Math.atan2(-way.x, way.z)) - getYRot())) < FRONT) {
            if (source.getEntity() instanceof LivingEntity l && canAttack(l)) setLastHurtByMob(l);
            through(level, source, amount);
            return false;
        }
        return super.hurtServer(level, source, amount);
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        getNavigation().stop();
    }

    @Override
    protected void tickDeath() {
        want = Vec3.ZERO;
        if (level() instanceof ServerLevel level && rig != null) stand(level);
        super.tickDeath();
    }

    /** Solid to stand on, and only that: nobody is stopped by the air between its legs. */
    @Override
    public boolean canBeCollidedWith(Entity other) {
        return isAlive() && other instanceof LivingEntity && !Machine.is(other, MACHINES) && other.getY() >= getBoundingBox().maxY - 0.35;
    }

    // ------------------------------------------------------------------ client

    /** The body as it is to be drawn, between the last two it was told of; null until the first. */
    public Body body(float partial) { return body == null ? null : body.since(bodyWas, partial); }
    public Cable[] cables() { return cables; }
    public boolean lame(int leg) { return (entityData.get(LAME) >> leg & 1) != 0; }
    void told(Body b) { told = b; }
    public static void told(Entity e, Body b) { if (e instanceof Walker w) w.told(b); }

    /** Everything that differs between two of them, from the seed. */
    private void assemble() {
        RandomSource r = RandomSource.create(look());
        boolean six = r.nextInt(4) == 0;
        double wide = 2.1 + r.nextDouble() * 0.45, lengthways = 1.65 + r.nextDouble() * 0.35;
        thigh = 1.85f + r.nextFloat() * 0.3f;
        shin = 2.2f + r.nextFloat() * 0.35f;
        java.util.function.DoubleSupplier odd = () -> (r.nextDouble() - 0.5) * 0.25;
        Stance.Foot[] feet = new Stance.Foot[six ? 6 : 4];
        for (int i = 0; i < feet.length; i++) {
            int side = i % 2 == 0 ? 1 : -1, row = i / 2;
            double z = six ? (1 - row) * lengthways * 1.15 : (row == 0 ? 1 : -1) * lengthways;
            feet[i] = new Stance.Foot((wide + (six && row == 1 ? 0.35 : 0) + odd.getAsDouble()) * side, z + odd.getAsDouble(), (row + (side > 0 ? 0 : 1)) % 2);
        }
        stance = new Stance(feet, 0.95 + r.nextDouble() * 0.3, 0.7 + r.nextDouble() * 0.25, 2.4, 8);
        stance.heavy = true;
        cables = new Cable[2 + r.nextInt(5)];
        for (int i = 0; i < cables.length; i++) {
            cables[i] = new Cable((r.nextDouble() - 0.5) * 1.6, -0.85, (r.nextDouble() - 0.6) * 2, 0.6 + r.nextDouble() * 0.9, 4 + r.nextInt(2));
        }
    }

    @Override
    protected void animate() {
        if (cables == null) {
            if (tickCount < 2) return;                              // the seed comes over after the entity does
            assemble();
        }
        int n = entityData.get(STRUCK) & 0xFF;
        if (n != blows) {
            blows = n;
            flash = 9;
        } else if (flash > 0) flash--;
        if (told == null) return;
        bodyWas = body == null ? told : body;
        body = told;
        for (Cable c : cables) c.tick(body.on(c.x, c.y, c.z), getY() + 0.05);
        carry(body.at().subtract(bodyWas.at()));
    }

    @Override protected void fall() { animate(); }

    /** Whoever stands on it goes along with it. Each client moves its own player, as the game has it. */
    private void carry(Vec3 going) {
        for (Player p : level().players()) {
            if (p.isLocalPlayer() && !p.getAbilities().flying && getBoundingBox().move(going.scale(-1)).inflate(0, 0.15, 0).intersects(p.getBoundingBox())
                    && p.getY() > getBoundingBox().maxY - 0.3) p.move(MoverType.SHULKER_BOX, going);
        }
    }

    // ------------------------------------------------------------------ getting about

    /** Keeps the next point of the path; {@link #follow} walks to it. */
    private final class Tread extends MoveControl {
        boolean asked;

        Tread() { super(Walker.this); }

        @Override
        public void tick() {
            asked = operation == Operation.MOVE_TO;
            operation = Operation.WAIT;
        }
    }

    /** Walks round what it guards, standing a while now and then. Without a post it keeps to where it was put. */
    private final class Rounds extends Goal {
        private BlockPos home;

        Rounds() { setFlags(EnumSet.of(Flag.MOVE)); }

        @Override public boolean canUse() { return getTarget() == null && act() == FIGHT && random.nextInt(reducedTickDelay(90)) == 0; }
        @Override public boolean canContinueToUse() { return getTarget() == null && !getNavigation().isDone(); }

        @Override
        public void start() {
            if (home == null) home = blockPosition();
            double a, r;
            BlockPos round = post != null ? post : home;
            if (post != null) {                                     // on round the building, a sixth of a turn or so
                a = Math.atan2(getZ() - post.getZ(), getX() - post.getX()) + ((look() & 4) == 0 ? 1 : -1) * (0.5 + random.nextDouble() * 0.8);
                r = Math.clamp(Math.hypot(getX() - post.getX(), getZ() - post.getZ()) + random.nextInt(9) - 4, 14, 90);
            } else {
                a = random.nextDouble() * Math.PI * 2;
                r = random.nextDouble() * 16;
            }
            BlockPos to = Garrison.floor(level(), BlockPos.containing(round.getX() + Math.cos(a) * r, getY(), round.getZ() + Math.sin(a) * r), 10);
            if (to != null) getNavigation().moveTo(to.getX() + 0.5, to.getY(), to.getZ() + 0.5, 0.75);
        }
    }

    @Override protected net.minecraft.sounds.SoundEvent getAmbientSound() { return ElysiumRobots.GROAN; }
    @Override public int getAmbientSoundInterval() { return 220; }
    @Override protected float getSoundVolume() { return 1.6f; }
    @Override protected void playStepSound(BlockPos pos, BlockState state) { }
}
