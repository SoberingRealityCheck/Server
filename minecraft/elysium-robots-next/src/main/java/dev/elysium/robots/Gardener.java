package dev.elysium.robots;

import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * A gardener. It goes round its beds, waters them, and puts back what is missing. Seeds or a sapling get a cutting from
 * its beds in return. Whoever breaks its plants, or strikes it, is driven off: it snips, sweeps both arms round, holds
 * people off with the hose, throws canisters of whatever it feeds the beds, and runs at them with the shears. If that
 * last misses, the blades are stuck in the ground and the tank on its back, its weak side, is anybody's. Out of the garden all is forgiven.
 */
public class Gardener extends Machine {
    public static final int STROLL = 0, WATER = 1, PLANT = 2, GIVE = 3, SNIP = 4, WHEEL = 5, SWEEP = 6, POINT = 7, JAB = 8, STUCK = 9, HOSE = 10, LOAD = 11, TOSS = 12;
    static final float SWEEP_HIT = 7, JAB_HIT = 10;
    public static final int WHEEL_TICKS = 16, SWEEP_TICKS = 10, POINT_TICKS = 20, JAB_TICKS = 13, STUCK_TICKS = 50, HOSE_TICKS = 44, LOAD_TICKS = 16, TOSS_TICKS = 22;
    private static final double SWEEPS = 4.2;
    private static final List<Mind.Move> MOVES = List.of(
            new Mind.Move(SNIP, 12, m -> Math.abs(m.off) > 60 ? 0 : Mind.within(m.far, 0, 3.3, 0.5)),
            new Mind.Move(WHEEL, 60, m -> (0.55 + 0.5 * m.circles + 0.4 * m.guards + (Math.abs(m.off) > 70 ? 0.5 : 0)) * Mind.within(m.far, 0, 3.6, 0.6)),
            new Mind.Move(POINT, 90, m -> !m.seen || Math.abs(m.off) > 30 || Math.abs(m.above) > 1.5 ? 0 : (0.8 + (m.mending ? 0.5 : 0)) * Mind.within(m.far, 4.5, 12, 1.5)),
            new Mind.Move(HOSE, 110, m -> !m.seen || Math.abs(m.off) > 35 ? 0 : (0.35 + 0.6 * m.rushes) * Mind.within(m.far, 2, 8, 1.5)),
            new Mind.Move(LOAD, 80, m -> (0.45 + 0.6 * m.shoots + 0.6 * m.hides + 0.4 * m.perches) * Mind.within(m.far, 6, 20, 2)));
    private Mind mind;
    private Vec3 dash = Vec3.ZERO;
    static final float SNIP_HIT = 8;
    public static final int WATER_TICKS = 60, PLANT_TICKS = 40, GIVE_TICKS = 36, SNIP_TICKS = 14;
    private static final int GARDEN = 11;
    private static final double REACH = 3.4;

    private static final EntityDataAccessor<Vector3fc> SPOT = SynchedEntityData.defineId(Gardener.class, EntityDataSerializers.VECTOR3);
    private static final EntityDataAccessor<Boolean> CROSS = SynchedEntityData.defineId(Gardener.class, EntityDataSerializers.BOOLEAN);

    private final Map<BlockPos, BlockState> beds = new HashMap<>();
    private BlockPos home, job;
    private long until, began;
    private Player friend;

    // Client only.
    private Stance stance;
    public final Vec3[] hands = new Vec3[2], handsWere = new Vec3[2];

    public Gardener(EntityType<? extends Gardener> type, Level level) { super(type, level); }

