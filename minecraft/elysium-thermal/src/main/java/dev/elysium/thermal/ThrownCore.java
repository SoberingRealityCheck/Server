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

    @Override
    protected void onHit(HitResult hit) {
        if (level().isClientSide() || isRemoved()) return;
        Vec3 at = hit.getLocation();
        Direction face = hit instanceof BlockHitResult b ? b.getDirection() : Direction.UP;
        ElysiumThermal.vent((net.minecraft.server.level.ServerLevel) level(), at, face, getRandom());
        discard();
    }
}
