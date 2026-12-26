package dev.elysium.atlas.client;

import dev.elysium.atlas.gate.KeySignal;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;

/**
 * Draws the signals of orbital keys: a disc of thin blue rings opens over the hand, a hand sweeps round it once and
 * settles on the way, and pulses run out along it. Where nothing answers, the hand goes on searching until the disc breaks up.
 */
public final class KeySignals {
    private static final int OPEN = 10, FOUND = 38, FADE = 80;
    private static final double WIDE = 0.8;
    private static final List<Showing> showing = new ArrayList<>();

    private static final class Showing {
        final KeySignal.Payload at;
        final double start;
        int age;
        Showing(KeySignal.Payload at, double start) { this.at = at; this.start = start; }
    }

    private KeySignals() {}

    public static void receive(KeySignal.Payload p) {
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) return;
        showing.add(new Showing(p, level.getRandom().nextDouble() * 2 * Math.PI));
        level.playLocalSound(p.x(), p.y(), p.z(), SoundEvents.BEACON_ACTIVATE, SoundSource.PLAYERS, 0.35f, 1.9f, false);
    }

    public static void forget() { showing.clear(); }

    public static void tick(Minecraft client) {
        if (client.level == null || client.isPaused()) return;
        showing.removeIf(s -> s.age >= KeySignal.LASTS);
        for (Showing s : showing) draw(client.level, s, client.level.getRandom());
    }

    private static void draw(ClientLevel level, Showing s, RandomSource random) {
        KeySignal.Payload p = s.at;
        int age = s.age++;
        boolean answers = !Float.isNaN(p.way());
        double fade = age > FADE ? 1 - (age - FADE) / (double) (KeySignal.LASTS - FADE) : 1;
        // It flickers as it comes and goes, all of it at once.
        if ((age < OPEN || age > FADE) && random.nextInt(3) == 0) return;
        double radius = WIDE * (1 - Math.pow(1 - Math.min(1, age / (double) OPEN), 3)), turn = age * 0.02;
        boolean found = answers && age >= FOUND;
        if (found && age == FOUND) level.playLocalSound(p.x(), p.y(), p.z(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS, 1.0f, 0.8f, false);

        // The rings: a fine one outside, a broken one within that turns the other way.
        for (int i = age % 2; i < 72; i += 2) {
            double a = i * Math.PI / 36, near = found && !p.there() ? Math.max(0, Math.cos(a - p.way())) : 0.4;
            dot(level, p, radius, a, 0, 0.012 + 0.012 * Math.pow(near, 8), fade * (0.35 + 0.6 * Math.pow(near, 6)), 3);
        }
        for (int i = 0; i < 24; i++) if (i % 6 != 0) dot(level, p, radius * 0.55, i * Math.PI / 12 - 2 * turn, 0, 0.011, fade * 0.45, 2);
        // A thread of light down to the key.
        for (int i = 0; i < 4; i++) dot(level, p, 0, 0, -0.45 * random.nextDouble(), 0.011, fade * 0.4, 2);

        if (p.there() && found) {
            // Nowhere left to point but up.
            for (int i = 0; i < 6; i++) dot(level, p, 0.05, random.nextDouble() * 7, ((age * 0.11 + i / 6.0) % 1) * 2.4, 0.02, fade * 0.9, 4);
            return;
        }
        double hand;
        if (found) hand = p.way();
        else if (answers) {
            // Once round and a little more, slower and slower, onto the way.
            double left = Math.pow(1 - Math.min(1, age / (double) FOUND), 2);
            hand = p.way() - left * (2 * Math.PI + Math.floorMod((long) (s.start * 1000), 3000) / 1000.0);
        } else hand = s.start + 0.13 * age + 0.8 * Math.sin(age * 0.23);
        for (int i = 1; i <= 20; i++) dot(level, p, radius * i / 20, hand, 0, found ? 0.019 : 0.014, fade * (found ? 0.95 : 0.6), 2);
        if (!found) return;
        // Pulses run out along the way and lose themselves some blocks off.
        double run = ((age - FOUND) % 14) / 14.0, out = WIDE + 5.5 * run;
        for (int i = -6; i <= 6; i++) {
            double w = 0.045 * i * (1 + run), back = Math.abs(w) * 0.9, d = out - back;
            level.addParticle(KeySignal.LIGHT, true, false, p.x() + d * Math.cos(hand) - w * Math.sin(hand), p.y(), p.z() + d * Math.sin(hand) + w * Math.cos(hand), 0.034, fade * 0.95 * (1 - run), 3);
        }
    }

    private static void dot(ClientLevel level, KeySignal.Payload p, double out, double turn, double up, double size, double bright, int ticks) {
        level.addParticle(KeySignal.LIGHT, true, false, p.x() + out * Math.cos(turn), p.y() + up, p.z() + out * Math.sin(turn), size, bright, ticks);
    }
}
