package dev.elysium.atlas;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.io.Reader;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Sea level and height scale applied to the baked heights as they are read, so changing them needs no bake.
 * Read from tuning.json beside atlas.json (every key optional):
 *
 *   sea_rise_m    real metres of extra sea rise on top of the bake's; negative lowers the sea
 *   height_scale  factor on height above sea level (1 = as baked)
 *   top_knee      Y above which land is squashed toward top_knee + top_span (defaults: the bake's)
 *   top_span
 *   blend_blocks  width of the join between explored land and a changed atlas (see Explored), default 96
 *
 * The same curve is applied to terrain and to river and lake levels, and it never turns a rise into a fall, so water
 * that ran downhill in the bake still does. What it cannot do is change the bake's ratio of broad to fine relief
 * (vertical.e_low and e_high): that still needs a bake.
 */
record Heights(double sea, double rise, double scale, double knee0, double span0, double knee, double span, int blend) {
    static Heights read(Path file, double seaLevelY, double metresPerBlock, double eLow, double knee0, double span0) throws IOException {
        JsonObject o = new JsonObject();
        if (Files.exists(file)) try (Reader r = Files.newBufferedReader(file)) { o = JsonParser.parseReader(r).getAsJsonObject(); }
        for (String k : o.keySet())
            if (!java.util.Set.of("sea_rise_m", "height_scale", "top_knee", "top_span", "blend_blocks").contains(k))
                throw new IOException("unknown key \"" + k + "\" in " + file);
        double scale = number(o, "height_scale", 1);
        if (!(scale > 0)) throw new IOException("height_scale must be above 0 in " + file);
        // a broad rise of d metres is e_low * d metres of exaggerated height in the bake, hence this many blocks
        return new Heights(seaLevelY + 0.5, number(o, "sea_rise_m", 0) * eLow / metresPerBlock, scale, knee0, span0,
                number(o, "top_knee", knee0), number(o, "top_span", span0), (int) Math.max(8, number(o, "blend_blocks", 96)));
    }

    private static double number(JsonObject o, String key, double otherwise) { return o.has(key) ? o.get(key).getAsDouble() : otherwise; }

    boolean identity() { return rise == 0 && scale == 1 && knee == knee0 && span == span0; }

    /** A baked height as the world should have it. */
    double apply(double y) {
        if (identity()) return y;
        if (y <= sea) return y - rise;
        double h = sea + (uncap(y, knee0, span0) - sea) * scale - rise;
        return h > knee ? knee + span * Math.tanh((h - knee) / span) : h;
    }

    /** The baked height that apply() turns into y. */
    double undo(double y) {
        if (identity()) return y;
        if (y <= sea - rise) return y + rise;
        double h = sea + (uncap(y, knee, span) + rise - sea) / scale;
        return h > knee0 ? knee0 + span0 * Math.tanh((h - knee0) / span0) : h;
    }

    private static double uncap(double y, double knee, double span) {
        if (y <= knee) return y;
        double t = Math.min(0.999, (y - knee) / span);
        return knee + span * 0.5 * Math.log((1 + t) / (1 - t));
    }

    /** For the world's stamp: two worlds with different strings here have different heights everywhere. */
    String fingerprint() { return identity() ? "" : "|tuning " + rise + " " + scale + " " + knee + " " + span; }
}
