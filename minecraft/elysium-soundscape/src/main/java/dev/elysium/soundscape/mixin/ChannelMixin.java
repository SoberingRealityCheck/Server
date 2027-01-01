package dev.elysium.soundscape.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.blaze3d.audio.Channel;
import java.nio.ByteBuffer;
import org.lwjgl.openal.AL10;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** A stream that ran dry, but has more to play, goes on instead of counting as finished. */
@Mixin(Channel.class)
abstract class ChannelMixin {
    @Shadow @Final private int source;
    @Unique private boolean elysium$told;       // stopped on purpose
    @Unique private boolean elysium$fresh;      // this top-up brought sound

    @Shadow public abstract boolean stopped();

    @Inject(method = "stop", at = @At("HEAD"))
    private void elysium$onPurpose(CallbackInfo ci) {
        elysium$told = true;
    }

    @Inject(method = "play", at = @At("HEAD"))
    private void elysium$playing(CallbackInfo ci) {
        elysium$told = false;
    }

    @Inject(method = "updateStream", at = @At("HEAD"))
    private void elysium$before(CallbackInfo ci) {
        elysium$fresh = false;
    }

    /** At the end of a track the game queues empty buffers, which must not start it again. */
    @ModifyExpressionValue(method = "pumpBuffers", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sounds/AudioStream;read(I)Ljava/nio/ByteBuffer;"))
    private ByteBuffer elysium$look(ByteBuffer sound) {
        if (sound != null && sound.hasRemaining()) elysium$fresh = true;
        return sound;
    }

    @Inject(method = "updateStream", at = @At("TAIL"))
    private void elysium$goOn(CallbackInfo ci) {
        if (elysium$fresh && !elysium$told && stopped()) AL10.alSourcePlay(source);
    }
}
