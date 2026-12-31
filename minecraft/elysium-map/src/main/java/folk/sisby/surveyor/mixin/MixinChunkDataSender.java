package folk.sisby.surveyor.mixin;

import dev.elysium.map.CubicWorld;
import dev.elysium.map.NetherSurvey;
import folk.sisby.surveyor.Surveyor;
import folk.sisby.surveyor.SurveyorExploration;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.PlayerChunkSender;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin({PlayerChunkSender.class})
public class MixinChunkDataSender {
	@Inject(
		method = {"sendChunk"},
		at = {@At("HEAD")}
	)
	private static void sendChunkData(ServerGamePacketListenerImpl handler, ServerLevel world, LevelChunk chunk, CallbackInfo ci) {
		if (CubicWorld.is(world)) return; // An empty chunk: CubicSurvey reveals land as its cubes are recorded
		if (NetherSurvey.leftToServer(world) && NetherSurvey.applies(world) && Surveyor.CONFIG.netherRevealRadius > 0) return; // FarSurvey reveals it, record and all
		SurveyorExploration.of(handler.getPlayer()).addChunk(chunk.getLevel().dimension(), chunk.getPos(), false);
	}
}
