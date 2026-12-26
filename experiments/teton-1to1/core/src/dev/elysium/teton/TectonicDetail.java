package dev.elysium.teton;

import java.util.SplittableRandom;

/**
 * Rock detail from two of the noises Tectonic 3.0.28 (MIT, Apollounknowndev) shapes mountains with,
 * evaluated in metres. The noise maths follows Minecraft's ImprovedNoise, PerlinNoise and NormalNoise;
 * the seeding does not, so values differ from an in-game world of the same seed.
 *
 * <p>Sources, under {@code resourcepacks/tectonic/data/tectonic/worldgen/} in the jar unless noted:
 * <ul>
 * <li>Crags: vanilla {@code minecraft:jagged} (firstOctave -16, sixteen amplitudes of 1) at xz_scale 1500,
 *     as {@code density_function/sloped_cheese.json} samples it: octaves of 44, 22, 11, 5.5 and 2.7 m.
 *     Finer octaves are below two blocks and are never evaluated.</li>
 * <li>Joints: {@code noise/mountain_ridges/weathering.json} (-4, [1, 0]) at xz_scale 2.5 (6.4 m), through
 *     the spline of {@code density_function/mountain_ridges/weathering.json}.</li>
 * </ul>
 * The ridging of the crags, every height in metres and the slope and altitude masks are ours.
 */
public final class TectonicDetail implements Detail {
    private static final int CRAG_OCTAVES = 5;
    private static final double JAGGED_FREQUENCY = 1500.0 / 65536.0;
    private static final double JOINT_FREQUENCY = 2.5 / 16.0;
    /** NormalNoise samples its second PerlinNoise at this multiple of the input. */
    private static final double SECOND_INPUT = 1.0181268882175227;

    /** Metres per unit of noise for the first crag octave; each later one has half, as in PerlinNoise. */
    private static final double CRAG_METRES = 9.0;
    /** The 44 m octave is partly in the elevation samples already, so it is turned down. */
    private static final double FIRST_OCTAVE_SHARE = 0.5;
    private static final double JOINT_METRES = 1.2;

    private final Perlin[] cragA = new Perlin[CRAG_OCTAVES];
    private final Perlin[] cragB = new Perlin[CRAG_OCTAVES];
    private final Perlin jointA, jointB;
    /** Means of the shaped noises, taken off so that detail averages zero. */
    private final double[] cragMean = new double[CRAG_OCTAVES];
    private final double jointMean;
    private final double jointValueFactor;

    public TectonicDetail(long seed) {
        SplittableRandom random = new SplittableRandom(seed);
        for (int i = 0; i < CRAG_OCTAVES; i++) {
            cragA[i] = new Perlin(random);
            cragB[i] = new Perlin(random);
        }
        jointA = new Perlin(random);
        jointB = new Perlin(random);
        // NormalNoise: (1/6) / (0.1 * (1 + 1 / (span + 1))), span 0 for one non-zero amplitude.
        // PerlinNoise's own factor for amplitudes [1, 0] is 2^1 / (2^2 - 1).
        jointValueFactor = (1.0 / 6.0) / 0.2 * (2.0 / 3.0);

        SplittableRandom probe = new SplittableRandom(seed ^ 0x5eed_c0ffeeL);
        int samples = 1 << 16;
        double joints = 0;
        for (int n = 0; n < samples; n++) {
            double u = probe.nextDouble(4096), v = probe.nextDouble(4096);
            for (int i = 0; i < CRAG_OCTAVES; i++) cragMean[i] += crag(i, u, v);
            joints += joint(u, v);
        }
        for (int i = 0; i < CRAG_OCTAVES; i++) cragMean[i] /= samples;
        jointMean = joints / samples;
    }

    @Override
    public double offset(double x, double z, double slope, double altitude, int footprint) {
        // Flats, lake surfaces and valley floor get nothing; NaN slope also lands here.
        if (!(slope > 0.15)) return 0;
        double width = Math.max(1, footprint);
        // Height stands in for bare rock: the valley is soil and forest, the high peaks are not.
        double rock = smooth(2100, 3100, altitude);
        double rough = smooth(0.15, 0.6, slope) * (0.15 + 0.15 * rock);
        double cliff = smooth(0.6, 1.4, slope) * (0.45 + 0.55 * rock);
        double strength = rough + 0.7 * cliff;

        double sum = 0;
        double frequency = JAGGED_FREQUENCY, metres = CRAG_METRES;
        for (int i = 0; i < CRAG_OCTAVES; i++, frequency *= 2, metres *= 0.5) {
            double keep = band(1 / frequency, width);
            if (keep == 0) break;
            double share = i == 0 ? FIRST_OCTAVE_SHARE : 1;
            sum += keep * share * metres * (crag(i, x * frequency, z * frequency) - cragMean[i]);
        }
        sum *= strength;

        double keep = band(1 / JOINT_FREQUENCY, width);
        if (keep > 0 && cliff > 0) {
            sum -= keep * cliff * JOINT_METRES * (joint(x * JOINT_FREQUENCY, z * JOINT_FREQUENCY) - jointMean);
        }
        return sum;
    }

