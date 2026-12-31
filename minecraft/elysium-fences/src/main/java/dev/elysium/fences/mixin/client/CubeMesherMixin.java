package dev.elysium.fences.mixin.client;

import dev.elysium.fences.client.PostSnow;
import io.github.pirut.chunks3.platform.ClientPlatform;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.client.renderer.block.BlockQuadOutput;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.block.dispatch.BlockStateModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/**
 * Draws the snow that lies in the same block as a fence, wall or plant in the 1:1 world. Wilder Wild adds it to vanilla's and
 * Sodium's chunk meshes, but not to those of the cubes, where such a block stood in a hole in the snow. Not required: with an
 * engine that draws in another way the snow is missing again, rather than the game not starting.
 */
@Pseudo
@Mixin(targets = "io.github.pirut.chunks3.client.CubeMesher", remap = false)
abstract class CubeMesherMixin {
    @Redirect(method = "mesh", require = 0, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/block/ModelBlockRenderer;tesselateBlock(Lnet/minecraft/client/renderer/block/BlockQuadOutput;FFFLnet/minecraft/client/renderer/block/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/client/renderer/block/dispatch/BlockStateModel;J)V"))
    private static void elysium$block(ModelBlockRenderer renderer, BlockQuadOutput out, float x, float y, float z, BlockAndTintGetter level,
                                      BlockPos pos, BlockState state, BlockStateModel model, long seed) {
        renderer.tesselateBlock(out, x, y, z, level, pos, state, model, seed);
        BlockState snow = PostSnow.in(state);
        if (snow != null) renderer.tesselateBlock(out, x, y, z, level, pos, snow, PostSnow.model(snow), snow.getSeed(pos));
    }

    @Redirect(method = "mesh", require = 0, at = @At(value = "INVOKE", target = "Lio/github/pirut/chunks3/platform/ClientPlatform$ModelPainter;paint(IIILnet/minecraft/client/renderer/block/BlockAndTintGetter;Lnet/minecraft/core/BlockPos;Lnet/minecraft/world/level/block/state/BlockState;Lnet/minecraft/client/renderer/block/dispatch/BlockStateModel;J)V"))
    private static void elysium$painted(ClientPlatform.ModelPainter painter, int x, int y, int z, BlockAndTintGetter level, BlockPos pos,
                                        BlockState state, BlockStateModel model, long seed) {
        painter.paint(x, y, z, level, pos, state, model, seed);
        BlockState snow = PostSnow.in(state);
        if (snow != null) painter.paint(x, y, z, level, pos, snow, PostSnow.model(snow), snow.getSeed(pos));
    }
}
