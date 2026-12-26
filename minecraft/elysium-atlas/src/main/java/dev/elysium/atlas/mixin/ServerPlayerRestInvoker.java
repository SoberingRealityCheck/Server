package dev.elysium.atlas.mixin;

import java.util.Optional;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ServerPlayer.class)
public interface ServerPlayerRestInvoker {
    @Invoker("findRespawnAndUseSpawnBlock")
    static Optional<?> elysium$findRespawn(ServerLevel level, ServerPlayer.RespawnConfig config, boolean keepInventory) {
        throw new AssertionError();
    }
}
