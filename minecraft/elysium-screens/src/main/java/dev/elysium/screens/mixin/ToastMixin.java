package dev.elysium.screens.mixin;

import net.minecraft.client.gui.components.toasts.RecipeToast;
import net.minecraft.client.gui.components.toasts.TutorialToast;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.Constant;
import org.spongepowered.asm.mixin.injection.ModifyConstant;

/** The purple heading of "New Recipe(s) Unlocked!" can't be read on brown: the yellow of the advancement notices instead. */
@Mixin({RecipeToast.class, TutorialToast.class})
abstract class ToastMixin {
    @ModifyConstant(method = {"extractRenderState", "<init>(Lnet/minecraft/client/gui/Font;Lnet/minecraft/client/gui/components/toasts/TutorialToast$Icons;Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/Component;ZI)V"}, constant = @Constant(intValue = 0xFF500050))
    private static int elysium$heading(int purple) { return 0xFFFFFF00; }
}
