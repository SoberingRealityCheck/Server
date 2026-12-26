package dev.elysium.earth.mixin.compat.seasons.ecliptic;

import java.util.concurrent.ConcurrentHashMap;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(targets = "io.github.pirut.chunks3.client.FarFaces")
public interface FarFacesAccess {
    @Accessor("tints") ConcurrentHashMap<?, ?> elysium$tints();
}
