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

/** Players joining for the first time, or dying without a bed, land on the cubes' ground. */
@Mixin(PlayerSpawnFinder.class)
abstract class SpawnFinderMixin {
    @Inject(method = "findSpawn", at = @At("HEAD"), cancellable = true)
    private static void elysium$onEarth(ServerLevel level, BlockPos spawn, CallbackInfoReturnable<CompletableFuture<Vec3>> info) {
        ServerCubeWorld cubes = EarthSpawn.cubes(level);
        if (cubes == null) return;
        // The login thread waits for the land, not the game.
        if (!level.getServer().isSameThread()) EarthSpawn.ready(cubes, spawn.getX(), spawn.getZ(), 16);
        info.setReturnValue(level.getServer().submit(() -> EarthSpawn.near(level, cubes, spawn)));
    }
}
