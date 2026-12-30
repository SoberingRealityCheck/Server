package dev.elysium.radio.mixin;

import dev.elysium.radio.client.ElysiumRadioClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Holding a walkie-talkie to the mouth opens the microphone, whether voice chat waits for its own key or for a voice. */
@Pseudo
@Mixin(targets = {"de.maxhenkel.voicechat.voice.client.PTTMicrophoneProcessor", "de.maxhenkel.voicechat.voice.client.VoiceMicrophoneProcessor"}, remap = false)
abstract class ButtonMixin {
    @Inject(method = "processInternal", at = @At("RETURN"), cancellable = true, require = 0)
    private void elysium$button(short[] audio, boolean testing, CallbackInfoReturnable<Boolean> talks) {
        if (ElysiumRadioClient.talking) talks.setReturnValue(true);
    }
}
