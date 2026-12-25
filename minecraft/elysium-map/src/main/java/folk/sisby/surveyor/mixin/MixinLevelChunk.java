package folk.sisby.surveyor.mixin;

import folk.sisby.surveyor.terrain.EditedChunk;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({LevelChunk.class})
public class MixinLevelChunk implements EditedChunk {
	@Unique
	private boolean elysium$edited;

	@Inject(
		method = {"setBlockState"},
		at = {@At("RETURN")}
	)
	private void markEdited(BlockPos pos, BlockState state, int flags, CallbackInfoReturnable<BlockState> cir) {
		if (cir.getReturnValue() != null) { // null: nothing changed
			this.elysium$edited = true;
		}
	}

	@Override
	public boolean elysium$edited() {
		return this.elysium$edited;
	}
}
