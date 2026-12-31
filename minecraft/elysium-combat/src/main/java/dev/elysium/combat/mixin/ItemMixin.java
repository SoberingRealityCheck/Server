package dev.elysium.combat.mixin;

import dev.elysium.combat.Spears;
import dev.elysium.combat.ThrownSpear;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Letting go of a spear held back for a throw. */
@Mixin(Item.class)
public class ItemMixin {
    /** The same wind-up and speed as a trident. */
    @Unique private static final int WIND_UP = 10;
    @Unique private static final float SPEED = 2.5F, SPREAD = 0.5F;

    @Inject(method = "releaseUsing", at = @At("HEAD"), cancellable = true)
    private void elysium$throw(ItemStack stack, Level level, LivingEntity entity, int left, CallbackInfoReturnable<Boolean> cir) {
        if (!(entity instanceof Player p) || !Spears.throwing(p) || stack.getUseDuration(p) - left < WIND_UP || stack.nextDamageWillBreak()) return;
        p.awardStat(Stats.ITEM_USED.get((Item) (Object) this));
        if (level instanceof ServerLevel server) {
            stack.hurtWithoutBreaking(1, p);
            ItemStack thrown = stack.consumeAndReturn(1, p);
            ThrownSpear spear = Projectile.spawnProjectileFromRotation(ThrownSpear::new, server, thrown, p, 0, SPEED, SPREAD);
            if (p.hasInfiniteMaterials()) spear.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
            level.playSound(null, spear, SoundEvents.TRIDENT_THROW.value(), SoundSource.PLAYERS, 1, 1.1F);
        }
        cir.setReturnValue(true);
    }
}
