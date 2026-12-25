package io.github.pirut.chunks3.mixin;

import com.mojang.blaze3d.vertex.BufferBuilder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** How many vertices a builder holds, so the cube mesher can tell which block wrote which of them. */
@Mixin(BufferBuilder.class)
public interface BufferBuilderAccess {
    @Accessor("vertices")
    int chunks3$vertices();
}
