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
 * A few marks in the lower right corner that come and go as AutoHUD's bars do: four horseshoes for the pace, a line for the wind left, and
 * hearts for trust when it is patted. (Not on the jump bar, which AutoHUD hides unless the jump key is down.)
 */
public final class Gauge {
    private static final Identifier SHOE = ElysiumMounts.id("hud/pace"), HEART = ElysiumMounts.id("hud/trust"), EMPTY = ElysiumMounts.id("hud/trust_empty");
    private static final int PALE = 0xF2ECD8, GOLD = 0xFFC94D, RED = 0xE8684A, STEP = 9, WIDE = 4 * STEP - 2;
    /** AutoHUD's own timing: up for 40 ticks after a change, then faded and sunk in 10. And how far from the edges, and how far to sink. */
    private static final int HOLD = 40, EDGE = 6, SINK = 20;
    private static final float SPEED = 0.1f;

    /** Ticks left of showing the pace, of the fourth shoe turning it down, and of the hearts; the last pace shown; whether that pat did it good. */
    private static int paces, refused, hearts, was;
    private static boolean glad;
    /** How far in the pace and the hearts are, 0 to 1, now and a tick ago. */
    private static float pace, paceWas, heart, heartWas;

    private Gauge() {}

    static void register() { HudElementRegistry.attachElementAfter(VanillaHudElements.CROSSHAIR, ElysiumMounts.id("pace"), (g, delta) -> draw(g, delta.getGameTimeDeltaPartialTick(false))); }

    static void refuse() { paces = HOLD; refused = 24; }

    static void patted(boolean counted) { hearts = HOLD; glad = counted; }

    static void tick(Rider r) {
        paceWas = pace;
        heartWas = heart;
        if (!r.riding()) { paces = refused = hearts = was = 0; pace = paceWas = heart = heartWas = 0; return; }
        if (r.pace() != was) { paces = HOLD; was = r.pace(); }                                               // not each time the ground holds it back, or hills would keep it up
        if (r.pace() == Rider.GALLOP || r.spent()) paces = HOLD;                                            // while the wind runs out, and until it can gallop again
        pace = Mth.clamp(pace + (paces > 0 ? SPEED : -SPEED), 0, 1);
        heart = Mth.clamp(heart + (hearts > 0 ? SPEED : -SPEED), 0, 1);
        if (paces > 0) paces--;
        if (refused > 0) refused--;
        if (hearts > 0) hearts--;
    }

    static String state() { return String.format("marks %.1f hearts %.1f", pace, heart); }

    private static int sunk(float in) { return Math.round(SINK * (1 - in) * (1 - in)); }

    private static void draw(GuiGraphicsExtractor g, float partial) {
        Rider r = Rider.ME;
        AbstractHorse m = r.mount();
        Minecraft mc = Minecraft.getInstance();
        if (m == null || mc.gui.screen() != null) return;
        float fade = Mth.lerp(partial, paceWas, pace);
        int x = g.guiWidth() - EDGE - WIDE, y = g.guiHeight() - EDGE - 12 + sunk(fade);
        if (fade > 0.02f) {
            float beat = 0.5f + 0.5f * Mth.sin((mc.player.tickCount + partial) * 0.5f);
            for (int i = 1; i <= 4; i++) {
                int colour = i == 4 ? GOLD : PALE;
                float a = 1;
                if (i > r.pace() && i > r.took()) { colour = 0x000000; a = 0.45f; }                         // dark, to read on sand, grass and the bare hand behind it
                else if (i > r.took()) a = 0.3f + 0.5f * beat;                                            // asked for, and held back by the ground or its nerves
                if (i == 4 && (refused > 0 || r.spent())) { colour = RED; a = refused > 0 ? 0.35f + 0.65f * beat : 0.8f; }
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
        float shown = Mth.lerp(partial, heartWas, heart);
        if (shown > 0.02f) {
            float pop = glad && hearts > HOLD - 10 ? (hearts - HOLD + 10 - partial) / 10 : 0;
            trust(g, g.guiWidth() - EDGE - 45, g.guiHeight() - EDGE - 22 + sunk(shown) - Math.round(3 * Mth.sin(pop * Mth.PI)), ElysiumMounts.trust(m), shown * (glad ? 1 : 0.55f), 1);
        }
    }

    /** Five hearts, 45 wide, filled by as much as it trusts people. {@code hollow}: how strongly to draw the empty ones, which look full on a pale ground. */
    public static void trust(GuiGraphicsExtractor g, int x, int y, float trust, float alpha, float hollow) {
        int tint = ARGB.color(alpha, 0xFFFFFF), full = trust <= 0 ? 0 : Math.max(3, Math.round(trust * 45));
        for (int i = 0; i < 5; i++) g.blitSprite(RenderPipelines.GUI_TEXTURED, EMPTY, x + i * 9, y, 9, 8, ARGB.color(alpha * hollow, 0xFFFFFF));
        if (full <= 0) return;
        g.enableScissor(x, y, x + full, y + 9);
        for (int i = 0; i < 5; i++) g.blitSprite(RenderPipelines.GUI_TEXTURED, HEART, x + i * 9, y, 9, 8, tint);
        g.disableScissor();
    }
}
