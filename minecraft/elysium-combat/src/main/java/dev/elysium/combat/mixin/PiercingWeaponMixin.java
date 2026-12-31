package dev.elysium.combat.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.datafixers.util.Either;
import com.llamalad7.mixinextras.sugar.Share;
import com.llamalad7.mixinextras.sugar.ref.LocalBooleanRef;
import dev.elysium.combat.ElysiumCombat;
import dev.elysium.combat.Spears;
import dev.elysium.combat.Strike;
import dev.elysium.combat.Sweep;
import dev.elysium.combat.SweepSeenPayload;
import java.util.Collection;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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
    /** How hard a halberd throws people back, in blocks a tick: with a stab (which also lifts them a little), and with a sweep. */
    private static final double STAB = 1.15, LIFT = 0.18, SWEEP = 0.45;

    @WrapOperation(method = "attack", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/projectile/ProjectileUtil;getHitEntitiesAlong(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/item/component/AttackRange;Ljava/util/function/Predicate;Lnet/minecraft/world/level/ClipContext$Block;)Lcom/mojang/datafixers/util/Either;"))
    private Either<BlockHitResult, Collection<EntityHitResult>> elysium$jab(Entity attacker, AttackRange range, Predicate<Entity> matching,
            ClipContext.Block clip, Operation<Either<BlockHitResult, Collection<EntityHitResult>>> original, @Share("sweep") LocalBooleanRef sweep) {
        if (!(attacker instanceof Player p) || !Spears.is(p.getMainHandItem())) return original.call(attacker, range, matching, clip);
        Collection<EntityHitResult> hits = Strike.spear(p, range);
        if (Sweep.next(p) && p instanceof ServerPlayer sp) {
            sweep.set(true);
            Sweep.spend(p);
            ElysiumCombat.show(sp, new SweepSeenPayload(p.getId()));
            p.level().playSound(p, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_ATTACK_SWEEP, SoundSource.PLAYERS, 1, 0.8F);
        }
        return Either.right(hits);
    }

    /** A halberd throws people back from the player, whichever way they stand. The game's own shove goes where the player faces. */
    @WrapOperation(method = "attack", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LivingEntity;stabAttack(Lnet/minecraft/world/entity/EquipmentSlot;Lnet/minecraft/world/entity/Entity;FZZZ)Z"))
    private boolean elysium$shove(LivingEntity attacker, EquipmentSlot slot, Entity target, float damage, boolean hurts, boolean shoves, boolean dismounts,
            Operation<Boolean> original, @Share("sweep") LocalBooleanRef sweep) {
        boolean round = sweep.get();
        boolean hit = original.call(attacker, slot, target, round ? damage * Sweep.SHARE : damage, hurts, shoves, dismounts);
        if (hit && attacker instanceof Player p && target instanceof LivingEntity e && Spears.halberd(p.getMainHandItem())) {
            double gives = 1 - e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
            Vec3 away = e.position().subtract(p.position()).horizontal().normalize().scale((round ? SWEEP : STAB) * gives);
            e.push(away.x, round ? 0 : LIFT * gives, away.z);
            e.hurtMarked = true;
            if (!round) p.level().playSound(null, e.getX(), e.getY(), e.getZ(), SoundEvents.PLAYER_ATTACK_KNOCKBACK, SoundSource.PLAYERS, 1, 0.7F);
        }
        return hit;
    }
}
