package io.github.mortuusars.envelope.mixin.tooltip;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import io.github.mortuusars.envelope.event.CommonEvents;
import net.minecraft.core.component.DataComponentHolder;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.tooltip.TooltipComponent;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Optional;
import java.util.function.Consumer;

@Mixin(ItemStack.class)
public abstract class ItemStackMixin implements DataComponentHolder {
    @ModifyReturnValue(method = "getTooltipImage", at = @At("RETURN"))
    private Optional<TooltipComponent> getTooltipImage(Optional<TooltipComponent> original) {
        ItemStack stack = (ItemStack) (Object) this;
        return CommonEvents.modifyTooltipImage(original, stack);
    }

    /** Right after the item's own lines, before those of its components. */
    @Inject(method = "addDetailsToTooltip",
          at = @At(value = "INVOKE", shift = At.Shift.AFTER,
                target = "Lnet/minecraft/world/item/Item;appendHoverText(Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/Item$TooltipContext;Lnet/minecraft/world/item/component/TooltipDisplay;Ljava/util/function/Consumer;Lnet/minecraft/world/item/TooltipFlag;)V"))
    private void appendHoverText(Item.TooltipContext tooltipContext, TooltipDisplay display, @Nullable Player player, TooltipFlag tooltipFlag,
                                 Consumer<Component> consumer, CallbackInfo ci) {
        CommonEvents.appendTooltipLines((ItemStack) (Object) this, tooltipContext, player, tooltipFlag, consumer);
    }
}
