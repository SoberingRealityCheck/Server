package io.github.pirut.chunks3.mixin;

import net.minecraft.world.level.lighting.LayerLightSectionStorage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(LayerLightSectionStorage.class)
public interface LightStorageAccess {
    @Invoker("storingLightForSection") boolean chunks3$stores(long section);
}
