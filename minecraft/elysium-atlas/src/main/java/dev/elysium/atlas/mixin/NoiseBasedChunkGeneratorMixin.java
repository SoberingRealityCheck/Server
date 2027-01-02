package dev.elysium.atlas.mixin;

import com.google.common.base.Suppliers;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.elysium.atlas.Atlas;
import dev.elysium.atlas.AtlasFluidPicker;
import dev.elysium.atlas.nether.NetherMap;
import net.minecraft.core.Holder;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.blending.Blender;
import net.minecraft.world.level.levelgen.Aquifer;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.concurrent.CompletableFuture;

import java.util.function.Supplier;

/**
 * Wraps the generator's global fluid picker (sea water above, lava at the bottom) where it is read, so
 * atlas rivers and lakes fill with water above sea level. Tectonic replaces the picker in the constructor,
 * so wrapping at the read sees whatever picker is installed. The wrapper passes through unless the atlas
 * is active and the settings are the overworld's.
 */
@Mixin(NoiseBasedChunkGenerator.class)
abstract class NoiseBasedChunkGeneratorMixin {
    @Shadow @Final private Holder<NoiseGeneratorSettings> settings;

    @Unique
    private record Wrapped(Supplier<Aquifer.FluidPicker> from, Supplier<Aquifer.FluidPicker> to) {}

    @Unique
    private volatile Wrapped elysium_atlas$wrapped;

    @Inject(method = "buildSurface(Lnet/minecraft/server/level/WorldGenRegion;Lnet/minecraft/world/level/StructureManager;Lnet/minecraft/world/level/levelgen/RandomState;Lnet/minecraft/world/level/chunk/ChunkAccess;)V",
            at = @At("TAIL"))
    private void elysium_atlas$rock(WorldGenRegion region, StructureManager structures, RandomState random, ChunkAccess chunk, CallbackInfo ci) {
        if (Atlas.active() && region.getLevel().dimension() == Level.OVERWORLD) Atlas.get().paintLandforms(chunk);
    }

    /** Terrain is about to be filled: note what this chunk is built from (Explored). */
    @Inject(method = "fillFromNoise", at = @At("HEAD"))
    private void elysium_atlas$note(Blender blender, RandomState random, StructureManager structures, ChunkAccess chunk,
                                    CallbackInfoReturnable<CompletableFuture<ChunkAccess>> cir) {
        AtlasFluidPicker.note(settings.value(), chunk.getPos().getMinBlockX() >> 4, chunk.getPos().getMinBlockZ() >> 4);
        NetherMap.filling(settings.value(), chunk.getPos().getMinBlockX() >> 4, chunk.getPos().getMinBlockZ() >> 4);
    }

    @ModifyExpressionValue(method = {"createNoiseChunk", "getInterpolatedNoiseValue", "iterateNoiseColumn"},
            at = @At(value = "FIELD", target = "Lnet/minecraft/world/level/levelgen/NoiseBasedChunkGenerator;globalFluidPicker:Ljava/util/function/Supplier;"))
    private Supplier<Aquifer.FluidPicker> elysium_atlas$water(Supplier<Aquifer.FluidPicker> original) {
        Wrapped w = elysium_atlas$wrapped;
        if (w == null || w.from() != original) {
            NoiseGeneratorSettings s = settings.value();
            w = new Wrapped(original, Suppliers.memoize(() -> new AtlasFluidPicker(original.get(), s)));
            elysium_atlas$wrapped = w;
        }
        return w.to();
    }

    /** Small streams are cut after surface rules, block by block ({@link dev.elysium.atlas.Creeks}). */
    @Inject(method = "applyCarvers", at = @At("TAIL"))
    private void elysium_atlas$creeks(WorldGenRegion region, long seed, RandomState random, BiomeManager biomes,
                                      StructureManager structures, ChunkAccess chunk, CallbackInfo ci) {
        if (!Atlas.active() || region.getLevel().dimension() != Level.OVERWORLD || Atlas.get().creeks == null) return;
        Atlas.get().creeks.carve(chunk);
    }
}
