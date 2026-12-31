package dev.elysium.combat.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.elysium.combat.Spears;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(LocalPlayer.class)
public class LocalPlayerMixin {
    /** What the player looks at is judged by the jab's range, which has no gap in front. */
    @ModifyExpressionValue(method = "raycastHitResult", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/item/ItemStack;get(Lnet/minecraft/core/component/DataComponentType;)Ljava/lang/Object;"))
    private Object elysium$range(Object range) {
        LocalPlayer self = (LocalPlayer) (Object) this;
        return range != null && !self.isUsingItem() && Spears.is(self.getMainHandItem()) ? self.getAttackRangeWith(self.getMainHandItem()) : range;
    }
}
