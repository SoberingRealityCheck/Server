package dev.elysium.earth.mixin.passage;

import dev.elysium.earth.passage.Sight;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.server.level.ChunkMap;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;

@Mixin(ChunkMap.class)
abstract class SightMapMixin implements Sight.Map {
    // Its values are of a private class.
    @Shadow @Final @SuppressWarnings("rawtypes") private it.unimi.dsi.fastutil.ints.Int2ObjectMap entityMap;

    @Override public Int2ObjectMap<?> elysium$tracked() { return entityMap; }
}
