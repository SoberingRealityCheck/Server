package dev.elysium.menu.mixin;

import dev.elysium.menu.RegionNames;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Liminalia decides whether to announce a biome from its id, so hand it the region's id instead. */
@Pseudo
@Mixin(targets = "id.xzeelarcadia.liminalia.title.BiomeTitleHandler", remap = false)
public class LiminaliaRegionMixin {
	@ModifyVariable(method = "observe", at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
	private Identifier elysium$region(Identifier biome) {
		return RegionNames.region(biome);
	}
}
