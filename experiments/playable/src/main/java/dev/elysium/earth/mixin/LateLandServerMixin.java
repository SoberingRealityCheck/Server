package dev.elysium.earth.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.elysium.earth.LateLand;
import dev.elysium.earth.StallWatch;
import dev.elysium.earth.gen.Patience;
import java.util.function.BooleanSupplier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The whole tick, with every mod's part in it; then each world, so that one with late land leaves the others and the players running. */
@Mixin(MinecraftServer.class)
abstract class LateLandServerMixin {
    @WrapMethod(method = "tickServer")
    private void elysium$tick(BooleanSupplier haveTime, Operation<Void> tick) {
        StallWatch.tick();
        LateLand.tick(() -> tick.call(haveTime));
    }

    @WrapOperation(method = "tickChildren", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;tick(Ljava/util/function/BooleanSupplier;)V"))
    private void elysium$tickLevel(ServerLevel level, BooleanSupplier haveTime, Operation<Void> tick) {
        LateLand.tick(() -> tick.call(level, haveTime));
    }

    /** Someone who joins needs ground under them, so that may wait. */
    @WrapMethod(method = "tickConnection")
    private void elysium$tickConnection(Operation<Void> tick) {
        Patience.during(false, () -> tick.call());
    }
}
