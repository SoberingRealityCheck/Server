package dev.elysium.earth.mixin.passage;

import dev.elysium.atlas.travel.Passage;
import dev.elysium.earth.passage.Keeping;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.EndPortalBlock;
import net.minecraft.world.level.portal.TeleportTransition;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** An End portal builds its platform, or looks for a bed, before anyone is moved, and made the land there while the whole server waited. */
@Mixin(EndPortalBlock.class)
abstract class EndPortalMixin {
    @Inject(method = "getPortalDestination", at = @At("HEAD"), cancellable = true)
    private void elysium$readyFirst(ServerLevel level, Entity entity, BlockPos portal, CallbackInfoReturnable<TeleportTransition> result) {
        ServerLevel to;
        BlockPos at;
        if (level.dimension() != Level.END) {
            to = level.getServer().getLevel(Level.END);
            at = ServerLevel.END_SPAWN_POINT;
        } else {
            var bed = entity instanceof ServerPlayer player ? player.getRespawnConfig() : null;
            var home = bed == null ? level.getRespawnData() : bed.respawnData();
            to = level.getServer().getLevel(home.dimension());
            at = home.pos();
        }
        if (to == null || Keeping.INSTANCE.ready(to, at)) return;
        ServerLevel far = to;
        EndPortalBlock self = (EndPortalBlock) (Object) this;
        if (Passage.hold(entity, to, () -> {
            if (!Keeping.INSTANCE.ready(far, at)) return Passage.Look.LATER;
            TeleportTransition open = self.getPortalDestination(level, entity, portal);
            return open == null ? Passage.Look.shut(null) : Passage.Look.open(open);
        })) result.setReturnValue(null);
    }
}
