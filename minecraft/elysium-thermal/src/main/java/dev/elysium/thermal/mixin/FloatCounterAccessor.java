package dev.elysium.thermal.mixin;

import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The server kicks a player who floats for 80 ticks. Riding a tall column takes about that long. */
@Mixin(ServerGamePacketListenerImpl.class)
public interface FloatCounterAccessor {
    @Accessor("aboveGroundTickCount")
    void elysium$setFloatingTicks(int ticks);
}
