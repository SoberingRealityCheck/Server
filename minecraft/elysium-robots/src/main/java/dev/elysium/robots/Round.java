package dev.elysium.robots;

import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.damagesource.DamageSource;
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

/** A machine-gun round, as the gun drones fire: flat and fast, gone on whatever it hits, stopped by walls and shields. */
public class Round extends AbstractArrow {
    /** What one is worth. Only every third to land does harm, for all three, or armour would wear away by the round. */
    private static final float HIT = 0.8f;
    static final int BLOW = 3;
    private boolean spent;

    public Round(EntityType<? extends Round> type, Level level) {
        super(type, level);
        pickup = Pickup.DISALLOWED;
    }

    @Override protected double getDefaultGravity() { return 0; }
    @Override protected ItemStack getDefaultPickupItem() { return new ItemStack(Items.IRON_NUGGET); }
    @Override protected SoundEvent getDefaultHitGroundSoundEvent() { return SoundEvents.CHAIN_HIT; }
    @Override protected boolean canHitEntity(Entity e) { return Machine.fair(e) && super.canHitEntity(e); }
    public boolean spent() { return spent; }

    @Override
    public void tick() {
        super.tick();
        if (level().isClientSide()) spent |= isInGround();
        else if (tickCount > 30) discard();
    }

    @Override
    protected void onHitEntity(EntityHitResult hit) {
        if (!(level() instanceof ServerLevel level)) return;
        Entity e = hit.getEntity();
        if (getOwner() instanceof Machine gun) {
            if (gun.counted()) {
                e.invulnerableTime = 0;
                if (e.hurtServer(level, new DamageSource(ElysiumRobots.damage(level, "round"), this, gun), HIT * BLOW)) gun.landed(HIT * BLOW);
            }
        }
        if (!(e instanceof Player)) sparks(level, hit.getLocation());
        discard();
    }

    private void sparks(ServerLevel level, Vec3 p) {
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, p.x, p.y, p.z, 2, 0.05, 0.05, 0.05, 0.4);
        level.sendParticles(ParticleTypes.CRIT, p.x, p.y, p.z, 1, 0.05, 0.05, 0.05, 0.2);
    }

    @Override
    protected void onHitBlock(BlockHitResult hit) {
        spent = true;
        if (!(level() instanceof ServerLevel level)) return;
        sparks(level, hit.getLocation());
        if (random.nextInt(4) == 0) playSound(getDefaultHitGroundSoundEvent(), 0.5f, 1.5f);
        discard();
    }
}
