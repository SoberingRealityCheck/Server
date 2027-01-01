package dev.elysium.guide.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import dev.elysium.guide.client.Scope;
import net.minecraft.client.OptionInstance;
import net.minecraft.client.gui.screens.options.controls.ControlsScreen;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import java.util.Arrays;

/** Adds the spyglass to the game's choices between holding a button and toggling. */
@Mixin(ControlsScreen.class)
public abstract class ControlsMixin {
    @ModifyReturnValue(method = "options", at = @At("RETURN"))
    private static OptionInstance<?>[] elysium_guide$spyglass(OptionInstance<?>[] options) {
        OptionInstance<?>[] more = Arrays.copyOf(options, options.length + 1);
        more[options.length] = Scope.option();
        return more;
    }
}
