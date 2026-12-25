package dev.elysium.gear.client;

import dev.elysium.gear.GrappleHook;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/** Reels the local player in to their own hook. */
final class Reel {
    private static final double SPEED = 1.1;       // blocks per tick
    private static boolean hopped;
    /** Ticks left of scrambling over a lip. */
    private static int climbing;
    private static int current = -1;

    static void tick(Minecraft client) {
        LocalPlayer p = client.player;
        if (p == null || client.level == null || p.isShiftKeyDown()) return;
        for (var e : client.level.entitiesForRendering()) {
            if (!(e instanceof GrappleHook hook) || hook.owner() != p) continue;
            if (current != hook.getId()) {
                current = hook.getId();
                hopped = false;
                climbing = 0;
            }
            // the player's middle goes to the anchor; over a ledge, their feet do
            Direction ledge = hook.ledge();
            Vec3 gap = hook.position().subtract(p.position().add(0, ledge == null ? 1 : 0, 0));
            double far = gap.length();
            if (climbing > 0) {
                // up until the feet clear the lip, then a short step forward onto it
                climbing--;
                boolean clear = p.getY() > hook.getY() - 0.25;
                if (clear) climbing = Math.min(climbing, 3);
                double step = clear ? 0.17 : 0.1;
                p.setDeltaMovement(ledge.getStepX() * step, clear ? 0.0 : 0.35, ledge.getStepZ() * step);
                return;
            }
            if (hopped) return;
            if (ledge != null && far < 1.5) {
                climbing = 12;
                hopped = true;
            } else if (ledge == null && far < 1.2) {
                // hang there; jump kicks off upward, sneak lets go
                if (client.options.keyJump.isDown()) {
                    p.setDeltaMovement(0, 0.6, 0);
                    hopped = true;
                } else {
                    p.setDeltaMovement(gap.scale(0.2));
                }
            } else {
                p.setDeltaMovement(p.getDeltaMovement().lerp(gap.normalize().scale(Math.min(SPEED, far * 0.4)), 0.4));
            }
            return;
        }
    }
}
