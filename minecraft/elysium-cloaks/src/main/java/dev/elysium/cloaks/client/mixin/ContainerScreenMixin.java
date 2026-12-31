package dev.elysium.cloaks.client.mixin;

import dev.elysium.cloaks.client.HoodButton;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.gui.screens.inventory.CreativeModeInventoryScreen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** The hood's button, on both of the player's own inventory screens. */
@Mixin(AbstractContainerScreen.class)
public abstract class ContainerScreenMixin {
    @Shadow @Final protected AbstractContainerMenu menu;
    @Shadow protected int leftPos;
    @Shadow protected int topPos;

    @Unique
    private Slot elysium$cloak() {
        Object self = this;
        return self instanceof InventoryScreen || self instanceof CreativeModeInventoryScreen c && c.isInventoryOpen() ? HoodButton.slot(menu.slots) : null;
    }

    @Unique
    private boolean elysium$over(double x, double y) { return menu.getCarried().isEmpty() && HoodButton.over(elysium$cloak(), x - leftPos, y - topPos); }

    @Inject(method = "extractContents", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/screens/inventory/AbstractContainerScreen;extractSlotHighlightFront(Lnet/minecraft/client/gui/GuiGraphicsExtractor;)V", shift = At.Shift.AFTER))
    private void elysium$button(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a, CallbackInfo ci) {
        Slot cloak = elysium$cloak();
        if (cloak != null) HoodButton.draw(graphics, cloak, elysium$over(mouseX, mouseY));
    }

    @Inject(method = "extractTooltip", at = @At("HEAD"), cancellable = true)
    private void elysium$says(GuiGraphicsExtractor graphics, int mouseX, int mouseY, CallbackInfo ci) {
        if (!elysium$over(mouseX, mouseY)) return;
        graphics.setTooltipForNextFrame(HoodButton.says(), mouseX, mouseY);
        ci.cancel();
    }

    @Inject(method = "mouseClicked", at = @At("HEAD"), cancellable = true)
    private void elysium$press(MouseButtonEvent event, boolean twice, CallbackInfoReturnable<Boolean> cir) {
        if (event.button() != 0 || !elysium$over(event.x(), event.y())) return;
        HoodButton.press();
        cir.setReturnValue(true);
    }
}
