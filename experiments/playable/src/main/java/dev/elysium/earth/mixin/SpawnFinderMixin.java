package dev.elysium.earth.mixin;

import dev.elysium.earth.EarthSpawn;
import io.github.pirut.chunks3.ServerCubeWorld;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.PlayerSpawnFinder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Players joining for the first time land on the cubes' ground. See {@link RespawnFinderMixin} for those who die without a bed. */
@Mixin(PlayerSpawnFinder.class)
abstract class SpawnFinderMixin {
    @Inject(method = "findSpawn", at = @At("HEAD"), cancellable = true)
    private static void elysium$onEarth(ServerLevel level, BlockPos spawn, CallbackInfoReturnable<CompletableFuture<Vec3>> info) {
        ServerCubeWorld cubes = EarthSpawn.cubes(level);
        if (cubes == null) return;
        info.setReturnValue(EarthSpawn.find(level, cubes, spawn));
    }
}
