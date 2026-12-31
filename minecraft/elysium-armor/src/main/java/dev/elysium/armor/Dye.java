package dev.elysium.armor;

/** Old cloth: a dye faded as elysium-cloaks fades it, so a cloak and armor in one dye match. */
final class Dye {
    private static final int DUST = 0xA89A84, SHADE = 0x4A2A3C, DEEP = 0x3B1D33, LIGHT = 0xE6D6B0;
    /** How bright each of the eight shades is, and how far it leans to the shadow or the light colour. */
    private static final float[] TONE = {0.36F, 0.48F, 0.62F, 0.78F, 0.95F, 1.1F, 1.24F, 1.36F};
    private static final float[] LEAN = {0.2F, 0.15F, 0.1F, 0.04F, 0, 0.07F, 0.11F, 0.14F};

    private Dye() {}

    static int faded(int color) {
        int r = color >> 16 & 255, g = color >> 8 & 255, b = color & 255, grey = Math.round(0.3F * r + 0.59F * g + 0.11F * b);
        return scale(mix(mix(color, grey * 0x10101, 0.4F), DUST, 0.2F), 0.95F);
    }

    static int[] shades(int color) {
        int base = faded(color);
        int[] out = new int[TONE.length];
        for (int i = 0; i < out.length; i++) out[i] = 0xFF000000 | mix(scale(base, TONE[i]), i == 0 ? DEEP : i < 4 ? SHADE : LIGHT, LEAN[i]);
        return out;
    }

    private static int mix(int a, int b, float t) {
        int out = 0;
        for (int s = 16; s >= 0; s -= 8) out |= Math.round((a >> s & 255) * (1 - t) + (b >> s & 255) * t) << s;
        return out;
    }

    private static int scale(int c, float f) {
        int out = 0;
        for (int s = 16; s >= 0; s -= 8) out |= Math.min(255, Math.round((c >> s & 255) * f)) << s;
        return out;
    }
}
