package dev.elysium.atlas.mixin;

import dev.elysium.atlas.orbit.Station;
import dev.elysium.atlas.orbit.StationGen;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.feature.EndSpikeFeature;
import net.minecraft.world.level.levelgen.feature.configurations.EndSpikeConfiguration;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.List;

/**
 * The "spikes" are the deck's pinnacles. The game asks for them again when the dragon is called back, so
 * they are told to it here, and placing one only sets its crystal: no obsidian column through the station.
 */
@Mixin(EndSpikeFeature.class)
public class StationCrystalsMixin {
    @Inject(method = "getSpikesForLevel", at = @At("HEAD"), cancellable = true)
    private static void elysium$pinnacles(WorldGenLevel level, CallbackInfoReturnable<List<EndSpikeFeature.EndSpike>> cir) {
        if (!Station.fits(level.getLevel())) return;
        StationGen gen = Station.of(level.getSeed());
        cir.setReturnValue(gen.crystals.stream()
                .map(c -> new EndSpikeFeature.EndSpike(c[0], c[2], 1, Station.BASE + c[1] - 1, false)).toList());
    }

    @Inject(method = "placeSpike", at = @At("HEAD"), cancellable = true)
    private void elysium$crystalOnly(ServerLevelAccessor level, RandomSource random, EndSpikeConfiguration config,
            EndSpikeFeature.EndSpike spike, CallbackInfo ci) {
        if (!Station.fits(level.getLevel())) return;
        ci.cancel();
        EndCrystal crystal = EntityTypes.END_CRYSTAL.create(level.getLevel(), EntitySpawnReason.STRUCTURE);
        if (crystal == null) return;
        var at = new net.minecraft.core.BlockPos(spike.getCenterX(), spike.getHeight(), spike.getCenterZ());
        level.setBlock(at, Blocks.BEDROCK.defaultBlockState(), 3);
        crystal.setBeamTarget(config.getCrystalBeamTarget());
        crystal.setInvulnerable(config.isCrystalInvulnerable());
        crystal.setShowBottom(false);
        crystal.snapTo(at.getX() + 0.5, at.getY() + 1, at.getZ() + 0.5, random.nextFloat() * 360, 0);
        level.addFreshEntity(crystal);
    }
}
