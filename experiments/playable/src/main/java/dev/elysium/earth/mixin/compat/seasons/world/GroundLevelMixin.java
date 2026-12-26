package dev.elysium.earth.mixin.compat.seasons.world;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import dev.elysium.earth.compat.Ground;
import net.minecraft.advancements.predicates.LocationPredicate;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

/**
 * A datapack's height ranges, such as Matcha's surface band Y 63 to 350, mean near or below the ground.
 * On the real ground at Y 2000 none matched, and in rock at Y 100 the surface ones did.
 * One that starts above an ordinary world, such as our summit advancement's Y 3650, means metres above the sea.
 */
@Mixin(LocationPredicate.class)
abstract class GroundLevelMixin {
    @WrapOperation(method = "matches", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/advancements/predicates/LocationPredicate$PositionPredicate;matches(DDD)Z"))
    private boolean elysium$fromGround(@Coerce Object range, double x, double y, double z, Operation<Boolean> matches, @Local(argsOnly = true) ServerLevel level) {
        return matches.call(range, x, ((Ground.Heights) range).elysium$real() ? y : Ground.ordinaryY(level, x, y, z), z);
    }
}
