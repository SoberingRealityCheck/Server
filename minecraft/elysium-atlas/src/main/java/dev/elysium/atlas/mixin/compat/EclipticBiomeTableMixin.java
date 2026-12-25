package dev.elysium.atlas.mixin.compat;

import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Ecliptic Seasons keeps a table with one row per biome, in registry id order, and looks rows up by id. When it
 * refreshes the table it finds a biome's row with Holder.is(id). Our variants answer true for their parent's id
 * (HolderReferenceMixin), so the parent took over a variant's row: rows were lost, the rest shifted, and saved
 * column ids named the wrong biomes (snow in spring, wrong weather). Match the row's own id only.
 * Optional: skipped when Ecliptic is absent.
 */
@Pseudo
@Mixin(targets = "com.teamtea.eclipticseasons.common.core.biome.WeatherManager", remap = false)
abstract class EclipticBiomeTableMixin {
    @Redirect(method = "lambda$informUpdateBiomes$2", require = 0,
            at = @At(value = "INVOKE", target = "Lnet/minecraft/core/Holder;is(Lnet/minecraft/resources/Identifier;)Z"))
    private static boolean elysium_atlas$exactRow(Holder<?> row, Identifier id) {
        return row.unwrapKey().map(key -> key.identifier().equals(id)).orElse(false);
    }
}
