package dev.elysium.atlas.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.elysium.atlas.nether.NetherMap;
import dev.elysium.atlas.nether.PortalMemory;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.NetherPortalBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Swaps the "position x scale" exit target for the portal the player came in through. */
@Mixin(NetherPortalBlock.class)
public class NetherPortalBlockMixin {
    @ModifyExpressionValue(method = "getPortalDestination",
            at = @At(value = "INVOKE", target = "Lnet/minecraft/world/level/border/WorldBorder;clampToBounds(DDD)Lnet/minecraft/core/BlockPos;"))
    private BlockPos elysium$remember(BlockPos target, ServerLevel from, Entity entity, BlockPos portal) {
        if (!NetherMap.active() || !(entity instanceof ServerPlayer player)) return target;
        if (from.dimension() == Level.OVERWORLD) {
            PortalMemory.entered(player, portal);
            return target;
        }
        BlockPos origin = PortalMemory.origin(player, portal);
        return origin != null ? origin : target;
    }
}
