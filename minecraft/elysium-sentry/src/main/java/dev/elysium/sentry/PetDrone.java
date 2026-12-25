package dev.elysium.sentry;

import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * A salvaged drone that works for one player. It hangs near their shoulder, takes potshots at hostile mobs they
 * fight, and can't be lost: shot down or left behind, it goes back to being an item in their inventory.
 */
public class PetDrone extends PathfinderMob {
    private static final EntityDataAccessor<Integer> LOOK = SynchedEntityData.defineId(PetDrone.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> TARGET = SynchedEntityData.defineId(PetDrone.class, EntityDataSerializers.INT);
    private static final float DAMAGE = 2, SPEED = 2.2f;
    private static final double RANGE = 16;

    private UUID owner;
    private double bearing, out = 1.6, height = 2.0;
    private int shift, reload;

    public PetDrone(EntityType<? extends PetDrone> type, Level level) {
        super(type, level);
        setNoGravity(true);
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder attributes() {
        return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 24).add(Attributes.ARMOR, 4);
    }

    void claim(Player player, int look, float healthShare) {
        owner = player.getUUID();
        entityData.set(LOOK, look);
        setHealth(Math.max(1, getMaxHealth() * healthShare));
    }

    public UUID ownerId() { return owner; }
    public int look() { return entityData.get(LOOK); }
    public int aimId() { return entityData.get(TARGET); }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder b) {
        super.defineSynchedData(b);
        b.define(LOOK, 0);
        b.define(TARGET, -1);
    }

    @Override
    protected void customServerAiStep(ServerLevel level) {
        if (owner == null) return;
        ServerPlayer player = level.getServer().getPlayerList().getPlayer(owner);
        if (player == null) {                                  // owner offline: wait where it is
            setDeltaMovement(getDeltaMovement().scale(0.8));
            return;
        }
        if (player.level() != level) return;                   // recall() brings it to them
        follow(player);
        LivingEntity target = pick(player);
        entityData.set(TARGET, target == null ? -1 : target.getId());
        if (reload > 0) reload--;
        Vec3 look = target != null ? target.position() : player.position().add(player.getLookAngle().scale(6));
        float yaw = (float) Math.toDegrees(Math.atan2(getX() - look.x, look.z - getZ()));
        setYRot(net.minecraft.util.Mth.approachDegrees(getYRot(), yaw, 9));
        yBodyRot = yHeadRot = getYRot();
        if (target != null && reload == 0) {
            fire(level, target);
            reload = 25 + random.nextInt(16);
        }
    }

    /**
     * Run from the server tick, so it still happens once this drone's chunk stops ticking: an owner who respawned or
     * teleported far off gets it back as an item instead of leaving it behind.
     */
    void recall() {
        if (owner == null || isRemoved()) return;
        ServerPlayer player = ((ServerLevel) level()).getServer().getPlayerList().getPlayer(owner);
        if (player != null && player.isAlive() && (player.level() != level() || distanceToSqr(player) > 64 * 64))
            pack(player, false);
    }

    private void follow(Player player) {
        Vec3 home = player.position();
        if (distanceToSqr(home) > 24 * 24) {                   // a glide or a teleport: catch up at once
            snapTo(home.x, home.y + 2, home.z, getYRot(), 0);
            setDeltaMovement(Vec3.ZERO);
            return;
        }
        if (--shift <= 0) {
            shift = 40 + random.nextInt(60);
            // behind one shoulder or the other, out of the way of the view
            double behind = Math.toRadians(player.getYRot() - 90);
            bearing = behind + (random.nextBoolean() ? 1 : -1) * (0.4 + random.nextDouble() * 0.6);
            out = 1.4 + random.nextDouble() * 1.2;
            height = 1.7 + random.nextDouble() * 0.9;
        }
        Vec3 gap = home.add(Math.cos(bearing) * out, height, Math.sin(bearing) * out).subtract(position());
        double cruise = Math.min(0.8, gap.length() * 0.18);
        setDeltaMovement(gap.length() < 0.2 ? getDeltaMovement().scale(0.7)
                : getDeltaMovement().lerp(gap.normalize().scale(cruise), 0.2));
        noPhysics = !level().noCollision(this);                // wedged in terrain: slip through it to its owner
    }

