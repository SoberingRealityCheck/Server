package dev.elysium.heat.client;

import dev.elysium.heat.ElysiumHeat;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.ChatFormatting;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ARGB;

/** The warning: hot air creeps in from the edges of the view long before it burns, and wavers more the hotter it gets. */
public final class ElysiumHeatClient implements ClientModInitializer {
    private static final Identifier HAZE = ElysiumHeat.id("textures/misc/heat_haze.png");
    /** Heat at which it starts to show. */
    private static final float SHOWS = 0.15f;

    private float shown, before;

    @Override
    public void onInitializeClient() {
        HudElementRegistry.attachElementBefore(VanillaHudElements.CROSSHAIR, ElysiumHeat.id("haze"), this::draw);
        ClientTickEvents.END_CLIENT_TICK.register(this::tick);
        ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
            if (stack.is(ElysiumHeat.KEEPS_HEAT_OUT)) lines.add(Math.min(1, lines.size()), Component.translatable("tooltip.elysium_heat.keeps_heat_out").withStyle(ChatFormatting.GOLD));
        });
    }

    private void tick(Minecraft game) {
        before = shown;
        if (game.player == null || game.level == null) { shown = before = 0; return; }
        if (game.isPaused()) return;
        // the server speaks four times a second: ease between
        shown += (ElysiumHeat.heat(game.player) - shown) * 0.15f;
        if (shown > SHOWS && game.player.tickCount % (shown > 0.8f ? 12 : 26) == 0)
            game.level.playLocalSound(game.player.getX(), game.player.getEyeY(), game.player.getZ(), SoundEvents.FIRE_AMBIENT, SoundSource.AMBIENT, 0.6f * shown, 0.6f + 0.5f * shown, false);
    }

    private void draw(GuiGraphicsExtractor g, DeltaTracker delta) {
        Minecraft game = Minecraft.getInstance();
        float partial = delta.getGameTimeDeltaPartialTick(true), heat = before + (shown - before) * partial;
        if (heat <= SHOWS || game.player == null) return;
        float strength = (heat - SHOWS) / (1 - SHOWS);
        double time = (game.player.tickCount + partial) / 20.0;
        // two copies, each breathing at its own pace, so the edge seems to swim
        for (int k = 0; k < 2; k++) {
            double beat = Math.sin(time * (k == 0 ? 2.1 : 3.4) * (1 + 0.5 * strength) + k * 2);
            double grow = 0.28 * (1 - strength) + 0.05 + 0.035 * beat;
            int over = (int) (g.guiWidth() * grow), up = (int) (g.guiHeight() * grow);
            int w = g.guiWidth() + 2 * over, h = g.guiHeight() + 2 * up;
            // the second is turned about, so its wisps lie elsewhere
            float u = k == 0 ? 0 : w;
            g.blit(RenderPipelines.GUI_TEXTURED, HAZE, -over, -up, u, 0, w, h, k == 0 ? w : -w, h, ARGB.white((float) (0.35 + 0.4 * strength + 0.06 * beat)));
        }
    }
}
