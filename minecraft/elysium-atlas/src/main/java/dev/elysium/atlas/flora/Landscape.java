package dev.elysium.atlas.flora;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

import java.util.List;
import java.util.Optional;

/**
 * Large zones over the land (variants/db "landscape": open ground, scattered growth, woods), shared by every layer of an
 * ecoregion through one noise key, so that trees, shrubs, grass and flowers change together. Nothing is a fixed number:
 *   zone widths    range from size to size_max, fine grained in some places and broad in others
 *   zone shares    drift over a few kilometres, so one stretch is more open and the next more wooded
 *   terrain        hollows lean toward growth, rises toward open ground
 *   stands         scattered clearings, blowdowns and thickets (Stands, below)
 *   water          `creek` is the density along rivers, streams and lake shores
 *   density        each zone's own amount ranges between density and density_max from stand to stand
 *   species        the mix shifts from stand to stand, so different woods have different dominant trees
 * Densities are relative to the layer's densest spot (1); elysium_atlas:scaled_count raises the attempts to that peak.
 */
public record Landscape(float size, float sizeMax, List<Zone> zones, float creek, Optional<Stands> stands, String key) {
    /**
     * Single clearings, blowdowns and thickets scattered through the zones. One spot may sit in each cell of a jittered
     * grid (`spacing` blocks), with probability `chance`; its kind, size, elongation and ragged outline are all drawn from
     * the seed. density is what this layer grows inside that kind, relative to the layer's peak.
     */
    public record Kind(float weight, float radius, float radiusMax, float stretch, float stretchMax, float density) {
        public static final Codec<Kind> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.FLOAT.fieldOf("weight").forGetter(Kind::weight),
                Codec.FLOAT.fieldOf("radius").forGetter(Kind::radius),
                Codec.FLOAT.fieldOf("radius_max").forGetter(Kind::radiusMax),
                Codec.FLOAT.fieldOf("stretch").forGetter(Kind::stretch),
                Codec.FLOAT.fieldOf("stretch_max").forGetter(Kind::stretchMax),
                Codec.FLOAT.fieldOf("density").forGetter(Kind::density)).apply(i, Kind::new));
    }

    public record Stands(float spacing, float chance, List<Kind> kinds) {
        public static final Codec<Stands> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.FLOAT.fieldOf("spacing").forGetter(Stands::spacing),
                Codec.FLOAT.fieldOf("chance").forGetter(Stands::chance),
                Kind.CODEC.listOf().fieldOf("kinds").forGetter(Stands::kinds)).apply(i, Stands::new));

        /** d with whatever spots cover (x, z) laid over it. */
        double apply(long s, int x, int z, double d) {
            int cx = (int) Math.floor(x / spacing), cz = (int) Math.floor(z / spacing);
            float total = 0;
            for (Kind k : kinds) total += k.weight();
            for (int i = cx - 1; i <= cx + 1; i++) {
                for (int j = cz - 1; j <= cz + 1; j++) {
                    long h = Clump.mix(s ^ (i * 0x9E3779B97F4A7C15L + j * 0xC2B2AE3D27D4EB4FL));
                    if (draw(h, 0) >= chance) continue;
                    double pick = draw(h, 1) * total;
                    int n = 0;
                    while (n < kinds.size() - 1 && (pick -= kinds.get(n).weight()) >= 0) n++;
                    Kind k = kinds.get(n);
                    double px = (i + draw(h, 2)) * spacing, pz = (j + draw(h, 3)) * spacing;
                    double r = k.radius() + (k.radiusMax() - k.radius()) * draw(h, 4);
                    double e = Math.sqrt(k.stretch() + (k.stretchMax() - k.stretch()) * draw(h, 5));
                    // long spots line up with a wind that turns slowly across the land, give or take
                    double a = 6.3 * Clump.value(s ^ 0x5851F42DL, px / 1500, pz / 1500) + 0.7 * (draw(h, 6) - 0.5);
                    double u = (x - px) * Math.cos(a) + (z - pz) * Math.sin(a), v = (z - pz) * Math.cos(a) - (x - px) * Math.sin(a);
                    double ragged = 1 + 0.7 * (Clump.value(h, x / (r * 0.6), z / (r * 0.6)) - 0.5);
                    double m = NicheSelectorFeature.smooth((1 - Math.hypot(u / (r * e), v * e / r) / ragged) / 0.25 + 0.5);
                    d += m * (k.density() - d);
                }
            }
            return d;
        }

        private static double draw(long h, int n) { return (Clump.mix(h + n * 0x632BE59BD9B4E019L) >>> 11) * 0x1.0p-53; }
    }

    public record Zone(float share, float density, float densityMax, Optional<Clump> patch) {
        public static final Codec<Zone> CODEC = RecordCodecBuilder.create(i -> i.group(
                Codec.FLOAT.fieldOf("share").forGetter(Zone::share),
                Codec.FLOAT.fieldOf("density").forGetter(Zone::density),
                Codec.FLOAT.optionalFieldOf("density_max", 0f).forGetter(Zone::densityMax),
                Clump.CODEC.optionalFieldOf("patch").forGetter(Zone::patch)).apply(i, Zone::new));
    }

    public static final Codec<Landscape> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.FLOAT.fieldOf("size").forGetter(Landscape::size),
            Codec.FLOAT.optionalFieldOf("size_max", 0f).forGetter(Landscape::sizeMax),
            Zone.CODEC.listOf().fieldOf("zones").forGetter(Landscape::zones),
            Codec.FLOAT.optionalFieldOf("creek", 0f).forGetter(Landscape::creek),
            Stands.CODEC.optionalFieldOf("stands").forGetter(Landscape::stands),
            Codec.STRING.fieldOf("key").forGetter(Landscape::key)).apply(i, Landscape::new));

    private static final double DRIFT = 0.22, TERRAIN = 0.1, STAND = 160;

    private long seed(long worldSeed) { return worldSeed ^ Clump.mix(key.hashCode()); }

    /**
     * Density at a spot, 0..1. nearWater is 1 at a bank and 0 away from water; shelter is -1 on a rise, +1 in a hollow.
     */
    public double presence(long worldSeed, int x, int z, double nearWater, double shelter) {
        long s = seed(worldSeed);
        double v = Clump.field(s, x, z, size, Math.max(size, sizeMax));
        double wide = Math.max(size, sizeMax) * 7;
        v += DRIFT * (Clump.value(s ^ 0x3C6EF372L, x / wide, z / wide) - 0.5) + TERRAIN * shelter;
        double d = 0, above = 1, cum = 0;           // above: membership of "this zone or a later one"
        for (int k = 0; k < zones.size(); k++) {
            Zone zone = zones.get(k);
            cum += zone.share();
            double next = k == zones.size() - 1 ? 0 : NicheSelectorFeature.smooth((v - Clump.quantile(cum)) / Clump.EDGE + 0.5);
            double m = above - next;
            above = next;
            if (m <= 0) continue;
            double p = zone.density();
            if (zone.densityMax() > p) {
                double t = Clump.value(s ^ (0x9E3779B9L * (k + 1)), x / (size * 0.9), z / (size * 0.9));
                p += (zone.densityMax() - p) * Math.max(0, Math.min(1, (t - 0.5) * 1.8 + 0.5));
            }
            if (zone.patch().isPresent()) p *= zone.patch().get().presence(worldSeed, x, z);
            d += m * p;
        }
        if (stands.isPresent()) d = stands.get().apply(s ^ 0x14057B7EL, x, z, d);
        if (creek > 0 && nearWater > 0) d = Math.max(d, creek * NicheSelectorFeature.smooth(nearWater * 2));
        return Math.min(1, d);
    }

    /** How much more or less common the layer's species number i is around this spot (about 0.4 to 2.5). */
    public double speciesShift(long worldSeed, int x, int z, int i) {
        double n = Clump.value(seed(worldSeed) ^ (0xBB67AE85L * (i + 1)), x / STAND, z / STAND);
        return Math.exp(2.0 * (n - 0.5));
    }
}
