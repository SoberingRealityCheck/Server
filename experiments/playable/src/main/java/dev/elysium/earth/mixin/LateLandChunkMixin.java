package dev.elysium.earth.mixin;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import dev.elysium.earth.LateLand;
import java.util.List;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.level.NaturalSpawner;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;

/** Spawning asks about the ground more than anything else does. */
@Mixin(ServerChunkCache.class)
abstract class LateLandChunkMixin {
    @WrapMethod(method = "tickSpawningChunk")
    private void elysium$spawn(LevelChunk chunk, long passed, List<MobCategory> kinds, NaturalSpawner.SpawnState state, Operation<Void> spawn) {
        LateLand.tick(() -> spawn.call(chunk, passed, kinds, state));
    }
}
