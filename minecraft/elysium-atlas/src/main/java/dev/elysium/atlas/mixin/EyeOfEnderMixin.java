package dev.elysium.atlas.mixin;

import dev.elysium.atlas.nether.NetherMap;
import dev.elysium.atlas.nether.TransitHalts;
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

/**
 * Eyes of ender (the orbital keys) fly to the nearest warp station, and in the Nether to the halt beneath it. Applied
 * before other mods' answers, since a world of ours has no strongholds for them to find.
 */
@Mixin(value = ServerLevel.class, priority = 500)
public class EyeOfEnderMixin {
    @Inject(method = "findNearestMapStructure", at = @At("HEAD"), cancellable = true)
    private void elysium$stations(TagKey<Structure> tag, BlockPos from, int radius, boolean skipKnown, CallbackInfoReturnable<BlockPos> cir) {
        if (!tag.equals(StructureTags.EYE_OF_ENDER_LOCATED)) return;
        var in = ((ServerLevel) (Object) this).dimension();
        Sites.Spot to = in == Level.OVERWORLD ? Sites.nearestStation(from.getX(), from.getZ())
                : in == Level.NETHER && NetherMap.active() ? TransitHalts.nearest(from.getX(), from.getZ()) : null;
        if (to != null) cir.setReturnValue(new BlockPos(to.x(), from.getY(), to.z()));
    }
}
