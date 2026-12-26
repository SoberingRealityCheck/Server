package dev.elysium.earth.town;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.zip.GZIPInputStream;

/**
 * What wears ruins down at a place, each 0..1, from its real climate and its distance from the sea (bake/bake_decay.py).
 * Several act at once nearly everywhere, and every one fades into its neighbours over tens of kilometres, so no two
 * cities get quite the same mixture and nowhere does one kind of ruin end at a line.
 *
 * @param plants   how readily anything green takes hold: turf on floors and streets
 * @param moss     cool and always damp
 * @param climbers mild winters and enough rain: vines, and whole walls under leaves
 * @param roots    the frostless tropics: strangling roots, trees on roofs
 * @param dust     dry: little falls down, but sand drifts in and scours what it can reach
 * @param frost    water freezing and thawing: split walls, fallen roofs, heaved streets
 * @param cold     frozen ground: grey lichen, hardly any green
 * @param fire     dry summers after green springs: quarters that have burnt out
 * @param salt     sea air: steel rusts and bursts the concrete round it
 */
public record Decay(double plants, double moss, double climbers, double roots, double dust, double frost, double cold, double fire, double salt) {
    private static final int WEST = -180, EAST = -48, SOUTH = 5, NORTH = 85, FORCES = 8, CELLS = 6, SHORE = 40;
    private static final byte[] CLIMATE = read("decay.gz"), SEA = read("shore.gz");

    /** Paving under the sea: bare, with nothing that grows on land and no drifting sand. */
    static final Decay DROWNED = new Decay(0, 0, 0, 0, 0, 0, 0, 0, 1);

    /** What it does to how much still stands: dry air keeps ruins, water in any form takes them down. */
    public double toll() { return 0.18 * frost + 0.14 * salt + 0.16 * roots + 0.08 * moss - 0.34 * dust - 0.08 * cold; }

    /** Turf and creepers together with whatever holds them back. */
    public double green() { return Math.max(plants * (1 - 0.6 * cold), 0.6 * roots); }

    public static Decay at(double lon, double lat) {
        double[] f = new double[FORCES];
        for (int n = 0; n < FORCES; n++) f[n] = blend(CLIMATE, n, CELLS, lon, lat);
        return new Decay(f[0], f[1], f[2], f[3], f[4], f[5], f[6], f[7], blend(SEA, 0, SHORE, lon, lat));
    }

    private static double blend(byte[] grid, int layer, int perDegree, double lon, double lat) {
        int w = (EAST - WEST) * perDegree, h = (NORTH - SOUTH) * perDegree;
        double u = Math.clamp((lon - WEST) * perDegree - 0.5, 0, w - 1.001), v = Math.clamp((NORTH - lat) * perDegree - 0.5, 0, h - 1.001);
        int i = (int) u, j = (int) v, at = (layer * h + j) * w + i;
        double a = u - i, b = v - j;
        return (((grid[at] & 255) * (1 - a) + (grid[at + 1] & 255) * a) * (1 - b) + ((grid[at + w] & 255) * (1 - a) + (grid[at + w + 1] & 255) * a) * b) / 255;
    }

    private static byte[] read(String name) {
        try (InputStream in = Decay.class.getResourceAsStream("/elysium_earth/" + name)) {
            if (in == null) throw new IllegalStateException("No /elysium_earth/" + name + " in the jar");
            return new GZIPInputStream(in).readAllBytes();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        }
    }
}
