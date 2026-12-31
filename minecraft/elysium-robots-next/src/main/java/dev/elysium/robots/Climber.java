package dev.elysium.robots;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RedstoneLampBlock;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * A mast climber. It clings to a mast and jams it. Leave the mast and it alone and it leaves you alone. Come up the mast
 * and it comes to meet you: it rakes at whoever is within reach, drops grenades on the platforms, or clenches and comes
 * down the iron like a hammer, over anybody still on the ladder. From the ground it is a gun that never sits still, and
 * keeps the mast between you and it while you draw. The slide is its mistake: it ends winded, with its core laid open.
 * A copper ingot turns it round.
 */
public class Climber extends Machine {
    public static final int IDLE = 0, SPIN = 1, BURST = 2, LOAD = 3, DROP = 4, RAISE = 5, SWIPE = 6, CLENCH = 7, SLIDE = 8, SPENT = 9, MEND = 10;
    static final float SLIDE_HIT = 11, RAKE_HIT = 7;
    public static final int SPIN_TICKS = 16, BURST_TICKS = 34, LOAD_TICKS = 16, DROP_TICKS = 22, RAISE_TICKS = 11, SWIPE_TICKS = 8, CLENCH_TICKS = 24, SPENT_TICKS = 60;
    /** Out from the middle of the mast: the body, and how near the iron the slide is felt. */
    private static final double OUT = 1.15, FELT = 1.5;

