package dev.elysium.guide.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import dev.elysium.guide.client.Scope;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

/** One press of the use button raises the spyglass, the next lowers it. */
@Mixin(Minecraft.class)
public abstract class UseKeyMixin {
    @Shadow @Final public Options options;

    @WrapOperation(method = "handleKeybinds", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/KeyMapping;isDown()Z"))
    private boolean elysium_guide$spyglass(KeyMapping key, Operation<Boolean> down) {
        return key == options.keyUse ? Scope.held(key, down.call(key)) : down.call(key);
    }
}
