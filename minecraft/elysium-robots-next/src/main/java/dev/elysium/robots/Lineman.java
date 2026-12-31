package dev.elysium.robots;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.ArrayDeque;

/**
 * A lineman. It goes hand over hand along the undersides of beams, keeping above whoever it is after, and drops on them
 * if they stand still long enough. Keep moving, or step aside when it shrieks: it needs a while to get up again. The
 * lit hand that holds on is its weak spot: hit that and it falls and lies stunned.
 */
public class Lineman extends Machine implements Part.Body {
    public static final int HANG = 0, SWING = 1, POISE = 2, DROP = 3, DOWN = 4, STUNNED = 5, LEAP = 6;
    static final float DROP_HIT = 13;
    public static final int SWING_TICKS = 13, POISE_TICKS = 22, DOWN_TICKS = 50, STUN_TICKS = 85, LEAP_TICKS = 18;
    /** Feet under the hand it hangs by, and how far it reaches. */
    public static final double UNDER = 4.4, REACH = 4.2;

    private static final EntityDataAccessor<Vector3fc> GRIP = SynchedEntityData.defineId(Lineman.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Vector3fc> NEXT = SynchedEntityData.defineId(Lineman.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Boolean> LEFT = SynchedEntityData.defineId(Lineman.class, EntityDataSerializers.BOOLEAN);

    private final ArrayDeque<BlockPos> recent = new ArrayDeque<>();
    private Part hand;
    private boolean placed;
    private Vec3 from = Vec3.ZERO, mark = Vec3.ZERO;
    private int still;
    private Vec3 seen = Vec3.ZERO;

    // Client only.
    public final Stance.Spring swayX = new Stance.Spring(0.09, 0.86), swayZ = new Stance.Spring(0.09, 0.86);
    public final Vec3[] hands = new Vec3[2], handsWere = new Vec3[2];
    private Vec3 speedWas = Vec3.ZERO;

    public Lineman(EntityType<? extends Lineman> type, Level level) { super(type, level); xpReward = 15; }

    public static AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 55).add(Attributes.ARMOR, 5).add(Attributes.FOLLOW_RANGE, 40).add(Attributes.KNOCKBACK_RESISTANCE, 1);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { super.defineSynchedData(b); b.define(GRIP, new Vector3f()); b.define(NEXT, new Vector3f()); b.define(LEFT, false); }
    @Override public boolean isInWall() { return false; }
    @Override public boolean removeWhenFarAway(double far) { return false; }
    @Override public int dying() { return 24; }
    @Override public Vec3 heart() { return position().add(0, 1.1, 0); }
    public Vec3 grip() { return NextRobots.vec(entityData.get(GRIP)); }
    public Vec3 next() { return NextRobots.vec(entityData.get(NEXT)); }
    public boolean left() { return entityData.get(LEFT); }
    public boolean aloft() { return act() == HANG || act() == SWING || act() == POISE; }
    private Vec3 hanging(Vec3 grip) { return grip.subtract(0, UNDER, 0); }

    @Override
    public void travel(Vec3 input) {
        if (isAlive() && (aloft() || act() == LEAP)) { setDeltaMovement(Vec3.ZERO); return; }
        setDeltaMovement(getDeltaMovement().x * 0.6, getDeltaMovement().y - 0.11, getDeltaMovement().z * 0.6);
        move(MoverType.SELF, getDeltaMovement());
    }

    private static boolean hold(ServerLevel l, BlockPos p) {
        if (!l.getBlockState(p).isFaceSturdy(l, p, net.minecraft.core.Direction.DOWN)) return false;
        for (int i = 1; i <= 5; i++) if (!l.getBlockState(p.below(i)).getCollisionShape(l, p.below(i)).isEmpty()) return false;
        return true;
    }

    private static Vec3 under(BlockPos p) { return new Vec3(p.getX() + 0.5, p.getY() - 0.05, p.getZ() + 0.5); }

    /** The hold within reach that brings it nearest to a spot, not one it has just left. */
    private Vec3 reach(ServerLevel level, Vec3 near, Vec3 goal, double reach, int rise) {
        BlockPos c = BlockPos.containing(near), best = null;
        int r = (int) Math.ceil(reach);
        double least = 1e9;
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-r, -2, -r), c.offset(r, rise, r))) {
            Vec3 at = under(p);
            double far = at.subtract(near).horizontalDistance();
            if (far > reach || far < 1.4 && rise < 4 || recent.contains(p) || !hold(level, p)) continue;
            double cost = at.subtract(goal).multiply(1, 0.3, 1).length() + random.nextDouble() * 0.7;
            if (cost < least) { least = cost; best = p.immutable(); }
        }
        if (best == null) { recent.clear(); return null; }
        recent.add(best);
        if (recent.size() > 5) recent.poll();
        return under(best);
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        hand = aloft() ? Part.keep(hand, this, 0, 0.9f, 0.9f) : hand;
        LivingEntity target = getTarget();
        if (!placed) {
            placed = true;
            leap(level);
            return;
        }
        if (target != null) {
            still = target.position().subtract(seen).horizontalDistance() < 0.07 ? still + 1 : 0;
            seen = target.position();
            if (aloft()) face(target.position());
        }
        switch (act()) {
            case SWING -> {
                double t = Math.min(1, age / (double) SWING_TICKS), e = t * t * (3 - 2 * t);
                setPos(hanging(grip()).lerp(hanging(next()), e).subtract(0, Math.sin(Math.PI * t) * 0.7, 0));
                if (t >= 1) {
                    entityData.set(GRIP, entityData.get(NEXT));
                    entityData.set(LEFT, !left());
                    playSound(ElysiumRobots.STEP, 0.7f, 1.5f);
                    act(HANG);
                }
            }
            case POISE -> {
                if (target != null && age < POISE_TICKS - 7) mark = target.position();
                Vec3 at = position().lerp(new Vec3(mark.x, getY(), mark.z), 0.12);
                if (at.subtract(hanging(grip())).horizontalDistance() < 1.6) setPos(at);
                if (age >= POISE_TICKS) act(DROP);
            }
            case DROP -> {
                Vec3 off = new Vec3(mark.x - getX(), 0, mark.z - getZ()).scale(0.25);
                setDeltaMovement(off.x, getDeltaMovement().y, off.z);
                if (onGround()) land(level);
                else if (age > 80) leap(level);
            }
            case DOWN -> { if (age >= DOWN_TICKS) leap(level); }
            case STUNNED -> {
                if (age % 7 == 0) sparks(level, heart(), 6, 0.4);
                if (age >= STUN_TICKS) leap(level);
            }
            case LEAP -> {
                double t = Math.min(1, age / (double) LEAP_TICKS);
                setPos(from.lerp(hanging(grip()), t).add(0, Math.sin(Math.PI * t) * 0.8, 0));
                if (t >= 1) { playSound(ElysiumRobots.STEP, 1, 1.3f); act(HANG); rested = level.getGameTime() + 15; }
            }
            default -> {
                if (!level.getBlockState(BlockPos.containing(grip().add(0, 0.3, 0))).isFaceSturdy(level, BlockPos.containing(grip().add(0, 0.3, 0)), net.minecraft.core.Direction.DOWN)) { act(DROP); return; }
                setPos(hanging(grip()));
                if (target == null) {
                    if (random.nextInt(45) == 0) swing(level, grip().add(random.nextGaussian() * 8, 0, random.nextGaussian() * 8));
                    return;
                }
                double far = target.position().subtract(position()).horizontalDistance();
                if (far < 2.4 && target.getY() < getY() + 0.5) {
                    if (still > 12 && level.getGameTime() > rested) { playSound(ElysiumRobots.WARN, 2, 1.5f); act(POISE); }
                } else if (age > 1) swing(level, target.position().add(0, 9, 0));
            }
        }
    }

    private void face(Vec3 at) { setYRot(Mth.approachDegrees(getYRot(), (float) Math.toDegrees(Math.atan2(getX() - at.x, at.z - getZ())), 9)); yBodyRot = yHeadRot = getYRot(); }

    private void swing(ServerLevel level, Vec3 goal) {
        Vec3 to = reach(level, grip(), goal, REACH, 2);
        if (to == null) return;
        entityData.set(NEXT, to.toVector3f());
        act(SWING);
    }

    /** From the ground back up to whatever is overhead. */
    private void leap(ServerLevel level) {
        recent.clear();
        Vec3 to = reach(level, position().add(0, 3, 0), position().add(0, 9, 0), 7, 16);
        if (to == null) { if (grip().lengthSqr() == 0) return; to = grip(); }
        from = position();
        entityData.set(GRIP, to.toVector3f());
        act(LEAP);
    }

    private void land(ServerLevel level) {
        playSound(ElysiumRobots.SLAM, 2, 1.1f);
        BlockState floor = level.getBlockState(BlockPos.containing(getX(), getY() - 0.5, getZ()));
        if (!floor.isAir()) level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, floor), getX(), getY() + 0.2, getZ(), 60, 1.2, 0.1, 1.2, 0.2);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(1.9, 0.5, 1.9), Machine::fair)) {
            e.hurtServer(level, new DamageSource(ElysiumRobots.damage(level, "stomp"), this), DROP_HIT);
            Machine.fling(e, e.position().subtract(position()).multiply(1, 0, 1).normalize().scale(0.6).add(0, 0.35, 0));
        }
        act(DOWN);
    }

    @Override public Vec3 partAt(int i) { return aloft() ? grip().subtract(0, 0.75, 0) : null; }

    @Override
    public boolean partHurt(ServerLevel level, int i, DamageSource source, float amount) {
        if (!aloft() || source.getEntity() instanceof Machine) return false;
        sparks(level, grip(), 25, 0.2);
        playSound(ElysiumRobots.HURT, 2, 1.2f);
        act(STUNNED);
        return hurtServer(level, source, amount * 0.5f);
    }

    @Override
    protected float through(ServerLevel level, DamageSource source, float amount) {
        if (act() == STUNNED) return amount * 2;
        if (act() == DOWN) return amount * 1.3f;
        clang(level, 1.5f);
        return amount * 0.6f;
    }

    // ------------------------------------------------------------------ client

    public Vec3 shoulder(int side, float yaw) { return Stance.turned(0.7 * side, 1.75, 0, yaw); }

    @Override
    protected void animate() {
        Vec3 speed = new Vec3(getX() - xo, getY() - yo, getZ() - zo), kick = speed.subtract(speedWas);
        speedWas = speed;
        swayX.speed -= kick.x * 0.5;
        swayZ.speed -= kick.z * 0.5;
        swayX.to(0);
        swayZ.to(0);
        int holds = left() ? 1 : 0;
        for (int i = 0; i < 2; i++) {
            Vec3 want;
            int side = i == 0 ? 1 : -1;
            Vec3 idle = position().add(Stance.turned(1.2 * side, 0.4 + 0.12 * Math.sin(tickCount * 0.09 + i * 2), 0.5, getYRot()));
            double t = Math.min(1, age / (double) SWING_TICKS);
            want = switch (act()) {
                case HANG -> i == holds ? grip() : idle;
                case SWING -> i == holds ? t < 0.75 ? grip() : idle : t > 0.55 ? next() : idle.lerp(next(), t / 0.55).add(0, Math.sin(t * 5) * 0.4, 0);
                case POISE -> i == holds ? grip() : position().add(Stance.turned(0.8 * side, 3.6, 0.8 * Math.sin(age), getYRot()));
                case DROP -> position().add(Stance.turned(1.3 * side, 3.8, -0.4, getYRot()));
                case LEAP -> age > LEAP_TICKS / 2 && i == holds ? grip() : position().add(Stance.turned(0.9 * side, 4, 0, getYRot()));
                case STUNNED -> position().add(Stance.turned(2.6 * side, 0.15, 1.4 + side * 0.6, getYRot()));
                default -> position().add(Stance.turned(1.9 * side, 0.1, 1.1, getYRot()));
            };
            if (hands[i] == null || hands[i].distanceTo(position()) > 14) hands[i] = want;
            handsWere[i] = hands[i];
            hands[i] = hands[i].lerp(want, i == holds && aloft() ? 0.8 : 0.45);
        }
    }

    @Override
    protected void fall() {
        for (int i = 0; i < 2; i++) if (hands[i] != null) { handsWere[i] = hands[i]; hands[i] = hands[i].lerp(position().add(Stance.turned(i == 0 ? 2.4 : -2.4, 0.1, 1, getYRot())), 0.25); }
    }

    @Override protected net.minecraft.sounds.SoundEvent getAmbientSound() { return ElysiumRobots.GROAN; }
    @Override public float getVoicePitch() { return 1.5f + random.nextFloat() * 0.2f; }
    @Override public int getAmbientSoundInterval() { return 200; }
}
