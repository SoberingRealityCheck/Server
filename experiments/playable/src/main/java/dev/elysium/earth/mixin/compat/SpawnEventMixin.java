package dev.elysium.earth.mixin.compat;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Puzzles Lib looks up a new method handle for every listener of every event it passes on. It has one that asks which
 * creatures may spawn, at each attempt: with four players apart at night that was well over a third of the server's tick.
 * Call the listener directly.
 */
@Pseudo
@Mixin(targets = "fuzs.puzzleslib.fabric.api.event.v1.core.FabricEventFactory", remap = false)
abstract class SpawnEventMixin {
    @Inject(method = "invokeFast", at = @At("HEAD"), cancellable = true)
    private static void earth$call(Object listener, Method method, Object[] arguments, CallbackInfoReturnable<Object> result) throws Throwable {
        try {
            result.setReturnValue(method.invoke(listener, arguments));
        } catch (InvocationTargetException thrown) {
            throw thrown.getCause();
        }
    }
}
