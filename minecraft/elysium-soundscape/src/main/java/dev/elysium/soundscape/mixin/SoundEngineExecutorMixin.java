package dev.elysium.soundscape.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.elysium.soundscape.SteadyMusic;
import java.util.concurrent.locks.LockSupport;
import net.minecraft.client.sounds.SoundEngineExecutor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

/** The sound thread sleeps until it gets a task; now it also wakes by itself twice a second. */
@Mixin(SoundEngineExecutor.class)
abstract class SoundEngineExecutorMixin implements SteadyMusic.Idler {
    @Shadow private volatile boolean shutdown;
    @Unique private volatile Runnable elysium$idle;

    @Override
    public void elysium$whenIdle(Runnable task) {
        elysium$idle = task;
    }

    @WrapOperation(method = "waitForTasks", at = @At(value = "INVOKE", target = "Ljava/util/concurrent/locks/LockSupport;park(Ljava/lang/Object;)V"))
    private void elysium$wakeNowAndThen(Object blocker, Operation<Void> park) {
        Runnable task = elysium$idle;
        if (task == null) { park.call(blocker); return; }
        LockSupport.parkNanos(blocker, SteadyMusic.LOOK_NANOS);
        if (!shutdown) task.run();
    }
}
