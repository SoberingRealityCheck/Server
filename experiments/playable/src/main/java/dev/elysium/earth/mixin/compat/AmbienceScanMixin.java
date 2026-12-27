package dev.elysium.earth.mixin.compat;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.elysium.earth.compat.Surroundings;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;

/**
 * AmbientSounds looks for trees, grass, water and the sky round the player on a thread of its own, where a cubic level shows
 * nothing but air. So no wood, meadow or shore was ever heard. Let it read cubes gathered before that thread starts.
 */
@Pseudo
@Mixin(targets = "team.creative.ambientsounds.environment.pocket.AirPocketScanner", remap = false)
abstract class AmbienceScanMixin {
    /** The mod's own block-scan-distance. */
    @Unique private static final int EARTH$REACH = 40;

    @Shadow @Final public Level level;
    @Shadow @Final public BlockPos origin;
    @Unique private volatile Surroundings earth$round;

    @WrapOperation(method = "<init>", at = @At(value = "INVOKE", target = "Lteam/creative/ambientsounds/environment/pocket/AirPocketScanner;start()V"))
    private void earth$gather(@Coerce Thread scanner, Operation<Void> original) {
        earth$round = Surroundings.gather(level, origin, EARTH$REACH);
        original.call(scanner);
    }

    @WrapOperation(method = "scan", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState earth$block(Level level, BlockPos pos, Operation<BlockState> original) {
        Surroundings round = earth$round;
        return round != null ? round.getBlockState(pos) : original.call(level, pos);
    }

    @WrapOperation(method = "scan", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/Level;getBrightness(Lnet/minecraft/world/level/LightLayer;Lnet/minecraft/core/BlockPos;)I"))
    private int earth$light(Level level, LightLayer layer, BlockPos pos, Operation<Integer> original) {
        Surroundings round = earth$round;
        if (round == null) return original.call(level, layer, pos);
        return layer == LightLayer.SKY && round.canSeeSky(pos) ? 15 : 0;
    }

    @WrapOperation(method = "canSeeSkyConsiderSolids", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/LevelReader;canSeeSky(Lnet/minecraft/core/BlockPos;)Z"))
    private boolean earth$sky(LevelReader level, BlockPos pos, Operation<Boolean> original) {
        Surroundings round = earth$round;
        return round != null ? round.canSeeSky(pos) : original.call(level, pos);
    }

    @WrapOperation(method = "canSeeSkyConsiderSolids", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/LevelReader;getHeight(Lnet/minecraft/world/level/levelgen/Heightmap$Types;II)I"))
    private int earth$height(LevelReader level, Heightmap.Types type, int x, int z, Operation<Integer> original) {
        Surroundings round = earth$round;
        return round != null ? round.height(x, z) : original.call(level, type, x, z);
    }

    @WrapOperation(method = "canSeeSkyConsiderSolids", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/LevelReader;getBlockState(Lnet/minecraft/core/BlockPos;)Lnet/minecraft/world/level/block/state/BlockState;"))
    private BlockState earth$overhead(LevelReader level, BlockPos pos, Operation<BlockState> original) {
        Surroundings round = earth$round;
        return round != null ? round.getBlockState(pos) : original.call(level, pos);
    }
}
