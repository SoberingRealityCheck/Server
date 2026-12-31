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
 * its beds in return. Whoever breaks its plants, or strikes it, is chased off with the shears, and forgotten once they
 * are out of the garden. The water tank on its back is its weak side.
 */
public class Gardener extends Machine {
    public static final int STROLL = 0, WATER = 1, PLANT = 2, GIVE = 3, SNIP = 4;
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
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 60).add(Attributes.ARMOR, 4).add(Attributes.MOVEMENT_SPEED, 0.2)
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
        if (act() != SNIP) act(STROLL);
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

    private void turn(Vec3 at) { setYRot(Mth.approachDegrees(getYRot(), (float) Math.toDegrees(Math.atan2(getX() - at.x, at.z - getZ())), 5)); yBodyRot = yHeadRot = getYRot(); }

    private void chase(ServerLevel level, LivingEntity target) {
        double far = target.position().subtract(position()).horizontalDistance();
        if (act() == SNIP) {
            getNavigation().stop();
            if (age < SNIP_TICKS - 5) turn(target.position());
            if (age == SNIP_TICKS) {
                playSound(SoundEvents.SHEEP_SHEAR, 2, 0.6f);
                Vec3 front = position().add(Vec3.directionFromRotation(0, getYRot()).scale(2.2));
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(front, front).inflate(1.5, 2, 1.5), Machine::fair)) {
                    e.hurtServer(level, new DamageSource(ElysiumRobots.damage(level, "shears"), this), SNIP_HIT);
                    Machine.fling(e, e.position().subtract(position()).multiply(1, 0, 1).normalize().scale(0.7).add(0, 0.3, 0));
                }
            }
            if (age > SNIP_TICKS + 14) act(STROLL);
            return;
        }
        entityData.set(SPOT, target.position().add(0, 1, 0).toVector3f());
        turn(target.position());
        if (far < REACH) { playSound(ElysiumRobots.LOCK, 1, 1.5f); act(SNIP); }
        else if (tickCount % 8 == 0) getNavigation().moveTo(target, 1.35);
    }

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
            return amount * 2;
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
        stance.tick(level(), position(), getYRot(), new Vec3(getX() - xo, getY() - yo, getZ() - zo), stoops ? 2.75 : cross() ? 3.5 : 3.3 + 0.05 * Math.sin(tickCount * 0.06), stoops ? 0.3 : act() == SNIP ? 0.25 : 0.02, at ->
                level().playLocalSound(at.x, at.y, at.z, SoundEvents.CHAIN_STEP, SoundSource.NEUTRAL, 0.25f, 0.8f + random.nextFloat() * 0.3f, false));
        double sway = Math.sin(tickCount * 0.08) * 0.1;
        for (int i = 0; i < 2; i++) {
            Vec3 want = position().add(Stance.turned(i == 0 ? 1.1 : -1.1, 2.1 + sway * (i == 0 ? 1 : -1), 1.3, getYRot()));
            if (i == 0 && act() == WATER || i == 1 && act() == PLANT) want = spot().add(0, 1.1 + sway, 0).lerp(position().add(0, 1.5, 0), 0.2);
            if (i == 0 && act() == GIVE) want = spot().lerp(position().add(0, 2, 0), 0.4);
            if (i == 1 && cross()) want = act() == SNIP ? position().add(Stance.turned(-0.2, age < SNIP_TICKS - 3 ? 2.6 : 1.2, age < SNIP_TICKS - 3 ? 0.7 : 2.6, getYRot())) : position().add(Stance.turned(-0.8, 2.2 + sway, 1.8, getYRot()));
            if (hands[i] == null || hands[i].distanceTo(position()) > 8) hands[i] = want;
            handsWere[i] = hands[i];
            hands[i] = hands[i].lerp(want, act() == SNIP ? 0.6 : 0.18);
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
