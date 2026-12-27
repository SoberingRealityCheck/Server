package io.github.pirut.chunks3.fabric.mixin;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.SpriteContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** A sprite's pixels as loaded, which NeoForge exposes and vanilla keeps private. */
@Mixin(SpriteContents.class)
public interface SpriteContentsAccess {
    @Accessor("originalImage") NativeImage chunks3$originalImage();
    /** The picture at each mip level, the first as loaded. */
    @Accessor("byMipLevel") NativeImage[] chunks3$byMipLevel();
}
