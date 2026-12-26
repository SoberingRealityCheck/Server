package folk.sisby.surveyor.mixin;

import folk.sisby.surveyor.Surveyor;
import folk.sisby.surveyor.landmark.Landmark;
import folk.sisby.surveyor.landmark.WorldLandmarks;
import folk.sisby.surveyor.landmark.component.LandmarkComponentTypes;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.village.poi.PoiType;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({ServerLevel.class})
public class MixinServerWorld {
	@Inject(
		method = {"lambda$updatePOIOnBlockStateChange$2"},
		at = {@At("HEAD")}
	)
	public void onPointOfInterestAdded(BlockPos blockPos, Holder<PoiType> poiType, CallbackInfo ci) {
		if (poiType.unwrapKey().isEmpty()) return;
		Identifier poi = poiType.unwrapKey().get().identifier();
		if (!Surveyor.CONFIG.builtins.poiLandmarks.contains(poi.toString())) return;
		// This runs on whichever thread changed the block, worldgen workers included. Reading the block back from such
		// a thread waits on the server thread for a chunk that may be waiting on this worker, and world generation
		// freezes. So take the block from the POI type, read nothing, and add the landmark on the server thread.
		BlockState state = poiType.value().matchingStates().iterator().next();
		BlockPos pos = blockPos.immutable();
		ServerLevel self = (ServerLevel)(Object)this;
		self.getServer().execute(() -> {
			WorldLandmarks landmarks = WorldLandmarks.of(self);
			if (landmarks == null) return;
			landmarks.put(
				Landmark.global(
					Identifier.fromNamespaceAndPath(poi.getNamespace(), "poi/%s/%s/%s/%s".formatted(poi.getPath(), pos.getX(), pos.getY(), pos.getZ())),
					builder -> LandmarkComponentTypes.forState(builder, state, pos)
				)
			);
		});
	}

	@Inject(
		method = {"lambda$updatePOIOnBlockStateChange$0"},
		at = {@At("HEAD")}
	)
	public void onPointOfInterestRemoved(BlockPos blockPos, Holder<PoiType> oldPoiType, CallbackInfo ci) {
		ServerLevel self = (ServerLevel)(Object)this;
		BlockPos pos = blockPos.immutable();
		// Queued like the add above, so the landmark list is only ever touched by the server thread.
		self.getServer().execute(() -> {
			WorldLandmarks landmarks = WorldLandmarks.of(self);
			if (landmarks == null) return;
			landmarks.removeAll(
				l -> l.owner().equals(WorldLandmarks.GLOBAL)
					&& l.id().getPath().startsWith("poi")
					&& l.components().contains(LandmarkComponentTypes.POS)
					&& l.components().get(LandmarkComponentTypes.POS).equals(pos)
			);
		});
	}
}
