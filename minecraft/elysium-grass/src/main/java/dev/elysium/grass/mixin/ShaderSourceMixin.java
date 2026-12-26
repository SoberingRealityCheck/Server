package dev.elysium.grass.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.mojang.blaze3d.shaders.ShaderType;
import dev.elysium.grass.WindBuffer;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Adds the wind to Sodium's terrain vertex shader as it is read. */
@Mixin(targets = "net.minecraft.client.renderer.ShaderManager$CompilationCache")
abstract class ShaderSourceMixin {
    @ModifyReturnValue(method = "getShaderSource", at = @At("RETURN"))
    private String elysium$wind(String source, Identifier id, ShaderType type) {
        boolean terrain = source != null && type == ShaderType.VERTEX && id.getNamespace().equals("sodium") && id.getPath().equals("blocks/block_layer_opaque");
        return terrain ? WindBuffer.patch(source) : source;
    }
}
