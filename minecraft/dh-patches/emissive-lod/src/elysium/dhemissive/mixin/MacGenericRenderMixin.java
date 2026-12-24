package elysium.dhemissive.mixin;

import com.seibel.distanthorizons.core.jar.EPlatform;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Client only, macOS only. Works around a DH 3.5.0 crash, not part of the emissive falloff.
 *
 * On Mac, init() returns before creating the shader programs. 3.3.2 never used them there,
 * but 3.5.0's preRender() does and throws a NullPointerException, which turns DH rendering
 * off. Skipping these methods draws what 3.3.2 drew: no DH clouds or beacons.
 * Drop this when DH fixes it.
 */
@Mixin(targets = "com.seibel.distanthorizons.common.render.openGl.generic.GlGenericObjectRenderer", remap = false)
public class MacGenericRenderMixin
{
	@Inject(method = {"preRender", "render", "postRender"}, at = @At("HEAD"), cancellable = true, remap = false)
	private void elysium$skipOnMac(CallbackInfo info)
	{
		if (EPlatform.get() == EPlatform.MACOS)
		{
			info.cancel();
		}
	}
}
