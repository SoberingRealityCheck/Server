package dev.elysium.earth.mixin.compat.seasons.world;

import com.llamalad7.mixinextras.sugar.Local;
import dev.elysium.earth.compat.Ground;
import net.minecraft.advancements.predicates.LocationPredicate;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/**
 * A datapack's height ranges, such as Matcha's surface band Y 63 to 350, mean near or below the ground.
 * On the real ground at Y 2000 none matched, and in rock at Y 100 the surface ones did.
 */
@Mixin(LocationPredicate.class)
abstract class GroundLevelMixin {
    @ModifyArg(method = "matches", index = 1, at = @At(value = "INVOKE",
            target = "Lnet/minecraft/advancements/predicates/LocationPredicate$PositionPredicate;matches(DDD)Z"))
    private double elysium$fromGround(double y, @Local(argsOnly = true) ServerLevel level,
                                      @Local(argsOnly = true, ordinal = 0) double x, @Local(argsOnly = true, ordinal = 2) double z) {
        return Ground.ordinaryY(level, x, y, z);
    }
}
