package dev.elysium.earthtest;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;

/**
 * -Dearthtest.sounds=true: every 10 seconds, where AmbientSounds takes the player to be, and what has begun to play since.
 * look.py --record keeps what is heard.
 */
public final class SoundProbe implements ClientModInitializer {
    private final Map<String, Integer> played = new TreeMap<>();
    private boolean listening;
    private int ticks;

    @Override public void onInitializeClient() {
        if (Boolean.getBoolean("earthtest.sounds")) ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void tick(Minecraft game) {
        if (game.level == null || game.player == null) return;
        if (!listening) {
            listening = true;
            game.getSoundManager().addListener((sound, event, range) -> played.merge(name(sound), 1, Integer::sum));
        }
        if (++ticks % 200 != 0) return;
        SurvivalTest.log("[sounds] at " + game.player.blockPosition().toShortString() + " in "
                + game.level.getBiome(game.player.blockPosition()).unwrapKey().map(k -> k.identifier().toString()).orElse("?") + " " + ambience() + "\n      began: " + played);
        played.clear();
    }

    private static String name(SoundInstance sound) { return sound.getIdentifier().toString(); }

    private static Object field(Object of, String name) throws ReflectiveOperationException {
        for (Class<?> c = of instanceof Class<?> k ? k : of.getClass(); c != null; c = c.getSuperclass()) try {
            var field = c.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(of instanceof Class<?> ? null : of);
        } catch (NoSuchFieldException higher) { /* look in the parent */ }
        throw new NoSuchFieldException(name);
    }

    private static String ambience() {
        try {
            Object handler = field(Class.forName("team.creative.ambientsounds.AmbientSounds"), "TICK_HANDLER"), place = field(handler, "environment"), ground = field(place, "terrain"), pocket = field(ground, "airPocket");
            List<String> active = new ArrayList<>();
            for (Object region : (List<?>) field(field(handler, "engine"), "activeRegions")) {
                List<String> heard = new ArrayList<>();
                for (Object sound : (List<?>) field(region, "playing")) heard.add(field(sound, "name").toString());
                active.add(field(region, "name") + (heard.isEmpty() ? "" : heard.toString()));
            }
            return "ground at " + field(ground, "averageHeight") + ", player " + field(place, "relativeHeight") + " above, temperature " + field(place, "temperature") + ", hour " + field(place, "dayTimeHour") + ", rain " + field(place, "raining")
                    + ", air " + field(pocket, "air") + ", sky " + field(pocket, "sky") + ", daylight " + field(pocket, "averageSkyLight") + ", features " + field(pocket, "features") + ", regions " + active;
        } catch (ReflectiveOperationException | RuntimeException broken) { return "no ambience: " + broken; }
    }
}
