package dev.elysium.earthtest;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SoundInstance;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.phys.Vec3;

/**
 * -Dearthtest.sounds=true: every 10 seconds, where AmbientSounds takes the player to be, and what has begun to play since:
 * how often, and how loud it reached the player at its loudest (volume less distance, 1 = full). Also World Alive's birds about.
 * look.py --record keeps what is heard.
 */
public final class SoundProbe implements ClientModInitializer {
    /** Times begun, and the loudest of them. */
    private record Heard(int times, float loudest) {
        @Override public String toString() { return times + " at " + String.format("%.2f", loudest); }
    }

    private final Map<String, Heard> played = new TreeMap<>();
    private boolean listening;
    private int ticks;

    @Override public void onInitializeClient() {
        if (Boolean.getBoolean("earthtest.sounds")) ClientTickEvents.END_CLIENT_TICK.register(this::tick);
    }

    private void tick(Minecraft game) {
        if (game.level == null || game.player == null) return;
        if (!listening) {
            listening = true;
            game.getSoundManager().addListener((sound, event, range) -> played.merge(name(sound), new Heard(1, loudness(game, sound, range)),
                    (a, b) -> new Heard(a.times + 1, Math.max(a.loudest, b.loudest))));
        }
        if (++ticks % 200 != 0) return;
        SurvivalTest.log("[sounds] at " + game.player.blockPosition().toShortString() + " in "
                + game.level.getBiome(game.player.blockPosition()).unwrapKey().map(k -> k.identifier().toString()).orElse("?") + " " + ambience() + "\n      began: " + played + "\n      birds: " + birds(game));
        played.clear();
    }

    private static String name(SoundInstance sound) { return sound.getIdentifier().toString(); }

    private static float loudness(Minecraft game, SoundInstance sound, float range) {
        float volume = Math.min(1, sound.getVolume());
        if (sound.isRelative() || sound.getAttenuation() == SoundInstance.Attenuation.NONE) return volume;
        double far = game.gameRenderer.mainCamera().position().distanceTo(new Vec3(sound.getX(), sound.getY(), sound.getZ()));
        return (float) (volume * Math.max(0, 1 - far / range));
    }

    /** World Alive draws its birds as particles, so no list of mobs has them. */
    private static Object birds(Minecraft game) {
        Map<String, Integer> kinds = new TreeMap<>();
        try {
            for (Object bird : (Iterable<?>) field(Class.forName("pigcart.cosycritters.particle.BirdParticle"), "birds"))
                kinds.merge("drawn " + field(field(bird, "species"), "id"), 1, Integer::sum);
        } catch (ReflectiveOperationException none) { kinds.put("World Alive: " + none, 0); }
        for (var mob : game.level.entitiesForRendering()) {
            String id = BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType()).toString();
            if (id.startsWith("birdsandflocks:") || id.equals("naturalist:duck") || id.equals("naturalist:bird")) kinds.merge("mob " + id, 1, Integer::sum);
        }
        return kinds;
    }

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
