package dev.elysium.atlas.mixin;

import dev.elysium.atlas.orbit.Station;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Near the End's axis the station replaces the islands, spikes and chorus. */
@Mixin(ChunkGenerator.class)
public class StationDecorationMixin {
    @Inject(method = "applyBiomeDecoration", at = @At("HEAD"), cancellable = true)
    private void elysium$station(WorldGenLevel level, ChunkAccess chunk, StructureManager structures, CallbackInfo ci) {
        if (Station.fits(level.getLevel()) && Station.decorate(level, chunk)) ci.cancel();
    }
}
