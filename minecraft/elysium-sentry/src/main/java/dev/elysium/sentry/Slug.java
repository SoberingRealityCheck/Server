package dev.elysium.sentry;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A laser bolt: a vanilla arrow flying flat that vanishes on whatever it hits, so walls stop it and shields block it.
 * Its damage type has no knockback and ignores the usual half second of immunity.
 */
public class Slug extends AbstractArrow {
    private static final ResourceKey<DamageType> DAMAGE =
            ResourceKey.create(Registries.DAMAGE_TYPE, ElysiumSentry.id("slug"));
    /** Health a guard's round is worth: a whole burst leaves someone unarmored who stands still in the open dead or nearly so. */
    private static final float HIT = 0.5f;
    /**
     * Only every fourth round to land does harm, for all four. Armor wears by the hit, however small, so counting each
     * round would eat a set of iron in little over a minute.
     */
    private static final int BLOW = 4;

    /** Client only: set once it has hit something, so it is not drawn stuck there until the server removes it. */
    private boolean spent;
    /** Client only: set once this round has been heard going by. */
    private boolean whizzed;

    /** Set for a pet drone's rounds: they hit this hard, and only hostile mobs. Zero for a guard's. */
    private float friendly;

    void friendly(float damage) { friendly = damage; }

    public Slug(EntityType<? extends Slug> type, Level level) {
        super(type, level);
        pickup = Pickup.DISALLOWED;
    }

    @Override protected double getDefaultGravity() { return 0; }
    @Override protected ItemStack getDefaultPickupItem() { return new ItemStack(Items.IRON_NUGGET); }
    @Override protected SoundEvent getDefaultHitGroundSoundEvent() { return SoundEvents.CHAIN_HIT; }

    @Override
    public void tick() {
        Vec3 from = position();
        super.tick();
        if (!level().isClientSide()) {
            if (tickCount > 40) discard();
            return;
        }
        if (isInGround()) spent = true;
        whiz(from, position());
    }

    /**
     * A round passing close cracks by your ear, so fire from behind is noticed. Only some rounds sound, or a
     * burst would be a roar.
     */
    private void whiz(Vec3 from, Vec3 to) {
        if (whizzed || getId() % 3 != 0 || tickCount < 2) return;
        for (Player p : level().players()) {
            if (!p.isLocalPlayer()) continue;
            Vec3 ear = p.getEyePosition(), path = to.subtract(from);
            double t = Math.clamp(ear.subtract(from).dot(path) / Math.max(1e-6, path.lengthSqr()), 0, 1);
            Vec3 near = from.add(path.scale(t));
            if (near.distanceToSqr(ear) > 6) continue;
            whizzed = true;
            level().playLocalSound(near.x, near.y, near.z, SoundEvents.ARROW_SHOOT, SoundSource.HOSTILE,
                    0.35f, 1.8f + random.nextFloat() * 0.2f, false);
        }
    }

    public boolean spent() { return spent; }

    @Override protected boolean canHitEntity(Entity e) {
        boolean fair = friendly > 0 ? e instanceof Enemy && !Drone.isMachineFriend(e) : Drone.mayShoot(e);
        return fair && super.canHitEntity(e);
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        if (!(level() instanceof ServerLevel level)) return;
        Entity e = hit.getEntity();
        if (friendly > 0) {
            // neither stopped by the half second of immunity nor using it up, or it would blunt its owner's own blows
            int immune = e.invulnerableTime;
            e.invulnerableTime = 0;
            // dealt in its owner's name: the kill, its experience and its drops are theirs, and the mob goes for them.
            // Blamed on the drone, a mob would stand under it for good, looking up
            Entity by = getOwner();
            if (by instanceof PetDrone pet && pet.ownerId() != null && level.getPlayerByUUID(pet.ownerId()) instanceof Player owner)
                by = owner;
            e.hurtServer(level, new DamageSource(type(level), this, by), friendly);
            e.invulnerableTime = immune;
            sparks(level, hit.getLocation());
            discard();
            return;
        }
        if (!(getOwner() instanceof Drone gun) || gun.landed(BLOW)) {
            e.invulnerableTime = 0;
            e.hurtServer(level, new DamageSource(type(level), this, getOwner()), HIT * BLOW);
        }
        if (!(e instanceof Player)) sparks(level, hit.getLocation());    // on a player they would fill the screen
        discard();
    }

    private static net.minecraft.core.Holder<DamageType> type(ServerLevel level) {
        return level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(DAMAGE);
    }

    private void sparks(ServerLevel level, Vec3 p) {
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, 2, 0.05, 0.05, 0.05, 0.4);
        level.sendParticles(ParticleTypes.CRIT, p.x, p.y, p.z, 1, 0.05, 0.05, 0.05, 0.2);
    }

    @Override
    protected void onHitBlock(BlockHitResult hit) {
        if (!(level() instanceof ServerLevel level)) {
            spent = true;
            return;
        }
        Vec3 p = hit.getLocation();
        sparks(level, p);
        if (random.nextInt(5) == 0) playSound(getDefaultHitGroundSoundEvent(), 0.4f, 1.6f);    // thirty at once is a din
        discard();
    }
}
