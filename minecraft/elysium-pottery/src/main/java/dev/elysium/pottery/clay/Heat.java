package dev.elysium.pottery.clay;

/** The colour of heat, as potters judge it through a spy hole: dull red, cherry, orange, yellow, near white. */
public final class Heat {
    private static final float[] AT = {0, .18f, .34f, .5f, .66f, .82f, 1};
    private static final int[] IS = {0x1A0804, 0x5A1206, 0xA8240C, 0xE0490F, 0xFF8420, 0xFFC04A, 0xFFF0C4};
    private Heat() {}

    public static int color(float t) {
        t = Math.max(0, Math.min(1, t));
        int i = 0;
        while (i < AT.length - 2 && t > AT[i + 1]) i++;
        return mix(IS[i], IS[i + 1], (t - AT[i]) / (AT[i + 1] - AT[i]));
    }
    public static int mix(int a, int b, float f) {
        f = Math.max(0, Math.min(1, f));
        int out = 0;
        for (int k = 16; k >= 0; k -= 8) out = out << 8 | Math.round((a >> k & 255) + ((b >> k & 255) - (a >> k & 255)) * f);
        return out;
    }
}