    /** Sharp crests where the noise crosses zero, broad hollows between. */
    private double crag(int octave, double u, double v) {
        return -Math.abs(cragA[octave].at(u, 0, v) + cragB[octave].at(u * SECOND_INPUT, 0, v * SECOND_INPUT));
    }

    /** Tectonic's weathering value: 1 along the noise's zero crossings (a narrow crack), 0 far from them. */
    private double joint(double u, double v) {
        double noise = (jointA.at(u, 0, v) + jointB.at(u * SECOND_INPUT, 0, v * SECOND_INPUT)) * jointValueFactor;
        return 1 - Math.clamp(weatheringSpline(Math.abs(noise)), 0, 1);
    }

    /** Points (0.025, 0, slope 20) and (1, 1, slope 0), with vanilla CubicSpline's Hermite form and linear ends. */
    private static double weatheringSpline(double at) {
        double from = 0.025, to = 1, length = to - from;
        if (at < from) return 20 * (at - from);
        if (at >= to) return 1;
        double t = (at - from) / length;
        double a = 20 * length - 1, b = 1; // derivative * length -/+ the rise
        return t + t * (1 - t) * (a + (b - a) * t);
    }

    /** 0 for wavelengths up to two footprints, 1 from four. */
    private static double band(double wavelength, double footprint) {
        return smooth(2, 4, wavelength / footprint);
    }

    private static double smooth(double from, double to, double value) {
        double t = Math.clamp((value - from) / (to - from), 0, 1);
        return t * t * (3 - 2 * t);
    }

    /** Minecraft's ImprovedNoise. */
    private static final class Perlin {
        private static final int[][] GRADIENT = {
            {1, 1, 0}, {-1, 1, 0}, {1, -1, 0}, {-1, -1, 0}, {1, 0, 1}, {-1, 0, 1}, {1, 0, -1}, {-1, 0, -1},
            {0, 1, 1}, {0, -1, 1}, {0, 1, -1}, {0, -1, -1}, {1, 1, 0}, {0, -1, 1}, {-1, 1, 0}, {0, -1, -1}};

        private final byte[] p = new byte[256];
        private final double xo, yo, zo;

        Perlin(SplittableRandom random) {
            xo = random.nextDouble(256);
            yo = random.nextDouble(256);
            zo = random.nextDouble(256);
            for (int i = 0; i < 256; i++) p[i] = (byte) i;
            for (int i = 0; i < 256; i++) {
                int j = i + random.nextInt(256 - i);
                byte swap = p[i];
                p[i] = p[j];
                p[j] = swap;
            }
        }

        double at(double x, double y, double z) {
            double px = wrap(x) + xo, py = wrap(y) + yo, pz = wrap(z) + zo;
            int ix = (int) Math.floor(px), iy = (int) Math.floor(py), iz = (int) Math.floor(pz);
            double dx = px - ix, dy = py - iy, dz = pz - iz;
            int a = p(ix), b = p(ix + 1);
            int aa = p(a + iy), ab = p(a + iy + 1), ba = p(b + iy), bb = p(b + iy + 1);
            double u = fade(dx), v = fade(dy), w = fade(dz);
            double near = lerp(v,
                    lerp(u, dot(p(aa + iz), dx, dy, dz), dot(p(ba + iz), dx - 1, dy, dz)),
                    lerp(u, dot(p(ab + iz), dx, dy - 1, dz), dot(p(bb + iz), dx - 1, dy - 1, dz)));
            double far = lerp(v,
                    lerp(u, dot(p(aa + iz + 1), dx, dy, dz - 1), dot(p(ba + iz + 1), dx - 1, dy, dz - 1)),
                    lerp(u, dot(p(ab + iz + 1), dx, dy - 1, dz - 1), dot(p(bb + iz + 1), dx - 1, dy - 1, dz - 1)));
            return lerp(w, near, far);
        }

        private int p(int index) { return p[index & 255] & 255; }
        private static double wrap(double v) { return v - Math.floor(v / 3.3554432E7 + 0.5) * 3.3554432E7; }
        private static double fade(double t) { return t * t * t * (t * (t * 6 - 15) + 10); }
        private static double lerp(double t, double a, double b) { return a + t * (b - a); }
        private static double dot(int hash, double x, double y, double z) {
            int[] g = GRADIENT[hash & 15];
            return g[0] * x + g[1] * y + g[2] * z;
        }
    }
}
