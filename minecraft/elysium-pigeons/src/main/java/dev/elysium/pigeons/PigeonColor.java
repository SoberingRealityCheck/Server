package dev.elysium.pigeons;

import java.util.UUID;

/**
 * The colours of Envelope's pigeons in Envelope's proportions, and now and then a passenger pigeon. A bird's colour
 * comes from its id, so both sides know it and nothing is sent or saved.
 */
public enum PigeonColor {
    GRAY(50), BROWN(25), WHITE(5), PASSENGER(1);

    private static final int ALL = 81;
    private final int weight;

    PigeonColor(int weight) { this.weight = weight; }

    public static PigeonColor of(UUID bird) {
        int pick = (int) Math.floorMod(bird.getLeastSignificantBits() >>> 8, ALL);
        for (PigeonColor c : values()) if ((pick -= c.weight) < 0) return c;
        return GRAY;
    }
}
