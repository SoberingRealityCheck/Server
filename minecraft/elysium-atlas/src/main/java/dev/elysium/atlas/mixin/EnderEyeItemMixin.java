package dev.elysium.atlas.mixin;

import dev.elysium.atlas.gate.KeySignal;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.tags.StructureTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.EnderEyeItem;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The orbital key shows a signal in place of the eye that flies off. Where it points is settled as ever, see {@link EyeOfEnderMixin}. */
@Mixin(EnderEyeItem.class)
public class EnderEyeItemMixin {
    @Inject(method = "use", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/player/Player;startUsingItem(Lnet/minecraft/world/InteractionHand;)V"), cancellable = true)
    private void elysium$signal(Level level, Player player, InteractionHand hand, CallbackInfoReturnable<InteractionResult> cir) {
        if (level instanceof ServerLevel server && player instanceof ServerPlayer asking) {
            KeySignal.project(server, asking, player.getItemInHand(hand), server.findNearestMapStructure(StructureTags.EYE_OF_ENDER_LOCATED, player.blockPosition(), 100, false));
            player.awardStat(Stats.ITEM_USED.get((EnderEyeItem) (Object) this));
        }
        cir.setReturnValue(InteractionResult.SUCCESS);
    }
}
