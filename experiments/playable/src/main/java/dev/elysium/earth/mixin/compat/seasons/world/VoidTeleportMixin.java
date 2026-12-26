package dev.elysium.earth.mixin.compat.seasons.world;

import dev.elysium.earth.compat.Ground;
import java.util.Set;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.commands.LookAt;
import net.minecraft.server.commands.TeleportCommand;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Datapacks get rid of a mob by sending it far down into the void ({@code tp @s ~ ~-1000 ~}). Cubes have rock there,
 * where it lived on or left its drops, so it goes at once, as in the void.
 */
@Mixin(TeleportCommand.class)
abstract class VoidTeleportMixin {
    /** Straight down by at least this, to below where an ordinary world ends. */
    private static final double DROP = 500, VOID = -128;

    @Inject(method = "performTeleport", at = @At("HEAD"), cancellable = true)
    private static void elysium$void(CommandSourceStack source, Entity entity, ServerLevel level, double x, double y, double z,
                                     Set<Relative> relative, float yaw, float pitch, LookAt look, CallbackInfo info) {
        if (entity instanceof Player || entity.level() != level || entity.getY() - y < DROP
                || Math.abs(entity.getX() - x) > 1 || Math.abs(entity.getZ() - z) > 1) return;
        double ordinary = Ground.ordinaryY(level, x, y, z);
        if (ordinary == y || ordinary > VOID) return;
        entity.discard();
        info.cancel();
    }
}
