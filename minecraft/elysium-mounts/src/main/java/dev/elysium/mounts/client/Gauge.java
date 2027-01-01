package dev.elysium.mounts.client;

import dev.elysium.mounts.ElysiumMounts;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;
import net.minecraft.util.ARGB;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.animal.equine.AbstractHorse;

/**
 * A few marks under the crosshair that come and go: four horseshoes for the pace, a line for the wind left, and hearts for trust when it
 * is patted. (They were on the jump bar, which AutoHUD hides unless the jump key is down.)
 */
public final class Gauge {
    private static final Identifier SHOE = ElysiumMounts.id("hud/pace"), HEART = ElysiumMounts.id("hud/trust"), EMPTY = ElysiumMounts.id("hud/trust_empty");
    private static final int PALE = 0xF2ECD8, GOLD = 0xFFC94D, RED = 0xE8684A, STEP = 9, WIDE = 4 * STEP - 2;

    /** Ticks left of showing the pace, of the fourth shoe turning it down, and of the hearts; and whether that pat did it good. */
    private static int paces, refused, hearts, was;
    private static boolean glad;

    private Gauge() {}

    static void register() { HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, ElysiumMounts.id("pace"), (g, delta) -> draw(g, delta.getGameTimeDeltaPartialTick(false))); }

    static void refuse() { paces = Math.max(paces, 40); refused = 24; }

    static void patted(boolean counted) { hearts = 50; glad = counted; }

    static void tick(Rider r) {
        if (!r.riding()) { paces = refused = hearts = was = 0; return; }
        if (r.pace() != was) { paces = 50; was = r.pace(); }
        if (r.pace() == Rider.GALLOP || r.wind() < 1) paces = Math.max(paces, 12);                         // for as long as it matters
        if (paces > 0) paces--;
        if (refused > 0) refused--;
        if (hearts > 0) hearts--;
    }

    private static void draw(GuiGraphicsExtractor g, float partial) {
        Rider r = Rider.ME;
        AbstractHorse m = r.mount();
        Minecraft mc = Minecraft.getInstance();
        if (m == null || mc.gui.screen() != null) return;
        int x = (g.guiWidth() - WIDE) / 2, y = g.guiHeight() / 2 + 15;
        float fade = Mth.clamp((paces - partial) / 10, 0, 1);
        if (fade > 0.02f) {
            float beat = 0.5f + 0.5f * Mth.sin((mc.player.tickCount + partial) * 0.5f);
            for (int i = 1; i <= 4; i++) {
                int colour = i == 4 ? GOLD : PALE;
                float a = 0.28f;
                if (i <= r.took()) a = 1;
                else if (i <= r.pace()) a = 0.3f + 0.5f * beat;                                            // asked for, and held back by the ground or its nerves
                if (i == 4 && (refused > 0 || r.spent())) { colour = RED; a = refused > 0 ? 0.35f + 0.65f * beat : 0.45f; }
                g.blitSprite(RenderPipelines.GUI_TEXTURED, SHOE, x + (i - 1) * STEP, y, 7, 7, ARGB.color(a * fade, colour));
            }
            if (r.wind() < 1 || r.pace() == Rider.GALLOP) {
                boolean low = r.spent() || r.wind() < 0.25f;
                int top = y + 9;
                g.fill(x - 1, top - 1, x + WIDE + 1, top + 3, ARGB.color(0.55f * fade, 0x000000));
                g.fill(x, top, x + Math.round(WIDE * r.wind()), top + 2, ARGB.color((low ? 0.6f + 0.4f * beat : 1) * fade, low ? RED : PALE));
                if (r.spent()) g.fill(x + Math.round(WIDE * Rider.RESTED), top, x + Math.round(WIDE * Rider.RESTED) + 1, top + 2, ARGB.color(fade, GOLD));     // when it can again
            }
        }
        float shown = Mth.clamp((hearts - partial) / 10, 0, 1);
        if (shown > 0.02f) {
            float pop = glad && hearts > 40 ? (hearts - 40 - partial) / 10 : 0;
            trust(g, g.guiWidth() / 2 - 22, y + 15 - Math.round(3 * Mth.sin(pop * Mth.PI)), ElysiumMounts.trust(m), shown * (glad ? 1 : 0.55f));
        }
    }

    /** Five hearts, 45 wide, filled by as much as it trusts people. */
    public static void trust(GuiGraphicsExtractor g, int x, int y, float trust, float alpha) {
        int tint = ARGB.color(alpha, 0xFFFFFF), full = trust <= 0 ? 0 : Math.max(3, Math.round(trust * 45));
        for (int i = 0; i < 5; i++) g.blitSprite(RenderPipelines.GUI_TEXTURED, EMPTY, x + i * 9, y, 9, 8, tint);
        if (full <= 0) return;
        g.enableScissor(x, y, x + full, y + 9);
        for (int i = 0; i < 5; i++) g.blitSprite(RenderPipelines.GUI_TEXTURED, HEART, x + i * 9, y, 9, 8, tint);
        g.disableScissor();
    }
}
