package dev.elysium.earth.client;

import dev.elysium.earth.passage.PassagePayloads;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import net.minecraft.network.chat.Component;

/** The game's loading screen, up before the player is moved. When the wait gets long it offers a way back. */
final class KeptScreen extends LevelLoadingScreen {
    /** Ticks before turning back is offered. */
    private static final int LONG = 200;
    private int age;
    private boolean onTheWay = true;
    private Button back;

    /** A tracker that was never started is never done. */
    KeptScreen(Reason reason) { super(new LevelLoadTracker(), reason); }

    @Override protected void init() {
        super.init();
        back = addRenderableWidget(Button.builder(Component.translatable("travel.elysium_atlas.turn_back"), pressed -> {
            pressed.active = false;
            ClientPlayNetworking.send(new PassagePayloads.TurnBack());
        }).bounds(width / 2 - 75, height * 3 / 4, 150, 20).build());
        back.visible = onTheWay && age >= LONG;
    }

    @Override public void tick() {
        super.tick();
        age++;
        back.visible = onTheWay && age >= LONG;
    }

    /** The player is there: from here on it is the ordinary screen. */
    @Override public void update(LevelLoadTracker tracker, Reason reason) {
        super.update(tracker, reason);
        onTheWay = false;
    }
}
