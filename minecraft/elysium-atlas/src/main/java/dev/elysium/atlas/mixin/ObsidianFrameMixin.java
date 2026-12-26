package dev.elysium.atlas.mixin;

import dev.elysium.atlas.gate.Gates;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.portal.PortalShape;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Fire in an obsidian frame is only fire in a world with gates. Portals lit before stay as they are. */
@Mixin(PortalShape.class)
public class ObsidianFrameMixin {
    @Inject(method = "findEmptyPortalShape", at = @At("HEAD"), cancellable = true)
    private static void elysium$gatesOnly(LevelAccessor level, BlockPos pos, Direction.Axis axis, CallbackInfoReturnable<Optional<PortalShape>> cir) {
        if (Gates.active()) cir.setReturnValue(Optional.empty());
    }
}
