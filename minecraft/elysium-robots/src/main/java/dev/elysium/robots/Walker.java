package dev.elysium.robots;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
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
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;

/**
 * An armoured walker. The shield in front turns most of a blow, the vent on top doubles it, and it turns slower than
 * a player runs round it. Its gun can't look up, so it is blind to what is on its back: you can stand there, until it
 * bucks. It stomps what is close (jump and the shock passes under you) and rams what is not (step aside and let it
 * hit a wall: it stands stunned with the vent open).
 */
public class Walker extends Machine {
    public static final int WALK = 0, AIM = 1, STOMP = 2, BRACE = 3, RAM = 4, STUNNED = 5, BUCK = 6;

    // Knobs. Damage is before armour, on normal difficulty; ticks are the warning you get.
    static final float STOMP_HIT = 13, RAM_HIT = 16, SHELL_HIT = 14;
    public static final int AIM_TICKS = 32, STOMP_TICKS = 16, BRACE_TICKS = 24, RAM_TICKS = 34, STUN_TICKS = 70, BUCK_TICKS = 12;
    private static final int PATIENCE = 60;
    private static final double STOMP_REACH = 5, RAM_SPEED = 0.62;
    private static final float TURN = 3.2f, FRONT = 55, SHIELDED = 0.3f, VENTED = 2;
    /** How far its gun looks up and down, in degrees; up is negative. */
    private static final float UP = -28, DOWN = 35;

    private Vec3 charge = Vec3.ZERO;
    private int ridden;
    private long planned;

    // Client only.
    private Stance stance;
    private Cable[] cables;
    public float thigh, shin;

    public Walker(EntityType<? extends Walker> type, Level level) {
        super(type, level);
        moveControl = new Tread();
        xpReward = 25;
    }

