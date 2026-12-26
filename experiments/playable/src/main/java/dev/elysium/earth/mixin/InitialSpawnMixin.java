package dev.elysium.earth.mixin;

import dev.elysium.earth.EarthSpawn;
import dev.elysium.earth.gen.EarthGenerator;
import io.github.pirut.chunks3.ServerCubeWorld;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.progress.LevelLoadListener;
import net.minecraft.world.level.storage.LevelData;
import net.minecraft.world.level.storage.ServerLevelData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A new world's spawn point goes on the Earth's ground, not in the empty carrier chunks. */
@Mixin(MinecraftServer.class)
abstract class InitialSpawnMixin {
    @Inject(method = "setInitialSpawn", at = @At("HEAD"), cancellable = true)
    private static void elysium$onEarth(ServerLevel level, ServerLevelData data, boolean bonusChest, boolean debug,
                                        LevelLoadListener listener, CallbackInfo info) {
        ServerCubeWorld cubes = EarthSpawn.cubes(level);
        if (cubes == null) return;
        float yaw = cubes.generator() instanceof EarthGenerator earth ? earth.arrivalYaw() : 0;
        data.setSpawn(LevelData.RespawnData.of(level.dimension(), EarthSpawn.initial(cubes), yaw, 0.0F));
        info.cancel();
    }
}
