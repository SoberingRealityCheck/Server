package dev.elysium.atlas.mixin;

import dev.elysium.atlas.site.Sites;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.StructureTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.structure.Structure;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Eyes of ender (the orbital keys) fly to the nearest warp station. */
@Mixin(ServerLevel.class)
public class EyeOfEnderMixin {
    @Inject(method = "findNearestMapStructure", at = @At("HEAD"), cancellable = true)
    private void elysium$stations(TagKey<Structure> tag, BlockPos from, int radius, boolean skipKnown, CallbackInfoReturnable<BlockPos> cir) {
        if (!tag.equals(StructureTags.EYE_OF_ENDER_LOCATED) || ((ServerLevel) (Object) this).dimension() != Level.OVERWORLD) return;
        Sites.stations().stream()
                .min(java.util.Comparator.comparingDouble(s -> from.distToLowCornerSqr(s.centreX(), from.getY(), s.centreZ())))
                .ifPresent(s -> cir.setReturnValue(new BlockPos(s.centreX(), s.baseY(), s.centreZ())));
    }
}
