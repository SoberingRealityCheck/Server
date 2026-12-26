package dev.elysium.map.mixin;

import dev.elysium.map.CubicSurvey;
import io.github.pirut.chunks3.Cube;
import io.github.pirut.chunks3.CubeWorld;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Tells the map what changed in a cubic world. Chunks3 has no events for it. Its own class, so names are not remapped. */
@Mixin(value = CubeWorld.class, remap = false)
abstract class CubeWorldMixin {
	@Shadow @Final protected Level level;

	/** The server calls this for a cube that arrived or was rewritten whole. */
	@Inject(method = "refreshTops", at = @At("TAIL"))
	private void elysium$arrived(Cube cube, CallbackInfo info) {
		if (level instanceof ServerLevel server) CubicSurvey.cubeArrived(server, cube);
	}

	/** Called for every changed block, once it is stored. */
	@Inject(method = "updateTop", at = @At("TAIL"))
	private void elysium$changed(BlockPos pos, BlockState state, CallbackInfo info) {
		if (level instanceof ServerLevel server) CubicSurvey.blockChanged(server, pos);
	}

	@Inject(method = "forget", at = @At("HEAD"))
	private void elysium$leaving(Cube cube, CallbackInfo info) {
		if (level instanceof ServerLevel server) CubicSurvey.cubeLeaving(server, cube);
	}
}
