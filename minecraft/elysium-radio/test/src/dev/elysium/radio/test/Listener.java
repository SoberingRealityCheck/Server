package dev.elysium.radio.test;

import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Screenshot;

/** Does what the server's script asks of the client, by files: a picture, or a key held down. */
public final class Listener implements ClientModInitializer {
    @Override public void onInitializeClient() {
        Path ask = RadioTest.OUT.resolve("ask");
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.player == null || !Files.exists(ask)) return;
            try {
                String what = Files.readString(ask).trim();
                if (what.isEmpty()) return;
                Files.delete(ask);
                RadioTest.LOG.info("client: {}", what);
                switch (what) {
                    case "hold" -> client.options.keyUse.setDown(true);
                    case "let" -> client.options.keyUse.setDown(false);
                    case "button" -> RadioTest.check("holding it opens the microphone", opens(), "");
                    case "third" -> client.options.setCameraType(net.minecraft.client.CameraType.THIRD_PERSON_FRONT);
                    case "first" -> client.options.setCameraType(net.minecraft.client.CameraType.FIRST_PERSON);
                    case "quit" -> client.stop();
                    default -> Screenshot.grab(RadioTest.OUT.toFile(), what + ".png", client.gameRenderer.mainRenderTarget(), 1, m -> {});
                }
            } catch (Exception failure) { RadioTest.check("client", false, failure.toString()); }
        });
    }

    /** Asks voice chat's own push-to-talk and voice detection, with silence. */
    private static boolean opens() throws Exception {
        for (String name : new String[]{"PTT", "Voice"}) {
            Class<?> type = Class.forName("de.maxhenkel.voicechat.voice.client." + name + "MicrophoneProcessor");
            var make = type.getDeclaredConstructor(); make.setAccessible(true);
            var ask = type.getDeclaredMethod("processInternal", short[].class, boolean.class); ask.setAccessible(true);
            if (!(boolean) ask.invoke(make.newInstance(), new short[960], false)) return false;
        }
        return true;
    }
}
