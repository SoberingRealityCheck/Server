package dev.elysium.earth.mixin.compat.seasons.ecliptic;

import net.minecraft.world.level.biome.BiomeManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A number made from the world's seed that the client knows too. */
@Mixin(BiomeManager.class)
public interface BiomeSeedAccess {
    @Accessor("biomeZoomSeed") long elysium$seed();
}
