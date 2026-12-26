package dev.elysium.atlas.mixin;

import dev.elysium.atlas.nether.NetherMap;
import dev.elysium.atlas.nether.Station;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.BlockUtil;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.PortalForcer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

/** A new Nether portal on an atlas world is built as a station at the exact target. */
@Mixin(PortalForcer.class)
public class PortalForcerMixin {
    @Shadow @Final private ServerLevel level;

    @Inject(method = "createPortal", at = @At("HEAD"), cancellable = true)
    private void elysium$station(BlockPos target, Direction.Axis axis, CallbackInfoReturnable<Optional<BlockUtil.FoundRectangle>> cir) {
        if (level.dimension() == Level.NETHER && NetherMap.active())
            cir.setReturnValue(Optional.of(Station.build(level, target, axis)));
    }
}
