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

import java.lang.reflect.Method;

/**
 * The cursor while you hold a grappling hook: a dot where you aim, and a second one under it while the hook would
 * catch something there. In the off hand the normal crosshair stays, since the main hand still needs it.
 * Dynamic Crosshair keeps drawing the normal one, and takes over when a click would open or use what you look at.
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
        if (!main && !off || p.isSpectator() || !client.options.getCameraType().isFirstPerson()
                || clickTaken()) {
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

    /** Dynamic Crosshair sees a chest, door, mount or the like in reach: the click goes there, not to the hook. */
    private static boolean clickTaken() {
        if (ACTIVE == null) return false;
        try {
            Object component = ACTIVE.invoke(null);
            if (component == null) return false;
            String click = ((Enum<?>) SECONDARY.invoke(CROSSHAIR.invoke(component))).name();
            return click.endsWith("_BLOCK") || click.contains("_BLOCK_") || click.endsWith("_ENTITY") || click.contains("_ENTITY_");
        } catch (ReflectiveOperationException e) {
            return false;
        }
    }

    // the mod is optional, so it is only looked up by name
    private static final Method ACTIVE, CROSSHAIR, SECONDARY;

    static {
        Method active = null, crosshair = null, secondary = null;
        try {
            active = Class.forName("mod.crend.dynamiccrosshair.component.CrosshairHandler").getMethod("getActiveCrosshair");
            crosshair = active.getReturnType().getMethod("getCrosshair");
            secondary = crosshair.getReturnType().getMethod("secondaryInteraction");
        } catch (ReflectiveOperationException e) {
            active = null;
        }
        ACTIVE = active;
        CROSSHAIR = crosshair;
        SECONDARY = secondary;
    }
}
