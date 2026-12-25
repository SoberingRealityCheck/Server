package folk.sisby.surveyor.mixin;

import folk.sisby.surveyor.ServerSummary;
import folk.sisby.surveyor.SurveyorServer;
import net.minecraft.server.MinecraftServer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin({MinecraftServer.class})
public class MixinMinecraftServer implements SurveyorServer {
	@Unique
	private ServerSummary surveyor$summary = null;

	@Override
	public ServerSummary surveyor$getSummary() {
		return this.surveyor$summary;
	}

	@Inject(
		method = {"loadLevel"},
		at = {@At(
			value = "INVOKE",
			target = "Lnet/minecraft/server/MinecraftServer;prepareLevels()V"
		)}
	)
	public void loadSummary(CallbackInfo ci) {
		MinecraftServer self = (MinecraftServer)(Object)this;
		if (this.surveyor$summary == null) {
			this.surveyor$summary = ServerSummary.load(self);
			this.surveyor$summary.loadWorlds();
		}
	}

	@Inject(
		method = {"saveAllChunks"},
		at = {@At(
			value = "INVOKE",
			target = "Lnet/minecraft/server/MinecraftServer;getSingleplayerProfile()Lcom/mojang/authlib/GameProfile;"
		)}
	)
	private void saveSummary(boolean suppressLogs, boolean flush, boolean force, CallbackInfoReturnable<Boolean> cir) {
		if (this.surveyor$summary != null) {
			this.surveyor$summary.save(force, suppressLogs);
		}
	}
}
