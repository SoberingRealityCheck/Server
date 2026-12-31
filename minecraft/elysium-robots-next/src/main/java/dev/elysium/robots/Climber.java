package dev.elysium.robots;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * A mast climber. It clings to a mast and jams it. Leave the mast alone and it leaves you alone. Touch it and it comes
 * down head first and sends a shock along the iron: whoever is off the ladder, out on a platform, is not hit, and it is
 * spent and open for a while after. Shot at from the ground it keeps the mast between you. A copper ingot turns it round.
 */
public class Climber extends Machine {
    public static final int IDLE = 0, CHARGE = 1, SPENT = 2, MEND = 3;
    static final float SHOCK_HIT = 9;
    public static final int CHARGE_TICKS = 28, SPENT_TICKS = 70;
    /** Out from the middle of the mast: the body, and how near the iron the shock is felt. */
    private static final double OUT = 1.15, FELT = 1.45, ALONG = 9;

    /** The foot of the mast, and how tall it is; no height means no mast. */
    private static final EntityDataAccessor<Vector3fc> MAST = SynchedEntityData.defineId(Climber.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Float> TALL = SynchedEntityData.defineId(Climber.class, EntityDataSerializers.FLOAT);

    private double up, angle, toUp, toAngle;
    private boolean placed;
    private long wander, angry;

    // Client only.
    public static final class Grip { double side, along; public Vec3 at, was, from, to; float step = 1; int group; }
    public Grip[] grips;

    public Climber(EntityType<? extends Climber> type, Level level) { super(type, level); xpReward = 10; }

    public static AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 40).add(Attributes.ARMOR, 4).add(Attributes.FOLLOW_RANGE, 32).add(Attributes.KNOCKBACK_RESISTANCE, 1);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { super.defineSynchedData(b); b.define(MAST, new Vector3f()); b.define(TALL, 0f); }
    @Override protected void registerGoals() { }
    @Override public boolean isInWall() { return false; }
    @Override public boolean removeWhenFarAway(double far) { return false; }
    @Override public int dying() { return 30; }
    @Override public Vec3 heart() { return position().add(0, 0.8, 0); }
    public Vec3 mast() { return NextRobots.vec(entityData.get(MAST)); }
    public boolean clings() { return entityData.get(TALL) > 0; }

    @Override
    public void travel(Vec3 input) {
        if (clings() && isAlive()) { setDeltaMovement(Vec3.ZERO); return; }
        setDeltaMovement(0, getDeltaMovement().y - 0.08, 0);
        move(MoverType.SELF, getDeltaMovement());
    }

    /** The nearest upright of a block's width: solid, and open round it. */
    private void find(ServerLevel level) {
        placed = true;
        BlockPos best = null;
        for (BlockPos p : BlockPos.betweenClosed(blockPosition().offset(-3, 0, -3), blockPosition().offset(3, 0, 3)))
            if (post(level, p) && (best == null || p.distSqr(blockPosition()) < best.distSqr(blockPosition()))) best = p.immutable();
        if (best == null) return;
        BlockPos low = best, high = best;
        while (post(level, low.below())) low = low.below();
        while (post(level, high.above())) high = high.above();
        if (high.getY() - low.getY() < 5) return;
        entityData.set(MAST, new Vec3(best.getX() + 0.5, low.getY(), best.getZ() + 0.5).toVector3f());
        entityData.set(TALL, high.getY() - low.getY() + 1f);
        up = toUp = Mth.clamp(getY() - low.getY(), 1, height());
        angle = toAngle = Math.atan2(getZ() - best.getZ() - 0.5, getX() - best.getX() - 0.5);
    }

