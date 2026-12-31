package dev.elysium.robots;

import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/** A piece of a machine that is hit, used or stood on by itself. It is nowhere of its own: both sides ask its body where it is. */
public class Part extends Entity {
    public interface Body {
        /** The middle of the bottom of a piece, or null while there is none. */
        Vec3 partAt(int index);
        default boolean partHurt(ServerLevel level, int index, DamageSource source, float amount) { return false; }
        default InteractionResult partUse(Player player, int index) { return InteractionResult.PASS; }
        /** To be stood on, from above only. */
        default boolean floor(int index) { return false; }
    }

    private static final EntityDataAccessor<Integer> BODY = SynchedEntityData.defineId(Part.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> INDEX = SynchedEntityData.defineId(Part.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> WIDE = SynchedEntityData.defineId(Part.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Float> TALL = SynchedEntityData.defineId(Part.class, EntityDataSerializers.FLOAT);

    public Part(EntityType<? extends Part> type, Level level) {
        super(type, level);
        noPhysics = true;
        setNoGravity(true);
    }

    /** Makes sure of one piece; called every tick by its body, on the server. */
    static Part keep(Part was, Entity body, int index, float wide, float tall) {
        if (was != null && !was.isRemoved()) return was;
        Vec3 at = ((Body) body).partAt(index);
        if (at == null) return null;
        Part p = new Part(NextRobots.PART, body.level());
        p.entityData.set(BODY, body.getId());
        p.entityData.set(INDEX, index);
        p.entityData.set(WIDE, wide);
        p.entityData.set(TALL, tall);
        p.snapTo(at.x, at.y, at.z);
        body.level().addFreshEntity(p);
        return p;
    }

    public Body body() { return level().getEntity(entityData.get(BODY)) instanceof Body b ? b : null; }
    public int index() { return entityData.get(INDEX); }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(BODY, -1);
        b.define(INDEX, 0);
        b.define(WIDE, 1f);
        b.define(TALL, 1f);
    }

    @Override public EntityDimensions getDimensions(Pose pose) { return EntityDimensions.fixed(entityData.get(WIDE), entityData.get(TALL)); }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (WIDE.equals(key) || TALL.equals(key)) refreshDimensions();
    }

    @Override
    public void tick() {
        xo = getX(); yo = getY(); zo = getZ();
        Body b = body();
        if (b == null || !((Entity) b).isAlive()) {
            if (!level().isClientSide()) discard();
            return;
        }
        Vec3 at = b.partAt(index());
        if (at != null) setPos(at);
        else if (!level().isClientSide()) discard();
    }

    @Override public boolean hurtServer(ServerLevel level, DamageSource source, float amount) { return body() instanceof Body b && b.partHurt(level, index(), source, amount); }
    @Override public InteractionResult interact(Player player, InteractionHand hand, Vec3 at) { return body() instanceof Body b ? b.partUse(player, index()) : InteractionResult.PASS; }
    @Override public boolean isPickable() { return true; }
    /** A player's own game says where they stand on a heaving floor; were the server to check it against its own, a little ahead, it would pull them back. */
    @Override public boolean canBeCollidedWith(Entity other) { return other instanceof LivingEntity && body() instanceof Body b && b.floor(index()) && (level().isClientSide() || !(other instanceof Player)) && other.getY() >= getBoundingBox().maxY - 0.4; }
    @Override public boolean shouldBeSaved() { return false; }
    @Override public boolean isPushedByFluid() { return false; }
    @Override public Vec3 getDismountLocationForPassenger(LivingEntity who) { return position().add(0, getBbHeight() + 0.05, 0); }
    @Override protected void readAdditionalSaveData(ValueInput in) { }
    @Override protected void addAdditionalSaveData(ValueOutput out) { }
}
