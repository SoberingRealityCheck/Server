package dev.elysium.earth.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.elysium.earth.EarthSpawn;
import io.github.pirut.chunks3.ServerCubeWorld;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** This search holds the server thread until it ends, and cubes the workers make are only taken in between ticks: so make them at once. */
@Mixin(ServerPlayer.class)
abstract class RespawnFinderMixin {
    @WrapOperation(method = "adjustSpawnLocation", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/PlayerSpawnFinder;findSpawn(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/core/BlockPos;)Ljava/util/concurrent/CompletableFuture;"))
    private CompletableFuture<Vec3> elysium$now(ServerLevel level, BlockPos spawn, Operation<CompletableFuture<Vec3>> find) {
        ServerCubeWorld cubes = EarthSpawn.cubes(level);
        return cubes == null ? find.call(level, spawn) : CompletableFuture.completedFuture(EarthSpawn.near(level, cubes, spawn));
    }
}