    public static AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 90).add(Attributes.ARMOR, 8)
                .add(Attributes.MOVEMENT_SPEED, 0.17).add(Attributes.FOLLOW_RANGE, 40).add(Attributes.KNOCKBACK_RESISTANCE, 1)
                .add(Attributes.STEP_HEIGHT, 1.6);
    }

    @Override
    protected void registerGoals() {
        super.registerGoals();
        goalSelector.addGoal(5, new Rounds());
    }

    @Override public int dying() { return 26; }
    @Override public Vec3 heart() { return position().add(0, 2.2, 0); }
    private Vec3 facing() { return Vec3.directionFromRotation(0, getYRot()); }
    /** Where the gun hangs, under the shield. */
    private Vec3 gun() { return position().add(0, 1.45, 0).add(facing().scale(1.3)); }

    /** Solid to stand on, and only that: nobody is stopped by the air between its legs. */
    @Override
    public boolean canBeCollidedWith(Entity other) {
        return isAlive() && other instanceof LivingEntity && !Machine.is(other, MACHINES) && other.getY() >= getBoundingBox().maxY - 0.35;
    }

    private AABB back() {
        AABB b = getBoundingBox();
        return new AABB(b.minX, b.maxY - 0.1, b.minZ, b.maxX, b.maxY + 0.6, b.maxZ);
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        LivingEntity target = getTarget();
        switch (act()) {
            case AIM -> aim(level, target);
            case STOMP -> {
                hold();
                if (age >= STOMP_TICKS) stomp(level);
            }
            case BRACE -> {
                hold();
                if (target != null && age < BRACE_TICKS - 8) face(target.position(), TURN);
                if (age >= BRACE_TICKS) {
                    charge = facing().scale(RAM_SPEED);
                    playSound(ElysiumRobots.RAM, 2.5f, getVoicePitch());
                    act(RAM);
                }
            }
            case RAM -> ram(level);
            case STUNNED -> {
                hold();
                if (age % 9 == 0) level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, getX(), getY() + 3.4, getZ(), 2, 0.3, 0.1, 0.3, 0.02);
                if (age >= STUN_TICKS) rest(20);
            }
            case BUCK -> {
                hold();
                if (age >= BUCK_TICKS) buck(level);
            }
            default -> walk(level, target);
        }
    }

    private void hold() { getNavigation().stop(); }

    private void rest(int ticks) {
        act(WALK);
        rested = level().getGameTime() + ticks + random.nextInt(15);
    }

    private void face(Vec3 at, float rate) {
        float want = (float) Math.toDegrees(Math.atan2(-(at.x - getX()), at.z - getZ()));
        setYRot(Mth.approachDegrees(getYRot(), want, rate));
        yBodyRot = yHeadRot = getYRot();
    }

    private void walk(ServerLevel level, LivingEntity target) {
        ridden = level.getEntitiesOfClass(LivingEntity.class, back(), e -> e != this && fair(e)).isEmpty() ? Math.max(0, ridden - 2) : ridden + 1;
        if (ridden > PATIENCE) {
            ridden = 0;
            playSound(ElysiumRobots.WARN, 2, 1.25f);
            act(BUCK);
            return;
        }
        if (target == null || !target.isAlive()) {
            swing(gun(), gun().add(facing()), 2, UP, DOWN);
            return;
        }
        double far = target.position().subtract(position()).horizontalDistance(), above = target.getY() - getY();
        boolean sees = hasLineOfSight(target), shot = sees && clear(gun(), target.getBoundingBox().getCenter());
        swing(gun(), target.getBoundingBox().getCenter(), 5, UP, DOWN);
        if (far > 9 || !shot && far > STOMP_REACH - 1) {
            if (open(level, target.position())) {
                hold();
                getMoveControl().setWantedPosition(target.getX(), target.getY(), target.getZ(), 1.15);
            } else if (level.getGameTime() > planned || getNavigation().isDone()) {
                planned = level.getGameTime() + 45;                 // a new route often starts behind it: replanned too soon, it turns in circles
                getNavigation().moveTo(target, 1.15);
            }
        } else {
            hold();
            face(target.position(), TURN);
        }
        if (level.getGameTime() < rested) return;
        if (far < STOMP_REACH - 0.6 && above < 2.2) {
            playSound(ElysiumRobots.WARN, 1.6f, 0.9f);
            act(STOMP);
            return;
        }
        if (!sees) return;
        float off = Math.abs(Mth.wrapDegrees((float) Math.toDegrees(Math.atan2(-(target.getX() - getX()), target.getZ() - getZ())) - getYRot()));
        if (far > 5 && far < 17 && Math.abs(above) < 2 && off < 25 && random.nextInt(3) == 0) {
            playSound(ElysiumRobots.WARN, 2.5f, 0.72f);
            act(BRACE);
        } else if (shot && far > 4 && elevation(target) > UP - 6) {
            playSound(ElysiumRobots.WARN, 2.5f, 1.05f);
            act(AIM);
        } else rested = level.getGameTime() + 8;
    }

    /** Whether the next few blocks that way can simply be walked: nothing higher than it steps, no drop it would mind. */
    private boolean open(ServerLevel level, Vec3 to) {
        Vec3 way = to.subtract(position()).multiply(1, 0, 1);
        double reach = Math.min(6, way.length()), floor = getY();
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

    private float elevation(LivingEntity target) {
        Vec3 d = target.getBoundingBox().getCenter().subtract(gun());
        return (float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance()));
    }

    private void aim(ServerLevel level, LivingEntity target) {
        hold();
        if (target == null) {
            rest(20);
            return;
        }
        face(target.position(), TURN * 0.6f);
        // it leads what it shoots at, by most of the way
        Vec3 gun = gun(), at = target.getBoundingBox().getCenter();
        double flight = at.distanceTo(gun) / Shell.SPEED;
        float off = swing(gun, at.add(target.getKnownMovement().multiply(1, 0.3, 1).scale(flight * 0.75)), 4, UP, DOWN);
        Vec3 way = Vec3.directionFromRotation(aimPitch, aimYaw), muzzle = gun.add(way.scale(1.7));
        if (age % 2 == 0) level.sendParticles(ParticleTypes.SMALL_FLAME, muzzle.x, muzzle.y, muzzle.z, 1, 0.08, 0.08, 0.08, 0.01);
        if (age < AIM_TICKS) return;
        if (off < 12) {
            Shell shell = new Shell(ElysiumRobots.SHELL, level);
            shell.setOwner(this);
            shell.setPos(muzzle);
            Projectile.spawnProjectileUsingShoot(shell, level, net.minecraft.world.item.ItemStack.EMPTY, way.x, way.y, way.z, Shell.SPEED, 1.2f);
            level.sendParticles(ParticleTypes.LARGE_SMOKE, muzzle.x, muzzle.y, muzzle.z, 8, 0.2, 0.2, 0.2, 0.03);
            playSound(ElysiumRobots.CANNON, 3, getVoicePitch());
        }
        rest(28);
    }

    /** The shock runs along the ground: whoever is in the air as it passes is not hit. */
    private void stomp(ServerLevel level) {
        playSound(ElysiumRobots.SLAM, 2.5f, 0.9f + random.nextFloat() * 0.15f);
        BlockState floor = level.getBlockState(BlockPos.containing(getX(), getY() - 0.5, getZ()));
        if (!floor.isAir()) for (int i = 0; i < 40; i++) {
            double a = random.nextDouble() * Math.PI * 2, r = 1.5 + random.nextDouble() * (STOMP_REACH - 1.5);
            level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, floor), getX() + Math.cos(a) * r, getY() + 0.15, getZ() + Math.sin(a) * r, 2, 0.1, 0.1, 0.1, 0.15);
        }
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(STOMP_REACH, 1, STOMP_REACH), Machine::fair)) {
            Vec3 out = e.position().subtract(position()).multiply(1, 0, 1);
            if (!e.onGround() || out.length() > STOMP_REACH || e.getY() > getY() + 2) continue;
            e.hurtServer(level, new DamageSource(ElysiumRobots.damage(level, "stomp"), this), (float) (STOMP_HIT * (1 - out.length() / STOMP_REACH * 0.5)));
            fling(e, out.normalize().scale(0.5).add(0, 0.5, 0));
        }
        rest(22);
    }

    static void fling(LivingEntity e, Vec3 by) {
        e.push(by.scale(1 - e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)));
        e.hurtMarked = true;
    }

    private void ram(ServerLevel level) {
        hold();
        if (horizontalCollision && age > 2) {
            playSound(ElysiumRobots.SLAM, 3, 0.7f);
            sparks(level, position().add(facing().scale(1.6)).add(0, 1.8, 0), 30, 0.6);
            act(STUNNED);
            return;
        }
        Vec3 drop = getDeltaMovement();
        setDeltaMovement(charge.x, Math.min(0, drop.y), charge.z);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(0.35, 0, 0.35).move(facing().scale(0.5)), Machine::fair)) {
            if (e.getY() > getBoundingBox().maxY - 0.5) continue;
            if (e.hurtServer(level, new DamageSource(ElysiumRobots.damage(level, "ram"), this), RAM_HIT)) {
                fling(e, facing().scale(1.1).add(0, 0.45, 0));
            }
        }
        if (age >= RAM_TICKS) rest(25);
    }

    private void buck(ServerLevel level) {
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, back(), Machine::fair)) {
            Vec3 off = e.position().subtract(position()).multiply(1, 0, 1).normalize();
            fling(e, off.scale(0.7).add(0, 0.95, 0));
        }
        playSound(ElysiumRobots.RAM, 2, 1.3f);
        rest(16);
    }

    @Override
    protected float through(ServerLevel level, DamageSource source, float amount) {
        Vec3 way = blow(source);
        if (way == null) return amount;
        if (way.y > 0.7) {
            Vec3 vent = position().add(0, 3.4, 0);
            level.sendParticles(ParticleTypes.FLAME, vent.x, vent.y, vent.z, 14, 0.3, 0.1, 0.3, 0.08);
            playSound(ElysiumRobots.VENT, 1.5f, 0.9f + random.nextFloat() * 0.2f);
            return amount * VENTED;
        }
        if (act() == STUNNED) return amount * 1.3f;
        double off = Math.toDegrees(Math.acos(Mth.clamp(way.multiply(1, 0, 1).normalize().dot(facing()), -1, 1)));
        if (off > FRONT) return amount;
        clang(level, 1.3f);
        return amount * SHIELDED;
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        getNavigation().stop();
    }

    // ------------------------------------------------------------------ client

    public Stance stance() { return stance; }
    public Cable[] cables() { return cables; }

    private void assemble() {
        RandomSource r = RandomSource.create(look());
        boolean six = r.nextInt(4) == 0;
        double wide = 2.1 + r.nextDouble() * 0.45, lengthways = 1.65 + r.nextDouble() * 0.35;
        thigh = 1.85f + r.nextFloat() * 0.3f;
        shin = 2.2f + r.nextFloat() * 0.35f;
        // every one stands a little crooked in its own way
        java.util.function.DoubleSupplier odd = () -> (r.nextDouble() - 0.5) * 0.25;
        Stance.Foot[] feet = new Stance.Foot[six ? 6 : 4];
        for (int i = 0; i < feet.length; i++) {
            int side = i % 2 == 0 ? 1 : -1, row = i / 2;
            double z = six ? (1 - row) * lengthways * 1.15 : (row == 0 ? 1 : -1) * lengthways;
            feet[i] = new Stance.Foot((wide + (six && row == 1 ? 0.35 : 0) + odd.getAsDouble()) * side, z + odd.getAsDouble(), (row + (side > 0 ? 0 : 1)) % 2);
        }
        stance = new Stance(feet, 0.95 + r.nextDouble() * 0.3, 0.7 + r.nextDouble() * 0.25, 2.4, 9);
        stance.height.at = stance.height.was = 2.375;
        cables = new Cable[1 + r.nextInt(4)];
        for (int i = 0; i < cables.length; i++) {
            cables[i] = new Cable((r.nextDouble() - 0.5) * 1.6, -0.85, (r.nextDouble() - 0.6) * 2, 0.6 + r.nextDouble() * 0.9, 4 + r.nextInt(2));
        }
    }

    /** Where a spot on the hull is: blocks from the hull's middle, in the world but from the entity's feet. */
    public Vec3 hull(double x, double y, double z, float yaw, float partial) {
        double p = stance.pitch.get(partial), q = stance.roll.get(partial);
        double x1 = x * Math.cos(q) - y * Math.sin(q), y1 = x * Math.sin(q) + y * Math.cos(q);
        double y2 = y1 * Math.cos(p) - z * Math.sin(p), z2 = y1 * Math.sin(p) + z * Math.cos(p);
        return Stance.turned(x1 + stance.sideways.get(partial), y2 + stance.height.get(partial), z2 + stance.ahead.get(partial), yaw);
    }

    @Override
    protected void animate() {
        if (stance == null) {
            if (tickCount < 2) return;                              // the seed comes over after the entity does
            assemble();
        }
        double ride = 2.375, lean = 0;
        switch (act()) {
            case AIM -> ride -= 0.15;
            case STOMP -> {
                lean = -0.42 * Math.min(1, age / 9.0);
                ride += 0.2;
            }
            case BRACE -> {
                ride -= 0.55;
                lean = 0.12;
                if (age % 3 == 0) stance.ahead.speed -= 0.02;
            }
            case RAM -> lean = 0.17;
            case STUNNED -> {
                ride -= 0.75;
                lean = 0.2 + 0.05 * Math.sin(age * 0.7);
            }
            case BUCK -> ride -= 0.7;
            default -> { }
        }
        if (hurtTime == hurtDuration && hurtTime > 0) {
            stance.roll.speed += (random.nextDouble() - 0.5) * 0.12;
            stance.height.speed -= 0.05;
        }
        // rearing up for a stomp, the two front feet leave the ground; let go, they come down together
        for (int i = 0; i < 2; i++) {
            Stance.Foot f = stance.feet[i];
            f.hoist = act() == STOMP && age < STOMP_TICKS ? position().add(Stance.turned(f.x * 0.8, 1.9 + 0.15 * Math.sin(age * 1.3 + i), f.z + 0.7, getYRot())) : null;
        }
        Vec3 going = new Vec3(getX() - xo, getY() - yo, getZ() - zo);
        stance.tick(level(), position(), getYRot(), going, ride, lean, this::landed);
        hang();
        carry(going);
    }

    private void hang() {
        for (Cable c : cables) c.tick(position().add(hull(c.x, c.y, c.z, getYRot(), 1)), getY() + 0.05);
    }

    private void landed(Vec3 at) {
        BlockState ground = level().getBlockState(BlockPos.containing(at.x, at.y - 0.1, at.z));
        if (ground.isAir()) return;
        for (int i = 0; i < 7; i++) {
            level().addParticle(new BlockParticleOption(ParticleTypes.BLOCK, ground), at.x + random.nextGaussian() * 0.3, at.y + 0.1, at.z + random.nextGaussian() * 0.3,
                    random.nextGaussian() * 0.08, 0.12, random.nextGaussian() * 0.08);
        }
        level().playLocalSound(at.x, at.y, at.z, ElysiumRobots.STEP, SoundSource.HOSTILE, 0.8f, 0.85f + random.nextFloat() * 0.3f, false);
        level().playLocalSound(at.x, at.y, at.z, ground.getSoundType().getStepSound(), SoundSource.HOSTILE, 0.7f, 0.6f, false);
    }

    /** Whoever stands on it goes along with it. Each client moves its own player, as the game has it. */
    private void carry(Vec3 going) {
        for (Player p : level().players()) {
            if (p.isLocalPlayer() && !p.getAbilities().flying && getBoundingBox().move(going.scale(-1)).inflate(0, 0.15, 0).intersects(p.getBoundingBox())
                    && p.getY() > getBoundingBox().maxY - 0.3) p.move(MoverType.SHULKER_BOX, going);
        }
    }

    /** Shot down: the springs let go, the feet slide out from under it and it lies on its belly. */
    @Override
    protected void fall() {
        if (stance == null) return;
        for (Stance.Foot f : stance.feet) {
            f.hoist = null;
            f.was = f.tip;
            if (f.step < 1) f.tip = f.tip.lerp(f.to, 0.4);
            f.tip = f.tip.add(Stance.turned(f.x, 0, f.z, getYRot()).scale(0.035));
        }
        stance.height.to(0.95);
        stance.pitch.to((look() & 1) == 0 ? 0.3 : -0.18);
        stance.roll.to((look() & 2) == 0 ? 0.32 : -0.28);
        stance.sideways.to(0);
        stance.ahead.to(0);
        hang();
    }

    // ------------------------------------------------------------------ getting about

    /** Turns like something heavy, and slows down to do it. */
    private final class Tread extends MoveControl {
        Tread() { super(Walker.this); }

        @Override
        public void tick() {
            if (operation != Operation.MOVE_TO || act() != WALK) {
                operation = Operation.WAIT;
                setZza(0);
                return;
            }
            operation = Operation.WAIT;
            double dx = wantedX - getX(), dz = wantedZ - getZ();
            if (dx * dx + dz * dz < 0.02) {
                setZza(0);
                return;
            }
            float want = (float) Math.toDegrees(Math.atan2(-dx, dz)), off = Math.abs(Mth.wrapDegrees(want - getYRot()));
            face(new Vec3(wantedX, 0, wantedZ), TURN);
            setSpeed((float) (speedModifier * getAttributeValue(Attributes.MOVEMENT_SPEED) * (off > 60 ? 0.1 : off > 25 ? 0.5 : 1)));
        }
    }

    /** Walks round what it guards, standing a while now and then. Without a post it keeps to where it was put. */
    private final class Rounds extends Goal {
        private BlockPos home;

        Rounds() { setFlags(EnumSet.of(Flag.MOVE)); }

        @Override public boolean canUse() { return getTarget() == null && act() == WALK && random.nextInt(reducedTickDelay(90)) == 0; }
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
