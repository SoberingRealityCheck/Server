package dev.elysium.combat.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.datafixers.util.Either;
import dev.elysium.combat.Spears;
import dev.elysium.combat.Strike;
import java.util.Collection;
import java.util.function.Predicate;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.item.component.PiercingWeapon;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PiercingWeapon.class)
public class PiercingWeaponMixin {
    /** Blocks a tick, on top of what any blow does. */
    private static final double SHOVE = 0.45;

    @WrapOperation(method = "attack", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/projectile/ProjectileUtil;getHitEntitiesAlong(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/item/component/AttackRange;Ljava/util/function/Predicate;Lnet/minecraft/world/level/ClipContext$Block;)Lcom/mojang/datafixers/util/Either;"))
    private Either<BlockHitResult, Collection<EntityHitResult>> elysium$jab(Entity attacker, AttackRange range, Predicate<Entity> matching,
            ClipContext.Block clip, Operation<Either<BlockHitResult, Collection<EntityHitResult>>> original) {
        if (!(attacker instanceof Player p) || !Spears.is(p.getMainHandItem())) return original.call(attacker, range, matching, clip);
        return Either.right(Strike.spear(p, range));
    }

    /** A halberd throws people back from the player, whichever way they stand. The game's own shove goes where the player faces. */
    @WrapOperation(method = "attack", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;stabAttack(Lnet/minecraft/world/entity/EquipmentSlot;Lnet/minecraft/world/entity/Entity;FZZZ)Z"))
    private boolean elysium$shove(LivingEntity attacker, EquipmentSlot slot, Entity target, float damage, boolean hurts, boolean shoves, boolean dismounts, Operation<Boolean> original) {
        boolean hit = original.call(attacker, slot, target, damage, hurts, shoves, dismounts);
        if (hit && attacker instanceof Player p && target instanceof LivingEntity e && Spears.halberd(p.getMainHandItem())) {
            Vec3 away = e.position().subtract(p.position()).horizontal().normalize().scale(SHOVE * (1 - e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)));
            e.push(away.x, 0, away.z);
            e.hurtMarked = true;
        }
        return hit;
    }
}
