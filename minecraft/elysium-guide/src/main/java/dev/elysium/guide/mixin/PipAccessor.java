package dev.elysium.guide.mixin;

import com.mojang.blaze3d.textures.GpuTexture;
import net.minecraft.client.gui.render.pip.PictureInPictureRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The picture an off-screen entity drawing ends up in, so it can be read back. */
@Mixin(PictureInPictureRenderer.class)
public interface PipAccessor {
    @Accessor("texture") GpuTexture elysium_guide$texture();
}
