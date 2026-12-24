package dev.elysium.menu.mixin;

import net.minecraft.client.gui.render.GuiRenderer;
import net.minecraft.client.renderer.CubeMap;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.Redirect;

@Mixin(GuiRenderer.class)
abstract class GuiRendererMixin {
    private static final float SWAY = 12.0F;  // degrees either side of centre
    private static final float CYCLES = 4.0F; // swings per full vanilla turn (180 s at speed 100%)
    private static final float PITCH = -18.0F; // negative looks up; vanilla is +10

    // Our own texture path, so no resource pack's panorama can cover it (Matcha's does).
    @ModifyArg(method = "<init>", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/CubeMap;<init>(Lnet/minecraft/resources/Identifier;)V"))
    private Identifier elysium$panorama(Identifier vanilla) {
        return Identifier.fromNamespaceAndPath("elysium_menu", "textures/gui/title/background/panorama");
    }

    // The vanilla angle only ever increases. Feeding it through a sine turns the spin into a sway,
    // and the "Panorama Scroll Speed" accessibility option keeps working.
    @Redirect(method = "*", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/CubeMap;render(FF)V"))
    private void elysium$sway(CubeMap cubeMap, float pitch, float spin) {
        cubeMap.render(PITCH, SWAY * (float) Math.sin(Math.toRadians(spin * CYCLES)));
    }
}
