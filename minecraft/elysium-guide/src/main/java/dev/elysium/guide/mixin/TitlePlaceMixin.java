package dev.elysium.guide.mixin;

import dev.elysium.guide.client.Titles;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Hands Liminalia the place to announce instead of the biome underfoot. */
@Pseudo
@Mixin(targets = "id.xzeelarcadia.liminalia.title.BiomeTitleHandler", remap = false)
public class TitlePlaceMixin {
    @ModifyVariable(method = "observe", at = @At("HEAD"), argsOnly = true, ordinal = 0)
    private Identifier elysium$place(Identifier biome) { return Titles.place(); }
}
