package dev.elysium.earth.mixin.compat;

import dev.elysium.earth.EarthSpawn;
import io.github.pirut.chunks3.ServerCubeWorld;
import java.util.Set;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.network.chat.Component;
import net.minecraft.server.commands.LookAt;
import net.minecraft.server.commands.TeleportCommand;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Relative;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * {@code /tp} to a far place of the Earth moves the player once the land there has come. Moved at once, everything that
 * asks about the ground round them made the server thread wait for the map: half a minute for everybody at worst.
 */
@Mixin(TeleportCommand.class)
abstract class FarTeleportMixin {
    /** Blocks from here that count as a new place. */
    @Unique private static final double ELYSIUM$FAR = 256;
    /** Set while a move that waited goes through. Server thread only. */
    @Unique private static boolean elysium$ready;

    @Shadow private static void performTeleport(CommandSourceStack source, Entity victim, ServerLevel level, double x, double y, double z,
            Set<Relative> relatives, float yRot, float xRot, LookAt lookAt) { throw new AssertionError(); }

    @Inject(method = "performTeleport", at = @At("HEAD"), cancellable = true)
    private static void elysium$wait(CommandSourceStack source, Entity victim, ServerLevel level, double x, double y, double z,
            Set<Relative> relatives, float yRot, float xRot, LookAt lookAt, CallbackInfo ci) {
        if (elysium$ready || !(victim instanceof ServerPlayer player)) return;
        ServerCubeWorld cubes = EarthSpawn.cubes(level);
        if (cubes == null || player.level() == level && Math.hypot(player.getX() - x, player.getZ() - z) < ELYSIUM$FAR) return;
        ci.cancel();
        source.sendSuccess(() -> Component.literal("Waiting for the land there...").withStyle(ChatFormatting.GRAY), false);
        cubes.readyGround((int) Math.floor(x), (int) Math.floor(z)).whenCompleteAsync((done, failure) -> {
            if (player.isRemoved()) return;
            elysium$ready = true;
            try {
                performTeleport(source, victim, level, x, y, z, relatives, yRot, xRot, lookAt);
            } catch (Throwable refused) { // a place out of the world: vanilla's own complaint
                source.sendFailure(Component.literal(String.valueOf(refused.getMessage())));
            } finally {
                elysium$ready = false;
            }
        }, source.getServer());
    }
}
