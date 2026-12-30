package dev.elysium.radio.voice;

import java.util.random.RandomGenerator;

/**
 * Makes a voice sound as if it came out of a small copper horn: no bass, no treble, a little overdriven, with a hiss that
 * rises and holes that open as the signal weakens. Works on 20 ms frames of 48 kHz mono. No Minecraft types.
 */
public final class Crackle {
    private static final double LOW = 380, HIGH = 2900, RATE = 48_000;
    private final double high = Math.exp(-2 * Math.PI * LOW / RATE), low = 1 - Math.exp(-2 * Math.PI * HIGH / RATE);
    private final RandomGenerator random;
    private final double[] kept = new double[8];
    private int hole;

    public Crackle(RandomGenerator random) { this.random = random; }

    /** @param clear how clear the signal is, 0 to 1; the last fifth of the way out is where words are lost */
    public short[] voice(short[] in, double clear) {
        double weak = Math.clamp((0.5 - clear) / 0.5, 0, 1);
        if (hole > 0) hole--; else if (random.nextDouble() < 0.16 * Math.clamp((0.2 - clear) / 0.2, 0, 1)) hole = 1 + random.nextInt(4);
        return frame(in, hole > 0 ? 0.08 : 1 - 0.25 * weak, 90 + 1500 * weak * weak + (hole > 0 ? 900 : 0));
    }

    /** The rush of noise when the other end lets go of the button. */
    public short[] tail(int n, int of) { return frame(new short[960], 0, 2600.0 * (of - n) / of); }

    private short[] frame(short[] in, double voice, double hiss) {
        short[] out = new short[in.length];
        double[] k = kept;
        for (int n = 0; n < in.length; n++) {
            double x = in[n] * voice + random.nextGaussian() * hiss * 1.6 + (random.nextDouble() < hiss * 2e-7 ? 9000 * (random.nextDouble() - 0.5) : 0);
            // Two poles each way.
            double a = high * (k[0] + x - k[1]); k[1] = x; k[0] = a;
            double b = high * (k[2] + a - k[3]); k[3] = a; k[2] = b;
            k[4] += low * (b - k[4]);
            k[5] += low * (k[4] - k[5]);
            out[n] = (short) (Math.tanh(k[5] * 2.6 / 24_000) * 21_000);
        }
        return out;
    }
}
