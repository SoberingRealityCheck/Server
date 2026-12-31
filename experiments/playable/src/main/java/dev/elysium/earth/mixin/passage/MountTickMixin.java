package dev.elysium.earth.mixin.passage;

import dev.elysium.earth.passage.Keeping;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A kept mount stands still; else it would walk off, or ask its portal again. */
@Mixin(ServerLevel.class)
abstract class MountTickMixin {
    @Inject(method = "tickNonPassenger", at = @At("HEAD"), cancellable = true)
    private void elysium$standStill(Entity entity, CallbackInfo info) {
        if (!(entity instanceof Player) && Keeping.INSTANCE.holds(entity)) info.cancel();
    }
}
