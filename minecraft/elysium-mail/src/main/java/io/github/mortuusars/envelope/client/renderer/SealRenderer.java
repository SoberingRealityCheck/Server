package io.github.mortuusars.envelope.client.renderer;

import net.minecraft.util.ARGB;
import net.minecraft.client.renderer.RenderPipelines;
import io.github.mortuusars.envelope.Envelope;
import io.github.mortuusars.envelope.world.item.component.seal.*;
import io.github.mortuusars.mortaar.client.Minecrft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.resources.Identifier;

public class SealRenderer {
    public static final Identifier IRON_DIE_SPRITE = Envelope.resource("seal/die/iron");
    public static final Identifier SEAL_GLINT_SPRITE = Envelope.resource("seal/glint");
    public static final Identifier LOCK_SPRITE = Envelope.resource("seal/lock");
    public static final Identifier LOCKED_OVERLAY_SPRITE = Envelope.resource("seal/locked_overlay");

    public void render(Seal seal, GuiGraphicsExtractor guiGraphics, int x, int y) {
        SealMaterial material = seal.material().value();
        ShadingPalette colors = material.impressionPalette();

        Identifier materialTexture = material.sprite();
        Identifier impressionTexture = seal.impression().value().sprite();

        // Background
        guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, materialTexture, x, y, 32, 32);

        // Side
        int color = colors.side().tint();
        guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, impressionTexture, x + 1, y + 2, 32, 32, color);
        guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, impressionTexture, x, y + 2, 32, 32, color);
        guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, impressionTexture, x - 1, y + 2, 32, 32, color);
        guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, impressionTexture, x + 1, y + 1, 32, 32, color);
        guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, impressionTexture, x, y + 1, 32, 32, color);
        guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, impressionTexture, x - 1, y + 1, 32, 32, color);
        guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, impressionTexture, x + 1, y, 32, 32, color);
        guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, impressionTexture, x, y, 32, 32, color);
        guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, impressionTexture, x - 1, y, 32, 32, color);
        guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, impressionTexture, x + 1, y - 1, 32, 32, color);
        guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, impressionTexture, x, y - 1, 32, 32, color);
        guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, impressionTexture, x - 1, y - 1, 32, 32, color);
        guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, impressionTexture, x, y - 2, 32, 32, color);

        // Shadow
        color = colors.shadow().tint();
        guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, impressionTexture, x, y + 1, 32, 32, color);

        // Highlight
        color = colors.highlight().tint();
        guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, impressionTexture, x, y - 1, 32, 32, color);

        // Base
        color = colors.base().tint();
        guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, impressionTexture, x, y, 32, 32, color);


        if (material.hasGlint()) {
            guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, SEAL_GLINT_SPRITE, 32, 32, 0, 0, x + 1, y + 1, 32, 32);
        }

        seal.lock().ifPresent(lock -> {
            if (lock.isLocked(Minecrft.level())) {
                // Heartbeat pulsing effect:
                double time = (Minecrft.level().getGameTime() + Minecrft.get().getDeltaTracker().getGameTimeDeltaPartialTick(true)) / 20.0;
                double beat = Math.pow((Math.sin(time * Math.PI * 2 * 1) + 1.0) * 0.5, 10);
                float glow = (float) beat * 0.4f;

                guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, LOCKED_OVERLAY_SPRITE, 34, 34,
                      0, 0, x - 1, y - 1, 34, 34);
                guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, LOCKED_OVERLAY_SPRITE, 34, 34, 0, 0, x - 1, y - 1, 34, 34, ARGB.white(glow));

                guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, LOCK_SPRITE, 34, 34,
                      0, 0, x - 1, y - 1, 34, 34);
            }
        });
    }

    public void renderDie(SealSymbol impression, ShadingPalette colors, GuiGraphicsExtractor guiGraphics, int x, int y) {
        // Background
        guiGraphics.blitSprite(RenderPipelines.GUI_TEXTURED, IRON_DIE_SPRITE, x, y, 30, 30);

        Identifier impressionSprite = impression.sprite();

        // flipping the sprite on the X axis is a bit tricky, hopefully it'll not break

        y--;

        // Side
        int color = colors.side().tint();
        mirrored(guiGraphics, impressionSprite, x + 1, y + 1, color);
        mirrored(guiGraphics, impressionSprite, x, y + 1, color);
        mirrored(guiGraphics, impressionSprite, x - 1, y + 1, color);
        mirrored(guiGraphics, impressionSprite, x + 1, y, color);
        mirrored(guiGraphics, impressionSprite, x, y, color);
        mirrored(guiGraphics, impressionSprite, x - 1, y, color);
        mirrored(guiGraphics, impressionSprite, x + 1, y - 1, color);
        mirrored(guiGraphics, impressionSprite, x, y - 1, color);
        mirrored(guiGraphics, impressionSprite, x - 1, y - 1, color);
        mirrored(guiGraphics, impressionSprite, x + 1, y - 2, color);
        mirrored(guiGraphics, impressionSprite, x, y - 2, color);
        mirrored(guiGraphics, impressionSprite, x - 1, y - 2, color);

        // Highlight
        color = colors.highlight().tint();
        mirrored(guiGraphics, impressionSprite, x, y + 1, color);

        // Shadow
        color = colors.shadow().tint();
        mirrored(guiGraphics, impressionSprite, x, y - 1, color);

        // Base
        color = colors.base().tint();
        mirrored(guiGraphics, impressionSprite, x, y, color);

    }

    /** The impression as it is cut in the die: left and right swapped. */
    private static void mirrored(GuiGraphicsExtractor guiGraphics, Identifier sprite, int x, int y, int color) {
        Identifier texture = sprite.withPath(path -> "textures/gui/sprites/" + path + ".png");
        guiGraphics.blit(RenderPipelines.GUI_TEXTURED, texture, x, y, 32, 0, 30, 30, -32, 32, 32, 32, color);
    }

    // Have you seen someone rendering textures this way? Now you have.
    // Patent Pending ™
}
