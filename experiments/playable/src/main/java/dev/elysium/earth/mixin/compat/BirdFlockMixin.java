package dev.elysium.earth.mixin.compat;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.elysium.earth.compat.Limits;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Birds and Flocks asks the chunk where the ground is; the cubes know. */
@Pseudo
@Mixin(targets = "dev.birdsandflocks.variant.fabric.mc26_2.bird.BirdNaturalSpawns", remap = false)
abstract class BirdFlockMixin {
    @WrapOperation(method = "trySpawnFlock", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/level/chunk/LevelChunk;getHeight(Lnet/minecraft/world/level/levelgen/Heightmap$Types;II)I"))
    private static int earth$ground(LevelChunk chunk, Heightmap.Types type, int x, int z, Operation<Integer> original) {
        if (!Limits.cubic(chunk.getLevel())) return original.call(chunk, type, x, z);
        return chunk.getLevel().getHeight(type, chunk.getPos().getBlockX(x), chunk.getPos().getBlockZ(z)) - 1;
    }
}
