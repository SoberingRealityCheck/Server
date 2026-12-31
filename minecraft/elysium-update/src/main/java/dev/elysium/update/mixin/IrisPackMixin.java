package dev.elysium.update.mixin;

import dev.elysium.update.SmallShader;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Where Iris opens the chosen shader pack: at the start, and again on every reload. */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.Iris", remap = false)
abstract class IrisPackMixin {
    @ModifyVariable(method = "loadExternalShaderpack(Ljava/lang/String;)Z", at = @At("HEAD"), argsOnly = true, require = 0)
    private static String elysium$small(String name) {
        return SmallShader.instead(name);
    }
}
