package dev.elysium.menu.mixin;

import dev.elysium.menu.RegionNames;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Names the region ids made by {@link RegionNames}, which have no lang entry of their own. */
@Pseudo
@Mixin(targets = "id.xzeelarcadia.liminalia.title.TitleFactory", remap = false)
public class LiminaliaNameMixin {
	@Inject(method = "translate", at = @At("HEAD"), cancellable = true, require = 0)
	private static void elysium$regionName(String override, String key, String fallback,
			CallbackInfoReturnable<String> cir) {
		String name = RegionNames.name(key);
		if (name != null) cir.setReturnValue(name);
	}
}
