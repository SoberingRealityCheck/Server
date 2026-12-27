package dev.elysium.earthtest;

import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.AlertScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;

/** Without a map: making and opening a world must lead to a message and back again, never to a crash. -Dearthtest.nomap=true and a tile folder that isn't there. */
final class NoMapCamera {
    private int step, wait = 40, failed;
    private Screen title;

    void start() { ClientTickEvents.END_CLIENT_TICK.register(this::tick); }

    private void check(String what, boolean ok, Object detail) { if (!ok) failed++; SurvivalTest.log((ok ? "ok   " : "FAIL ") + what + " (" + detail + ")"); }

    private void tick(Minecraft game) {
        if (title == null) { if (game.gui.screen() instanceof TitleScreen && game.gui.overlay() == null) title = game.gui.screen(); return; }
        if (--wait > 0) return;
        wait = 40;
        Runnable back = () -> game.gui.setScreen(title);
        switch (step++) {
            case 0 -> CreateWorldScreen.openFresh(game, back);
            case 1 -> { check("a new world gives a message", game.gui.screen() instanceof AlertScreen, game.gui.screen()); Screenshot.grab(game.gameDirectory, "nomap.png", game.gameRenderer.mainRenderTarget(), 1, m -> {}); }
            case 2 -> { if (game.gui.screen() != null) back.run(); game.createWorldOpenFlows().openWorld("earth", back); }
            case 3 -> check("an old world gives a message", game.gui.screen() instanceof AlertScreen, game.gui.screen());
            default -> { SurvivalTest.log("RESULT " + (failed == 0 ? "PASS" : failed + " FAILED")); game.stop(); }
        }
    }
}