    /** Only hostile mobs, and only ones in a fight with the owner. Never players, pets or animals. */
    private LivingEntity pick(Player owner) {
        for (LivingEntity who : new LivingEntity[] {owner.getLastHurtByMob(), owner.getLastHurtMob()}) {
            if (who != null && who.isAlive() && who instanceof Enemy && !Drone.isMachineFriend(who)
                    && who.distanceToSqr(this) < RANGE * RANGE && hasLineOfSight(who)) return who;
        }
        return null;
    }

    private void fire(ServerLevel level, LivingEntity target) {
        Vec3 from = position().add(0, getBbHeight() / 2, 0);
        Vec3 aim = target.getBoundingBox().getCenter().subtract(from);
        Slug slug = new Slug(ElysiumSentry.SLUG, level);
        slug.setOwner(this);
        slug.friendly(DAMAGE);
        slug.setPos(from.x, from.y, from.z);
        slug.shoot(aim.x, aim.y, aim.z, SPEED, 2);
        level.addFreshEntity(slug);
        playSound(ElysiumSentry.FIRE, 0.4f, 1.6f + random.nextFloat() * 0.2f);
    }

    /** Back into an item, in the owner's inventory if there is room. A dropped one never despawns. */
    void pack(ServerPlayer player, boolean downed) {
        ItemStack stack = PetDroneItem.pack(this, downed);
        if (player == null || !player.getInventory().add(stack)) {
            ItemEntity drop = new ItemEntity(level(), getX(), getY(), getZ(), stack);
            drop.setUnlimitedLifetime();
            level().addFreshEntity(drop);
        }
        discard();
    }

    @Override
    public InteractionResult mobInteract(Player player, InteractionHand hand) {
        if (!player.getUUID().equals(owner)) return InteractionResult.PASS;
        ItemStack held = player.getItemInHand(hand);
        if (held.is(ElysiumSentry.REPAIR) && getHealth() < getMaxHealth()) {
            if (!level().isClientSide()) {
                heal(8);
                held.consume(1, player);
                playSound(SoundEvents.ANVIL_USE, 0.4f, 1.6f + random.nextFloat() * 0.2f);
                ((ServerLevel) level()).sendParticles(ParticleTypes.HAPPY_VILLAGER, getX(), getY() + 0.5, getZ(),
                        6, 0.3, 0.3, 0.3, 0);
            }
            return InteractionResult.SUCCESS;
        }
        if (player.isShiftKeyDown() && held.isEmpty()) {
            if (player instanceof ServerPlayer server) pack(server, false);
            return InteractionResult.SUCCESS;
        }
        return InteractionResult.PASS;
    }

    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float amount) {
        // its owner can't hurt it, and a lethal hit only knocks it out
        if (source.getEntity() != null && source.getEntity().getUUID().equals(owner)) return false;
        if (amount >= getHealth() && owner != null) {
            level.sendParticles(ParticleTypes.LARGE_SMOKE, getX(), getY() + 0.4, getZ(), 12, 0.2, 0.2, 0.2, 0.02);
            playSound(ElysiumSentry.DEATH, 1f, 1.5f);
            ServerPlayer player = level.getServer().getPlayerList().getPlayer(owner);
            if (player != null) player.sendOverlayMessage(Component.translatable("message.elysium_sentry.pet_downed"));
            pack(player, true);
            return true;
        }
        return super.hurtServer(level, source, amount);
    }

    /** Arrows fly past it, so it never soaks up its owner's shot from over their shoulder. */
    @Override public boolean canBeHitByProjectile() { return false; }
    @Override public boolean canBeLeashed() { return false; }
    @Override protected double getDefaultGravity() { return 0; }
    @Override public boolean causeFallDamage(double distance, float multiplier, DamageSource source) { return false; }
    @Override protected void checkFallDamage(double y, boolean onGround, BlockState state, BlockPos pos) {}
    @Override protected SoundEvent getAmbientSound() { return ElysiumSentry.IDLE; }
    @Override protected SoundEvent getHurtSound(DamageSource source) { return ElysiumSentry.HURT; }
    @Override public int getAmbientSoundInterval() { return 500; }
    @Override protected float getSoundVolume() { return 0.3f; }

    @Override
    protected void addAdditionalSaveData(ValueOutput out) {
        super.addAdditionalSaveData(out);
        out.putInt("Look", look());
        if (owner != null) out.putString("Owner", owner.toString());
    }

    @Override
    protected void readAdditionalSaveData(ValueInput in) {
        super.readAdditionalSaveData(in);
        entityData.set(LOOK, in.getIntOr("Look", random.nextInt()));
        owner = in.getString("Owner").map(UUID::fromString).orElse(null);
    }
}
