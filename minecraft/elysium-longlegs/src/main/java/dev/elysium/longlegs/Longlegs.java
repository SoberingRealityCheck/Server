package dev.elysium.longlegs;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.gameevent.DynamicGameEventListener;
import net.minecraft.world.level.gameevent.EntityPositionSource;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.gameevent.PositionSource;
import net.minecraft.world.level.gameevent.vibrations.VibrationSystem;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.joml.Vector3fc;

import java.util.List;
import java.util.function.BiConsumer;

/**
 * Blind. It knows the world by sound, by the same vibrations a sculk sensor hears, so sneaking, wool and a thrown
 * snowball work on it as they do on the Warden. It climbs to what it heard and lashes a feeler at the spot, not at
 * whoever made the noise: after the feeler draws back there is most of a second to step away quietly. What it
 * catches it drags in and chews, until it is hurt enough to let go.
 */
public class Longlegs extends Monster implements VibrationSystem {
    private static final EntityDataAccessor<Integer> LOOK = SynchedEntityData.defineId(Longlegs.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> HELD = SynchedEntityData.defineId(Longlegs.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Boolean> LASHING = SynchedEntityData.defineId(Longlegs.class, EntityDataSerializers.BOOLEAN);
    private static final EntityDataAccessor<Vector3fc> AT = SynchedEntityData.defineId(Longlegs.class, EntityDataSerializers.VECTOR3);

    /** How far a feeler reaches, how long it draws back before it lands, and how close to the spot it catches. */
    public static final double REACH = 7;
    public static final int WINDUP = 16;
    private static final double CATCH = 1.6;
    /** The damage that makes it let go, and how long before it tries again. */
    private static final float LETS_GO = 7;

    private final VibrationSystem.Data vibrations = new VibrationSystem.Data();
    private final VibrationSystem.User ears = new Ears();
    private final DynamicGameEventListener<VibrationSystem.Listener> listener = new DynamicGameEventListener<>(new VibrationSystem.Listener(this));

    private Vec3 heard;
    private long forgets, rest;
    private int lashed;
    private float hurtSinceCatch;
    private List<BlockPos> way = List.of();
    private int step, stuck;

    // Client only.
    private Legs legs;
    private int lashAge, lashAgeWas;

    public Longlegs(EntityType<? extends Longlegs> type, Level level) {
        super(type, level);
        setNoGravity(true);
    }

    public static AttributeSupplier.Builder attributes() {
        return Monster.createMonsterAttributes().add(Attributes.MAX_HEALTH, 40).add(Attributes.ARMOR, 4)
                .add(Attributes.MOVEMENT_SPEED, 0.2).add(Attributes.ATTACK_DAMAGE, 5).add(Attributes.FOLLOW_RANGE, 32)
                .add(Attributes.KNOCKBACK_RESISTANCE, 0.8);
    }

    static boolean open(Level level, BlockPos p) {
        var state = level.getBlockState(p);
        return state.getFluidState().isEmpty() && state.getCollisionShape(level, p).isEmpty();
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(LOOK, random.nextInt());
        b.define(HELD, -1);
        b.define(LASHING, false);
        b.define(AT, new Vector3f());
    }

    public int look() { return entityData.get(LOOK); }
    public int heldId() { return entityData.get(HELD); }
    public boolean lashing() { return entityData.get(LASHING); }
    public Vec3 lashAt() { Vector3fc v = entityData.get(AT); return new Vec3(v.x(), v.y(), v.z()); }
    public float lashAge(float partial) { return lashAgeWas + (lashAge - lashAgeWas) * partial; }
    public Legs legs() { return legs; }

    @Override
    public void tick() {
        super.tick();
        if (level() instanceof ServerLevel level) {
            VibrationSystem.Ticker.tick(level, vibrations, ears);
            return;
        }
        // The seed comes over after the entity does.
        if (legs == null && tickCount > 1) legs = new Legs(look());
        if (legs != null && isAlive()) legs.tick(level(), middle(), new Vec3(getX() - xo, getY() - yo, getZ() - zo), tickCount);
        lashAgeWas = lashAge;
        lashAge = lashing() ? lashAge + 1 : 0;
    }

    public Vec3 middle() { return position().add(0, 0.45, 0); }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        long now = level.getGameTime();
        if (heldId() != -1) {
            chew(level, now);
            return;
        }
        if (lashing()) {
            if (++lashed >= WINDUP) land(level, now);
            setDeltaMovement(getDeltaMovement().scale(0.6));
            return;
        }
        // Anything that bumps into it, it knows about, however quiet.
        if (now >= rest && tickCount % 5 == 0) {
            for (LivingEntity near : level.getEntitiesOfClass(LivingEntity.class, getBoundingBox().inflate(0.8), this::edible)) hear(near.position().add(0, 0.5, 0), now);
        }
        if (heard != null && now > forgets) heard = null;
        if (heard != null && now >= rest && middle().distanceTo(heard) < REACH && sees(level, heard)) {
            entityData.set(AT, heard.toVector3f());
            entityData.set(LASHING, true);
            lashed = 0;
            playSound(SoundEvents.SCULK_CLICKING, 1.6f, 0.6f);
            return;
        }
        if (heard != null) {
            if (tickCount % 20 == 0 || step >= way.size()) route(level, BlockPos.containing(heard));
            drift(1);
        } else {
            if (step >= way.size() && random.nextInt(60) == 0) {
                BlockPos goal = blockPosition().offset(random.nextInt(25) - 12, random.nextInt(13) - 6, random.nextInt(25) - 12);
                if (level.isLoaded(goal) && open(level, goal)) route(level, goal);
            }
            drift(0.4);
        }
    }

    private void route(ServerLevel level, BlockPos to) {
        way = Climb.way(level, blockPosition(), to);
        step = 0;
        stuck = 0;
    }

    /** Along the way it has, at a share of its full speed. */
    private void drift(double share) {
        Vec3 want = Vec3.ZERO;
        if (step < way.size()) {
            Vec3 to = Vec3.atBottomCenterOf(way.get(step)).add(0, 0.05, 0).subtract(position());
            if (to.length() < 0.35) {
                step++;
                stuck = 0;
            } else if (++stuck > 40) {
                way = List.of();
            }
            // It pulls itself along in heaves, leg by leg.
            double heave = 0.75 + 0.25 * Math.sin(tickCount * 0.45);
            want = to.normalize().scale(getAttributeValue(Attributes.MOVEMENT_SPEED) * share * heave);
        }
        setDeltaMovement(getDeltaMovement().lerp(want, 0.35));
    }

    @Override
    public void travel(Vec3 input) {
        move(MoverType.SELF, getDeltaMovement());
    }

    @Override
    public boolean causeFallDamage(double distance, float multiplier, DamageSource source) { return false; }

    private boolean sees(ServerLevel level, Vec3 spot) {
        var hit = level.clip(new net.minecraft.world.level.ClipContext(middle(), spot, net.minecraft.world.level.ClipContext.Block.COLLIDER,
                net.minecraft.world.level.ClipContext.Fluid.NONE, this));
        return hit.getType() == net.minecraft.world.phys.HitResult.Type.MISS || hit.getLocation().distanceTo(spot) < 1.2;
    }

    private boolean edible(Entity e) {
        if (!(e instanceof LivingEntity living) || !living.isAlive() || e instanceof Longlegs || e instanceof ArmorStand) return false;
        if (e instanceof Player p) return !p.isCreative() && !p.isSpectator();
        // It doesn't take anybody's pet.
        return !(e instanceof TamableAnimal pet && pet.isTame());
    }

    private void land(ServerLevel level, long now) {
        Vec3 spot = lashAt();
        entityData.set(LASHING, false);
        heard = null;
        way = List.of();
        rest = now + 30;
        playSound(SoundEvents.SCULK_BLOCK_BREAK, 1.4f, 0.5f);
        LivingEntity caught = null;
        double near = CATCH;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(spot, spot).inflate(CATCH + 1), this::edible)) {
            double d = e.getBoundingBox().distanceToSqr(spot);
            if (Math.sqrt(d) < near) {
                near = Math.sqrt(d);
                caught = e;
            }
        }
        if (caught != null) {
            entityData.set(HELD, caught.getId());
            hurtSinceCatch = 0;
        }
    }

    private void chew(ServerLevel level, long now) {
        Entity e = level.getEntity(heldId());
        if (e == null || !edible(e) || e.distanceTo(this) > REACH + 4) {
            letGo(now);
            return;
        }
        Vec3 pull = middle().subtract(e.position().add(0, e.getBbHeight() / 2, 0));
        double far = pull.length();
        // It hauls itself after what it has, for whatever can't be dragged to it.
        setDeltaMovement(getDeltaMovement().lerp(far > 1.2 ? pull.normalize().scale(-0.08) : Vec3.ZERO, 0.3));
        // A tug toward the maw, weak enough to be fought.
        if (far > 1.2) {
            e.setDeltaMovement(e.getDeltaMovement().scale(0.5).add(pull.normalize().scale(Math.min(0.22, far * 0.08))));
            e.hurtMarked = true;
        }
        e.fallDistance = 0;
        if (far < 2.2 && tickCount % 20 == 0) {
            e.hurtServer(level, damageSources().mobAttack(this), (float) getAttributeValue(Attributes.ATTACK_DAMAGE));
            playSound(SoundEvents.SCULK_CATALYST_BREAK, 1f, 0.6f);
        }
    }

    private void letGo(long now) {
        entityData.set(HELD, -1);
        rest = now + 80;
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        float before = getHealth();
        boolean hurt = super.hurtServer(level, source, amount);
        if (hurt) {
            if (heldId() != -1 && (hurtSinceCatch += before - getHealth()) >= LETS_GO) letGo(level.getGameTime());
            if (source.getEntity() != null && heldId() == -1) hear(source.getEntity().position().add(0, 0.8, 0), level.getGameTime());
        }
        return hurt;
    }

    private void hear(Vec3 where, long now) {
        if (heard == null) playSound(SoundEvents.SCULK_CLICKING_STOP, 1.2f, 0.7f);
        heard = where;
        forgets = now + 160;
    }

    @Override protected SoundEvent getAmbientSound() { return SoundEvents.SCULK_BLOCK_SPREAD; }
    @Override protected SoundEvent getHurtSound(DamageSource source) { return SoundEvents.SCULK_BLOCK_HIT; }
    @Override protected SoundEvent getDeathSound() { return SoundEvents.SCULK_SHRIEKER_BREAK; }
    @Override public boolean dampensVibrations() { return true; }

    @Override public VibrationSystem.Data getVibrationData() { return vibrations; }
    @Override public VibrationSystem.User getVibrationUser() { return ears; }

    @Override
    public void updateDynamicGameEventListener(BiConsumer<DynamicGameEventListener<?>, ServerLevel> update) {
        if (level() instanceof ServerLevel level) update.accept(listener, level);
    }

    private final class Ears implements VibrationSystem.User {
        private final PositionSource source = new EntityPositionSource(Longlegs.this, 0.45f);

        @Override public int getListenerRadius() { return 24; }
        @Override public PositionSource getPositionSource() { return source; }

        @Override
        public boolean canReceiveVibration(ServerLevel level, BlockPos pos, Holder<GameEvent> event, GameEvent.Context context) {
            return isAlive() && heldId() == -1 && !lashing() && !(context.sourceEntity() instanceof Longlegs);
        }

        @Override
        public void onReceiveVibration(ServerLevel level, BlockPos pos, Holder<GameEvent> event, Entity source, Entity owner, float distance) {
            if (level.getGameTime() >= rest) hear(Vec3.atCenterOf(pos), level.getGameTime());
        }
    }
}
