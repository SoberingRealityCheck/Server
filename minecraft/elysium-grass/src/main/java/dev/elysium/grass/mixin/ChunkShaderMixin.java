package dev.elysium.grass.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.BindGroupLayout;
import com.mojang.blaze3d.shaders.UniformType;
import dev.elysium.grass.WindBuffer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

/** Tells Sodium's terrain pipelines about the wind block. */
@Pseudo
@Mixin(targets = "net.caffeinemc.mods.sodium.client.render.chunk.ShaderChunkRenderer")
abstract class ChunkShaderMixin {
    @WrapOperation(method = "<clinit>", at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/pipeline/BindGroupLayout$Builder;build()Lcom/mojang/blaze3d/pipeline/BindGroupLayout;"), require = 0)
    private static BindGroupLayout elysium$wind(BindGroupLayout.Builder builder, Operation<BindGroupLayout> build) {
        return build.call(builder.withUniform(WindBuffer.NAME, UniformType.UNIFORM_BUFFER));
    }
}
