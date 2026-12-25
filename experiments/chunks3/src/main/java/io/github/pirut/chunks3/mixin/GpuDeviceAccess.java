package io.github.pirut.chunks3.mixin;

import com.mojang.blaze3d.systems.GpuDevice;
import com.mojang.blaze3d.systems.GpuDeviceBackend;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The device behind the game's GPU calls, to reach its OpenGL state. */
@Mixin(GpuDevice.class)
public interface GpuDeviceAccess {
    @Accessor("backend") GpuDeviceBackend chunks3$backend();
}
