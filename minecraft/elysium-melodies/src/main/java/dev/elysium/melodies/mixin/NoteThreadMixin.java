package dev.elysium.melodies.mixin;

import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The thread that times the notes must not keep the game open: as a normal thread it holds up quitting until the watchdog ends the game. */
@Mixin(targets = "immersive_melodies.client.sound.SoundManagerImpl", remap = false)
abstract class NoteThreadMixin {
    @Shadow @Final private ScheduledExecutorService executor;

    @Inject(method = "<init>", at = @At("RETURN"))
    private void elysium$daemon(CallbackInfo ci) {
        ((ThreadPoolExecutor) executor).setThreadFactory(task -> {
            Thread thread = new Thread(task, "Immersive Melodies notes");
            thread.setDaemon(true);
            return thread;
        });
    }
}
