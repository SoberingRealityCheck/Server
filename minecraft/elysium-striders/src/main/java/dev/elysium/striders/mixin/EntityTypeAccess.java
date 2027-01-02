package dev.elysium.striders.mixin;

import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(EntityType.class)
public interface EntityTypeAccess {
    @Mutable
    @Accessor("dimensions")
    void elysium$setDimensions(EntityDimensions dimensions);
}
