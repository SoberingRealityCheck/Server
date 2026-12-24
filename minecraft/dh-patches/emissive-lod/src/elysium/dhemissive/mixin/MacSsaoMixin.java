package elysium.dhemissive.mixin;

import com.seibel.distanthorizons.core.jar.EPlatform;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Client only, macOS only. Works around a DH crash, not part of the emissive falloff.
 *
 * DH's SSAO shader calls dFdxFine, which GLA advertises on Mac but cannot compile. The
 * renderer then keeps a null shader, and the next frame turns DH rendering off. The
 * config setting is not enough: it has come back on by itself. Iris replaces SSAO while
 * a shader pack is on, so nothing is lost there.
 */
@Mixin(targets = "com.seibel.distanthorizons.common.render.openGl.postProcessing.ssao.GlDhSSAORenderer", remap = false)
public class MacSsaoMixin
{
	@Inject(method = "render", at = @At("HEAD"), cancellable = true, remap = false)
	private void elysium$skipOnMac(CallbackInfo info)
	{
		if (EPlatform.get() == EPlatform.MACOS)
		{
			info.cancel();
		}
	}
}
