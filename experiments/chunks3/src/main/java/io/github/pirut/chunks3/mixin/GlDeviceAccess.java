package io.github.pirut.chunks3.mixin;

import com.mojang.blaze3d.opengl.DirectStateAccess;
import com.mojang.blaze3d.opengl.FrameBufferCache;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** The OpenGL device's framebuffers, to draw into the level's own with GL calls of ours. */
@Mixin(targets = "com.mojang.blaze3d.opengl.GlDevice")
public interface GlDeviceAccess {
    @Invoker("directStateAccess") DirectStateAccess chunks3$directStateAccess();
    @Invoker("frameBufferCache") FrameBufferCache chunks3$frameBufferCache();
}