    /** The foot of the mast, and how tall it is; no height means no mast. */
    private static final EntityDataAccessor<Vector3fc> MAST = SynchedEntityData.defineId(Climber.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Float> TALL = SynchedEntityData.defineId(Climber.class, EntityDataSerializers.FLOAT);

    private static final List<Mind.Move> MOVES = List.of(
            new Mind.Move(SPIN, 40, m -> !m.seen ? 0 : 0.85 * Mind.within(m.far, 2.2, 24, 6)),
            new Mind.Move(LOAD, 90, m -> m.above > 1 ? 0 : (0.55 + 0.6 * m.hides + (m.seen ? 0 : 0.35)) * Mind.within(m.far, 0, 17, 4)),
            new Mind.Move(RAISE, 25, m -> Math.abs(m.above) > 2.6 ? 0 : 1.2 * Mind.within(m.far, 0, 3, 0.6)),
            new Mind.Move(CLENCH, 120, m -> m.above > -2.5 ? 0 : 1.1 * Mind.within(m.far, 0, 2.6, 1.2)));

    private Mind mind;
    private int side = 1, bursts;
    private double slideTo;
    private boolean struckOne;
    private double up, angle, toUp, toAngle;
    private boolean placed;
    private long wander, angry;

    // Client only.
    public static final class Grip { double side, along; public Vec3 at, was, from, to; float step = 1; int group; }
    public Grip[] grips;

    public Climber(EntityType<? extends Climber> type, Level level) { super(type, level); xpReward = 10; }

    public static AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 75).add(Attributes.ARMOR, 4).add(Attributes.FOLLOW_RANGE, 32).add(Attributes.KNOCKBACK_RESISTANCE, 1);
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
        // a mast has lost a segment here and there, and its foot is in a hut
        boolean mast = mast(level.getBlockState(best));
        while (post(level, low.below()) || mast && (post(level, low.below(2)) || post(level, low.below(3)))) low = low.below();
        while (post(level, high.above()) || mast && (post(level, high.above(2)) || post(level, high.above(3)))) high = high.above();
        if (mast) low = low.above(Math.min(7, Math.max(0, best.getY() - low.getY())));
        if (high.getY() - low.getY() < 5) return;
        entityData.set(MAST, new Vec3(best.getX() + 0.5, low.getY(), best.getZ() + 0.5).toVector3f());
        entityData.set(TALL, high.getY() - low.getY() + 1f);
        up = toUp = Mth.clamp(getY() - low.getY(), 1, height());
        angle = toAngle = Math.atan2(getZ() - best.getZ() - 0.5, getX() - best.getX() - 0.5);
    }

    /** A segment of a radio tower's mast, of our own radio mod, which need not be there. */
    static boolean mast(BlockState s) { return BuiltInRegistries.BLOCK.getKey(s.getBlock()).getPath().endsWith("antenna_mast"); }
    private static boolean post(ServerLevel level, BlockPos p) { return mast(level.getBlockState(p)) || level.getBlockState(p).isCollisionShapeFullBlock(level, p) && !level.getBlockState(p.east()).isCollisionShapeFullBlock(level, p.east()) && !level.getBlockState(p.north()).isCollisionShapeFullBlock(level, p.north()); }
    private double height() { return entityData.get(TALL) - 2; }

    @Override protected boolean attacking() { return act() != IDLE && act() != SPENT && act() != MEND; }
    /** Its core is open. */
    public boolean bared() { return act() == SPENT; }
    private Vec3 out() { return new Vec3(Math.cos(angle), 0, Math.sin(angle)); }
    public Vec3 mount(Vec3 at, Vec3 out) { return at.add(out.scale(0.75)).add(0, 0.25, 0); }

    /** Whoever is on the mast, else whoever has given it cause and is still about. */
    private LivingEntity foe(ServerLevel level, Vec3 mast) {
        LivingEntity on = null;
        for (LivingEntity p : level.getEntitiesOfClass(LivingEntity.class, new AABB(mast, mast).inflate(3.2, 0, 3.2).setMaxY(mast.y + height() + 5))) {
            if (!fair(p) || p.position().subtract(mast).horizontalDistance() > 3.2 || p.getY() < mast.y + 1.2 || p.getY() > mast.y + height() + 4) continue;
            if (on == null || Math.abs(p.getY() - getY()) < Math.abs(on.getY() - getY())) on = p;
        }
        if (on != null) {
            angry = level.getGameTime() + 160;
            return on;
        }
        LivingEntity t = getTarget() != null ? getTarget() : getLastHurtByMob();
        return t != null && t.isAlive() && fair(t) && level.getGameTime() < angry && distanceTo(t) < 34 ? t : null;
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        if (!placed) find(level);
        if (!clings()) return;
        if (mind == null) mind = new Mind(random);
        Vec3 mast = mast();
        long now = level.getGameTime();
        LivingEntity foe = act() == MEND ? null : foe(level, mast);
        if (foe != getTarget()) {
            if (foe != null && getTarget() == null) playSound(ElysiumRobots.WARN, 2, 1.35f);
            setTarget(foe);
        }
        boolean sees = foe != null && clear(mount(position(), out()), foe.getBoundingBox().getCenter());
        if (foe != null) mind.watch(this, foe, sees); else mind.forget();
        double speed = 0.07;
        Vec3 aim = foe == null ? null : foe.getBoundingBox().getCenter();
        switch (act()) {
            case SPIN -> {
                speed = 0.06;
                if (foe == null) { rest(10); break; }
                front(foe, 0);
                swing(mount(position(), out()), aim, 9, -80, 85);
                if (age >= SPIN_TICKS) { hits = 0; act(BURST); }
            }
            case BURST -> {
                speed = 0.05;                                      // creeps round while it fires, so that it is never a still target
                if (foe != null) {
                    front(foe, 0.5 * side);
                    swing(mount(position(), out()), aim.add(foe.getKnownMovement().multiply(1, 0, 1).scale(0.7 * mind.far / 2.6)), 2.4f, -80, 85);
                }
                if (age % 2 == 0) {
                    Vec3 way = Vec3.directionFromRotation(aimPitch, aimYaw);
                    shoot(level, mount(position(), out()).add(way.scale(0.9)), way, 2.6f, 1.12f);
                }
                if (age >= BURST_TICKS || mind.hidden > 12) { mind.tried(SPIN, hits > 0); move(foe, 10); }
            }
            case LOAD -> {
                speed = 0.05;
                if (foe != null) front(foe, 0);
                if (age >= LOAD_TICKS) { hits = 0; act(DROP); }
            }
            case DROP -> {
                speed = 0;
                if (age % 6 == 1 && age < 20) drop(level, foe, age / 6);
                if (age >= DROP_TICKS) { mind.tried(LOAD, hits > 0); move(foe, 16); }
            }
            case RAISE -> {
                speed = 0.12;
                if (foe != null) { front(foe, 0); toUp = foe.getY() - mast.y + 0.6; }
                if (age >= RAISE_TICKS) { struckOne = false; act(SWIPE); }
            }
            case SWIPE -> {
                speed = 0.03;
                if (age == 3) rake(level);
                if (age >= SWIPE_TICKS) {
                    mind.tried(RAISE, struckOne);
                    // backed off just out of reach: it comes after them once more from the other side
                    if (!struckOne && foe != null && mind.far < 4 && random.nextFloat() < 0.45f) { side = -side; playSound(ElysiumRobots.RAKE, 1.5f, 1.4f); act(RAISE); }
                    else rest(14);
                }
            }
            case CLENCH -> {
                speed = 0;
                if (age % 4 == 0) level.sendParticles(ParticleTypes.CRIT, mast.x, getY() + 0.8, mast.z, 6, 0.5, 0.7, 0.5, 0.15);
                if (age >= CLENCH_TICKS) { struckOne = false; playSound(ElysiumRobots.RAM, 2, 1.4f); act(SLIDE); }
            }
            case SLIDE -> {
                speed = 0;
                slide(level, mast);
            }
            case SPENT -> {
                speed = 0;
                if (age % 5 == 0) level.sendParticles(ParticleTypes.CAMPFIRE_COSY_SMOKE, getX(), getY() + 1, getZ(), 1, 0.2, 0.1, 0.2, 0.02);
                if (age % 9 == 0) level.sendParticles(ParticleTypes.LAVA, getX(), getY() + 0.8, getZ(), 1, 0.2, 0.2, 0.2, 0);
                if (age >= SPENT_TICKS) move(foe, 20);
            }
            case MEND -> {
                toUp = height();
                if (up > height() - 0.3) {
                    if (age % 6 == 0) { sparks(level, mast.add(0, height() + 1.5, 0), 5, 0.3); playSound(ElysiumRobots.WELD, 0.6f, 1); }
                    if (age > 160) { lamp(level); angle += 0.01; toAngle = angle; }
                } else age = Math.min(age, 60);
            }
            default -> speed = foe == null ? idle(level, now) : stalk(level, foe, mast, now);
        }
        toUp = Mth.clamp(toUp, 1.2, height());
        up += Mth.clamp(toUp - up, -speed, speed);
        angle += Mth.clamp(Mth.wrapDegrees(Math.toDegrees(toAngle - angle)) * Mth.DEG_TO_RAD, -speed * 0.9, speed * 0.9);
        setPos(mast.x + Math.cos(angle) * OUT, mast.y + up, mast.z + Math.sin(angle) * OUT);
    }

    private double idle(ServerLevel level, long now) {
        if (now > wander) {
            wander = now + 60 + random.nextInt(140);
            toUp = height() * (0.55 + 0.45 * random.nextDouble());
            toAngle = angle + (random.nextDouble() - 0.5) * 3;
        }
        if (age % 24 == 0) level.sendParticles(ParticleTypes.ELECTRIC_SPARK, mast().x, mast().y + height() + 2, mast().z, 4, 0.5, 0.8, 0.5, 0.02);
        return 0.07;
    }

    /** Between attacks: out of the way of a drawn bow, over the head of a climber, and always somewhere new. */
    private double stalk(ServerLevel level, LivingEntity foe, Vec3 mast, long now) {
        boolean near = mind.far < 3.4;
        if (mind.drawing && !near) {
            front(foe, Math.PI);
            return 0.26;
        }
        if (near) {
            front(foe, 0.7 * side);
            toUp = foe.getY() - mast.y + 4.2;
        } else if (now > wander) {
            wander = now + 14 + random.nextInt(24);
            front(foe, (random.nextDouble() - 0.5) * 1.6);
            toUp = foe.getY() - mast.y + 5 + random.nextDouble() * 7;
        }
        if (now <= rested || age < 6) return 0.22;
        Mind.Move m = mind.choose(MOVES, now, x -> true);
        if (m == null) return 0.22;
        switch (m.act()) {
            case SPIN -> { side = random.nextBoolean() ? 1 : -1; playSound(ElysiumRobots.SPIN, 1.8f, 1.15f); }
            case LOAD -> playSound(ElysiumRobots.LOAD, 2, 1.2f);
            case RAISE -> { side = random.nextBoolean() ? 1 : -1; playSound(ElysiumRobots.RAKE, 1.5f, 1.25f); }
            default -> {
                slideTo = Math.max(0.6, foe.getY() - mast.y - 3.5);
                playSound(ElysiumRobots.REAR, 2.5f, 1.3f);
                if (slideTo < 1.2) Mark.put(level, mast.add(0, 0.05, 0), 3, CLENCH_TICKS + (int) ((up - slideTo) / 1.05));
            }
        }
        act(m.act());
        return 0.1;
    }

    private void rest(int ticks) { act(IDLE); rested = level().getGameTime() + ticks; }

    /** Done with that: off to another part of the mast before the next. */
    private void move(LivingEntity foe, int ticks) {
        wander = 0;
        rest(ticks);
    }

    private void front(LivingEntity foe, double round) { toAngle = Math.atan2(foe.getZ() - mast().z, foe.getX() - mast().x) + round; }

    /** Down the mast on whoever is on it or at its foot, one to each side of them; else thrown after them. */
    private void drop(ServerLevel level, LivingEntity foe, int n) {
        Vec3 from = mount(position(), out()), at;
        if (foe != null && mind.far < 3.6) {
            double a = angle + (n == 0 ? 0 : n == 1 ? 1.1 : -1.1);
            Vec3 beside = mast().add(Math.cos(a) * 1.9, 0, Math.sin(a) * 1.9);
            at = under(new Vec3(beside.x, foe.getY() + 1.2, beside.z), 30);
        } else {
            at = mind.lastSeen;
            if (foe != null && mind.seen) at = at.add(foe.getKnownMovement().multiply(1, 0, 1).scale(n * 13));
            if (n > 0) at = at.add((random.nextDouble() - 0.5) * 5, 0, (random.nextDouble() - 0.5) * 5);
            at = under(at.add(0, 1.5, 0), 12);
        }
        lob(level, from, at, 22 + n * 3, true);
    }

    private void rake(ServerLevel level) {
        Vec3 at = position().add(out().scale(0.9)).add(0, 0.2, 0);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(1.9, 1.8, 1.9), Machine::fair)) {
            if (!strike(level, e, "stomp", RAKE_HIT)) continue;
            struckOne = true;
            fling(e, e.position().subtract(mast()).multiply(1, 0, 1).normalize().scale(0.6).add(0, 0.25, 0));
        }
    }

    private void slide(ServerLevel level, Vec3 mast) {
        double was = up;
        up = toUp = Math.max(slideTo, up - 1.05);
        for (double y = up; y < was; y += 0.35) {
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, mast.x, mast.y + y + 0.9, mast.z, 5, 0.5, 0.1, 0.5, 0.35);
            level.sendParticles(ParticleTypes.CRIT, mast.x, mast.y + y + 0.9, mast.z, 3, 0.5, 0.1, 0.5, 0.3);
        }
        boolean ground = up <= slideTo && slideTo < 1.2;
        double wide = ground ? 3 : FELT;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(mast, mast).inflate(wide, 0, wide).setMinY(mast.y + up - 0.6).setMaxY(mast.y + was + 1.2), Machine::fair)) {
            Vec3 off = e.position().subtract(mast).multiply(1, 0, 1);
            if (off.length() > wide && !e.onClimbable() || !strike(level, e, "ram", SLIDE_HIT)) continue;
            struckOne = true;
            fling(e, off.normalize().scale(0.55).add(0, 0.2, 0));
        }
        if (up > slideTo) return;
        mind.tried(CLENCH, struckOne);
        playSound(ElysiumRobots.SLAM, 2.2f, 1.2f);
        playSound(ElysiumRobots.VENT, 2, 1.2f);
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
        angry = level.getGameTime() + 260;
        if (act() == MEND) act(IDLE);
        if (act() == SPENT) { playSound(ElysiumRobots.VENT, 1.5f, 1.2f); return amount * 1.7f; }
        // stung, it shifts round behind the iron and up, unless it is in the middle of something
        if (act() == IDLE && clings()) {
            Vec3 way = blow(source);
            if (way != null) toAngle = Math.atan2(-way.z, -way.x);
            toUp = up + 2 + random.nextDouble() * 2;
            wander = level.getGameTime() + 18;
        }
        if (amount >= 5) clang(level, 1.5f);
        return amount * 0.8f;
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
