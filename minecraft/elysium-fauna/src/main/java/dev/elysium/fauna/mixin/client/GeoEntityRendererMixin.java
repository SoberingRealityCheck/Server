package dev.elysium.fauna.mixin.client;

import dev.elysium.fauna.client.Coats;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import com.llamalad7.mixinextras.sugar.Local;

/** Otters, dragonflies, snails and beetles are drawn by GeckoLib. */
@Pseudo
@Mixin(targets = "com.geckolib.renderer.GeoEntityRenderer", remap = false)
abstract class GeoEntityRendererMixin {
    @ModifyVariable(method = "getRenderType(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;Lnet/minecraft/resources/Identifier;)Lnet/minecraft/client/renderer/rendertype/RenderType;",
            at = @At("HEAD"), argsOnly = true)
    private Identifier elysium$coat(Identifier own, @Local(argsOnly = true) EntityRenderState state) { return Coats.of(state, own); }
}
