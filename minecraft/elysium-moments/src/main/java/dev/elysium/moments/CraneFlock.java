package dev.elysium.moments;

import net.minecraft.core.BlockPos;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * Hundreds of sandhill cranes on their night roost, as a single entity. The server keeps the hour they came and the moment they
 * leave; each player's game draws the birds from that (client.FlockRenderer), standing in the shallows or on the wing.
 */
public class CraneFlock extends Entity {
    /** As the time of leaving: they have not left. */
    public static final long STAYING = Long.MAX_VALUE;
    static final double LASTS = 62;                                       // seconds from the first bird up to the last out of sight

    private static final EntityDataAccessor<Integer> SEED = SynchedEntityData.defineId(CraneFlock.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> COUNT = SynchedEntityData.defineId(CraneFlock.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<BlockPos> ROOST = SynchedEntityData.defineId(CraneFlock.class, EntityDataSerializers.BLOCK_POS);
    private static final EntityDataAccessor<Long> CAME = SynchedEntityData.defineId(CraneFlock.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Long> LEAVES = SynchedEntityData.defineId(CraneFlock.class, EntityDataSerializers.LONG);

    /** On most mornings they go a skein at a time over this many seconds; 0 when the whole roost goes up at once. */
    private static final EntityDataAccessor<Float> DRIFT = SynchedEntityData.defineId(CraneFlock.class, EntityDataSerializers.FLOAT);
    /** When whoever was still standing on such a morning was put up. */
    private static final EntityDataAccessor<Long> FLUSHED = SynchedEntityData.defineId(CraneFlock.class, EntityDataSerializers.LONG);

    private Flight flight;
    private int murmur = 20;
    /** For the client's renderer: what it worked out about each bird. */
    public Object drawn;

    public CraneFlock(EntityType<? extends CraneFlock> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(SEED, 0);
        b.define(COUNT, 0);
        b.define(ROOST, BlockPos.ZERO);
        b.define(CAME, 0L);
        b.define(LEAVES, STAYING);
        b.define(DRIFT, 0f);
        b.define(FLUSHED, STAYING);
    }

    /** Puts a flock on a roost. arriving: it comes in over the next minute and a half; else it has been there for hours. */
    static CraneFlock place(ServerLevel level, BlockPos at, int count, boolean arriving) {
        CraneFlock f = new CraneFlock(ElysiumMoments.CRANE_FLOCK, level);
        f.setPos(Vec3.atBottomCenterOf(at));
        f.entityData.set(SEED, level.getRandom().nextInt());
        f.entityData.set(COUNT, count);
        f.entityData.set(ROOST, at);
        f.entityData.set(CAME, level.getGameTime() - (arriving ? 0 : 100000));
        f.addTag(Country.TAG);
        return level.addFreshEntity(f) ? f : null;
    }

    /** The birds' ways, or null until the seed has arrived. */
    public Flight flight() {
        int seed = entityData.get(SEED), count = entityData.get(COUNT);
        if (count == 0) return null;
        if (flight == null || flight.seed != seed || flight.count != count) flight = new Flight(seed, count);
        return flight;
    }

    public Vec3 roost() { return Vec3.atBottomCenterOf(entityData.get(ROOST)); }
    /** Seconds since the first came in sight, and since the first left (negative before). */
    public double here(float partial) { return (level().getGameTime() - entityData.get(CAME) + partial) / 20.0; }
    public double gone(float partial) { return staying() ? -1 : (level().getGameTime() - entityData.get(LEAVES) + partial) / 20.0; }
    public boolean staying() { return entityData.get(LEAVES) == STAYING; }

    /** Seconds a bird has been in the air, negative while it stands. leaves: its place in the wave when all go at once. */
    public double up(int bird, double leaves, double gone) {
        float drift = entityData.get(DRIFT);
        if (gone < 0 || drift == 0) return gone < 0 ? -1 : gone - leaves;
        double own = leaves + flight.unit(bird / Flight.SKEIN, 60) * drift;
        long flushed = entityData.get(FLUSHED);
        return gone - (flushed == STAYING ? own : Math.min(own, (flushed - entityData.get(LEAVES)) / 20.0 + leaves));
    }

    /** An ordinary morning: skein after skein, without any stir. */
    void drift(float seconds) {
        if (!staying()) return;
        entityData.set(DRIFT, seconds);
        entityData.set(LEAVES, level().getGameTime() + 10);
    }

    /** All that are still here go up together. */
    void leave() {
        if (!(level() instanceof ServerLevel level)) return;
        if (staying()) entityData.set(LEAVES, level.getGameTime() + 10);
        else if (entityData.get(DRIFT) > 0 && entityData.get(FLUSHED) == STAYING) entityData.set(FLUSHED, level.getGameTime() + 10);
        else return;
        Sounds.play(level, position().add(0, 3, 0), Sounds.LIFTOFF, 0.97f + random.nextFloat() * 0.06f);
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level) || flight() == null) return;
        if (staying()) {
            if (--murmur <= 0) {
                Sounds.play(level, position().add(0, 2, 0), Sounds.ROOST, 0.95f + random.nextFloat() * 0.1f);
                murmur = 130 + random.nextInt(90);
            }
            if (startled(level)) leave();
            return;
        }
        double s = gone(0);
        float drift = entityData.get(DRIFT);
        if (drift > 0) {
            if (s < drift && startled(level)) leave();
            if (s < drift && random.nextInt(170) == 0) Sounds.play(level, position().add(0, 6, 0), Sounds.CRANE, 0.93f + random.nextFloat() * 0.14f);
            if (s > LASTS + drift) discard();
            return;
        }
        setPos(roost().add(flight.middle(s)));
        if (s > 6 && random.nextInt(26) == 0)
            Sounds.play(level, roost().add(flight.leaving(random.nextInt(flight.count), Vec3.ZERO, s - 4)), Sounds.CRANE, 0.93f + random.nextFloat() * 0.14f);
        if (s > LASTS) discard();
    }

    private boolean startled(ServerLevel level) {
        if (tickCount % 5 == 0) for (ServerPlayer p : level.players()) {
            if (p.isSpectator()) continue;
            double keep = p.isShiftKeyDown() ? 5 : p.isSprinting() || p.isPassenger() || p.isFallFlying() ? 27 : 15;
            if (Math.abs(p.getY() - getY()) < 30 && nearest(p.position()) < keep) return true;
        }
        return false;
    }

    /** To the nearest bird still standing. */
    private double nearest(Vec3 to) {
        double best = 1e9, gone = gone(0);
        for (int i = 0; i < flight.count; i += 3) if (up(i, 0, gone) <= 0) best = Math.min(best, roost().add(flight.place(i, 0)).subtract(to).horizontalDistance());
        return best;
    }

    @Override public boolean hurtServer(ServerLevel level, DamageSource source, float damage) { leave(); return false; }
    @Override public boolean isPickable() { return false; }
    @Override public boolean isPushable() { return false; }
    @Override public boolean shouldRenderAtSqrDistance(double distance) { return distance < 420 * 420; }
    @Override protected void readAdditionalSaveData(ValueInput in) {}
    @Override protected void addAdditionalSaveData(ValueOutput out) {}
}
