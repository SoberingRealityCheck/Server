package dev.elysium.flora.mixin;

import dev.elysium.flora.ThinLogBlock;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** A block put down by a player: thin logs beside it reach out to it. Generated blocks never come this way. */
@Mixin(BlockItem.class)
abstract class BlockItemMixin {
    @Inject(method = "placeBlock", at = @At("RETURN"))
    private void elysium$joinThinLogs(BlockPlaceContext context, BlockState state, CallbackInfoReturnable<Boolean> cir) {
        if (cir.getReturnValue() && !context.getLevel().isClientSide()) {
            ThinLogBlock.joinPlaced(context.getLevel(), context.getClickedPos());
        }
    }
}
