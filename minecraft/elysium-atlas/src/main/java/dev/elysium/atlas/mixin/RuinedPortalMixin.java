package dev.elysium.atlas.mixin;

import dev.elysium.atlas.gate.Gates;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.SectionPos;
import net.minecraft.resources.ResourceKey;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.StructureManager;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.levelgen.RandomState;
import net.minecraft.world.level.levelgen.structure.StructureSet;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** No ruined portals in the Nether of a world with gates. */
@Mixin(ChunkGenerator.class)
public class RuinedPortalMixin {
    @Inject(method = "tryGenerateStructure", at = @At("HEAD"), cancellable = true)
    private void elysium$gatesOnly(StructureSet.StructureSelectionEntry entry, StructureManager structures, RegistryAccess registries, RandomState random,
                                   StructureTemplateManager templates, long seed, ChunkAccess chunk, ChunkPos pos, SectionPos section, ResourceKey<Level> level,
                                   CallbackInfoReturnable<Boolean> cir) {
        if (Gates.active() && entry.structure().is(StructureTags.RUINED_PORTAL)) cir.setReturnValue(false);
    }
}
