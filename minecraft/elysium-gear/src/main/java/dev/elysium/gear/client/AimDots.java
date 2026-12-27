package dev.elysium.gear.client;

import dev.elysium.gear.ElysiumGear;
import dev.elysium.gear.GrapplingHookItem;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.HitResult;

/**
 * The cursor while you hold a grappling hook: a dot where you aim, and a second one under it while the hook would
 * catch something there. In the off hand the normal crosshair stays, since the main hand still needs it.
 */
final class AimDots {
    private static final Identifier DOT = ElysiumGear.id("hud/aim_dot");
    private static final int SIZE = 3;
    /** From the aim dot to the reach dot, and from the middle of the normal crosshair to clear its lower arm. */
    private static final int BELOW = 6, BELOW_CROSSHAIR = 9;

    static void register() {
        HudElementRegistry.replaceElement(VanillaHudElements.CROSSHAIR, normal -> (g, delta) -> draw(normal, g, delta));
    }

    private static void draw(HudElement normal, GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft client = Minecraft.getInstance();
        LocalPlayer p = client.player;
        boolean main = p != null && p.getMainHandItem().is(ElysiumGear.GRAPPLING_HOOK);
        boolean off = p != null && p.getOffhandItem().is(ElysiumGear.GRAPPLING_HOOK);
        if (!main && !off || p.isSpectator() || !client.options.getCameraType().isFirstPerson()) {
            normal.extractRenderState(g, delta);
            return;
        }
        if (main) dot(g, 0);
        else normal.extractRenderState(g, delta);
        float partial = delta.getGameTimeDeltaPartialTick(true);
        if (GrapplingHookItem.aim(p.level(), p, p.getEyePosition(partial), p.getViewVector(partial)).getType() != HitResult.Type.MISS) {
            dot(g, main ? BELOW : BELOW_CROSSHAIR);
        }
    }

    private static void dot(GuiGraphicsExtractor g, int below) {
        g.blitSprite(RenderPipelines.CROSSHAIR, DOT, (g.guiWidth() - SIZE) / 2, (g.guiHeight() - SIZE) / 2 + below, SIZE, SIZE);
    }
}
