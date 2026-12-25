package dev.elysium.atlas.mixin;

import dev.elysium.atlas.Atlas;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.SpringFeature;
import net.minecraft.world.level.levelgen.feature.configurations.SpringConfiguration;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** No lava springs in the open faces the landforms cut: underground ones are left alone. */
@Mixin(SpringFeature.class)
abstract class SpringFeatureMixin {
    @Inject(method = "place", at = @At("HEAD"), cancellable = true)
    private void elysium_atlas$noSpill(FeaturePlaceContext<SpringConfiguration> context, CallbackInfoReturnable<Boolean> cir) {
        BlockPos at = context.origin();
        if (Atlas.active() && context.config().state.is(FluidTags.LAVA)
                && context.level().getLevel().dimension() == Level.OVERWORLD
                && Atlas.get().noLavaSpring(at.getX(), at.getY(), at.getZ())) cir.setReturnValue(false);
    }
}
