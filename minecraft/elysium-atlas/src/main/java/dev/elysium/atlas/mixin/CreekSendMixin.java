package dev.elysium.atlas.mixin;

import dev.elysium.atlas.Atlas;
import dev.elysium.atlas.CreekFlowPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.network.PlayerChunkSender;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Sends a chunk's current just ahead of the chunk, so the client has it when it first draws the water. */
@Mixin(PlayerChunkSender.class)
public class CreekSendMixin {
    @Inject(method = "sendChunk", at = @At("HEAD"))
    private static void elysium_atlas$current(ServerGamePacketListenerImpl connection, ServerLevel level, LevelChunk chunk,
                                              CallbackInfo ci) {
        if (!Atlas.active() || level.dimension() != Level.OVERWORLD || Atlas.get().creekFlow == null) return;
        // the host of a singleplayer world reads the bake itself
        if (level.getServer().isSingleplayerOwner(connection.player.nameAndId())) return;
        if (!ServerPlayNetworking.canSend(connection, CreekFlowPayload.TYPE)) return;
        int x = chunk.getPos().x(), z = chunk.getPos().z();
        byte[] headings = Atlas.get().creekFlow.chunk(x, z);
        if (headings.length > 0) ServerPlayNetworking.send(connection.player, new CreekFlowPayload(x, z, headings));
    }
}
