package dev.elysium.pottery.client;

import dev.elysium.pottery.ElysiumPottery;
import dev.elysium.pottery.FireboxEntity;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.BlockHitResult;

/**
 * A slate beside the firebox one looks at: the fuel in it, three potter's cones of which as many sink as it gets hot, the
 * smoke, and how many pots stand in the chamber. A kiln that burns has an ember creeping along the lower edge.
 */
final class KilnSlate {
    private static final Identifier ART = ElysiumPottery.id("textures/gui/kiln.png"), GLAZE = ElysiumPottery.id("textures/gui/glaze.png");
    private static FireboxEntity.Look look;
    private static FireboxEntity of;
    private static long next;

    private KilnSlate() {}

    private static void art(GuiGraphicsExtractor g, int x, int y, int u, int v, int w, int h) { g.blit(RenderPipelines.GUI_TEXTURED, ART, x, y, u, v, w, h, 128, 64, -1); }

    static void draw(GuiGraphicsExtractor g, DeltaTracker time) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.gui.screen() != null || !(mc.hitResult instanceof BlockHitResult hit) || !(mc.level.getBlockEntity(hit.getBlockPos()) instanceof FireboxEntity fire)) { of = null; return; }
        if (fire != of || mc.level.getGameTime() >= next) { look = fire.look(); of = fire; next = mc.level.getGameTime() + 8; }      // the walk through the chamber needn't be made every frame
        int x = g.guiWidth() / 2 + 26, y = g.guiHeight() / 2 - 24;
        art(g, x, y, 0, 0, 84, 48);
        for (int i = 0, n = 0; i < 4; i++) for (int k = 0; k < 7 - 2 * i && n < 16; k++, n++) art(g, x + 7 + i * 4 + k * 4, y + 34 - i * 4, n < look.fuel() ? 88 : 94, 0, 4, 4);
        for (int i = 0; i < 3; i++) art(g, x + 42 + i * 11, y + 29, i < look.heat() ? 98 : 88, 8, 8, 9);
        for (int i = 0; i < look.smoke(); i++) g.blit(RenderPipelines.GUI_TEXTURED, GLAZE, x + 42 + i * 11, y + 15 - i % 2 * 4, 220, 48, 10, 8, 256, 128, 0xD0FFFFFF);
        for (int i = 0; i < Math.min(look.pots(), 8); i++) art(g, x + 7 + i % 4 * 8, y + 6 + i / 4 * 7, 108, 0, 7, 5);
        if (look.burnt() > 0) {
            int w = Math.round(74 * look.burnt());
            g.fill(x + 5, y + 41, x + 5 + w, y + 42, 0xFF8A4A2C);
            g.fill(x + 4 + w, y + 40, x + 7 + w, y + 43, mc.level.getGameTime() / 4 % 2 == 0 ? 0xFFFFC864 : 0xFFF08838);
        }
        Component heat = Component.translatable("kiln.elysium_pottery.heat." + (look.fuel() == 0 ? "none" : look.heat())), air = Component.translatable("kiln.elysium_pottery.air." + (look.closed() ? 3 - look.smoke() : "open"));
        g.fill(x, y + 49, x + 5 + Math.max(mc.font.width(heat), mc.font.width(air)), y + 71, 0xA0181210);
        g.text(mc.font, heat, x + 2, y + 51, 0xFFFFFFFF);
        g.text(mc.font, air, x + 2, y + 61, 0xFFD8D0C4);
    }
}
