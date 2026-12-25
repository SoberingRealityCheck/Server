package dev.elysium.sentry;

import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A round: a vanilla arrow flying flat that vanishes on whatever it hits, so walls stop it and shields block it.
 * Its damage type has no knockback and every round counts, ignoring the usual half second of immunity.
 */
public class Slug extends AbstractArrow {
    private static final ResourceKey<DamageType> DAMAGE =
            ResourceKey.create(Registries.DAMAGE_TYPE, ElysiumSentry.id("slug"));
    /** Forty-odd to a burst and the spray misses with many: caught in the open, about two hearts. */
    private static final float HIT = 0.11f;
    private static final DustParticleOptions TRAIL = new DustParticleOptions(0xffb020, 0.45f);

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
        // a short trail of vanilla particles: these show under any shader, whatever it does to the tracer itself
        Vec3 step = position().subtract(from);
        for (int i = 0; i < 2; i++) {
            Vec3 p = from.add(step.scale(i / 2.0));
            level().addParticle(TRAIL, p.x, p.y, p.z, 0, 0, 0);
        }
    }

    @Override protected boolean canHitEntity(Entity e) { return !Drone.isSpared(e) && super.canHitEntity(e); }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        if (!(level() instanceof ServerLevel level)) return;
        Entity e = hit.getEntity();
        e.invulnerableTime = 0;
        var type = level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(DAMAGE);
        e.hurtServer(level, new DamageSource(type, this, getOwner()), HIT);
        if (!(e instanceof Player)) sparks(level, hit.getLocation());    // on a player they would fill the screen
        discard();
    }

    private void sparks(ServerLevel level, Vec3 p) {
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, 2, 0.05, 0.05, 0.05, 0.4);
        level.sendParticles(ParticleTypes.CRIT, p.x, p.y, p.z, 1, 0.05, 0.05, 0.05, 0.2);
    }

    @Override
    protected void onHitBlock(BlockHitResult hit) {
        if (!(level() instanceof ServerLevel level)) return;
        Vec3 p = hit.getLocation();
        sparks(level, p);
        if (random.nextInt(5) == 0) playSound(getDefaultHitGroundSoundEvent(), 0.4f, 1.6f);    // thirty at once is a din
        discard();
    }
}
