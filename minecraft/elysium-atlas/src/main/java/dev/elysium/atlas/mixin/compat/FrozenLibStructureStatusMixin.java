package dev.elysium.atlas.mixin.compat;

import net.minecraft.core.Registry;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.StructureManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Every tick FrozenLib looks up which structures each player stands in. The lookup calls Level.getChunk, so
 * while the player's own chunk is still loading (a fast flight, a teleport, joining) the server thread stops
 * until it is ready: 10 s in total on a 60 s test flight. Skip the lookup until then. The player keeps the
 * previous status for those ticks. Do not test with hasChunk: that is already true while a chunk loads.
 * Optional: skipped when FrozenLib is absent.
 */
@Pseudo
@Mixin(targets = "net.frozenblock.lib.levelgen.structure.impl.status.StructureStatusUpdater", remap = false)
abstract class FrozenLibStructureStatusMixin {
    @Inject(method = "updatePlayerStructureStatus", at = @At("HEAD"), cancellable = true, require = 0)
    private static void elysium_atlas$waitForChunk(Registry<?> registry, StructureManager structures, ServerPlayer player, CallbackInfo ci) {
        int x = player.blockPosition().getX() >> 4;
        int z = player.blockPosition().getZ() >> 4;
        if (((ServerLevel) player.level()).getChunkSource().getChunkNow(x, z) == null) {
            ci.cancel();
        }
    }
}