    public static AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 85).add(Attributes.ARMOR, 4).add(Attributes.MOVEMENT_SPEED, 0.2)
                .add(Attributes.FOLLOW_RANGE, 32).add(Attributes.KNOCKBACK_RESISTANCE, 0.9).add(Attributes.STEP_HEIGHT, 1.2);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder b) { super.defineSynchedData(b); b.define(SPOT, new Vector3f()); b.define(CROSS, false); }
    @Override protected void registerGoals() { }
    @Override public boolean removeWhenFarAway(double far) { return false; }
    @Override public int dying() { return 26; }
    @Override public Vec3 heart() { return position().add(0, 3.2, 0); }
    public Vec3 spot() { return NextRobots.vec(entityData.get(SPOT)); }
    public boolean cross() { return entityData.get(CROSS); }

    static boolean plant(BlockState s) { return s.is(BlockTags.FLOWERS) || s.getBlock() instanceof net.minecraft.world.level.block.SaplingBlock || s.is(BlockTags.CROPS); }

    /** Told of every block a player breaks. */
    static void broken(ServerLevel level, Player by, BlockPos at) {
        for (Gardener g : level.getEntitiesOfClass(Gardener.class, new AABB(at).inflate(26))) if (g.beds.containsKey(at) && fair(by)) g.anger(level, by);
    }

    private void anger(ServerLevel level, LivingEntity by) {
        if (getTarget() == null) playSound(ElysiumRobots.WARN, 2, 1.1f);
        setTarget(by);
        entityData.set(CROSS, true);
        until = level.getGameTime() + 500;
        job = null;
        if (act() <= GIVE) act(STROLL);
    }

    private void survey(ServerLevel level) {
        for (BlockPos p : BlockPos.betweenClosed(home.offset(-GARDEN, -3, -GARDEN), home.offset(GARDEN, 4, GARDEN))) {
            BlockState s = level.getBlockState(p);
            if (plant(s)) beds.put(p.immutable(), s);
        }
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        super.customServerAiStep(level);
        if (home == null) home = blockPosition();
        if (tickCount % 200 == 5) survey(level);
        LivingEntity target = getTarget();
        long now = level.getGameTime();
        if (target != null) {
            if (!target.isAlive() || !fair(target) || now > until || target.distanceToSqr(Vec3.atCenterOf(home)) > 19 * 19) {
                setTarget(null);
                entityData.set(CROSS, false);
                act(STROLL);
                getNavigation().stop();
                playSound(ElysiumRobots.CHIRP, 1.5f, 0.6f);
                return;
            }
            chase(level, target);
            return;
        }
        switch (act()) {
            case WATER, PLANT -> {
                getNavigation().stop();
                if (job == null) { act(STROLL); return; }
                turn(Vec3.atCenterOf(job));
                if (act() == WATER) {
                    if (age > 12 && age % 3 == 0) level.sendParticles(ParticleTypes.SPLASH, job.getX() + 0.5, job.getY() + 0.7, job.getZ() + 0.5, 5, 0.3, 0.1, 0.3, 0);
                    if (age == 14) level.playSound(null, job, SoundEvents.BUCKET_EMPTY, SoundSource.NEUTRAL, 0.5f, 1.4f);
                    if (age >= WATER_TICKS) { level.sendParticles(ParticleTypes.HAPPY_VILLAGER, job.getX() + 0.5, job.getY() + 0.5, job.getZ() + 0.5, 4, 0.3, 0.3, 0.3, 0); done(now); }
                } else if (age >= PLANT_TICKS) {
                    BlockState s = beds.get(job);
                    if (s != null && level.getBlockState(job).isAir() && s.canSurvive(level, job)) level.setBlockAndUpdate(job, s);
                    else beds.remove(job);
                    level.playSound(null, job, SoundEvents.GRASS_PLACE, SoundSource.NEUTRAL, 1, 1);
                    done(now);
                }
            }
            case GIVE -> {
                getNavigation().stop();
                if (friend != null) turn(friend.position());
                if (age == GIVE_TICKS - 8) give(level);
                if (age >= GIVE_TICKS) done(now);
            }
            default -> {
                if (job == null) { if (now > rested) choose(level); return; }
                Vec3 at = Vec3.atCenterOf(job);
                if (at.subtract(position()).horizontalDistance() < 2.6) {
                    entityData.set(SPOT, at.toVector3f());
                    act(level.getBlockState(job).isAir() ? PLANT : WATER);
                } else if (now - began > 240) done(now);
                else if (tickCount % 10 == 0) getNavigation().moveTo(at.x, at.y, at.z, 1, 0.75);
            }
        }
    }

    private void done(long now) { job = null; friend = null; act(STROLL); rested = now + 20 + random.nextInt(60); }

    /** What is missing first, then any bed. */
    private void choose(ServerLevel level) {
        if (beds.isEmpty()) return;
        List<BlockPos> all = new ArrayList<>(beds.keySet());
        for (BlockPos p : all) if (level.getBlockState(p).isAir()) job = p;
        if (job == null) job = all.get(random.nextInt(all.size()));
        began = level.getGameTime();
    }

    private void turn(Vec3 at) { setYRot(Mth.approachDegrees(getYRot(), (float) Math.toDegrees(Math.atan2(getX() - at.x, at.z - getZ())), cross() ? 6.5f : 5)); yBodyRot = yHeadRot = getYRot(); }

    private void chase(ServerLevel level, LivingEntity target) {
        if (mind == null) mind = new Mind(random);
        mind.watch(this, target, hasLineOfSight(target));
        double far = mind.far;
        Vec3 nose = Vec3.directionFromRotation(0, getYRot());
        entityData.set(SPOT, target.position().add(0, 1, 0).toVector3f());
        if (act() != STROLL) getNavigation().stop();
        switch (act()) {
            case SNIP -> {
                if (age < SNIP_TICKS - 5) turn(target.position());
                if (age == SNIP_TICKS) {
                    playSound(SoundEvents.SHEEP_SHEAR, 2, 0.6f);
                    hits = 0;
                    reap(level, position().add(nose.scale(2.2)), 1.5, SNIP_HIT, 0.7);
                    mind.tried(SNIP, hits > 0);
                }
                if (age > SNIP_TICKS + 8) {                          // stepped round the snip: the arms come round after them
                    if (hits <= 0 && far < 4 && random.nextFloat() < 0.5f) wheel(); else rest(8);
                }
            }
            case WHEEL -> { if (age >= WHEEL_TICKS) { hits = 0; playSound(ElysiumRobots.SWING, 2, 0.9f); act(SWEEP); } }
            case SWEEP -> {
                setYRot(getYRot() + 36);
                yBodyRot = yHeadRot = getYRot();
                if (age == 4) reap(level, position(), SWEEPS - 0.4, SWEEP_HIT, 1);
                if (age >= SWEEP_TICKS) { mind.tried(WHEEL, hits > 0); rest(18); }
            }
            case POINT -> {
                if (age < POINT_TICKS - 5) turn(target.position());
                if (age % 3 == 0) sparks(level, position().add(nose.scale(1.6)).add(0, 1.8, 0), 2, 0.1);
                if (age >= POINT_TICKS) { dash = nose; hits = 0; playSound(ElysiumRobots.RAM, 2, 1.3f); act(JAB); }
            }
            case JAB -> {
                setDeltaMovement(dash.x * 0.95, getDeltaMovement().y, dash.z * 0.95);
                if (hits <= 0) reap(level, position().add(dash.scale(2)).add(0, 0.5, 0), 1.2, JAB_HIT, 1.1);
                if (hits > 0) { mind.tried(POINT, true); setDeltaMovement(Vec3.ZERO); rest(26); }
                else if (age >= JAB_TICKS || horizontalCollision) {
                    mind.tried(POINT, false);
                    setDeltaMovement(Vec3.ZERO);
                    playSound(ElysiumRobots.SLAM, 1.6f, 1.5f);
                    act(STUCK);
                }
            }
            case STUCK -> {
                if (age % 8 == 0) level.sendParticles(ParticleTypes.SPLASH, tank().x, tank().y, tank().z, 8, 0.2, 0.2, 0.2, 0.1);
                if (age >= STUCK_TICKS) rest(10);
            }
            case HOSE -> hose(level, target, nose);
            case LOAD -> { turn(target.position()); if (age >= LOAD_TICKS) { hits = 0; act(TOSS); } }
            case TOSS -> {
                turn(target.position());
                if (age % 6 == 1 && age < 20) {
                    int n = age / 6;
                    Vec3 at = mind.lastSeen.add(mind.seen ? target.getKnownMovement().multiply(1, 0, 1).scale(n * 13) : Vec3.ZERO);
                    if (n > 0) at = at.add((random.nextDouble() - 0.5) * 6, 0, (random.nextDouble() - 0.5) * 6);
                    lob(level, heart().add(0, 0.6, 0), under(at.add(0, 1.5, 0), 10), 24 + random.nextInt(7), true);
                }
                if (age >= TOSS_TICKS) { mind.tried(LOAD, hits > 0); rest(14); }
            }
            default -> {
                turn(target.position());
                if (level.getGameTime() > rested) {
                    Mind.Move m = mind.choose(MOVES, level.getGameTime(), x -> true);
                    if (m != null) {
                        switch (m.act()) {
                            case SNIP -> { playSound(ElysiumRobots.LOCK, 1, 1.5f); act(SNIP); }
                            case WHEEL -> wheel();
                            case POINT -> { playSound(ElysiumRobots.RAKE, 2, 0.8f); act(POINT); }
                            case HOSE -> { playSound(ElysiumRobots.COIL, 2, 1.2f); act(HOSE); }
                            default -> { playSound(ElysiumRobots.LOAD, 2, 1); act(LOAD); }
                        }
                        getNavigation().stop();
                        return;
                    }
                }
                if (tickCount % 6 != 0) return;
                if (mind.drawing && far > 5 && mind.seen) {          // in from the side, not up the arrow
                    Vec3 to = target.position().subtract(position()).multiply(1, 0, 1).normalize(), side = new Vec3(-to.z, 0, to.x).scale((tickCount / 26) % 2 == 0 ? 3 : -3);
                    getNavigation().moveTo(getX() + to.x * 3 + side.x, target.getY(), getZ() + to.z * 3 + side.z, 1.55);
                } else getNavigation().moveTo(target, far > 8 ? 1.6 : 1.4);
            }
        }
    }

    private void rest(int ticks) { act(STROLL); rested = level().getGameTime() + ticks; }

    private void wheel() {
        if (level() instanceof ServerLevel l) Mark.put(l, position().add(0, 0.05, 0), SWEEPS, WHEEL_TICKS + 4);
        playSound(ElysiumRobots.REAR, 2, 1.3f);
        act(WHEEL);
    }

    private void reap(ServerLevel level, Vec3 at, double wide, float harm, double push) {
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(wide, 2, wide), Machine::fair)) {
            if (e.position().subtract(at).horizontalDistance() > wide + 0.4 || !strike(level, e, "shears", harm)) continue;
            fling(e, e.position().subtract(position()).multiply(1, 0, 1).normalize().scale(push).add(0, 0.3, 0));
        }
    }

    /** Water, and a great deal of it: no harm in it, but nobody walks up it, and it puts out fires. */
    private void hose(ServerLevel level, LivingEntity target, Vec3 nose) {
        setYRot(Mth.approachDegrees(getYRot(), (float) Math.toDegrees(Math.atan2(getX() - target.getX(), target.getZ() - getZ())), 2.6f));
        yBodyRot = yHeadRot = getYRot();
        if (age < 12) return;
        if (age == 12) playSound(SoundEvents.GENERIC_EXTINGUISH_FIRE, 1.6f, 0.6f);
        Vec3 from = position().add(nose.scale(1.4)).add(0, 1.9, 0);
        for (double d = 0.5; d < 8.5; d += 0.6) {
            Vec3 p = from.add(nose.scale(d)).add(0, -0.022 * d * d, 0);
            level.sendParticles(ParticleTypes.SPLASH, p.x, p.y, p.z, 3, 0.05 + d * 0.05, 0.08, 0.05 + d * 0.05, 0.1);
            if (age % 3 == 0) level.sendParticles(ParticleTypes.FALLING_WATER, p.x, p.y, p.z, 2, 0.05 + d * 0.05, 0.08, 0.05 + d * 0.05, 0);
        }
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(8.5, 2, 8.5), Machine::fair)) {
            Vec3 to = e.position().subtract(position()).multiply(1, 0, 1);
            if (to.length() > 9 || to.normalize().dot(nose) < 0.93 || !clear(from, e.getBoundingBox().getCenter())) continue;
            e.clearFire();
            fling(e, nose.scale(0.13));
        }
        if (age >= HOSE_TICKS) {
            // blown back to just where the shears want them
            if (mind.far > 4 && mind.far < 11 && random.nextFloat() < 0.6f) { playSound(ElysiumRobots.RAKE, 2, 0.8f); act(POINT); }
            else rest(16);
        }
    }

    private Vec3 tank() { return heart().subtract(Vec3.directionFromRotation(0, getYRot()).scale(0.9)); }

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        ItemStack held = player.getItemInHand(hand);
        if (cross() || act() == GIVE || !held.is(ItemTags.SAPLINGS) && !held.is(ItemTags.VILLAGER_PLANTABLE_SEEDS)) return super.mobInteract(player, hand);
        if (level() instanceof ServerLevel) {
            held.consume(1, player);
            friend = player;
            job = null;
            entityData.set(SPOT, player.position().add(0, 1.2, 0).toVector3f());
            act(GIVE);
            playSound(ElysiumRobots.CHIRP, 1.5f, 0.9f);
        }
        return InteractionResult.SUCCESS;
    }

    private void give(ServerLevel level) {
        if (beds.isEmpty() || friend == null) return;
        BlockState s = new ArrayList<>(beds.values()).get(random.nextInt(beds.size()));
        Vec3 at = position().add(Vec3.directionFromRotation(0, getYRot()).scale(1.6)).add(0, 1.6, 0);
        ItemEntity gift = new ItemEntity(level, at.x, at.y, at.z, new ItemStack(s.getBlock()));
        gift.setDeltaMovement(friend.position().subtract(at).normalize().scale(0.15));
        level.addFreshEntity(gift);
    }

    @Override
    protected float through(ServerLevel level, DamageSource source, float amount) {
        if (source.getEntity() instanceof LivingEntity by && fair(by)) anger(level, by);
        Vec3 way = blow(source);
        if (way == null) return amount;
        if (way.multiply(1, 0, 1).normalize().dot(Vec3.directionFromRotation(0, getYRot())) < -0.35) {
            Vec3 tank = heart().subtract(Vec3.directionFromRotation(0, getYRot()).scale(0.9));
            level.sendParticles(ParticleTypes.SPLASH, tank.x, tank.y, tank.z, 40, 0.3, 0.3, 0.3, 0.3);
            return amount * (act() == STUCK ? 2 : 1.6f);
        }
        clang(level, 1.7f);
        return amount * 0.7f;
    }

    // ------------------------------------------------------------------ client

    public Stance stance() { return stance; }

    @Override
    protected void animate() {
        if (stance == null) {
            if (tickCount < 2) return;
            RandomSource r = RandomSource.create(look());
            Stance.Foot[] feet = new Stance.Foot[4];
            for (int i = 0; i < 4; i++) feet[i] = new Stance.Foot((1.7 + r.nextDouble() * 0.4) * (i % 2 == 0 ? 1 : -1), (i < 2 ? 1 : -1) * (1.5 + r.nextDouble() * 0.4), (i / 2 + i) % 2);
            stance = new Stance(feet, 0.85, 0.55, 2.2, 8);
            stance.height.at = stance.height.was = 3.3;
        }
        boolean stoops = act() == WATER || act() == PLANT || act() == GIVE;
        stance.tick(level(), position(), getYRot(), new Vec3(getX() - xo, getY() - yo, getZ() - zo), stoops || act() == STUCK ? 2.75 : act() == POINT ? 2.9 : cross() ? 3.5 : 3.3 + 0.05 * Math.sin(tickCount * 0.06), stoops ? 0.3 : act() == SNIP || act() == POINT || act() == JAB ? 0.25 : act() == STUCK ? 0.45 : 0.02, at ->
                level().playLocalSound(at.x, at.y, at.z, SoundEvents.CHAIN_STEP, SoundSource.NEUTRAL, 0.25f, 0.8f + random.nextFloat() * 0.3f, false));
        double sway = Math.sin(tickCount * 0.08) * 0.1;
        for (int i = 0; i < 2; i++) {
            Vec3 want = position().add(Stance.turned(i == 0 ? 1.1 : -1.1, 2.1 + sway * (i == 0 ? 1 : -1), 1.3, getYRot()));
            if (i == 0 && act() == WATER || i == 1 && act() == PLANT) want = spot().add(0, 1.1 + sway, 0).lerp(position().add(0, 1.5, 0), 0.2);
            if (i == 0 && act() == GIVE) want = spot().lerp(position().add(0, 2, 0), 0.4);
            if (cross()) {
                double w = Math.min(1, age / 8.0);
                want = switch (act()) {
                    case SNIP -> i == 1 ? position().add(Stance.turned(-0.2, age < SNIP_TICKS - 3 ? 2.6 : 1.2, age < SNIP_TICKS - 3 ? 0.7 : 2.6, getYRot())) : want;
                    case WHEEL -> position().add(Stance.turned((i == 0 ? 1 : -1) * (1 + 0.4 * w), 1.4 + w, -0.6 * w, getYRot()));      // both arms drawn back
                    case SWEEP -> position().add(Stance.turned(i == 0 ? 3 : -3, 1.1, 0.4, getYRot()));
                    case POINT -> i == 1 ? position().add(Stance.turned(-0.9, 1.9, 1.2 - 1.5 * w, getYRot())) : want;
                    case JAB -> i == 1 ? position().add(Stance.turned(-0.2, 1.3, 3.2, getYRot())) : want;
                    case STUCK -> i == 1 ? position().add(Stance.turned(-0.2, 0.25, 2.5, getYRot())) : position().add(Stance.turned(1.2, 1.4 + 0.3 * Math.sin(age * 0.8), 0.7, getYRot()));
                    case HOSE -> i == 0 ? position().add(Stance.turned(0.3, 2, 1.7, getYRot())) : want;
                    case LOAD, TOSS -> i == 0 ? position().add(Stance.turned(0.8, 3.6, age % 6 < 3 && act() == TOSS ? 1.2 : -0.3, getYRot())) : want;
                    default -> i == 1 ? position().add(Stance.turned(-0.8, 2.2 + sway, 1.8, getYRot())) : want;
                };
            }
            if (hands[i] == null || hands[i].distanceTo(position()) > 8) hands[i] = want;
            handsWere[i] = hands[i];
            hands[i] = hands[i].lerp(want, act() == SNIP || act() == JAB || act() == SWEEP ? 0.6 : cross() ? 0.35 : 0.18);
        }
        if (act() == WATER && age > 12) for (int i = 0; i < 2; i++) level().addParticle(ParticleTypes.FALLING_WATER, spot().x + random.nextGaussian() * 0.15, spot().y + 0.8, spot().z + random.nextGaussian() * 0.15, 0, 0, 0);
    }

    @Override
    protected void fall() {
        if (stance == null) return;
        for (Stance.Foot f : stance.feet) { f.was = f.tip; f.tip = f.tip.add(Stance.turned(f.x, 0, f.z, getYRot()).scale(0.04)); }
        stance.height.to(0.7);
        stance.pitch.to(0.4);
        stance.roll.to((look() & 1) == 0 ? 0.4 : -0.4);
        for (int i = 0; i < 2; i++) if (hands[i] != null) { handsWere[i] = hands[i]; hands[i] = hands[i].subtract(0, hands[i].y > getY() + 0.1 ? 0.12 : 0, 0); }
    }

    @Override protected net.minecraft.sounds.SoundEvent getAmbientSound() { return ElysiumRobots.CHIRP; }
    @Override public float getVoicePitch() { return 0.6f + random.nextFloat() * 0.15f; }
    @Override public int getAmbientSoundInterval() { return 260; }
}
