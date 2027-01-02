package dev.elysium.atlas.mixin;

import dev.elysium.atlas.orbit.Station;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EndPortalBlock;
import net.minecraft.world.level.portal.TeleportTransition;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The warp beam sets players down on the gallery under the station, not on an obsidian platform. */
@Mixin(EndPortalBlock.class)
public class StationArrivalMixin {
    @Inject(method = "getPortalDestination", at = @At("HEAD"), cancellable = true)
    private void elysium$arrive(ServerLevel level, Entity entity, BlockPos pos, CallbackInfoReturnable<TeleportTransition> cir) {
        if (level.dimension() == Level.END) return;   // the way home is the game's
        ServerLevel end = level.getServer().getLevel(Level.END);
        if (end == null || !Station.fits(end)) return;
        cir.setReturnValue(new TeleportTransition(end, Station.arrival(end.getSeed()), Vec3.ZERO, Station.arrivalYaw(), 0,
                TeleportTransition.PLAY_PORTAL_SOUND.then(TeleportTransition.PLACE_PORTAL_TICKET)));
    }
}
