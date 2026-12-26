package dev.elysium.guide.mixin;

import dev.elysium.guide.client.Titles;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Coerce;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Liminalia's own waits and repeats do not apply: the server decides when a place is new to a player. */
@Pseudo
@Mixin(targets = "id.xzeelarcadia.liminalia.title.BiomeChangeTracker", remap = false)
public class TitleTimingMixin {
    @Inject(method = "observe", at = @At("HEAD"), cancellable = true)
    private void elysium$once(String place, long now, @Coerce Object timing, CallbackInfoReturnable<Boolean> announce) {
        announce.setReturnValue(Titles.announce());
    }
}
