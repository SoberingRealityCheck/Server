package dev.elysium.earth.mixin.client;

import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import net.minecraft.client.player.LocalPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ClientPacketListener.class)
public interface LoadingAccess {
    @Accessor("levelLoadTracker") LevelLoadTracker elysium$tracker();
    @Accessor("levelLoadTracker") void elysium$setTracker(LevelLoadTracker tracker);
    @Invoker("setClientLoaded") void elysium$setLoaded(boolean loaded);
    @Invoker("startWaitingForNewLevel") void elysium$startWaiting(LocalPlayer player, ClientLevel level, LevelLoadingScreen.Reason reason);
}
