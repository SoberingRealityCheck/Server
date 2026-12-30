package dev.elysium.update;

import java.io.IOException;
import java.nio.file.Path;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLifecycleEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientConfigurationNetworking;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;

/** Looks for a newer pack when the title screen opens, and shows a button there and after the server turned an old pack away. */
public final class UpdateClient implements ClientModInitializer {
    private static final long AGAIN = 10 * 60_000_000_000L;

    enum Phase { NONE, FOUND, LOADING, WAITING, STUCK }

    static final Path GAME = FabricLoader.getInstance().getGameDir().toAbsolutePath().normalize();
    static Updater updater;
    static volatile Phase phase = Phase.NONE;
    static volatile Updater.Update update;
    static volatile String problem;
    private static volatile Thread worker;
    private static volatile boolean checking;
    private static long checked;

    @Override public void onInitializeClient() {
        updater = Updater.open(GAME);
        ClientConfigurationNetworking.registerGlobalReceiver(ElysiumUpdate.Version.TYPE, (server, context) -> {
            PackList mine = PackList.installed(GAME);
            context.responseSender().sendPacket(new ElysiumUpdate.Version(mine == null ? 0 : mine.serial()));
            if (mine != null && mine.serial() < server.serial()) checked = 0; // look at once, not in ten minutes
        });
        if (updater == null) return;
        settle();
        ClientLifecycleEvents.CLIENT_STOPPING.register(client -> {
            if (phase != Phase.WAITING) return;
            try { Updater.swapAfterExit(GAME); } catch (IOException e) { ElysiumUpdate.LOG.error("The update could not be put in place", e); }
        });
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof TitleScreen || screen instanceof DisconnectedScreen)) return;
            look();
            Button button = Button.builder(Component.empty(), b -> client.setScreenAndShow(new UpdateScreen(screen))).bounds(width - 154, 4, 150, 20).build();
            label(button);
            Screens.getWidgets(screen).add(button);
            ScreenEvents.afterTick(screen).register(s -> label(button));
        });
    }

    /** What the last update left behind. */
    private static void settle() {
        String state = Swap.state(GAME);
        try {
            if (state.equals(Swap.DONE)) {
                updater.tidy();
                ElysiumUpdate.LOG.info("The pack is now {}", updater.installed.version());
            } else if (state.startsWith(Swap.FAILED)) {
                ElysiumUpdate.LOG.error("The last update was taken back: {}", state);
                phase = Phase.STUCK;
            } else if (Updater.waiting(GAME) != 0) {
                // Older than what is installed: the player has imported a newer pack since.
                if (Updater.waiting(GAME) <= updater.installed.serial()) updater.tidy();
                else phase = Updater.tries(GAME) > 2 ? Phase.STUCK : Phase.WAITING;
            }
        } catch (IOException e) { ElysiumUpdate.LOG.warn("Could not clean up after the last update", e); }
    }

    private static void label(Button button) {
        button.visible = phase != Phase.NONE;
        button.setMessage(Component.translatable("elysium_update.button." + phase.name().toLowerCase(java.util.Locale.ROOT)));
    }

    private static void look() {
        if (checking || phase != Phase.NONE && phase != Phase.WAITING || checked != 0 && System.nanoTime() - checked < AGAIN) return;
        checking = true;
        checked = System.nanoTime();
        Thread.ofPlatform().daemon().name("elysium-update-check").start(() -> {
            try {
                Updater.Update found = updater.check();
                // A still newer pack than the one that is waiting: that one is skipped.
                if (found != null && found.to().serial() > Updater.waiting(GAME)) { update = found; phase = Phase.FOUND; }
            } catch (IOException | RuntimeException e) { ElysiumUpdate.LOG.warn("Could not look for a newer pack: {}", e.toString()); }
            finally { checking = false; }
        });
    }

    static void load() {
        if (phase != Phase.FOUND) return;
        phase = Phase.LOADING;
        problem = null;
        updater.stop = false;
        worker = Thread.ofPlatform().daemon().name("elysium-update").start(() -> {
            try { updater.stage(update); phase = Phase.WAITING; }
            catch (IOException | RuntimeException e) {
                if (!updater.stop) { problem = e instanceof IOException && e.getMessage() != null ? e.getMessage() : e.toString(); ElysiumUpdate.LOG.error("The update failed", e); }
                phase = Phase.FOUND;
            }
        });
    }

    /** From the start: a cause such as a full disk or a virus scanner may be gone. What was downloaded is used again. */
    static void again() {
        if (phase != Phase.STUCK) return;
        try { updater.forget(); } catch (IOException e) { ElysiumUpdate.LOG.warn("Could not clear the last update", e); }
        phase = Phase.NONE;
        checked = 0;
        look();
    }

    static void cancel() {
        updater.stop = true;
        Thread w = worker;
        if (w != null) w.interrupt();
    }
}
