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
import net.minecraft.world.entity.Mob;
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
 * A salvaged drone that works for one player. It hangs near their shoulder and fires on hostile mobs that fight them.
 * The item in its owner's inventory is the real thing and holds its health; this is only that item in the air. It is
 * never saved, and goes when the item does, so it can be neither lost nor doubled.
 */
public class PetDrone extends PathfinderMob {
    private static final EntityDataAccessor<Integer> LOOK = SynchedEntityData.defineId(PetDrone.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> TARGET = SynchedEntityData.defineId(PetDrone.class, EntityDataSerializers.INT);
    /** Health each round takes. They come in short bursts of BURST to twice that, less one. */
    private static final float DAMAGE = 2.5f, SPEED = 2.6f;
    private static final int BURST = 3;
    private static final double RANGE = 20;
    /** Ticks without its item before it goes: long enough to move the item about in a menu. */
    private static final int ADRIFT = 30;

    private UUID owner, link;
    private LivingEntity foe;
    private double bearing, out = 1.6, height = 2.0;
    private int shift, reload, rounds, adrift;

    public PetDrone(EntityType<? extends PetDrone> type, Level level) {
        super(type, level);
        setNoGravity(true);
        setPersistenceRequired();
    }

    public static AttributeSupplier.Builder attributes() {
        return PathfinderMob.createMobAttributes().add(Attributes.MAX_HEALTH, 24).add(Attributes.ARMOR, 4);
    }

    void claim(Player player, UUID item, int look, float healthShare) {
        owner = player.getUUID();
        link = item;
        entityData.set(LOOK, look);
        setHealth(Math.max(1, getMaxHealth() * healthShare));
    }

    public UUID ownerId() { return owner; }
    /** Which item it came out of; null for one saved before the item stayed with its owner. */
    UUID link() { return link; }

    @Override public boolean shouldBeSaved() { return link == null && super.shouldBeSaved(); }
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
        if (player == null) {
            if (link != null) discard();                       // its item left with its owner, and brings it back
            setDeltaMovement(getDeltaMovement().scale(0.8));
            return;
        }
        if (player.level() != level) return;                   // recall() brings it to them
        if (link == null) {
            pack(player, false);
            return;
        }
        ItemStack item = PetDroneItem.find(player, link);
        if (!item.isEmpty()) {
            adrift = 0;
            PetDroneItem.wear(item, getHealth() / getMaxHealth());
        } else if (++adrift > ADRIFT) {
            vanish();
            return;
        }
        follow(player);
        // looking round for whoever is after its owner is dear, so not every tick
        if (tickCount % 5 == 0) foe = pick(player);
        else if (!fair(foe)) foe = null;
        LivingEntity target = foe;
        entityData.set(TARGET, target == null ? -1 : target.getId());
        if (reload > 0) reload--;
        Vec3 look = target != null ? target.position() : mending(player) ? player.position()
                : player.position().add(player.getLookAngle().scale(6));
        float yaw = (float) Math.toDegrees(Math.atan2(getX() - look.x, look.z - getZ()));
        setYRot(net.minecraft.util.Mth.approachDegrees(getYRot(), yaw, 9));
        yBodyRot = yHeadRot = getYRot();
        if (target == null) rounds = 0;
        else if (rounds > 0) {
            if (tickCount % 2 == 0) {
                fire(level, target);
                if (--rounds == 0) reload = 18 + random.nextInt(16);
            }
        } else if (reload == 0) rounds = BURST + random.nextInt(BURST);
    }

    /**
     * Run from the server tick, so it still happens once this drone's chunk stops ticking: when an owner has teleported
     * far off or changed worlds it goes, and its item sends it out again beside them.
     */
    void recall() {
        if (owner == null || isRemoved()) return;
        ServerPlayer player = ((ServerLevel) level()).getServer().getPlayerList().getPlayer(owner);
        if (player == null ? link != null : player.level() != level() || distanceToSqr(player) > 64 * 64) {
            if (link != null) discard();
            else if (player.isAlive()) pack(player, false);
        }
    }

    private boolean mending(Player player) {
        return getHealth() < getMaxHealth()
                && (player.getMainHandItem().is(ElysiumSentry.REPAIR) || player.getOffhandItem().is(ElysiumSentry.REPAIR));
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
        // hurt, and its owner is holding out something to mend it with: come round to where they can reach it
        if (mending(player)) {
            bearing = Math.toRadians(player.getYRot() + 90);
            out = 1.8;
            height = 1.3;
            shift = Math.min(shift, 10);
        }
        Vec3 gap = home.add(Math.cos(bearing) * out, height, Math.sin(bearing) * out).subtract(position());
        double cruise = Math.min(0.8, gap.length() * 0.18);
        setDeltaMovement(gap.length() < 0.2 ? getDeltaMovement().scale(0.7)
                : getDeltaMovement().lerp(gap.normalize().scale(cruise), 0.2));
        noPhysics = !level().noCollision(this);                // wedged in terrain: slip through it to its owner
    }

    private boolean fair(LivingEntity who) {
        return who != null && who.isAlive() && who instanceof Enemy && !Drone.isMachineFriend(who)
                && who.distanceToSqr(this) < RANGE * RANGE && hasLineOfSight(who);
    }

    /**
     * Only hostile mobs, and only ones in a fight with the owner: who hit them, who they hit, then the nearest that is
     * after them. Never players, pets or animals.
     */
    private LivingEntity pick(Player owner) {
        for (LivingEntity who : new LivingEntity[] {owner.getLastHurtByMob(), owner.getLastHurtMob()}) {
            if (fair(who)) return who;
        }
        return level().getEntitiesOfClass(Mob.class, getBoundingBox().inflate(RANGE), m -> m.getTarget() == owner && fair(m))
                .stream().min(java.util.Comparator.comparingDouble(this::distanceToSqr)).orElse(null);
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

    /** Called back, or its item is gone. */
    void vanish() {
        if (level() instanceof ServerLevel level)
            level.sendParticles(ParticleTypes.ELECTRIC_SPARK, getX(), getY() + 0.2, getZ(), 10, 0.15, 0.1, 0.15, 0.25);
        playSound(ElysiumSentry.LOST, 0.8f, 1.5f);
        discard();
    }

    /**
     * One from before its item stayed in the inventory: turn it into that item, with its owner if there is room.
     * A dropped one never despawns.
     */
    private void pack(ServerPlayer player, boolean downed) {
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
            if (player instanceof ServerPlayer server) {
                PetDroneItem.setOut(PetDroneItem.find(server, link), false);
                vanish();
            }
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
            ItemStack item = player == null ? ItemStack.EMPTY : PetDroneItem.find(player, link);
            if (link == null) pack(player, true);
            else {
                PetDroneItem.wear(item, 0);
                PetDroneItem.setOut(item, false);
                discard();
            }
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
