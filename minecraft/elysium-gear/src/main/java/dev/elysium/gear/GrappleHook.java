package dev.elysium.gear;

import dev.elysium.gear.mixin.FloatCounterAccessor;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

/**
 * The anchor at the far end of the rope. Player movement belongs to the client, so the swinging happens there
 * (client/Reel); the server keeps the rope alive and protects the fall.
 */
public class GrappleHook extends Entity {
    private static final EntityDataAccessor<Integer> OWNER = SynchedEntityData.defineId(GrappleHook.class, EntityDataSerializers.INT);
    /** Set when the hook caught just under a lip: the way over it, as a horizontal direction, else -1. */
    private static final EntityDataAccessor<Integer> LEDGE = SynchedEntityData.defineId(GrappleHook.class, EntityDataSerializers.INT);
    /** Ticks the hook takes to fly out; the pull starts when it lands. */
    public static final int TRAVEL = 4;
    /** The rope lets go on its own after this long: enough to reel in from full range with a swing on the way. */
    private static final int LIFE = 150;
    private Vec3 launch;

    public GrappleHook(EntityType<? extends GrappleHook> type, Level level) {
        super(type, level);
        noPhysics = true;
    }

    /** Where the climb started: firing again from the rope keeps it, so letting go high up still doesn't hurt. */
    Vec3 launch() { return launch; }

    void attach(Player owner, Vec3 from, Vec3 at, int ledge) {
        setPos(at);
        launch = from;
        entityData.set(LEDGE, ledge);
        entityData.set(OWNER, owner.getId());
    }

    public Player owner() {
        return level().getEntity(entityData.get(OWNER)) instanceof Player p ? p : null;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        b.define(OWNER, -1);
        b.define(LEDGE, -1);
    }

    public Direction ledge() {
        int d = entityData.get(LEDGE);
        return d < 0 ? null : Direction.from2DDataValue(d);
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel)) return;
        Player p = owner();
        // the client lets go (jump, sneak, looking away) with a ReleasePayload; these are the backstops
        if (p == null || !p.isAlive() || p.isPassenger() || tickCount > LIFE
                || p.distanceToSqr(position()) > (GrapplingHookItem.RANGE + 16) * (GrapplingHookItem.RANGE + 16)
                || !(p.getMainHandItem().is(ElysiumGear.GRAPPLING_HOOK) || p.getOffhandItem().is(ElysiumGear.GRAPPLING_HOOK))) {
            discard();
            return;
        }
        // the same fall protection as a wind charge (nothing above the launch point hurts) and no floating kick
        p.setIgnoreFallDamageFromCurrentImpulse(true, launch);
        p.fallDistance = 0;
        ((FloatCounterAccessor) ((ServerPlayer) p).connection).elysium$setFloatingTicks(0);
    }

    @Override public boolean hurtServer(ServerLevel level, DamageSource source, float amount) { return false; }
    @Override protected void readAdditionalSaveData(ValueInput in) {}
    @Override protected void addAdditionalSaveData(ValueOutput out) {}
}
