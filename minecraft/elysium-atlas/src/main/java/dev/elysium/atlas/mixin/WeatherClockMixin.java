package dev.elysium.atlas.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.elysium.atlas.RegionRain;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.IntProvider;
import net.minecraft.world.entity.LightningBolt;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * The world's clock of wet and dry spells, and lightning where a region has a thunderstorm. {@link RegionRain} says what a
 * region gets of a spell, often nothing, so spells come far more often than the game's own.
 */
@Mixin(value = ServerLevel.class, priority = 1500) // after FrozenLib, whose lightning check asks the biome alone
abstract class WeatherClockMixin {
    /** Ten to 25 minutes wet, then 8 to 40 dry: weather somewhere for two fifths of the time. Thunder is the regions' own. */
    @WrapOperation(method = "advanceWeatherCycle", at = @At(value = "INVOKE", target = "Lnet/minecraft/util/valueproviders/IntProvider;sample(Lnet/minecraft/util/RandomSource;)I"))
    private int elysium$spells(IntProvider length, RandomSource random, Operation<Integer> sample) {
        if (length == ServerLevel.RAIN_DURATION) return 12000 + random.nextInt(18000);
        if (length == ServerLevel.RAIN_DELAY) return 9600 + random.nextInt(38400);
        return length == ServerLevel.THUNDER_DURATION ? sample.call(length, random) : Integer.MAX_VALUE;
    }

    /** Any wet spell may have lightning; the place it would strike is asked below, once in a hundred thousand times. */
    @WrapOperation(method = "tickThunder", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;isThundering()Z"))
    private boolean elysium$somewhere(ServerLevel level, Operation<Boolean> thundering) { return level.isRaining(); }

    /** Lightning strikes in snow and over dry ground too. */
    @WrapOperation(method = "tickThunder", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerLevel;isRainingAt(Lnet/minecraft/core/BlockPos;)Z"))
    private boolean elysium$here(ServerLevel level, BlockPos pos, Operation<Boolean> raining) { return RegionRain.at(level, pos).lightning(); }

    /** Without rain to put the fire out, a bolt is only light and thunder: no dry storm burns a forest or a house down. */
    @WrapOperation(method = "tickThunder", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/LightningBolt;setVisualOnly(Z)V"))
    private void elysium$harmless(LightningBolt bolt, boolean trap, Operation<Void> set) {
        set.call(bolt, trap || !((ServerLevel) (Object) this).isRainingAt(bolt.blockPosition()));
    }
}
