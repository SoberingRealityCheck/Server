package dev.elysium.soundscape.mixin;

import com.mojang.blaze3d.audio.Channel;
import com.mojang.blaze3d.audio.Library;
import dev.elysium.soundscape.SteadyMusic;
import java.util.Set;
import java.util.concurrent.Executor;
import net.minecraft.client.sounds.ChannelAccess;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChannelAccess.class)
abstract class ChannelAccessMixin implements SteadyMusic.Channels {
    @Shadow @Final private Set<ChannelAccess.ChannelHandle> channels;
    @Unique private volatile long elysium$lastTick = System.nanoTime();

    @Inject(method = "<init>", at = @At("RETURN"))
    private void elysium$listen(Library library, Executor executor, CallbackInfo ci) {
        if (executor instanceof SteadyMusic.Idler idler) idler.elysium$whenIdle(this::elysium$topUp);
    }

    @Inject(method = "scheduleTick", at = @At("HEAD"))
    private void elysium$mainThreadIsHere(CallbackInfo ci) {
        elysium$lastTick = System.nanoTime();
    }

    /** On the sound thread, like every other use of the set. */
    @Unique
    private void elysium$topUp() {
        if (System.nanoTime() - elysium$lastTick < SteadyMusic.AWAY_NANOS) return;
        for (ChannelAccess.ChannelHandle handle : channels) {
            Channel channel = ((ChannelHandleAccessor) handle).elysium$channel();
            if (channel != null) channel.updateStream();
        }
    }

    @Override
    public void elysium$releaseAllBut(Set<?> kept) {
        channels.removeIf(handle -> {
            if (kept.contains(handle)) return false;
            handle.release();
            return true;
        });
    }
}
