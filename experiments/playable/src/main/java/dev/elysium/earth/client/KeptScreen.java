package dev.elysium.earth.client;

import dev.elysium.atlas.gate.TearBlock;
import dev.elysium.earth.passage.PassagePayloads;
import io.github.pirut.chunks3.client.MovingTextures;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.LevelLoadingScreen;
import net.minecraft.client.multiplayer.LevelLoadTracker;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;
import net.minecraft.world.level.block.state.BlockState;

/** The game's loading screen, up before the player is moved. When the wait gets long it offers a way back. */
final class KeptScreen extends LevelLoadingScreen {
    /** Milliseconds before turning back is offered. */
    private static final long LONG = 10_000;
    private final long since = Util.getMillis();
    private Reason reason;
    private boolean onTheWay = true;
    private Button back;

    /** A tracker that was never started is never done. */
    KeptScreen(Reason reason) {
        super(new LevelLoadTracker(), reason);
        this.reason = reason;
    }

    private boolean offersBack() { return onTheWay && Util.getMillis() - since >= LONG; }

    /**
     * Gates are the only way to the Nether, so its screen is their tear and not the portal, which is all but black in Matcha.
     * With Sodium a texture that nothing in the world shows stands still unless it is asked for.
     */
    @Override public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partial) {
        if (reason != Reason.NETHER_PORTAL) { super.extractBackground(graphics, mouseX, mouseY, partial); return; }
        BlockState tear = TearBlock.state(true, Direction.Axis.X);
        MovingTextures.show(tear);
        graphics.blitSprite(RenderPipelines.GUI_OPAQUE_TEXTURED_BACKGROUND, minecraft.getModelManager().getBlockStateModelSet().getParticleMaterial(tear).sprite(),
                0, 0, graphics.guiWidth(), graphics.guiHeight());
    }

    @Override protected void init() {
        super.init();
        back = addRenderableWidget(Button.builder(Component.translatable("travel.elysium_atlas.turn_back"), pressed -> {
            pressed.active = false;
            ClientPlayNetworking.send(new PassagePayloads.TurnBack());
        }).bounds(width / 2 - 75, height * 3 / 4, 150, 20).build());
        back.visible = offersBack();
    }

    @Override public void tick() {
        super.tick();
        back.visible = offersBack();
    }

    /** The player is there: from here on it is the ordinary screen. */
    @Override public void update(LevelLoadTracker tracker, Reason reason) {
        super.update(tracker, reason);
        this.reason = reason;
        onTheWay = false;
    }
}
