package dev.elysium.guide.mixin;

import dev.elysium.guide.Recorder;
import net.minecraft.advancements.predicates.entity.PlayerPredicate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import java.util.function.Predicate;

/**
 * "Observe an owl" advancements ask vanilla what the player is looking at, which wants the crosshair exactly on the
 * animal. An animal just observed through the spyglass counts as looked at too.
 */
@Mixin(PlayerPredicate.class)
public abstract class ObservedMixin {
    @Redirect(method = "matches", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/projectile/ProjectileUtil;getEntityHitResult(Lnet/minecraft/world/level/Level;Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;F)Lnet/minecraft/world/phys/EntityHitResult;"))
    private EntityHitResult elysium_guide$observed(Level level, Entity source, Vec3 from, Vec3 to, AABB box, Predicate<Entity> filter, float margin) {
        Entity seen = source instanceof ServerPlayer player ? Recorder.observed(player) : null;
        return seen != null ? new EntityHitResult(seen) : ProjectileUtil.getEntityHitResult(level, source, from, to, box, filter, margin);
    }

    @Redirect(method = "matches", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;hasLineOfSight(Lnet/minecraft/world/entity/Entity;)Z"))
    private boolean elysium_guide$sight(ServerPlayer player, Entity entity) {
        return entity == Recorder.observed(player) || player.hasLineOfSight(entity);   // leaves do not hide it
    }
}
