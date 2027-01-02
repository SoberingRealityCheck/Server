package dev.elysium.fauna.mixin.client;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import dev.elysium.fauna.client.Coats;
import net.minecraft.resources.Identifier;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** A glowing firefly is drawn a second time over itself, whole, with a texture of its own. */
@Pseudo
@Mixin(targets = "com.crispytwig.naturalist.client.renderer.entity.layers.FireflyGlowLayer", remap = false)
abstract class FireflyGlowLayerMixin {
    @ModifyExpressionValue(method = "submit*", at = @At(value = "FIELD", opcode = Opcodes.GETSTATIC,
            target = "Lcom/crispytwig/naturalist/client/renderer/entity/layers/FireflyGlowLayer;GLOW:Lnet/minecraft/resources/Identifier;"), require = 0)
    private Identifier elysium$coat(Identifier own) { return Coats.again(own); }
}
