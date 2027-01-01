package dev.elysium.soundscape.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.elysium.soundscape.SteadyMusic;
import net.minecraft.client.sounds.SoundEngine;
import net.minecraft.client.sounds.SoundManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Only the reload that follows a resource reload; a change of audio device calls the engine directly. */
@Mixin(SoundManager.class)
abstract class SoundManagerMixin {
    @WrapOperation(method = "apply(Lnet/minecraft/client/sounds/SoundManager$Preparations;Lnet/minecraft/server/packs/resources/ResourceManager;Lnet/minecraft/util/profiling/ProfilerFiller;)V",
        at = @At(value = "INVOKE", target = "Lnet/minecraft/client/sounds/SoundEngine;reload()V"))
    private void elysium$keepMusic(SoundEngine engine, Operation<Void> reload) {
        if (!((SteadyMusic.Reloadable) engine).elysium$reloadAroundMusic()) reload.call(engine);
    }
}
