package io.github.pirut.chunks3.mixin;

import com.mojang.blaze3d.opengl.GlProgram;
import com.mojang.blaze3d.opengl.VertexArrayCache;
import com.mojang.blaze3d.pipeline.RenderPipeline;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** What the game's GL encoder last bound, which it binds again only when it changes: unset after GL calls of ours. */
@Mixin(targets = "com.mojang.blaze3d.opengl.GlCommandEncoder")
public interface GlCommandEncoderAccess {
    @Accessor("lastPipeline") void chunks3$setLastPipeline(RenderPipeline pipeline);
    @Accessor("lastProgram") void chunks3$setLastProgram(GlProgram program);
    @Accessor("lastVertexArray") void chunks3$setLastVertexArray(VertexArrayCache.VertexArray array);
}
