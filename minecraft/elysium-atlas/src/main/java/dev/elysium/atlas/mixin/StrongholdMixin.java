package dev.elysium.atlas.mixin;

import dev.elysium.atlas.site.Sites;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** No strongholds where the warp stations hold the End portals. */
@Mixin(ChunkGenerator.class)
public class StrongholdMixin {
    @Inject(method = "tryGenerateStructure", at = @At("HEAD"), cancellable = true)
    private void elysium$noStrongholds(StructureSet.StructureSelectionEntry entry, net.minecraft.world.level.StructureManager structures,
            net.minecraft.core.RegistryAccess registries, net.minecraft.world.level.levelgen.RandomState random,
            net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager templates, long seed,
            net.minecraft.world.level.chunk.ChunkAccess chunk, net.minecraft.world.level.ChunkPos pos, net.minecraft.core.SectionPos section,
            ResourceKey<Level> dimension, CallbackInfoReturnable<Boolean> cir) {
        if (dimension == Level.OVERWORLD && entry.structure().is(BuiltinStructures.STRONGHOLD) && !Sites.stations().isEmpty())
            cir.setReturnValue(false);
    }
}
