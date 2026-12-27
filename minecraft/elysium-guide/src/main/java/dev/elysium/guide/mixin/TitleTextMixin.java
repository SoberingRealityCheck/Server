package dev.elysium.guide.mixin;

import dev.elysium.guide.client.Titles;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Our words for the places and dimensions Liminalia announces. */
@Pseudo
@Mixin(targets = "id.xzeelarcadia.liminalia.title.TitleFactory", remap = false)
public class TitleTextMixin {
    @Inject(method = "translate", at = @At("HEAD"), cancellable = true)
    private static void elysium$text(String key, String gameKey, String fallback, CallbackInfoReturnable<String> text) {
        String ours = Titles.text(key);
        if (ours != null) text.setReturnValue(ours);
    }
}
