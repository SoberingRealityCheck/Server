package dev.elysium.thermal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * A thrown core. It is a vanilla snowball entity carrying our item, so clients need no new entity or
 * renderer. It hurts nothing and breaks nothing; where it lands it only opens a column.
 */
public class ThrownCore extends Snowball {
    public ThrownCore(Level level, LivingEntity owner, ItemStack stack) {
        super(level, owner, stack);
    }

    @Override
    protected Item getDefaultItem() { return ElysiumThermal.CORE; }

    /** A few blue sparks behind it, so you can follow the throw and see where the column will stand. */
    @Override
    public void tick() {
        super.tick();
        if (level() instanceof net.minecraft.server.level.ServerLevel level && !isRemoved()) {
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.SOUL_FIRE_FLAME, getX(), getY(), getZ(),
                    1 + random.nextInt(2), 0.06, 0.06, 0.06, 0.01);
        }
    }

    @Override
    protected void onHit(HitResult hit) {
        if (level().isClientSide() || isRemoved()) return;
        Vec3 at = hit.getLocation();
        Direction face = hit instanceof BlockHitResult b ? b.getDirection() : Direction.UP;
        ElysiumThermal.vent((net.minecraft.server.level.ServerLevel) level(), at, face, getRandom());
        discard();
    }
}