    private static boolean post(ServerLevel level, BlockPos p) { return level.getBlockState(p).isCollisionShapeFullBlock(level, p) && !level.getBlockState(p.east()).isCollisionShapeFullBlock(level, p.east()) && !level.getBlockState(p.north()).isCollisionShapeFullBlock(level, p.north()); }
    private double height() { return entityData.get(TALL) - 2; }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        if (!placed) find(level);
        if (!clings()) return;
        Vec3 mast = mast();
        long now = level.getGameTime();
        Player on = null;
        for (Player p : level.players()) {
            if (!fair(p) || p.position().subtract(mast).horizontalDistance() > 3.2 || p.getY() < mast.y + 1.2 || p.getY() > mast.y + height() + 4) continue;
            if (on == null || Math.abs(p.getY() - getY()) < Math.abs(on.getY() - getY())) on = p;
        }
        if (act() == MEND) on = null;
        double speed = 0.07;
        switch (act()) {
            case CHARGE -> {
                speed = 0;
                double run = ALONG * age / CHARGE_TICKS;                            // the glow creeps out along the iron, both ways
                for (int s = -1; s <= 1; s += 2) level.sendParticles(ParticleTypes.ELECTRIC_SPARK, mast.x, getY() + run * s, mast.z, 6, 0.45, 0.15, 0.45, 0.05);
                if (age >= CHARGE_TICKS) shock(level, mast);
            }
            case SPENT -> {
                speed = 0;
                if (age % 5 == 0) level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, getX(), getY() + 1, getZ(), 1, 0.2, 0.1, 0.2, 0.02);
                if (age >= SPENT_TICKS) { act(IDLE); rested = now + 25; }
            }
            case MEND -> {
                toUp = height();
                if (up > height() - 0.3) {
                    if (age % 6 == 0) { sparks(level, mast.add(0, height() + 1.5, 0), 5, 0.3); playSound(ElysiumRobots.WELD, 0.6f, 1); }
                    if (age > 160) { lamp(level); angle += 0.01; toAngle = angle; }
                } else age = Math.min(age, 60);
            }
            default -> {
                if (on != null) {
                    toUp = on.getY() - mast.y + 3.5;
                    toAngle = Math.atan2(on.getZ() - mast.z, on.getX() - mast.x);
                    speed = 0.17;
                    if (now > rested && Math.abs(on.getY() - getY()) < 6.5) { playSound(ElysiumRobots.WARN, 2, 1.35f); act(CHARGE); }
                } else if (now < angry && getLastHurtByMob() != null) {             // keeps the mast between itself and whoever shot
                    Vec3 d = getLastHurtByMob().position().subtract(mast);
                    toAngle = Math.atan2(-d.z, -d.x);
                    speed = 0.13;
                } else if (now > wander) {
                    wander = now + 60 + random.nextInt(140);
                    toUp = height() * (0.55 + 0.45 * random.nextDouble());
                    toAngle = angle + (random.nextDouble() - 0.5) * 3;
                }
                if (age % 24 == 0) level.sendParticles(ParticleTypes.ELECTRIC_SPARK, mast.x, mast.y + height() + 2, mast.z, 4, 0.5, 0.8, 0.5, 0.02);
            }
        }
        toUp = Mth.clamp(toUp, 1.2, height());
        up += Mth.clamp(toUp - up, -speed, speed);
        angle += Mth.clamp(Mth.wrapDegrees(Math.toDegrees(toAngle - angle)) * Mth.DEG_TO_RAD, -speed * 0.7, speed * 0.7);
        setPos(mast.x + Math.cos(angle) * OUT, mast.y + up, mast.z + Math.sin(angle) * OUT);
    }

    private void shock(ServerLevel level, Vec3 mast) {
        playSound(ElysiumRobots.LANCE, 2, 1.5f);
        for (double d = -ALONG; d <= ALONG; d += 0.5) level.sendParticles(ParticleTypes.ELECTRIC_SPARK, mast.x, getY() + d, mast.z, 5, 0.5, 0.2, 0.5, 0.5);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(mast, mast).inflate(FELT + 1, 0, FELT + 1).setMinY(getY() - ALONG).setMaxY(getY() + ALONG), Machine::fair)) {
            Vec3 off = e.position().subtract(mast).multiply(1, 0, 1);
            if (off.length() > FELT && !e.onClimbable()) continue;
            e.hurtServer(level, new DamageSource(ElysiumRobots.damage(level, "shock"), this), SHOCK_HIT);
            Machine.fling(e, off.normalize().scale(0.45).add(0, 0.15, 0));
        }
        act(SPENT);
    }

    /** The mast works again: the lamp on its top comes on. */
    private void lamp(ServerLevel level) {
        BlockPos top = BlockPos.containing(mast().add(0, entityData.get(TALL) - 0.5, 0));
        for (int i = -1; i < 3; i++) if (level.getBlockState(top.above(i)).is(Blocks.REDSTONE_LAMP) && !level.getBlockState(top.above(i)).getValue(RedstoneLampBlock.LIT)) {
            level.setBlock(top.above(i), Blocks.REDSTONE_LAMP.defaultBlockState().setValue(RedstoneLampBlock.LIT, true), 2);
            playSound(ElysiumRobots.CHIRP, 2, 1.2f);
        }
    }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (!held.is(Items.COPPER_INGOT) || act() == MEND) return super.mobInteract(player, hand);
        if (level() instanceof ServerLevel level) {
            held.consume(1, player);
            act(MEND);
            level.sendParticles(ParticleTypes.WAX_ON, getX(), getY() + 0.8, getZ(), 12, 0.5, 0.5, 0.5, 0);
            playSound(ElysiumRobots.CHIRP, 1.5f, 1);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected float through(ServerLevel level, DamageSource source, float amount) {
        angry = level.getGameTime() + 200;
        if (act() == MEND) act(IDLE);
        if (act() == SPENT) { playSound(ElysiumRobots.VENT, 1.5f, 1.2f); return amount * 2; }
        if (amount >= 5) { up = Math.max(1.2, up - 1.5 - random.nextDouble() * 1.5); toUp = up; clang(level, 1.5f); }   // knocked down a few rungs
        return amount;
    }

    @Override
    public void die(DamageSource source) {
        super.die(source);
        if (level() instanceof ServerLevel l && clings()) lamp(l);
    }

    // ------------------------------------------------------------------ client

    @Override
    protected void animate() {
        if (!clings()) return;
        Vec3 mast = mast();
        double at = Math.atan2(getZ() - mast.z, getX() - mast.x);
        if (grips == null) {
            grips = new Grip[6];
            for (int i = 0; i < 6; i++) {
                Grip g = grips[i] = new Grip();
                g.side = i % 2 == 0 ? 1 : -1;
                g.along = (i / 2 - 1) * -0.95;
                g.group = (i / 2 + i) % 2;
            }
        }
        boolean[] busy = new boolean[2];
        for (Grip g : grips) if (g.step < 1) busy[g.group] = true;
        for (Grip g : grips) {
            double a = at + g.side * 0.75;
            Vec3 home = new Vec3(mast.x + Math.cos(a) * 0.6, getY() + 0.8 + g.along, mast.z + Math.sin(a) * 0.6);
            if (g.at == null || g.at.distanceTo(home) > 3) { g.at = g.was = g.to = home; g.step = 1; continue; }
            g.was = g.at;
            if (g.step < 1) {
                g.step = Math.min(1, g.step + 0.25f);
                Vec3 out = g.to.subtract(mast.x, g.to.y, mast.z).normalize();
                g.at = g.from.lerp(g.to, g.step).add(out.scale(Math.sin(Math.PI * g.step) * 0.3));
            } else if (g.at.distanceTo(home) > 0.38 && !busy[1 - g.group]) {
                g.from = g.at;
                g.to = home.add(home.subtract(g.at).normalize().scale(0.25));
                g.step = 0;
                busy[g.group] = true;
            }
        }
    }

    @Override
    protected void fall() {
        if (grips != null) for (Grip g : grips) { g.was = g.at; g.at = g.at.lerp(position().add(g.side * 0.9, 0.5 + g.along * 0.4, g.along), 0.3); }
    }

    @Override protected net.minecraft.sounds.SoundEvent getAmbientSound() { return ElysiumRobots.TICKING; }
    @Override public int getAmbientSoundInterval() { return 90; }
}
