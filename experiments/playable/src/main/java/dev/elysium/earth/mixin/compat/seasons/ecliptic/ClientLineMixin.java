package dev.elysium.earth.mixin.compat.seasons.ecliptic;

import com.teamtea.eclipticseasons.client.ClientEventHandler;
import dev.elysium.earth.compat.SnowLine;
import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The client has a level tick of its own, that never reaches MapChecker's. Every tick, so a new term and its line show at once. */
@Mixin(ClientEventHandler.class)
abstract class ClientLineMixin {
    @Inject(method = "onLevelTick", at = @At("HEAD"))
    private static void elysium$snowLine(ClientLevel level, CallbackInfo info) { SnowLine.update(level); }
}
